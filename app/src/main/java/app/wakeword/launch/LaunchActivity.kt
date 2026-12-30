package app.wakeword.launch

import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import app.wakeword.watch.WatchLog

internal const val CLAUDE_PACKAGE = "com.anthropic.claude"
private const val EXTRA_HAIKU = "haiku"
private const val NEW_CHAT = "https://claude.ai/new"

/**
 * Invisible screen that opens Claude. If the phone is locked it first asks for the unlock, because
 * the taps that start voice mode need Claude to be on screen.
 */
class LaunchActivity : Activity() {
    private var started = false
    private val giveUp = Runnable { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Never linger invisibly if focus or the unlock does not arrive.
        window.decorView.postDelayed(giveUp, 60_000)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || started) return
        started = true
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) {
            open()
            return
        }
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = open()
                override fun onDismissCancelled() = finish()
                override fun onDismissError() = finish()
            },
        )
    }

    /**
     * A new chat in the Claude app is the same screen wherever you were. Asking Android for "the
     * assistant" is only the last resort: what it shows depends on what was on screen.
     */
    private fun open() {
        val ok = start(Intent(Intent.ACTION_VIEW, Uri.parse(NEW_CHAT)).setPackage(CLAUDE_PACKAGE)) ||
            packageManager.getLaunchIntentForPackage(CLAUDE_PACKAGE)?.let(::start) == true ||
            showAssist(Bundle())
        WatchLog.note(if (ok) "Opened Claude" else "Could not open Claude")
        if (ok) {
            // Claude opens as a text chat; the tap service turns it into a voice call.
            ClaudeTapService.arm(intent.getBooleanExtra(EXTRA_HAIKU, true))
        } else {
            Toast.makeText(applicationContext, "Could not open Claude", Toast.LENGTH_LONG).show()
        }
        // Stay alive a moment so Claude is up before this goes away.
        window.decorView.removeCallbacks(giveUp)
        window.decorView.postDelayed(giveUp, 500)
    }

    private fun start(intent: Intent): Boolean = try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    companion object {
        fun intent(context: Context, chooseHaiku: Boolean): Intent =
            Intent(context, LaunchActivity::class.java)
                .putExtra(EXTRA_HAIKU, chooseHaiku)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
