package com.eventcat

import com.eventcat.filter.LogFilter
import com.eventcat.settings.EventCatSettings
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.LinkedBlockingQueue
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.DefaultComboBoxModel
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.table.TableColumn

/**
 * EventCat 单个标签页。工具栏布局仿 Android Studio Logcat：
 *   [设备下拉] [过滤输入框(占满)] [Start][Stop][Pause][Clear][Refresh] [Auto-scroll]
 * 下方为表格，无可见列头，背景恒为 IDE 底色。
 */
class EventCatPanel(private val initialSerial: String? = null) {
    private val log = Logger.getInstance(EventCatPanel::class.java)
    private val settings = EventCatSettings.getInstance()

    private val buffer = ArrayDeque<EventLogMessage>()
    private val queue = LinkedBlockingQueue<EventLogMessage>()
    private val tableModel = EventLogTableModel()
    private val table: JTable
    private var currentFilter = LogFilter("")
    private var paused = false
    private var autoScroll = settings.autoScroll
    private var reader: AdbLogcatReader? = null
    private var adbPath: String? = null
    private var devices: List<AdbHelper.Device> = emptyList()

    private val filterField = JBTextField().apply {
        emptyText.text = "tag:screen_toggled  line:foo  -tag:noise  age:5m"
    }
    private val filterCompleter = FilterCompleter.attach(filterField)
    private val deviceCombo = JComboBox<String>()
    private val autoScrollBox = JCheckBox("Auto-scroll", autoScroll)
    private val statusLabel = JBLabel("Idle")

    private lateinit var startAction: AnAction
    private lateinit var stopAction: AnAction
    private lateinit var pauseAction: AnAction
    private lateinit var toolbar: com.intellij.openapi.actionSystem.ActionToolbar

    private val refreshTimer: Timer
    val component: JComponent

    init {
        table = JTable(tableModel).apply {
            selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
            autoResizeMode = JTable.AUTO_RESIZE_LAST_COLUMN
            rowHeight = 20
            setShowGrid(false)
            tableHeader = null // 仿 Logcat：不显示列头
        }
        setColumnWidth(0, 105) // Time
        setColumnWidth(1, 95)  // PID-TID
        setColumnWidth(2, 170) // Event
        setColumnWidth(3, 40)  // Level

        val renderer = EventLogTableCellRenderer { currentFilter.highlightTerms() }
        for (i in 0 until EventLogTableCellRenderer.COLUMN_COUNT) {
            table.getColumnModel().getColumn(i).cellRenderer = renderer
        }
        // 选中复制 + 右键菜单
        TableCopySupport(table) { row -> tableModel.getMessageAt(row)?.raw }
        val scrollPane = JBScrollPane(table)

        // ---- 工具栏按钮 ----
        startAction = object : AnAction("Start", "Start streaming events buffer", AllIcons.Actions.Execute) {
            override fun actionPerformed(e: AnActionEvent) = start()
            override fun update(e: AnActionEvent) { e.presentation.isEnabled = reader?.isRunning != true }
        }
        stopAction = object : AnAction("Stop", "Stop streaming", AllIcons.Actions.Suspend) {
            override fun actionPerformed(e: AnActionEvent) = stop()
            override fun update(e: AnActionEvent) { e.presentation.isEnabled = reader?.isRunning == true }
        }
        pauseAction = object : AnAction("Pause", "Pause / resume display", AllIcons.Actions.Pause) {
            override fun actionPerformed(e: AnActionEvent) = togglePause()
            override fun update(e: AnActionEvent) { e.presentation.text = if (paused) "Resume" else "Pause" }
        }
        val clearAction = object : AnAction("Clear", "Clear displayed logs", AllIcons.Actions.GC) {
            override fun actionPerformed(e: AnActionEvent) = clear()
        }
        val refreshAction = object : AnAction("Refresh devices", "Refresh adb device list", AllIcons.Actions.Refresh) {
            override fun actionPerformed(e: AnActionEvent) = refreshDevices()
        }
        val group = DefaultActionGroup().apply {
            add(startAction); add(stopAction); add(pauseAction); add(clearAction); add(refreshAction)
        }
        toolbar = com.intellij.openapi.actionSystem.ActionManager.getInstance()
            .createActionToolbar("EventCatToolbar", group, true)
        toolbar.targetComponent = scrollPane

        // ---- 顶部工具栏行：设备 | 过滤框(占满) | 按钮 ----
        deviceCombo.preferredSize = Dimension(240, 28)
        deviceCombo.minimumSize = Dimension(180, 28)
        filterField.minimumSize = Dimension(200, 28)

        val toolRow = JPanel(BorderLayout(6, 0)).apply {
            border = JBUI.Borders.empty(4, 6)
            add(deviceCombo, BorderLayout.WEST)
            add(filterField, BorderLayout.CENTER)
            val right = JPanel(FlowLayout(FlowLayout.RIGHT, 2, 0)).apply {
                add(toolbar.component)
                add(autoScrollBox)
            }
            add(right, BorderLayout.EAST)
        }

        component = JPanel(BorderLayout()).apply {
            add(toolRow, BorderLayout.NORTH)
            add(scrollPane, BorderLayout.CENTER)
            add(statusLabel.apply { border = BorderFactory.createEmptyBorder(2, 8, 2, 8) }, BorderLayout.SOUTH)
        }

        var filterTimer: Timer? = null
        filterField.document.addDocumentListener(object : javax.swing.event.DocumentListener {
            override fun insertUpdate(e: javax.swing.event.DocumentEvent?) = schedule()
            override fun removeUpdate(e: javax.swing.event.DocumentEvent?) = schedule()
            override fun changedUpdate(e: javax.swing.event.DocumentEvent?) = schedule()
            fun schedule() {
                filterTimer?.stop()
                filterTimer = Timer(250) { applyFilter() }.apply { isRepeats = false; start() }
            }
        })
        autoScrollBox.addActionListener { autoScroll = autoScrollBox.isSelected }

        refreshTimer = Timer(120) { drainQueue() }
        refreshTimer.start()

        refreshDevices(autoStart = true)
    }

