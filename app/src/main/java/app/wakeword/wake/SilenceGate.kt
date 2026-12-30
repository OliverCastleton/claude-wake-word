package app.wakeword.wake

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/** How far above the room's background a frame must be to open the gate. */
private const val OPEN_ABOVE_FLOOR_DB = 6.0
/** Anything quieter than this (dB below full scale) never opens it. */
private const val QUIETEST_DB = -60.0
/** How fast the background estimate may rise: 1 dB per second of 80 ms frames. */
private const val FLOOR_RISE_DB = 0.08
/** About a second from before the sound, so the start of the phrase is not lost. */
private const val PREROLL_FRAMES = 12
/** The gate stays open for about 1.5 s after the last loud frame. */
private const val HANGOVER_FRAMES = 19

/**
 * Runs [engine] only when there is something to hear, to save battery. Each time the gate opens,
 * the engine starts afresh with the last second of audio. That also keeps it from having sat
 * through a long silence, after which the phrase engine was measured to miss the phrase at
 * some delays.
 */
class SilenceGate(private val engine: WakeEngine) : WakeEngine by engine {
    private val preroll = ArrayDeque<ShortArray>(PREROLL_FRAMES)
    private var floor = Double.NaN
    private var openFrames = 0

    override fun process(frame: ShortArray): Boolean {
        val level = decibels(frame)
        // Falls at once to a quieter room, rises slowly so speech does not count as background.
        floor = if (floor.isNaN()) level else min(level, floor + FLOOR_RISE_DB)

        if (level > max(floor + OPEN_ABOVE_FLOOR_DB, QUIETEST_DB)) {
            var heard = false
            if (openFrames == 0) {
                engine.reset()
                for (earlier in preroll) heard = engine.process(earlier) || heard
                preroll.clear()
            }
            openFrames = HANGOVER_FRAMES
            return engine.process(frame) || heard
        }
        if (openFrames > 0) {
            openFrames--
            return engine.process(frame)
        }
        if (preroll.size == PREROLL_FRAMES) preroll.removeFirst()
        preroll.addLast(frame.copyOf()) // The caller reuses its array.
        return false
    }

    private fun decibels(frame: ShortArray): Double {
        var sum = 0.0
        for (sample in frame) {
            val value = sample / 32768.0
            sum += value * value
        }
        return 10 * log10(sum / frame.size + 1e-10)
    }
}
