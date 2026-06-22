package com.qrow.pomodorobreaker

import com.intellij.ide.util.PropertiesComponent
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JPanel
import javax.swing.Timer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A self-contained Breakout / brick-breaker game rendered with Swing.
 *
 * The bricks form a different shape on each level. Clearing a level advances to the next;
 * clearing the final level loops back to level 1 with a slightly faster ball. A game over
 * resets the ball speed and returns to level 1.
 *
 * Controls: move the paddle with the mouse or the ◀ ▶ / A D keys; press Space (or click)
 * to launch the ball and to restart after a game over.
 */
class BrickBreakerPanel : JPanel() {

    private enum class State { READY, RUNNING, LOST }

    /** Difficulty presets: ball speed, lives, and paddle sizing. */
    enum class Difficulty(
        val label: String,
        val startSpeed: Double,
        val maxSpeed: Double,
        val lives: Int,
        val paddleDivisor: Double,
        val paddleMin: Double,
        val paddleMax: Double,
    ) {
        EASY("Easy", 4.2, 7.0, 5, 4.0, 80.0, 200.0),
        MEDIUM("Medium", 5.2, 9.0, 3, 5.0, 60.0, 160.0),
        HARD("Hard", 6.6, 11.0, 2, 7.0, 48.0, 120.0),
    }

    // Geometry (pixels). Layout that depends on size is recomputed every frame.
    private val ballR = 7.0
    private val paddleH = 12.0
    private val paddleBottomGap = 26.0
    private val brickTop = 38.0
    private val brickH = 18.0
    private val gap = 4.0
    private val sidePad = 8.0
    private val paddleSpeed = 9.0

    // State
    private var difficulty = Difficulty.MEDIUM
    private var highScore = loadHighScore(difficulty)
    private var state = State.READY
    private var level = 0
    private var loopCount = 0          // completed full passes through all levels
    private var cols = 11
    private var paddleX = Double.NaN   // left edge; NaN until first centred
    private var ballX = 0.0
    private var ballY = 0.0
    private var vx = 0.0
    private var vy = 0.0
    private var speed = difficulty.startSpeed
    private var score = 0
    private var lives = difficulty.lives
    private var alive: Array<BooleanArray> = emptyArray()

    private var leftPressed = false
    private var rightPressed = false

    private val loop = Timer(15) {
        update()
        repaint()
    }

    private val rowColors = arrayOf(
        Color(0xE8, 0x5D, 0x5D),
        Color(0xE8, 0x9B, 0x5D),
        Color(0xE8, 0xD2, 0x5D),
        Color(0x7A, 0xD0, 0x6D),
        Color(0x5D, 0xB0, 0xE8),
        Color(0xB0, 0x7D, 0xE8),
    )

    // Text colors — light glyphs over a translucent dark shadow stay legible on any background.
    private val hudFg = Color(0xF0, 0xF3, 0xF8)
    private val overlayFg = Color(0xFF, 0xFF, 0xFF)
    private val shadowColor = Color(0, 0, 0, 160)

