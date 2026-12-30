package app.wakeword.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.wakeword.R
import app.wakeword.launch.LaunchActivity
import app.wakeword.ui.MainActivity
import app.wakeword.ui.ResumeActivity

object Notifications {
    const val STATUS_ID = 1
    private const val RESUME_ID = 2
    private const val HEARD_ID = 3
    private const val STATUS = "status"
    private const val ALERTS = "alerts"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(STATUS, "Listening status", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(ALERTS, "Needs attention", NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun activity(context: Context, intent: Intent): PendingIntent = PendingIntent.getActivity(
        context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun builder(context: Context, channel: String) =
        NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_stat_wake)

    fun status(context: Context, text: String): Notification = builder(context, STATUS)
        .setContentTitle("Wake Word")
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(activity(context, Intent(context, MainActivity::class.java)))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .build()

    /** Shown when Android will not let the microphone service start from the background. */
    fun askToResume(context: Context) {
        val notification = builder(context, ALERTS)
            .setContentTitle("Wake Word is not listening")
            .setContentText("Tap to resume")
            .setContentIntent(activity(context, Intent(context, ResumeActivity::class.java)))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(RESUME_ID, notification)
    }

    fun clearResume(context: Context) =
        context.getSystemService(NotificationManager::class.java).cancel(RESUME_ID)

    /** Fallback when the app may not open screens from the background. */
    fun heard(context: Context, chooseHaiku: Boolean) {
        val open = activity(context, LaunchActivity.intent(context, chooseHaiku))
        val notification = builder(context, ALERTS)
            .setContentTitle("Wake word heard")
            .setContentText("Tap to open the assistant. Allow \"Display over other apps\" to skip this.")
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(open, true)
            .setTimeoutAfter(30_000)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(HEARD_ID, notification)
    }
}
