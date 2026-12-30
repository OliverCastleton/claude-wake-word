package app.wakeword.watch

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.wakeword.BuildConfig
import app.wakeword.data.SettingsRepository
import app.wakeword.launch.CLAUDE_PACKAGE
import app.wakeword.launch.ClaudeTapService
import app.wakeword.launch.LaunchActivity
import app.wakeword.service.ListenerService
import kotlinx.coroutines.runBlocking

/**
 * Lets the watch mute, unmute and start a Claude voice call. From notifications it reads only
 * Claude's, and it presses only their Mute or Unmute button.
 */
class CallListener : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
        try {
            server.start()
            WatchLog.note(if (BuildConfig.WATCH_KEY.isEmpty()) "No watch key in this build" else "Listening for the watch")
        } catch (e: java.io.IOException) {
            WatchLog.note("Cannot listen for the watch: ${e.message}. Is the old Claude Mute test app still installed?")
        }
    }

    override fun onListenerDisconnected() {
        instance = null
        WatchLog.note("Notification access disconnected")
        requestRebind(ComponentName(this, CallListener::class.java))
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = noteChange(sbn)

    override fun onNotificationRemoved(sbn: StatusBarNotification) = noteChange(sbn)

    private fun noteChange(sbn: StatusBarNotification) {
        if (sbn.packageName != CLAUDE_PACKAGE) return
        val now = state()
        val inCall = now == State.LIVE || now == State.MUTED
        // Offer the watch app however the call was started, side button included.
        if (starts.update(inCall, SystemClock.elapsedRealtime())) WatchOpener.open(this)
        if (now != lastState) {
            lastState = now
            WatchLog.note("Claude call: ${now.wire}")
            // So the wake word pauses while a call is open and resumes afterwards.
            if (ListenerService.running.value) ListenerService.ensureRunning(this)
        }
    }

    enum class State(val wire: String) { NO_ACCESS("noaccess"), NO_CALL("nocall"), LIVE("live"), MUTED("muted") }

    private fun button(): Notification.Action? = try {
        activeNotifications
            .filter { it.packageName == CLAUDE_PACKAGE }
            .firstNotNullOfOrNull { sbn ->
                sbn.notification.actions?.firstOrNull { it.title.toString().trim().lowercase() in BUTTONS }
            }
    } catch (e: SecurityException) {
        null
    }

    companion object {
        private val BUTTONS = setOf("mute", "unmute")
        private var lastState: State? = null
        private val starts = CallStarts()

        @Volatile
        private var instance: CallListener? = null

        // One server for the whole process: a restarted service must not fight over the port.
        private val server = WatchServer(
            BuildConfig.WATCH_KEY,
            object : WatchCalls {
                override fun state() = CallListener.state().wire

                override fun press(mute: Boolean) {
                    // Only press when it changes something, so a repeated request cannot flip it back.
                    if (CallListener.state() != if (mute) State.LIVE else State.MUTED) return
                    val button = instance?.button() ?: return
                    try {
                        button.actionIntent.send()
                        WatchLog.note("Pressed ${button.title}")
                    } catch (e: PendingIntent.CanceledException) {
                        WatchLog.note("Press failed: ${e.message}")
                    }
                }

                override fun start(): String {
                    val service = instance ?: return State.NO_ACCESS.wire
                    val now = CallListener.state()
                    if (now != State.NO_CALL) return now.wire
                    // Both are needed: one to open Claude from the background, one to tap voice mode.
                    if (!Settings.canDrawOverlays(service) || !ClaudeTapService.isAllowed(service)) {
                        WatchLog.note("Cannot start: allow Accessibility and Display over other apps")
                        return "nostart"
                    }
                    val haiku = runBlocking { SettingsRepository(service).current().chooseHaiku }
                    service.startActivity(LaunchActivity.intent(service, haiku))
                    WatchLog.note("Starting Claude voice")
                    return "starting"
                }

                override fun seen(path: String) {
                    val now = System.currentTimeMillis()
                    if (now - WatchLog.lastRequest > 15_000) WatchLog.note("Watch connected")
                    if (path != "/state") WatchLog.note("Watch asked $path")
                    WatchLog.lastRequest = now
                }

                override fun failed(e: Exception) = WatchLog.note("Watch request failed: $e")
            },
        )

        fun state(): State {
            val listener = instance ?: return State.NO_ACCESS
            val button = listener.button() ?: return State.NO_CALL
            return if (button.title.toString().trim().equals("unmute", ignoreCase = true)) State.MUTED else State.LIVE
        }

        fun inCall(): Boolean = state().let { it == State.LIVE || it == State.MUTED }

        fun isAllowed(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            val own = ComponentName(context, CallListener::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == own }
        }
    }
}
