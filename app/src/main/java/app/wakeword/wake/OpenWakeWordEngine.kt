package app.wakeword.wake

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

private const val CHUNK = 1280
private const val MEL_CONTEXT = 160 * 3
private const val MEL_BINS = 32
private const val NEW_MEL_FRAMES = 8
private const val MEL_WINDOW = 76
private const val EMBEDDING_SIZE = 96
private const val FEATURE_FRAMES = 16
// "Hey John" often spikes for one or two frames; "Hey Jarvis" stays high for longer.
private const val FRAMES_NEEDED = 3

/**
 * The openWakeWord streaming pipeline (dscripka/openWakeWord, utils.py and model.py):
 * audio -> mel spectrogram -> speech embedding -> keyword classifier, one step per 80 ms.
 * Has no Android dependency, so unit tests run it on the desktop.
 */
class OpenWakeWordEngine(
    melModel: ByteArray,
    embeddingModel: ByteArray,
    keywordModel: ByteArray,
    private val threshold: Float,
) : WakeEngine {
    private val env = OrtEnvironment.getEnvironment()
    private val options = OrtSession.SessionOptions().apply {
        // One thread: the models are tiny and a thread pool would only cost battery.
        setIntraOpNumThreads(1)
        setInterOpNumThreads(1)
    }
    private val mel = env.createSession(melModel, options)
    private val embedding = env.createSession(embeddingModel, options)
    private val keyword = env.createSession(keywordModel, options)

    private var context = FloatArray(0)
    private val melBuffer = FloatArray(MEL_WINDOW * MEL_BINS) { 1f }
    private val features = FloatArray(FEATURE_FRAMES * EMBEDDING_SIZE)
    private var featureCount = 0
    private var framesAbove = 0

    override val frameLength = CHUNK

    /** Score of the last frame, 0..1. */
    var lastScore = 0f
        private set

    override val score: Float get() = lastScore

    override fun process(frame: ShortArray): Boolean {
        require(frame.size == CHUNK)
        val audio = FloatArray(context.size + CHUNK)
        context.copyInto(audio)
        for (i in frame.indices) audio[context.size + i] = frame[i].toFloat()
        context = audio.copyOfRange(audio.size - minOf(audio.size, MEL_CONTEXT), audio.size)

        val spec = run(mel, audio, longArrayOf(1, audio.size.toLong()))
        for (i in spec.indices) spec[i] = spec[i] / 10f + 2f
        // The very first chunk has no context and so yields fewer frames.
        append(melBuffer, spec, minOf(spec.size, NEW_MEL_FRAMES * MEL_BINS))

        val vector = run(embedding, melBuffer, longArrayOf(1, MEL_WINDOW.toLong(), MEL_BINS.toLong(), 1))
        append(features, vector, EMBEDDING_SIZE)
        if (featureCount < FEATURE_FRAMES) featureCount++
        if (featureCount < FEATURE_FRAMES) return false

        lastScore = run(keyword, features, longArrayOf(1, FEATURE_FRAMES.toLong(), EMBEDDING_SIZE.toLong()))[0]
        framesAbove = if (lastScore >= threshold) framesAbove + 1 else 0
        return framesAbove >= FRAMES_NEEDED
    }

    /** Shifts [buffer] left and writes the last [count] values of [values] at the end. */
    private fun append(buffer: FloatArray, values: FloatArray, count: Int) {
        buffer.copyInto(buffer, 0, count, buffer.size)
        values.copyInto(buffer, buffer.size - count, values.size - count, values.size)
    }

    private fun run(session: OrtSession, input: FloatArray, shape: LongArray): FloatArray =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                val out = (result[0] as OnnxTensor).floatBuffer
                FloatArray(out.remaining()).also { out.get(it) }
            }
        }

    override fun close() {
        keyword.close()
        embedding.close()
        mel.close()
        options.close()
    }
}
