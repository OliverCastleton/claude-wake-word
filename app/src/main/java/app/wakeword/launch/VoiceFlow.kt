package app.wakeword.launch

/** What the tap service can see of one element on screen. [label] is its text or description. */
data class UiNode(val label: String, val clickable: Boolean, val left: Int, val top: Int, val right: Int, val bottom: Int)

sealed interface Action {
    data class Tap(val index: Int) : Action
    data object Back : Action
    data object Wait : Action
    data object Done : Action
    data class Fail(val reason: String) : Action
}

/**
 * Decides what to tap in the Claude app: the voice mode button, then (optionally) the model
 * button on the voice screen, the Haiku row and Back to close the list. No Android dependency, so it is unit tested.
 */
class VoiceFlow(private val chooseHaiku: Boolean) {
    enum class Step { VOICE, MODEL, CLOSE }

    var step = Step.VOICE
        private set
    private var closes = 0

    fun next(nodes: List<UiNode>): Action {
        val labels = nodes.map { it.label.trim().lowercase() }
        fun find(match: (String) -> Boolean) = labels.indexOfFirst(match).takeIf { it >= 0 }

        if (find { "start during a call" in it } != null) return Action.Fail("Claude: voice mode can't start during a call")

        return when (step) {
            Step.VOICE -> {
                val button = find { label -> VOICE_LABELS.any { it in label } && "dictat" !in label }
                    ?: besideInput(nodes, labels)
                    ?: return Action.Wait
                step = if (chooseHaiku) Step.MODEL else Step.CLOSE
                Action.Tap(button)
            }

            Step.MODEL -> {
                if (sheetOpen(labels)) {
                    val row = find { it.startsWith("haiku") } ?: return Action.Wait
                    step = Step.CLOSE
                    return Action.Tap(row)
                }
                val button = modelButton(nodes, labels) ?: return Action.Wait
                // The button names the current model, so there may be nothing to do.
                if ("haiku" in labels[button]) Action.Done else Action.Tap(button)
            }

            Step.CLOSE -> {
                if (!chooseHaiku || !sheetOpen(labels) || closes >= 2) return Action.Done
                closes++
                // Never tap a close button by its label: the call's own X would hang up.
                Action.Back
            }
        }
    }

    private fun sheetOpen(labels: List<String>) =
        "effort" in labels || MODELS.count { model -> labels.any { it.startsWith(model) } } >= 2

    /** Low on the voice screen, labelled with a model name or "model". Never the settings gear. */
    private fun modelButton(nodes: List<UiNode>, labels: List<String>): Int? {
        val height = nodes.maxOfOrNull { it.bottom } ?: return null
        return nodes.indices.firstOrNull { i ->
            val label = labels[i]
            // Long text is something being said in the chat, not a button.
            nodes[i].top > height / 2 && label.length < 40 &&
                ("model" in label || MODELS.any { label.startsWith(it) || label.startsWith("claude $it") })
        }
    }

    /**
     * Fallback when the button's label is not one we know: in the empty chat it is the
     * rightmost button on the same row as the "Ask Claude" box.
     */
    private fun besideInput(nodes: List<UiNode>, labels: List<String>): Int? {
        val input = nodes.getOrNull(labels.indexOfFirst { it.startsWith("ask claude") }) ?: return null
        val middle = (input.top + input.bottom) / 2
        val buttons = nodes.indices.filter { i ->
            val n = nodes[i]
            n.clickable && middle in n.top..n.bottom && n.left >= input.right
        }
        // One button alone is probably just the microphone.
        if (buttons.size < 2) return null
        return buttons.maxByOrNull { nodes[it].left }
            ?.takeIf { "dictat" !in labels[it] && "send" !in labels[it] }
    }

    private companion object {
        val MODELS = listOf("opus", "sonnet", "haiku")
        val VOICE_LABELS = listOf("voice mode", "voice chat", "voice conversation", "start voice")
    }
}
