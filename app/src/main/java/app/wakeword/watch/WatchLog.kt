package app.wakeword.watch

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The last things that happened with the watch, for the settings screen. */
object WatchLog {
    private val time = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val entries = MutableStateFlow(emptyList<String>())
    val lines = entries.asStateFlow()

    /** When the watch last asked anything, in epoch millis; 0 if never. */
    @Volatile
    var lastRequest = 0L

    fun note(text: String) {
        Log.i("WakeWordWatch", text)
        entries.update { (it + "${LocalTime.now().format(time)}  $text").takeLast(60) }
    }
}
