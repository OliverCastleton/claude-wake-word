package app.wakeword.launch

import org.junit.Assert.assertEquals
import org.junit.Test

/** Screens modelled on screenshots of the Claude app. The button labels are assumptions. */
class VoiceFlowTest {
    private fun node(label: String, left: Int = 0, top: Int = 0, width: Int = 90, clickable: Boolean = true) =
        UiNode(label, clickable, left, top, left + width, top + 90)

    private fun chat(voiceLabel: String) = listOf(
        node("Search", 660, 100),
        node("Ask Claude", 190, 1635, width = 400),
        node("Dictate", 640, 1635),
        node(voiceLabel, 765, 1635),
    )

    private val voiceScreen = voiceScreen("Sonnet")

    private fun voiceScreen(model: String) =
        listOf(
            node("Menu", 60, 100), node("Settings", 750, 100), node(model, 200, 1810),
            node("Let's talk, Alex", 250, 920, clickable = false), node("Close", 750, 1810),
        )
    private val modelSheet = listOf(
        node("Close", 60, 1100), node("Model", 400, 1100, clickable = false),
        node("Opus", 60, 1250), node("Sonnet", 60, 1400), node("Haiku", 60, 1560), node("Effort", 60, 1750),
    )

    @Test
    fun tapsVoiceThenHaikuThenCloses() {
        val flow = VoiceFlow(chooseHaiku = true)
        assertEquals(Action.Tap(3), flow.next(chat("Voice mode")))
        assertEquals(Action.Tap(2), flow.next(voiceScreen))
        assertEquals(Action.Tap(4), flow.next(modelSheet))
        assertEquals(Action.Back, flow.next(modelSheet))
        assertEquals(Action.Done, flow.next(voiceScreen))
    }

    @Test
    fun leavesTheModelAloneWhenItIsAlreadyHaiku() {
        val flow = VoiceFlow(chooseHaiku = true)
        flow.next(chat("Voice mode"))
        assertEquals(Action.Done, flow.next(voiceScreen("Haiku")))
    }

    @Test
    fun neverTapsTheSettingsGear() {
        val flow = VoiceFlow(chooseHaiku = true)
        flow.next(chat("Voice mode"))
        assertEquals(Action.Wait, flow.next(listOf(node("Settings", 750, 100), node("Mute", 700, 1800))))
    }

    @Test
    fun unknownVoiceLabelFallsBackToTheRightmostButton() {
        assertEquals(Action.Tap(3), VoiceFlow(chooseHaiku = false).next(chat("")))
    }

    @Test
    fun neverTapsTheMicrophoneWhenItIsTheOnlyButton() {
        val screen = chat("").dropLast(1)
        assertEquals(Action.Wait, VoiceFlow(chooseHaiku = false).next(screen))
    }

    @Test
    fun withoutHaikuItStopsAfterTheVoiceButton() {
        val flow = VoiceFlow(chooseHaiku = false)
        flow.next(chat("Start voice mode"))
        assertEquals(Action.Done, flow.next(voiceScreen))
    }

    @Test
    fun reportsTheInCallRefusal() {
        val flow = VoiceFlow(chooseHaiku = true)
        val banner = listOf(node("Voice mode can\u2019t start during a call"))
        assertEquals(Action.Fail("Claude: voice mode can't start during a call"), flow.next(banner))
    }
}
