package com.eventcat.settings

import com.intellij.openapi.options.Configurable
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import javax.swing.JCheckBox
import javax.swing.JComponent
import javax.swing.JPanel

class EventCatSettingsConfigurable : Configurable {
    private val adbField = JBTextField()
    private val bufferField = JBTextField()
    private val autoScrollBox = JCheckBox("Auto-scroll to newest line")

    override fun getDisplayName(): String = "EventCat"

    override fun createComponent(): JComponent {
        val settings = EventCatSettings.getInstance()
        adbField.text = settings.adbPath
        bufferField.text = settings.bufferLimit.toString()
        autoScrollBox.isSelected = settings.autoScroll
        return FormBuilder.createFormBuilder()
            .addLabeledComponent(JBLabel("adb path:"), adbField, 8)
            .addComponent(JBLabel("<html>Leave 'adb' to auto-detect; or set full path.<br>Change requires restarting the stream.</html>"), 2)
            .addLabeledComponent(JBLabel("Buffer size (lines):"), bufferField)
            .addComponent(autoScrollBox)
            .addComponentFillVertically(JPanel(), 0)
            .panel
    }

    override fun isModified(): Boolean {
        val s = EventCatSettings.getInstance()
        return adbField.text != s.adbPath ||
            bufferField.text.toIntOrNull() != s.bufferLimit ||
            autoScrollBox.isSelected != s.autoScroll
    }

    override fun apply() {
        val s = EventCatSettings.getInstance()
        s.adbPath = adbField.text.trim().ifEmpty { "adb" }
        s.bufferLimit = bufferField.text.toIntOrNull()?.coerceIn(1000, 500_000) ?: 50_000
        s.autoScroll = autoScrollBox.isSelected
    }

    override fun reset() {
        val s = EventCatSettings.getInstance()
        adbField.text = s.adbPath
        bufferField.text = s.bufferLimit.toString()
        autoScrollBox.isSelected = s.autoScroll
    }
}
