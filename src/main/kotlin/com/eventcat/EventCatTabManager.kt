package com.eventcat

import com.intellij.openapi.Disposable
import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.ui.content.Content
import com.intellij.ui.content.ContentFactory
import java.util.concurrent.atomic.AtomicInteger

/** 每个项目一个实例，管理工具窗口里的多个 EventCat 标签页。 */
@Service(Service.Level.PROJECT)
class EventCatTabManager(private val project: Project) : Disposable {
    private val counter = AtomicInteger(1)
    private var toolWindow: ToolWindow? = null

    fun attachTo(tw: ToolWindow) {
        toolWindow = tw
        if (tw.contentManager.contents.isEmpty()) {
            addTab(null)
        }
    }

    fun addTab(serial: String?) {
        val tw = toolWindow ?: return
        val index = counter.getAndIncrement()
        val title = if (serial.isNullOrBlank()) "EventCat $index" else "EventCat $index ($serial)"
        val panel = EventCatPanel(serial)
        val content: Content = ContentFactory.getInstance().createContent(panel.component, title, true)
        content.setDisposer { panel.dispose() }
        tw.contentManager.addContent(content)
        tw.contentManager.setSelectedContent(content)
    }

    override fun dispose() {
        toolWindow = null
    }

    companion object {
        fun getInstance(project: Project): EventCatTabManager =
            project.getService(EventCatTabManager::class.java)
    }
}
