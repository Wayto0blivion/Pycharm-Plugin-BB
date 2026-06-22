package com.qrow.pomodorobreaker

import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.Disposable
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Component
import java.awt.FlowLayout
import java.awt.Font
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JSpinner
import javax.swing.SpinnerNumberModel
import javax.swing.SwingUtilities
import javax.swing.Timer

/**
 * The whole Pomodoro UI: a timer header plus a [BrickBreakerPanel] that appears during breaks.
 */
class PomodoroPanel : JPanel(BorderLayout()), Disposable {

    private enum class Phase(val title: String, val accent: JBColor) {
        FOCUS("Focus", JBColor(0xC0392B, 0xE07A6F)),
        SHORT_BREAK("Short Break", JBColor(0x2E8B57, 0x57C98A)),
        LONG_BREAK("Long Break", JBColor(0x2D6CB5, 0x5C9BE0));

        fun isBreak() = this != FOCUS
    }

    // --- state ---
    private var phase = Phase.FOCUS
    private var secondsLeft = 25 * 60
    private var running = false
    private var completedFocusSessions = 0

    // --- widgets ---
    private val phaseLabel = JBLabel("Focus")
    private val timeLabel = JBLabel("25:00")
    private val sessionLabel = JBLabel("")
    private val startPauseButton = JButton("Start")

    private val focusSpinner = minutesSpinner(25)
    private val shortSpinner = minutesSpinner(5)
    private val longSpinner = minutesSpinner(15)
    private val difficultyCombo = ComboBox(BrickBreakerPanel.Difficulty.entries.map { it.label }.toTypedArray())
    private val muteCheckBox = JBCheckBox("Mute")

    private val game = BrickBreakerPanel()
    private val centerCards = CardLayout()
    private val centerPanel = JPanel(centerCards)

    private val tick = Timer(1000) { onTick() }

    init {
        border = JBUI.Borders.empty(8)
        // Non-opaque so a custom IDE background (image or theme color) shows through,
        // especially behind the game.
        isOpaque = false

        phaseLabel.font = phaseLabel.font.deriveFont(Font.BOLD, 15f)
        timeLabel.font = timeLabel.font.deriveFont(Font.BOLD, 40f)
        sessionLabel.foreground = UIUtil.getContextHelpForeground()

        val header = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(centered(phaseLabel))
            add(centered(timeLabel))
            add(centered(sessionLabel))
            add(buttonRow().apply { border = JBUI.Borders.emptyTop(6) })
            add(settingsRow().apply { border = JBUI.Borders.emptyTop(6) })
            add(difficultyRow().apply { border = JBUI.Borders.emptyTop(4) })
        }
        add(header, BorderLayout.NORTH)

        centerPanel.border = JBUI.Borders.emptyTop(8)
        centerPanel.isOpaque = false
        centerPanel.add(idleCard(), CARD_IDLE)
        centerPanel.add(game, CARD_GAME)
        add(centerPanel, BorderLayout.CENTER)

