package app.wakeword.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.wakeword.data.Settings
import app.wakeword.data.SettingsRepository
import app.wakeword.launch.LaunchActivity
import app.wakeword.wake.EngineType
import app.wakeword.wake.MicListener
import app.wakeword.watch.CallListener
import app.wakeword.wake.createEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** After a detection, wait at least this long so the assistant can take the microphone. */
private const val COOLDOWN_MS = 8_000L
private const val RECHECK_MS = 3_000L
private const val ERROR_RETRY_MS = 30_000L

/**
 * Stays in the foreground while the app is enabled, because Android does not allow a microphone
 * service to be started from the background. The microphone and the engine only run inside
 * active windows.
 */
class ListenerService : LifecycleService() {
    private val handler = Handler(Looper.getMainLooper())
    private var settings: Settings? = null
    private var mic: MicListener? = null
    private var micSettings: Settings? = null
    private var notBefore = 0L
    private var error: String? = null
    private var inForeground = false
    private lateinit var audio: AudioManager
    private lateinit var wakeLock: PowerManager.WakeLock
    private val refreshLater = Runnable { refresh() }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            // Only react while idle; our own recording triggers this too.
            if (mic == null) refresh()
        }
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        audio = getSystemService(AudioManager::class.java)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WakeWord:listening")
        audio.registerAudioRecordingCallback(recordingCallback, handler)
        lifecycleScope.launch {
            SettingsRepository(this@ListenerService).settings.collect {
                if (it != settings) error = null
                settings = it
                refresh()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // Entering the foreground a second time from the background could be refused, so do it once.
        if (!inForeground) inForeground = hasMicPermission(this) && goForeground("Starting")
        if (!inForeground) {
            Notifications.askToResume(this)
            stopSelf()
            return START_NOT_STICKY
        }
        Notifications.clearResume(this)
        running.value = true
        // A null settings value means the first load is still on its way.
        refresh()
        return START_STICKY
    }

    private fun goForeground(text: String): Boolean = try {
        ServiceCompat.startForeground(
            this,
            Notifications.STATUS_ID,
            Notifications.status(this, text),
            if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0,
        )
        true
    } catch (e: Exception) {
        Log.w("WakeWord", "Not allowed to start from the background", e)
        false
    }

    /** The single place that decides whether the microphone should be open. */
    private fun refresh() {
        val current = settings ?: return
        handler.removeCallbacks(refreshLater)
        if (!current.enabled) {
            stopListening()
            Alarms.set(this, null)
            stopSelf()
            return
        }
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val active = current.schedule.isActive(now, zone)
        val change = current.schedule.nextChange(now, zone)
        Alarms.set(this, change)
        val until = change?.let {
            ZonedDateTime.ofInstant(it, zone).format(DateTimeFormatter.ofPattern("EEE HH:mm"))
        }

        val wait = notBefore - SystemClock.elapsedRealtime()
        // An open Claude call counts even while muted, when nothing may be recording.
        val busy = CallListener.inCall() || mic == null && othersUsingMic()
        val status = when {
            !active -> {
                stopListening()
                if (until == null) "Off: no active windows" else "Paused until $until"
            }

            error != null -> {
                stopListening()
                "Error: $error"
            }

            wait > 0 || busy -> {
                stopListening()
                handler.postDelayed(refreshLater, maxOf(wait, RECHECK_MS))
                "Waiting for the microphone"
            }

            else -> {
                startListening(current)
                val phrase = when (current.engine) {
                    EngineType.PHRASE -> current.phrase
                    EngineType.OPEN_WAKE_WORD -> "Hey Jarvis"
                }
                if (until == null) "Listening for \"$phrase\"" else "Listening for \"$phrase\" until $until"
            }
        }
        getSystemService(android.app.NotificationManager::class.java)
            .notify(Notifications.STATUS_ID, Notifications.status(this, status))
        live.update { if (mic == null) it.copy(text = status, level = 0f, bestScore = null) else it.copy(text = status) }
    }

    /** A call or another app recording, typically the assistant we just opened. */
    private fun othersUsingMic(): Boolean =
        audio.mode != AudioManager.MODE_NORMAL || audio.activeRecordingConfigurations.isNotEmpty()

    private fun startListening(current: Settings) {
        // Only changes to what is listened for need a restart.
        val wanted = Settings(engine = current.engine, phrase = current.phrase, sensitivity = current.sensitivity)
        if (mic != null && micSettings == wanted) return
        stopListening()
        micSettings = wanted
        wakeLock.acquire() // Released in stopListening; windows can be all day.
        lateinit var listener: MicListener
        listener = MicListener(
            createEngine = { createEngine(this, current) },
            onDetected = { handler.post { if (mic === listener) onWakeWord() } },
            onError = { message -> handler.post { if (mic === listener) onFailure(message) } },
            onFrame = ::report,
        )
        mic = listener
    }

    private val recent = ArrayDeque<Pair<Float, Float?>>()

    /** Keeps the last three seconds or so, long enough to read after saying the phrase. */
    private fun report(level: Float, score: Float?) {
        synchronized(recent) {
            recent.addLast(level to score)
            while (recent.size > 40) recent.removeFirst()
            val loudest = recent.maxOf { it.first }
            val best = recent.mapNotNull { it.second }.maxOrNull()
            live.update { it.copy(level = loudest, bestScore = best) }
        }
    }

    private fun stopListening() {
        mic?.stop()
        mic = null
        if (wakeLock.isHeld) wakeLock.release()
    }

    private fun onWakeWord() {
        stopListening()
        val time = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        live.update { it.copy(lastHeard = time) }
        notBefore = SystemClock.elapsedRealtime() + COOLDOWN_MS
        val haiku = settings?.chooseHaiku ?: return
        getSystemService(PowerManager::class.java).let { power ->
            if (!power.isInteractive) {
                @Suppress("DEPRECATION")
                power.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "WakeWord:screen",
                ).acquire(3_000)
            }
        }
        // "Display over other apps" is what allows opening a screen from the background.
        if (SystemSettings.canDrawOverlays(this)) {
            startActivity(LaunchActivity.intent(this, haiku))
        } else {
            Notifications.heard(this, haiku)
        }
        refresh()
    }

    private fun onFailure(message: String) {
        stopListening()
        error = message
        // Another app can grab the microphone briefly, so try again.
        handler.postDelayed({ error = null; refresh() }, ERROR_RETRY_MS)
        refresh()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        audio.unregisterAudioRecordingCallback(recordingCallback)
        stopListening()
        running.value = false
        live.value = LiveStatus()
        super.onDestroy()
    }

    companion object {
        val running = MutableStateFlow(false)
        val live = MutableStateFlow(LiveStatus())

        fun hasMicPermission(context: Context) =
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        /**
         * Starts the service, or pokes it so it re-reads the clock. From the background this can
         * be refused; then the user is asked to tap, and overlay permission lets us do it for them.
         */
        fun ensureRunning(context: Context) {
            val intent = Intent(context, ListenerService::class.java)
            if (running.value) {
                context.startService(intent)
                return
            }
            // Before Android 11 a background start may use the microphone.
            if (Build.VERSION.SDK_INT < 30) {
                ContextCompat.startForegroundService(context, intent)
                return
            }
            Notifications.createChannels(context)
            Notifications.askToResume(context)
            if (SystemSettings.canDrawOverlays(context)) {
                runCatching {
                    context.startActivity(
                        Intent(context, app.wakeword.ui.ResumeActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }

        /** Only call while one of our screens is visible. */
        fun startFromForeground(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ListenerService::class.java))
        }
    }
}
