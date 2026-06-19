package com.qrow.pomodorobreaker

import java.awt.Toolkit
import java.io.ByteArrayInputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.SourceDataLine
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Synthesizes the plugin's sounds on the fly — no audio files needed.
 *
 *  - [playChime] : phase-complete jingle (streamed two tones).
 *  - [playBrick] / [playPaddle] : short blips for game hits (pre-built [Clip]s, low latency).
 *
 * All playback is suppressed when [muted] is true. Falls back gracefully (silently for the
 * frequent game blips, a system beep for the chime) if the machine has no usable audio.
 */
object SoundPlayer {

    private const val SAMPLE_RATE = 44100f

    /** When true, no sound is produced. Toggled from the tool window. */
    @Volatile
    var muted: Boolean = false

    // Built lazily so audio resources are only claimed once, on first use.
    private val brickClip: Clip? by lazy { buildToneClip(880.0, 40, 0.30) }
    private val paddleClip: Clip? by lazy { buildToneClip(440.0, 55, 0.35) }

    fun playBrick() = playClip(brickClip)

    fun playPaddle() = playClip(paddleClip)

    fun playChime() {
        if (muted) return
        Thread {
            try {
                val format = AudioFormat(SAMPLE_RATE, 16, 1, true, false)
                val line = AudioSystem.getSourceDataLine(format)
                line.open(format)
                line.start()
                // A pleasant rising two-note chime (E5 -> A5).
                writeTone(line, 659.25, 140)
                writeTone(line, 880.00, 260)
                line.drain()
                line.stop()
                line.close()
            } catch (_: Exception) {
                Toolkit.getDefaultToolkit().beep()
            }
        }.apply {
            isDaemon = true
            name = "PomodoroChime"
        }.start()
    }

    private fun playClip(clip: Clip?) {
        if (muted || clip == null) return
        try {
            clip.stop()
            clip.framePosition = 0
            clip.start()
        } catch (_: Exception) {
            // Ignore: a dropped blip isn't worth interrupting the game.
        }
    }

    /** Streams a single sine tone with short fades to a live output line. */
    private fun writeTone(line: SourceDataLine, freq: Double, millis: Int) {
        line.write(toneBytes(freq, millis, 0.4), 0, sampleCount(millis) * 2)
    }

    /** Builds a reusable [Clip] holding a single short tone. */
    private fun buildToneClip(freq: Double, millis: Int, gain: Double): Clip? = try {
        val data = toneBytes(freq, millis, gain)
        val format = AudioFormat(SAMPLE_RATE, 16, 1, true, false)
        val stream = AudioInputStream(ByteArrayInputStream(data), format, sampleCount(millis).toLong())
        AudioSystem.getClip().apply { open(stream) }
    } catch (_: Exception) {
        null
    }

    private fun sampleCount(millis: Int) = (SAMPLE_RATE * millis / 1000).toInt()

    private fun toneBytes(freq: Double, millis: Int, gain: Double): ByteArray {
        val n = sampleCount(millis)
        val buffer = ByteArray(n * 2)
        val fade = (SAMPLE_RATE * 0.008).toInt().coerceAtLeast(1) // 8 ms fade in/out, no clicks
        for (i in 0 until n) {
            val t = i / SAMPLE_RATE
            val envelope = min(1.0, min(i, n - i).toDouble() / fade)
            val sample = (sin(2.0 * PI * freq * t) * envelope * gain * Short.MAX_VALUE).toInt().toShort()
            buffer[i * 2] = (sample.toInt() and 0xFF).toByte()
            buffer[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
        }
        return buffer
    }
}