        updateDisplay()
    }

    // --- layout helpers ---

    private fun centered(c: Component): JPanel =
        JPanel(FlowLayout(FlowLayout.CENTER, 0, 0)).apply { add(c) }

    private fun buttonRow(): JPanel {
        startPauseButton.addActionListener { toggleRunning() }
        val skip = JButton("Skip").apply { addActionListener { advancePhase(auto = false) } }
        val reset = JButton("Reset").apply { addActionListener { resetAll() } }
        return JPanel(FlowLayout(FlowLayout.CENTER, 6, 0)).apply {
            add(startPauseButton); add(skip); add(reset)
        }
    }

    private fun settingsRow(): JPanel {
        focusSpinner.addChangeListener { onDurationChanged(Phase.FOCUS, focusSpinner) }
        shortSpinner.addChangeListener { onDurationChanged(Phase.SHORT_BREAK, shortSpinner) }
        longSpinner.addChangeListener { onDurationChanged(Phase.LONG_BREAK, longSpinner) }
        return JPanel(FlowLayout(FlowLayout.CENTER, 4, 0)).apply {
            add(JBLabel("Focus")); add(focusSpinner)
            add(JBLabel("Short")); add(shortSpinner)
            add(JBLabel("Long")); add(longSpinner)
        }
    }

    private fun difficultyRow(): JPanel {
        // Restore the saved difficulty.
        val savedName = PropertiesComponent.getInstance().getValue(KEY_DIFFICULTY)
        val saved = BrickBreakerPanel.Difficulty.entries.firstOrNull { it.name == savedName }
            ?: BrickBreakerPanel.Difficulty.MEDIUM
        difficultyCombo.selectedItem = saved.label
        game.setDifficulty(saved)

        difficultyCombo.addActionListener {
            val chosen = BrickBreakerPanel.Difficulty.entries
                .firstOrNull { it.label == difficultyCombo.selectedItem } ?: return@addActionListener
            game.setDifficulty(chosen)
            PropertiesComponent.getInstance().setValue(KEY_DIFFICULTY, chosen.name)
        }

        // Restore + wire the mute toggle.
        val muted = PropertiesComponent.getInstance().getBoolean(KEY_MUTE, false)
        SoundPlayer.muted = muted
        muteCheckBox.isSelected = muted
        muteCheckBox.addActionListener {
            SoundPlayer.muted = muteCheckBox.isSelected
            PropertiesComponent.getInstance().setValue(KEY_MUTE, muteCheckBox.isSelected, false)
        }

        return JPanel(FlowLayout(FlowLayout.CENTER, 4, 0)).apply {
            add(JBLabel("Difficulty")); add(difficultyCombo); add(muteCheckBox)
        }
    }

    private fun idleCard(): JPanel {
        val hint = JBLabel("Stay focused — a break game appears when the timer ends.")
        hint.foreground = UIUtil.getContextHelpForeground()
        val playNow = JButton("Play game now").apply { addActionListener { showGame() } }
        return JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = BorderFactory.createEmptyBorder()
            add(centered(hint))
            add(centered(playNow).apply { border = JBUI.Borders.emptyTop(10) })
        }
    }

    private fun minutesSpinner(initial: Int): JSpinner =
        JSpinner(SpinnerNumberModel(initial, 1, 120, 1)).apply {
            // Give the text field room for 3 digits so the value isn't hidden behind the arrows.
            (editor as? JSpinner.DefaultEditor)?.textField?.apply {
                columns = 3
                isEditable = true
            }
        }

    // --- behaviour ---

    private fun toggleRunning() {
        running = !running
        if (running) tick.start() else tick.stop()
        startPauseButton.text = if (running) "Pause" else "Start"
    }

    private fun onTick() {
        if (!running) return
        if (secondsLeft > 0) {
            secondsLeft--
            updateDisplay()
        }
        if (secondsLeft <= 0) advancePhase(auto = true)
    }

    /** Move to the next phase. [auto] = reached zero naturally (vs. the Skip button). */
    private fun advancePhase(auto: Boolean) {
        if (auto) SoundPlayer.playChime()

        if (phase == Phase.FOCUS) {
            completedFocusSessions++
            phase = if (completedFocusSessions % SESSIONS_PER_LONG_BREAK == 0)
                Phase.LONG_BREAK else Phase.SHORT_BREAK
        } else {
            phase = Phase.FOCUS
        }

        secondsLeft = durationSeconds(phase)
        if (phase.isBreak()) showGame() else showIdle()

        // Keep the clock running across phases so breaks (and the game) are timed.
        if (!running) toggleRunning()
        updateDisplay()
    }

    private fun resetAll() {
        running = false
        tick.stop()
        startPauseButton.text = "Start"
        phase = Phase.FOCUS
        completedFocusSessions = 0
        secondsLeft = durationSeconds(Phase.FOCUS)
        showIdle()
        updateDisplay()
    }

    private fun onDurationChanged(changed: Phase, spinner: JSpinner) {
        // Apply immediately only when that phase is current and the clock is idle.
        if (phase == changed && !running) {
            secondsLeft = (spinner.value as Int) * 60
            updateDisplay()
        }
    }

    private fun durationSeconds(p: Phase): Int = when (p) {
        Phase.FOCUS -> focusSpinner.value as Int
        Phase.SHORT_BREAK -> shortSpinner.value as Int
        Phase.LONG_BREAK -> longSpinner.value as Int
    } * 60

    private fun showGame() {
        centerCards.show(centerPanel, CARD_GAME)
        game.onShow()
        SwingUtilities.invokeLater { game.requestFocusInWindow() }
    }

    private fun showIdle() {
        game.onHide()
        centerCards.show(centerPanel, CARD_IDLE)
    }

    private fun updateDisplay() {
        phaseLabel.text = phase.title
        phaseLabel.foreground = phase.accent
        val m = secondsLeft / 60
        val s = secondsLeft % 60
        timeLabel.text = "%02d:%02d".format(m, s)
        val next = (completedFocusSessions % SESSIONS_PER_LONG_BREAK) + 1
        sessionLabel.text = "Pomodoro $next of $SESSIONS_PER_LONG_BREAK  •  $completedFocusSessions completed"
    }

    override fun dispose() {
        tick.stop()
        game.onHide()
    }

    companion object {
        private const val CARD_IDLE = "idle"
        private const val CARD_GAME = "game"
        private const val SESSIONS_PER_LONG_BREAK = 4
        private const val KEY_DIFFICULTY = "com.qrow.pomodorobreaker.difficulty"
        private const val KEY_MUTE = "com.qrow.pomodorobreaker.mute"
    }
}
