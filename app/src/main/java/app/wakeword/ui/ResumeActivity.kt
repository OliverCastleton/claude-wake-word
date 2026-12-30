package app.wakeword.ui

import android.app.Activity
import app.wakeword.service.ListenerService

/** Invisible screen whose only job is to be in the foreground while the service starts. */
class ResumeActivity : Activity() {
    override fun onResume() {
        super.onResume()
        ListenerService.startFromForeground(this)
        window.decorView.postDelayed({ finish() }, 500)
    }
}
