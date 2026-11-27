package com.eventcat

import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import java.awt.BorderLayout
import java.awt.Component
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import javax.swing.DefaultListModel
import javax.swing.JPopupMenu
import javax.swing.JTextField
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * 过滤输入框的轻量补全：输入时弹出候选键/示例，↑↓ 选择，Enter/Tab 采纳，Esc 关闭。
 * 不依赖 IntelliJ completion API，避免版本兼容问题。
 */
class FilterCompleter(private val field: JTextField) {
    private val suggestions = listOf(
        "tag:", "tag~:", "-tag:",
        "line:", "line~:", "-line:",
        "message:", "message~:", "-message:",
        "pid:", "tid:", "level:", "age:",
        "& ", "| ", "-",
        "tag:screen_toggled", "tag:dvm_lock_sample", "level:W", "age:5m",
    )
    private val model = DefaultListModel<String>()
    private val list = JBList(model)
    private val popup = JPopupMenu().apply {
        layout = BorderLayout()
        add(JBScrollPane(list).apply { preferredSize = java.awt.Dimension(field.width.coerceAtLeast(380), 180) }, BorderLayout.CENTER)
        isFocusable = false
    }
    private var visible = false
    private var applying = false

    init {
        field.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = update()
            override fun removeUpdate(e: DocumentEvent?) = update()
            override fun changedUpdate(e: DocumentEvent?) = update()
            fun update() { if (!applying) SwingUtilities.invokeLater { refresh() } }
        })
        field.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when (e.keyCode) {
                    KeyEvent.VK_DOWN -> if (visible && model.size() > 0) {
                        e.consume(); list.selectedIndex = (list.selectedIndex + 1) % model.size()
                    }
                    KeyEvent.VK_UP -> if (visible && model.size() > 0) {
                        e.consume(); list.selectedIndex = (list.selectedIndex - 1 + model.size()) % model.size()
                    }
                    KeyEvent.VK_ENTER, KeyEvent.VK_TAB -> if (visible && model.size() > 0 && list.selectedIndex >= 0) {
                        e.consume(); accept(list.selectedValue)
                    }
                    KeyEvent.VK_ESCAPE -> if (visible) { e.consume(); hide() }
                }
            }
        })
        list.addMouseListener(object : java.awt.event.MouseAdapter() {
            override fun mouseClicked(e: java.awt.event.MouseEvent) {
                val idx = list.locationToIndex(e.point)
                if (idx >= 0) { list.selectedIndex = idx; accept(list.selectedValue) }
            }
        })
    }

    private fun refresh() {
        // 取当前光标前的最后一个 token 作为前缀
        val caret = field.caretPosition.coerceIn(0, field.text.length)
        val before = field.text.substring(0, caret)
        val token = before.substringAfterLast(' ', before).trimStart('-').trim()
        if (token.length < 1) { hide(); return }
        val matches = suggestions.filter { it.contains(token, ignoreCase = true) }.take(12)
        if (matches.isEmpty()) { hide(); return }
        model.clear()
        matches.forEach { model.addElement(it) }
        list.selectedIndex = 0
        if (!visible) {
            popup.show(field, 0, field.height)
            visible = true
        } else {
            popup.revalidate(); popup.repaint()
        }
    }

    private fun accept(value: String) {
        applying = true
        val caret = field.caretPosition.coerceIn(0, field.text.length)
        val before = field.text.substring(0, caret)
        val after = field.text.substring(caret)
        val start = before.lastIndexOf(' ') + 1
        // 保留用户输入的前导 '-'，补全剩余部分
        val neg = before.substring(start).startsWith("-")
        val replacement = if (neg && !value.startsWith("-")) "-$value" else value
        field.text = before.substring(0, start) + replacement + after
        field.caretPosition = (start + replacement.length).coerceIn(0, field.text.length)
        applying = false
        hide()
    }

    private fun hide() {
        if (visible) { popup.setVisible(false); visible = false }
    }

    fun hidePopup() = hide()

    companion object {
        fun attach(field: JTextField): FilterCompleter = FilterCompleter(field)
    }
}
