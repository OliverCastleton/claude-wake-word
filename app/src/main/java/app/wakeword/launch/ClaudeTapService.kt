package app.wakeword.launch

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import java.io.File
import app.wakeword.watch.WatchLog

private const val POLL_MS = 400L
private const val AFTER_TAP_MS = 900L
private const val TIMEOUT_MS = 12_000L

/**
 * Taps Claude's own buttons to turn the text chat into a voice call. Android limits it to the
 * Claude app (see res/xml/accessibility.xml) and it only reads the screen for a few seconds
 * after a wake word.
 */
class ClaudeTapService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var flow: VoiceFlow? = null
    private var deadline = 0L
    private var lastSeen = emptyList<String>()

    private val poll = object : Runnable {
        override fun run() {
            val current = flow ?: return
            if (SystemClock.elapsedRealtime() > deadline) {
                // Choosing the model is the last part, so say which part did not happen.
                fail(current, if (current.step == VoiceFlow.Step.VOICE) "Voice button not found" else "Model button or Haiku not found")
                return
            }
            handler.postDelayed(this, step(current))
        }
    }

    /** Returns how long to wait before looking again. */
    private fun step(current: VoiceFlow): Long {
        val window = rootInActiveWindow
        val root = window?.takeIf { it.packageName == CLAUDE_PACKAGE }
        if (root == null) {
            // Worth knowing if it never becomes Claude.
            if (lastSeen.isEmpty()) lastSeen = listOf("Claude was not on screen: ${window?.packageName ?: "no window"}")
            return POLL_MS
        }
        val elements = mutableListOf<AccessibilityNodeInfo>()
        val nodes = mutableListOf<UiNode>()
        collect(root, elements, nodes)
        lastSeen = nodes.map { "${it.label.take(40)} [${if (it.clickable) "button " else ""}${it.left},${it.top}]" }
        return when (val action = current.next(nodes)) {
            is Action.Tap -> {
                tap(elements[action.index])
                AFTER_TAP_MS
            }

            Action.Back -> {
                performGlobalAction(GLOBAL_ACTION_BACK)
                AFTER_TAP_MS
            }

            Action.Wait -> POLL_MS
            Action.Done -> {
                flow = null
                problemFile(this).delete()
                POLL_MS
            }

            is Action.Fail -> {
                fail(current, action.reason)
                POLL_MS
            }
        }
    }

    private fun collect(node: AccessibilityNodeInfo, elements: MutableList<AccessibilityNodeInfo>, nodes: MutableList<UiNode>) {
        if (node.isVisibleToUser) {
            val label = (node.contentDescription ?: node.text ?: node.hintText())?.toString().orEmpty()
            if (label.isNotEmpty() || node.isClickable) {
                val bounds = Rect().also(node::getBoundsInScreen)
                elements += node
                nodes += UiNode(label, node.isClickable, bounds.left, bounds.top, bounds.right, bounds.bottom)
            }
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, elements, nodes) }
    }

    private fun AccessibilityNodeInfo.hintText(): CharSequence? =
        if (android.os.Build.VERSION.SDK_INT >= 26) hintText else null

    /** The label often sits on a child of the thing that is actually clickable. */
    private fun tap(node: AccessibilityNodeInfo) {
        var target: AccessibilityNodeInfo? = node
        while (target != null && !target.isClickable) target = target.parent
        target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun fail(current: VoiceFlow, reason: String) {
        flow = null
        Log.w("WakeWord", "$reason at ${current.step}")
        WatchLog.note("Voice start: $reason")
        problemFile(this).writeText("$reason (step ${current.step})\n" + lastSeen.joinToString("\n"))
        Toast.makeText(this, "Wake Word: $reason", Toast.LENGTH_LONG).show()
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        instance = null
        super.onDestroy()
    }

    companion object {
        private var instance: ClaudeTapService? = null

        /** Call on the main thread just after opening Claude. Does nothing if access is off. */
        fun arm(chooseHaiku: Boolean) {
            val service = instance ?: return
            service.handler.removeCallbacks(service.poll)
            service.flow = VoiceFlow(chooseHaiku)
            service.lastSeen = emptyList()
            problemFile(service).delete()
            service.deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
            service.handler.postDelayed(service.poll, POLL_MS)
        }

        fun isAllowed(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            val own = ComponentName(context, ClaudeTapService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == own }
        }

        /** What the screen looked like the last time tapping failed. */
        fun problemFile(context: Context) = File(context.filesDir, "last_problem.txt")
    }
}
