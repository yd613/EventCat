package com.eventcat

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.content.Content
import com.intellij.ui.content.ContentFactory

/** 注册 EventCat 底部工具窗口，支持多标签页（每页独立设备/过滤）。 */
class EventCatToolWindowFactory : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val manager = EventCatTabManager.getInstance(project)
        manager.attachTo(toolWindow)
    }

    override fun isApplicable(project: Project): Boolean = true

    companion object {
        fun show(project: Project) {
            val tw = ToolWindowManager.getInstance(project).getToolWindow("EventCat") ?: return
            tw.show(null)
        }
    }
}
