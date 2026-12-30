package app.wakeword.wake

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log

/**
 * Owns the microphone and one engine on a background thread until [stop].
 * [onDetected] and [onError] run on that thread after the microphone is already released.
 */
class MicListener(
    private val createEngine: () -> WakeEngine,
    private val onDetected: () -> Unit,
    private val onError: (String) -> Unit,
    /** Loudest sample (0..1) and match score of each frame, on the background thread. */
    private val onFrame: (Float, Float?) -> Unit,
) {
    @Volatile
    private var running = true
    private val thread = Thread(::loop, "wake-word").apply { start() }

    /** Blocks briefly until the microphone is free. */
    fun stop() {
        running = false
        if (Thread.currentThread() != thread) thread.join(1_000)
    }

    @SuppressLint("MissingPermission") // The service checks RECORD_AUDIO before starting.
    private fun loop() {
        var detected = false
        var failure: String? = null
        try {
            createEngine().use { engine ->
                val minBuffer = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                )
                val record = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuffer, engine.frameLength * 2 * 4),
                )
                try {
                    check(record.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
                    record.startRecording()
                    val frame = ShortArray(engine.frameLength)
                    while (running && !detected) {
                        var filled = 0
                        while (running && filled < frame.size) {
                            val read = record.read(frame, filled, frame.size - filled)
                            check(read > 0) { "Microphone read failed ($read)" }
                            filled += read
                        }
                        if (filled == frame.size) {
                            detected = engine.process(frame)
                            onFrame(frame.maxOf { kotlin.math.abs(it.toInt()) } / 32768f, engine.score)
                        }
                    }
                } finally {
                    record.release()
                }
            }
        } catch (e: Exception) {
            Log.e("WakeWord", "Listening failed", e)
            failure = e.message ?: e.javaClass.simpleName
        }
        if (!running) return
        if (detected) onDetected()
        failure?.let(onError)
    }
}