    init {
        preferredSize = Dimension(280, 360)
        isFocusable = true
        isOpaque = false                      // transparent: let the user's IDE background show through
        newGame()

        addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                requestFocusInWindow()
                onLaunchOrRestart()
            }
        })
        addMouseMotionListener(object : MouseAdapter() {
            override fun mouseMoved(e: MouseEvent) = movePaddleTo(e.x.toDouble())
            override fun mouseDragged(e: MouseEvent) = movePaddleTo(e.x.toDouble())
        })
        addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when (e.keyCode) {
                    KeyEvent.VK_LEFT, KeyEvent.VK_A -> leftPressed = true
                    KeyEvent.VK_RIGHT, KeyEvent.VK_D -> rightPressed = true
                    KeyEvent.VK_SPACE -> onLaunchOrRestart()
                }
            }

            override fun keyReleased(e: KeyEvent) {
                when (e.keyCode) {
                    KeyEvent.VK_LEFT, KeyEvent.VK_A -> leftPressed = false
                    KeyEvent.VK_RIGHT, KeyEvent.VK_D -> rightPressed = false
                }
            }
        })
    }

    /** Called by the host panel when the break starts. */
    fun onShow() {
        newGame()
        if (!loop.isRunning) loop.start()
    }

    /** Called when the break ends or the tool window closes. */
    fun onHide() {
        loop.stop()
    }

    /** Speed scales up by 12% for each full pass through all levels. */
    private fun loopMultiplier() = 1.0 + 0.12 * loopCount
    private fun baseSpeed() = difficulty.startSpeed * loopMultiplier()
    private fun maxSpeedNow() = difficulty.maxSpeed * loopMultiplier()

    private fun loadLevel(index: Int) {
        val pattern = LEVELS[index]
        cols = pattern.maxOf { it.length }
        alive = Array(pattern.size) { r ->
            val row = pattern[r]
            BooleanArray(cols) { c -> c < row.length && row[c] != ' ' && row[c] != '.' }
        }
        state = State.READY
        speed = baseSpeed()
        resetBallOnPaddle()
    }

    private fun newGame() {
        level = 0
        loopCount = 0
        score = 0
        lives = difficulty.lives
        paddleX = Double.NaN
        loadLevel(0)
    }

    private fun advanceLevel() {
        if (level < LEVELS.lastIndex) {
            level++
        } else {
            // Cleared the last level: loop back faster.
            level = 0
            loopCount++
        }
        loadLevel(level)
    }

    /** Switch difficulty (from the tool window) and restart from level 1. */
    fun setDifficulty(d: Difficulty) {
        if (d == difficulty) return
        difficulty = d
        highScore = loadHighScore(d)
        newGame()
        repaint()
    }

    private fun paddleW(w: Int): Double =
        (w / difficulty.paddleDivisor).coerceIn(difficulty.paddleMin, difficulty.paddleMax)

    private fun resetBallOnPaddle() {
        vx = 0.0
        vy = 0.0
        // Position is finalised in update() once the panel has a real size.
    }

    private fun movePaddleTo(centerX: Double) {
        val w = width
        if (w <= 0) return
        val pw = paddleW(w)
        paddleX = (centerX - pw / 2).coerceIn(0.0, w - pw)
    }

    private fun onLaunchOrRestart() {
        when (state) {
            State.READY -> {
                // Launch upward with a slight, slightly-random lean.
                val angle = Math.toRadians((-25..25).random().toDouble())
                vx = speed * sin(angle)
                vy = -speed * cos(angle)
                state = State.RUNNING
            }
            State.LOST -> newGame()
            State.RUNNING -> {}
        }
    }

    private fun update() {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        val pw = paddleW(w)
        if (paddleX.isNaN()) paddleX = (w - pw) / 2
        if (leftPressed) paddleX -= paddleSpeed
        if (rightPressed) paddleX += paddleSpeed
        paddleX = paddleX.coerceIn(0.0, w - pw)

        val paddleY = h - paddleBottomGap

        if (state != State.RUNNING) {
            // Ball rides on the paddle until launched.
            ballX = paddleX + pw / 2
            ballY = paddleY - ballR - 1
            return
        }

        ballX += vx
        ballY += vy

        // Walls.
        if (ballX - ballR < 0) { ballX = ballR; vx = abs(vx) }
        if (ballX + ballR > w) { ballX = w - ballR; vx = -abs(vx) }
        if (ballY - ballR < 0) { ballY = ballR; vy = abs(vy) }

        // Bottom: lose a life.
        if (ballY - ballR > h) {
            lives--
            if (lives <= 0) {
                state = State.LOST          // game over: next launch fully restarts
            } else {
                state = State.READY
                resetBallOnPaddle()
            }
            return
        }

        bounceOffPaddle(pw, paddleY)
        hitBricks(w)

        if (allCleared()) advanceLevel()
    }

    private fun bounceOffPaddle(pw: Double, paddleY: Double) {
        if (vy <= 0) return
        val withinX = ballX in paddleX..(paddleX + pw)
        val atPaddle = ballY + ballR >= paddleY && ballY + ballR <= paddleY + paddleH + 8
        if (withinX && atPaddle) {
            val hit = ((ballX - (paddleX + pw / 2)) / (pw / 2)).coerceIn(-1.0, 1.0)
            val a = Math.toRadians(60.0) * hit
            vx = speed * sin(a)
            vy = -speed * cos(a)
            ballY = paddleY - ballR - 1
            SoundPlayer.playPaddle()
        }
    }

    private fun hitBricks(w: Int) {
        val brickW = (w - 2 * sidePad - (cols - 1) * gap) / cols
        for (r in alive.indices) {
            val by = brickTop + r * (brickH + gap)
            for (c in 0 until cols) {
                if (!alive[r][c]) continue
                val bx = sidePad + c * (brickW + gap)
                val hitsX = ballX + ballR >= bx && ballX - ballR <= bx + brickW
                val hitsY = ballY + ballR >= by && ballY - ballR <= by + brickH
                if (hitsX && hitsY) {
                    alive[r][c] = false
                    score += 10
                    if (score > highScore) {
                        highScore = score
                        saveHighScore(difficulty, highScore)
                    }
                    speed = (speed + 0.04).coerceAtMost(maxSpeedNow())
                    // Reflect off the side that was struck.
                    val centerX = bx + brickW / 2
                    if (ballX < bx || ballX > bx + brickW) {
                        vx = if (ballX < centerX) -abs(vx) else abs(vx)
                    } else {
                        vy = -vy
                    }
                    renormalize()
                    SoundPlayer.playBrick()
                    return // one brick per frame keeps physics stable
                }
            }
        }
    }

    private fun loadHighScore(d: Difficulty): Int =
        PropertiesComponent.getInstance().getInt(highScoreKey(d), 0)

    private fun saveHighScore(d: Difficulty, value: Int) =
        PropertiesComponent.getInstance().setValue(highScoreKey(d), value, 0)

    private fun highScoreKey(d: Difficulty) = "com.qrow.pomodorobreaker.highscore.${d.name}"

    private fun renormalize() {
        val mag = hypot(vx, vy)
        if (mag > 0.0001) {
            vx = vx / mag * speed
            vy = vy / mag * speed
        }
    }

    private fun allCleared(): Boolean {
        for (r in alive.indices) for (c in 0 until cols) if (alive[r][c]) return false
        return true
    }

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val g2 = g as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        val w = width
        val h = height

        // No background fill — the panel is non-opaque so the IDE background shows through.
        // Bricks.
        val brickW = (w - 2 * sidePad - (cols - 1) * gap) / cols
        for (r in alive.indices) {
            val by = brickTop + r * (brickH + gap)
            for (c in 0 until cols) {
                if (!alive[r][c]) continue
                val bx = sidePad + c * (brickW + gap)
                g2.color = rowColors[r % rowColors.size]
                g2.fillRoundRect(bx.toInt(), by.toInt(), brickW.toInt(), brickH.toInt(), 6, 6)
            }
        }

        // Paddle.
        val pw = paddleW(w)
        val paddleY = h - paddleBottomGap
        val px = if (paddleX.isNaN()) (w - pw) / 2 else paddleX
        g2.color = Color(0xEC, 0xEF, 0xF4)
        g2.fillRoundRect(px.toInt(), paddleY.toInt(), pw.toInt(), paddleH.toInt(), 8, 8)

        // Ball.
        g2.color = Color(0xFF, 0xD5, 0x4A)
        g2.fillOval((ballX - ballR).toInt(), (ballY - ballR).toInt(), (ballR * 2).toInt(), (ballR * 2).toInt())

        // HUD (light text + shadow so it stays readable over any background).
        g2.font = font.deriveFont(Font.BOLD, 12f)
        val lap = if (loopCount > 0) "  Lap ${loopCount + 1}" else ""
        drawShadowed(g2, "Lv ${level + 1}/${LEVELS.size}$lap   Score $score", 8, 20, hudFg)
        val rightText = "Best $highScore   Lives $lives"
        val rw = g2.fontMetrics.stringWidth(rightText)
        drawShadowed(g2, rightText, w - rw - 8, 20, hudFg)

        when (state) {
            State.READY -> centerText(g2, w, h, "Level ${level + 1} — Space or click to launch", false)
            State.LOST -> centerText(g2, w, h, "Game over  •  Space to restart", true)
            State.RUNNING -> {}
        }
    }

    private fun centerText(g2: Graphics2D, w: Int, h: Int, text: String, big: Boolean) {
        g2.font = font.deriveFont(Font.BOLD, if (big) 15f else 12f)
        val tw = g2.fontMetrics.stringWidth(text)
        drawShadowed(g2, text, (w - tw) / 2, h / 2, overlayFg)
    }

    /** Draws text with a 1px dark shadow so it remains legible on any IDE background. */
    private fun drawShadowed(g2: Graphics2D, text: String, x: Int, y: Int, fg: Color) {
        g2.color = shadowColor
        g2.drawString(text, x + 1, y + 1)
        g2.color = fg
        g2.drawString(text, x, y)
    }

    companion object {
        /**
         * Brick layouts. Each level is a list of equal-width rows; any non-space, non-dot
         * character is a brick. Shapes: pyramid, diamond, heart, smiley, invader, checkerboard.
         */
        private val LEVELS: List<List<String>> = listOf(
            listOf(
                ".....X.....",
                "....XXX....",
                "...XXXXX...",
                "..XXXXXXX..",
                ".XXXXXXXXX.",
                "XXXXXXXXXXX",
            ),
            listOf(
                ".....X.....",
                "....XXX....",
                "...XXXXX...",
                "..XXXXXXX..",
                "...XXXXX...",
                "....XXX....",
                ".....X.....",
            ),
            listOf(
                ".XX.....XX.",
                "XXXX...XXXX",
                "XXXXXXXXXXX",
                "XXXXXXXXXXX",
                ".XXXXXXXXX.",
                "..XXXXXXX..",
                "...XXXXX...",
                "....XXX....",
                ".....X.....",
            ),
            listOf(
                "..XXXXXXX..",
                ".XXXXXXXXX.",
                ".XX.XXX.XX.",
                ".XXXXXXXXX.",
                ".X.XXXXX.X.",
                "..XX...XX..",
                "...XXXXX...",
            ),
            listOf(
                "..X.....X..",
                "...X...X...",
                "..XXXXXXX..",
                ".XX.XXX.XX.",
                "XXXXXXXXXXX",
                "X.X.X.X.X.X",
                "X.X.....X.X",
            ),
            listOf(
                "X.X.X.X.X.X",
                ".X.X.X.X.X.",
                "X.X.X.X.X.X",
                ".X.X.X.X.X.",
                "X.X.X.X.X.X",
                ".X.X.X.X.X.",
            ),
        )
    }
}
