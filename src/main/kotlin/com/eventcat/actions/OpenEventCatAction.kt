package com.eventcat.actions

import com.eventcat.EventCatToolWindowFactory
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent

class OpenEventCatAction : AnAction() {
    override fun actionPerformed(e: AnActionEvent) {
        e.project?.let { EventCatToolWindowFactory.show(it) }
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
    }
}