    private fun setColumnWidth(index: Int, width: Int) {
        val col: TableColumn = table.columnModel.getColumn(index)
        col.preferredWidth = width
        col.maxWidth = width
    }

    // --------------- 设备 ---------------
    private fun refreshDevices(autoStart: Boolean = false) {
        adbPath = AdbHelper.findAdb(settings.adbPath)
        val adb = adbPath
        if (adb == null) {
            statusLabel.text = "adb not found - set path in Settings > Tools > EventCat"
            devices = emptyList()
            deviceCombo.model = DefaultComboBoxModel(arrayOf("<no adb>"))
            return
        }
        statusLabel.text = "Detecting devices..."
        Thread({
            val result = AdbHelper.listDevices(adb)
            val found = result.getOrElse { emptyList() }
            val err = result.exceptionOrNull()?.message
            ApplicationManager.getApplication().invokeLater {
                devices = found
                val labels = listOf("<All devices (default)>") + found.map { it.serial }
                deviceCombo.model = DefaultComboBoxModel(labels.toTypedArray())
                val preselect = initialSerial ?: found.firstOrNull()?.serial
                val idx = if (preselect == null) 0 else labels.indexOf(preselect).let { if (it >= 0) it else 0 }
                if (labels.isNotEmpty()) deviceCombo.selectedIndex = idx
                statusLabel.text = when {
                    err != null -> "adb devices failed: $err"
                    found.isEmpty() -> "No device connected - connect a device and click Refresh"
                    else -> "${found.size} device(s) found. Click Start."
                }
                if (autoStart && found.isNotEmpty()) start()
            }
        }, "EventCat-detect-devices").apply { isDaemon = true; start() }
    }

    private fun selectedSerial(): String? {
        val idx = deviceCombo.selectedIndex
        return if (idx > 0 && idx - 1 < devices.size) devices[idx - 1].serial else null
    }

    // --------------- 控制 ---------------
    fun start() {
        if (reader?.isRunning == true) return
        val adb = adbPath ?: AdbHelper.findAdb(settings.adbPath).also { adbPath = it }
        if (adb == null) {
            statusLabel.text = "adb not found - set path in Settings > Tools > EventCat"
            return
        }
        val serial = selectedSerial()
        reader = AdbLogcatReader(adb, serial, queue) { state, msg ->
            ApplicationManager.getApplication().invokeLater {
                statusLabel.text = when (state) {
                    AdbLogcatReader.State.STARTED -> "Streaming device: ${serial ?: "all"}"
                    AdbLogcatReader.State.STOPPED -> "Stopped"
                    AdbLogcatReader.State.FAILED -> "Error: $msg"
                }
                toolbar.updateActionsImmediately()
            }
        }.also { it.start() }
        toolbar.updateActionsImmediately()
    }

    fun stop() {
        reader?.stop()
        reader = null
        statusLabel.text = "Stopped"
        toolbar.updateActionsImmediately()
    }

    fun togglePause() {
        paused = !paused
        statusLabel.text = if (paused) "Paused (display only - data still collecting)" else "Streaming"
        if (!paused) applyFilter()
        toolbar.updateActionsImmediately()
    }

    fun clear() {
        buffer.clear()
        tableModel.setRows(emptyList())
    }

    fun exportToFile(file: File) {
        file.writeText(buffer.map { it.raw }.joinToString("\n"), Charsets.UTF_8)
    }

    fun dispose() {
        refreshTimer.stop()
        stop()
    }

    // --------------- 数据处理 ---------------
    private fun drainQueue() {
        val batch = mutableListOf<EventLogMessage>()
        while (true) {
            val m = queue.poll() ?: break
            batch += m
        }
        if (batch.isEmpty()) return

        for (m in batch) buffer.addLast(m)
        while (buffer.size > settings.bufferLimit) buffer.removeFirst()

        if (!paused) {
            val matched = batch.filter { currentFilter.matches(it) }
            if (matched.isNotEmpty()) {
                tableModel.appendRows(matched)
                if (autoScroll) {
                    SwingUtilities.invokeLater {
                        table.scrollRectToVisible(table.getCellRect(table.rowCount - 1, 0, true))
                    }
                }
            }
        }
    }

    private fun applyFilter() {
        currentFilter = LogFilter(filterField.text.trim())
        if (paused) return
        val snapshot = buffer.filter { currentFilter.matches(it) }
        tableModel.setRows(snapshot)
        if (autoScroll && snapshot.isNotEmpty()) {
            SwingUtilities.invokeLater {
                table.scrollRectToVisible(table.getCellRect(table.rowCount - 1, 0, true))
            }
        }
    }
}
