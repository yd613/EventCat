package com.eventcat

import com.intellij.openapi.ide.CopyPasteManager
import java.awt.datatransfer.StringSelection
import java.awt.event.ActionEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.AbstractAction
import javax.swing.JMenuItem
import javax.swing.JPopupMenu
import javax.swing.JTable
import javax.swing.KeyStroke
import javax.swing.SwingUtilities

/**
 * 给日志表格加上复制能力：
 *   - Ctrl+C 复制当前选中的单元格文本
 *   - 右键菜单：复制整行（原始日志）/ 复制单元格 / 复制全部
 */
class TableCopySupport(
    private val table: JTable,
    private val getRawLine: (row: Int) -> String?,
) {
    private val popup = JPopupMenu()

    init {
        table.cellSelectionEnabled = true
        table.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION)

        // Ctrl+C 绑定
        val stroke = KeyStroke.getKeyStroke(KeyEvent.VK_C, java.awt.event.InputEvent.CTRL_DOWN_MASK)
        table.inputMap.put(stroke, "eventcat-copy")
        table.actionMap.put("eventcat-copy", object : AbstractAction() {
            override fun actionPerformed(e: ActionEvent?) = copySelectedCell()
        })

        // 右键菜单
        popup.add(JMenuItem("Copy line").apply { addActionListener { copySelectedLine() } })
        popup.add(JMenuItem("Copy cell").apply { addActionListener { copySelectedCell() } })
        popup.add(JMenuItem("Copy all").apply { addActionListener { copyAll() } })

        table.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) = maybeShow(e)
            override fun mouseReleased(e: MouseEvent) = maybeShow(e)
            private fun maybeShow(e: MouseEvent) {
                if (!SwingUtilities.isRightMouseButton(e)) return
                val row = table.rowAtPoint(e.point)
                if (row < 0) return
                table.setRowSelectionInterval(row, row)
                val col = table.columnAtPoint(e.point)
                if (col >= 0) table.setColumnSelectionInterval(col, col)
                popup.show(e.component, e.x, e.y)
            }
        })
    }

    private fun copy(text: String) {
        if (text.isEmpty()) return
        CopyPasteManager.getInstance().setContents(StringSelection(text))
    }

    private fun copySelectedCell() {
        val row = table.selectedRow
        val col = table.selectedColumn
        if (row < 0 || col < 0) return
        copy(table.getValueAt(row, col)?.toString() ?: "")
    }

    private fun copySelectedLine() {
        val row = table.selectedRow
        if (row < 0) return
        copy(getRawLine(row) ?: "")
    }

    private fun copyAll() {
        val sb = StringBuilder()
        for (i in 0 until table.rowCount) {
            sb.append(getRawLine(i) ?: "").append('\n')
        }
        copy(sb.toString().trimEnd())
    }
}
