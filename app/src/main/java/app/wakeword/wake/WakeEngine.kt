package app.wakeword.wake

const val SAMPLE_RATE = 16_000

/** Takes 16 kHz mono PCM in frames of exactly [frameLength] samples. */
interface WakeEngine : AutoCloseable {
    val frameLength: Int

    /** How well the last frame matched, 0..1, or null if the engine does not say. */
    val score: Float? get() = null

    /** True when this frame completes the wake word. */
    fun process(frame: ShortArray): Boolean

    /** Forgets the audio heard so far. */
    fun reset() {}
}

enum class EngineType(val label: String) {
    PHRASE("Your own phrase (free)"),
    OPEN_WAKE_WORD("openWakeWord, \"Hey Jarvis\" only (free)"),
}
