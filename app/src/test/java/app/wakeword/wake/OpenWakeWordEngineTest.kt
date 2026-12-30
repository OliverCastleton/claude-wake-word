package app.wakeword.wake

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Runs the shipped models on synthetic speech (made with Piper, voice en_GB-alan). */
class OpenWakeWordEngineTest {
    @Before
    fun needsTheDownloadedModels() =
        assumeTrue(File("src/main/assets/openwakeword/wakeword.onnx").exists())

    private fun model(name: String) = File("src/main/assets/openwakeword/$name").readBytes()

    private fun samples(name: String): ShortArray {
        val bytes = javaClass.getResourceAsStream("/$name")!!.readBytes()
        // ffmpeg writes extra chunks, so find where the data really starts.
        var offset = 12
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        while (String(bytes, offset, 4) != "data") offset += 8 + buffer.getInt(offset + 4)
        buffer.position(offset + 8)
        return ShortArray(buffer.remaining() / 2).also { buffer.asShortBuffer().get(it) }
    }

    private fun maxScore(name: String): Float {
        val audio = samples(name)
        return OpenWakeWordEngine(
            model("melspectrogram.onnx"), model("embedding_model.onnx"), model("wakeword.onnx"), 0.5f,
        ).use { engine ->
            var max = 0f
            for (start in 0..audio.size - engine.frameLength step engine.frameLength) {
                engine.process(audio.copyOfRange(start, start + engine.frameLength))
                max = maxOf(max, engine.lastScore)
            }
            max
        }
    }

    @Test
    fun hearsHeyJarvis() {
        val score = maxScore("hey_jarvis.wav")
        assertTrue("score $score", score > 0.9f)
    }

    @Test
    fun detectsNotJustScores() {
        val audio = samples("hey_jarvis.wav")
        OpenWakeWordEngine(
            model("melspectrogram.onnx"), model("embedding_model.onnx"), model("wakeword.onnx"), 0.5f,
        ).use { engine ->
            assertTrue(
                (0..audio.size - 1280 step 1280).any { engine.process(audio.copyOfRange(it, it + 1280)) },
            )
        }
    }

    @Test
    fun ignoresOtherSpeech() {
        assertFalse(maxScore("other_speech.wav") > 0.05f)
    }
}
