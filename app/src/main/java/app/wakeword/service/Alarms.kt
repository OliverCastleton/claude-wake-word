package app.wakeword.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.Instant

object Alarms {
    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ScheduleReceiver::class.java).setAction(ScheduleReceiver.ACTION_BOUNDARY),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Arms one alarm for the next window boundary, replacing any earlier one. */
    fun set(context: Context, at: Instant?) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = pending(context)
        manager.cancel(intent)
        if (at == null) return
        val exact = android.os.Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
        if (exact) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
        }
    }
}
