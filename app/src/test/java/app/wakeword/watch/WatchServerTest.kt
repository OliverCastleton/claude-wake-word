package app.wakeword.watch

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URI

class WatchServerTest {
    private var state = "live"
    private var presses = 0
    private var starts = 0

    private val server = WatchServer(
        "k",
        object : WatchCalls {
            override fun state() = state
            override fun press(mute: Boolean) {
                if (state == if (mute) "live" else "muted") {
                    presses++
                    state = if (mute) "muted" else "live"
                }
            }
            override fun start(): String {
                starts++
                return "starting"
            }
        },
    ).also { it.start(PORT) }

    @After
    fun stop() = server.stop()

    private fun get(path: String): Pair<Int, String> {
        val c = URI.create("http://127.0.0.1:$PORT/$path").toURL().openConnection() as HttpURLConnection
        c.setRequestProperty("Connection", "close")
        val code = c.responseCode
        return code to (if (code < 400) c.inputStream else c.errorStream).bufferedReader().readText()
    }

    @Test
    fun muteTwiceStaysMuted() {
        assertEquals(200 to "{\"state\":\"muted\"}", get("mute?key=k"))
        assertEquals(200 to "{\"state\":\"muted\"}", get("mute?key=k"))
        assertEquals(1, presses)
        assertEquals(200 to "{\"state\":\"live\"}", get("unmute?key=k"))
    }

    @Test
    fun startsAndRefusesEverythingElse() {
        assertEquals(403, get("start?key=wrong").first)
        assertEquals(404, get("hangup?key=k").first)
        assertEquals(0, starts)
        assertEquals(200 to "{\"state\":\"starting\"}", get("start?key=k"))
        assertEquals(1, starts)
    }

    private companion object {
        const val PORT = 18737
    }
}
