package app.wakeword.wake

import android.content.Context
import app.wakeword.data.Settings

fun createEngine(context: Context, settings: Settings): WakeEngine = when (settings.engine) {
    EngineType.PHRASE -> SilenceGate(PhraseEngine(context, settings.phrase, settings.sensitivity))

    EngineType.OPEN_WAKE_WORD -> {
        fun model(name: String) = context.assets.open("openwakeword/$name").use { it.readBytes() }
        OpenWakeWordEngine(
            model("melspectrogram.onnx"),
            model("embedding_model.onnx"),
            model("wakeword.onnx"),
            // Sensitivity 0.5 is openWakeWord's recommended threshold of 0.5.
            threshold = (1f - settings.sensitivity).coerceIn(0.05f, 0.95f),
        )
    }
}

/** The openWakeWord models are not in the repository: see scripts/fetch-openwakeword.sh. */
fun hasOpenWakeWordModels(context: Context): Boolean =
    context.assets.list("openwakeword")?.contains("wakeword.onnx") == true
