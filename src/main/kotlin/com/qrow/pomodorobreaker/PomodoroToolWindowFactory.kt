package com.qrow.pomodorobreaker

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

/**
 * Registers the "Pomodoro" tool window. One [PomodoroPanel] is created per project.
 */
class PomodoroToolWindowFactory : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = PomodoroPanel()
        val content = ContentFactory.getInstance().createContent(panel, "", false)
        // Stop the game loop when the tool window is disposed.
        content.setDisposer(panel)
        toolWindow.contentManager.addContent(content)
    }
}
