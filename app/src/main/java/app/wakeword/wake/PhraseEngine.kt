package app.wakeword.wake

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

private const val ASSETS = "phrase"

/** Open-vocabulary keyword spotting (sherpa-onnx): listens for any typed English phrase. */
class PhraseEngine(context: Context, phrase: String, sensitivity: Float) : WakeEngine {
    private val spotter: KeywordSpotter
    private val keyword: String
    private var stream: OnlineStream

    init {
        val vocabulary = context.assets.open("$ASSETS/bpe.vocab").bufferedReader().use { it.readText() }
        val pieces = checkNotNull(PhraseTokenizer(vocabulary).encode(phrase)) {
            PhraseTokenizer.problem(phrase) ?: "Cannot listen for \"$phrase\""
        }
        // Higher sensitivity: a lower bar to clear and a bigger boost for the phrase.
        val threshold = (0.4f - 0.4f * sensitivity).coerceIn(0.05f, 0.4f)
        val boost = 0.75f + 1.5f * sensitivity
        keyword = pieces.joinToString(" ") + " :$boost #$threshold @wake"

        spotter = KeywordSpotter(
            context.assets,
            KeywordSpotterConfig().apply {
                featConfig = FeatureConfig().apply {
                    sampleRate = SAMPLE_RATE
                    featureDim = 80
                }
                modelConfig = OnlineModelConfig().apply {
                    transducer = OnlineTransducerModelConfig().apply {
                        encoder = "$ASSETS/encoder.onnx"
                        decoder = "$ASSETS/decoder.onnx"
                        joiner = "$ASSETS/joiner.onnx"
                    }
                    tokens = "$ASSETS/tokens.txt"
                    modelType = "zipformer2"
                    numThreads = 1
                }
                // The library wants a file with at least one entry. That one can never fire;
                // the real phrase is given to the stream below.
                keywordsFile = "$ASSETS/placeholder.txt"
            },
        )
        stream = spotter.createStream(keyword)
        check(stream.ptr != 0L) { "Cannot listen for \"$phrase\"" }
    }

    override val frameLength = 1280

    override fun process(frame: ShortArray): Boolean {
        stream.acceptWaveform(FloatArray(frame.size) { frame[it] / 32768f }, SAMPLE_RATE)
        var heard = false
        while (spotter.isReady(stream)) {
            spotter.decode(stream)
            if (spotter.getResult(stream).keyword == "wake") {
                spotter.reset(stream)
                heard = true
            }
        }
        return heard
    }

    // A new stream: resetting the spotter is not documented to clear the model's audio history.
    override fun reset() {
        stream.release()
        stream = spotter.createStream(keyword)
    }

    override fun close() {
        stream.release()
        spotter.release()
    }
}
