package app.wakeword.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.wakeword.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Window boundaries, reboot, app update and clock or time zone changes all land here. */
class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val settings = SettingsRepository(context).current()
                if (settings.enabled) ListenerService.ensureRunning(context) else Alarms.set(context, null)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_BOUNDARY = "app.wakeword.BOUNDARY"
    }
}
