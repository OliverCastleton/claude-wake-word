package app.wakeword.watch

import android.content.Context
import com.garmin.android.connectiq.ConnectIQ
import com.garmin.android.connectiq.IQApp

/** The id in watch/manifest.xml. */
private const val WATCH_APP_ID = "6aca3a1ea2609c7c4d11edacdb585456"

/**
 * Asks the watch, through Garmin Connect, to open the watch app. The watch always shows a prompt
 * first; Garmin offers no way to open an app without one. Call on the main thread.
 */
object WatchOpener {
    private var sdk: ConnectIQ? = null
    private var ready = false
    private var pending = false

    fun open(context: Context) {
        val current = sdk
        if (current != null) {
            if (ready) ask(current) else pending = true
            return
        }
        pending = true
        val app = context.applicationContext
        val created = ConnectIQ.getInstance(app, ConnectIQ.IQConnectType.WIRELESS)
        sdk = created
        created.initialize(
            app,
            false, // No Garmin dialogs: we are not on screen.
            object : ConnectIQ.ConnectIQListener {
                override fun onSdkReady() {
                    ready = true
                    if (pending) ask(created)
                }

                override fun onInitializeError(status: ConnectIQ.IQSdkErrorStatus) {
                    WatchLog.note("Garmin Connect not available: $status")
                    forget()
                }

                override fun onSdkShutDown() = forget()
            },
        )
    }

    private fun forget() {
        sdk = null
        ready = false
        pending = false
    }

    private fun ask(connectIq: ConnectIQ) {
        pending = false
        try {
            val watches = connectIq.connectedDevices.orEmpty()
            if (watches.isEmpty()) WatchLog.note("No watch connected to Garmin Connect")
            for (watch in watches) {
                connectIq.openApplication(watch, IQApp(WATCH_APP_ID)) { _, _, status ->
                    WatchLog.note("Open on ${watch.friendlyName}: $status")
                }
            }
        } catch (e: Exception) {
            // The library's own exceptions: not initialised, or Garmin Connect has gone away.
            WatchLog.note("Could not open the watch app: ${e.javaClass.simpleName}")
            forget()
        }
    }
}
