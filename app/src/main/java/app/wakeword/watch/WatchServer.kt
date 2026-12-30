package app.wakeword.watch

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import kotlin.concurrent.thread

const val WATCH_PORT = 8737

/** What the watch may see and do. There is deliberately nothing that ends a call. */
interface WatchCalls {
    /** live, muted, nocall or noaccess */
    fun state(): String
    fun press(mute: Boolean)
    /** Opens Claude voice; returns the state to tell the watch. */
    fun start(): String
    fun seen(path: String) {}
    fun failed(e: Exception) {}
}

/** Answers the watch (through Garmin Connect) on 127.0.0.1 only. No Android dependency, so it is unit tested. */
class WatchServer(private val key: String, private val calls: WatchCalls) {
    private var socket: ServerSocket? = null

    @Synchronized
    fun start(port: Int = WATCH_PORT) {
        if (socket != null || key.isEmpty()) return
        val server = ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"))
        socket = server
        thread(name = "watch-server", isDaemon = true) {
            while (!server.isClosed) {
                try {
                    server.accept().use(::answer)
                } catch (e: IOException) {
                    // A broken request or a closed socket: carry on.
                } catch (e: RuntimeException) {
                    // An unexpected error must not stop the listener.
                    calls.failed(e)
                }
            }
        }
    }

    @Synchronized
    fun stop() {
        socket?.close()
        socket = null
    }

    private fun answer(client: Socket) {
        client.soTimeout = 3000
        val input = client.getInputStream().bufferedReader(Charsets.US_ASCII)
        val target = input.readLine()?.split(" ")?.getOrNull(1) ?: return
        while (!input.readLine().isNullOrEmpty()) Unit

        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "")
        if (!MessageDigest.isEqual(query.toByteArray(), "key=$key".toByteArray())) return reply(client, "403 Forbidden", "{\"error\":\"key\"}")
        calls.seen(path)
        val state = when (path) {
            "/state" -> calls.state()
            "/start" -> calls.start()
            "/mute", "/unmute" -> press(path == "/mute")
            else -> return reply(client, "404 Not Found", "{\"error\":\"path\"}")
        }
        reply(client, "200 OK", "{\"state\":\"$state\"}")
    }

    private fun press(mute: Boolean): String {
        calls.press(mute)
        // Claude takes a moment to update its notification.
        val wanted = if (mute) "muted" else "live"
        var state = calls.state()
        var tries = 0
        while (state != wanted && state != "nocall" && state != "noaccess" && tries++ < 15) {
            Thread.sleep(100)
            state = calls.state()
        }
        return state
    }

    private fun reply(client: Socket, status: String, body: String) {
        val bytes = body.toByteArray()
        // Content-Length, not chunked: Garmin Connect has trouble with chunked replies.
        val head = "HTTP/1.1 $status\r\nContent-Type: application/json\r\n" +
            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        client.getOutputStream().apply {
            write(head.toByteArray(Charsets.US_ASCII))
            write(bytes)
            flush()
        }
    }
}
