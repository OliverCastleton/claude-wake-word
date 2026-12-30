package app.wakeword.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceGateTest {
    /** Records the first sample of every frame it is given since the last reset. */
    private class Recorder(private val wakeOn: Short? = null) : WakeEngine {
        val heard = mutableListOf<Short>()
        var resets = 0
        override val frameLength = 1280
        override fun process(frame: ShortArray): Boolean {
            heard += frame[0]
            return frame[0] == wakeOn
        }
        override fun reset() {
            resets++
            heard.clear()
        }
        override fun close() {}
    }

    private fun frame(amplitude: Int) = ShortArray(1280) { amplitude.toShort() }
    private val quiet = 30 // About -61 dB.
    private val loud = 3000 // About -21 dB.

    private fun SilenceGate.feed(amplitude: Int, frames: Int) =
        repeat(frames) { process(frame(amplitude)) }

    @Test
    fun silenceNeverReachesTheEngine() {
        val engine = Recorder()
        val gate = SilenceGate(engine)
        gate.feed(0, 100)
        gate.feed(quiet, 1000)
        assertTrue(engine.heard.isEmpty())
    }

    // The deaf spots: however long the quiet lasted, the engine only sees the last second of it.
    @Test
    fun engineStartsAfreshWithOneSecondBeforeTheSound() {
        for (quietFrames in listOf(19, 38, 78, 1000)) {
            val engine = Recorder()
            val gate = SilenceGate(engine)
            gate.feed(quiet, quietFrames)
            gate.feed(loud, 1)
            assertEquals(1, engine.resets)
            assertEquals(List(12) { quiet.toShort() } + loud.toShort(), engine.heard)
        }
    }

    @Test
    fun keptAudioIsCopiedBecauseTheCallerReusesItsArray() {
        val engine = Recorder()
        val gate = SilenceGate(engine)
        val buffer = frame(quiet)
        gate.process(buffer)
        buffer.fill(loud.toShort())
        gate.process(buffer)
        assertEquals(listOf(quiet.toShort(), loud.toShort()), engine.heard)
    }

    @Test
    fun staysOpenThroughAPauseThenCloses() {
        val engine = Recorder()
        val gate = SilenceGate(engine)
        gate.feed(quiet, 20)
        gate.feed(loud, 1)
        gate.feed(quiet, 10)
        gate.feed(loud, 1)
        assertEquals(1, engine.resets)
        gate.feed(quiet, 19)
        val whenClosed = engine.heard.size
        gate.feed(quiet, 50)
        assertEquals(whenClosed, engine.heard.size)
        gate.feed(loud, 1)
        assertEquals(2, engine.resets)
    }

    @Test
    fun aSteadyNoiseBecomesBackground() {
        val engine = Recorder()
        val gate = SilenceGate(engine)
        gate.feed(quiet, 20)
        gate.feed(200, 600) // A fan switches on and stays on for 48 s.
        val settled = engine.heard.size
        gate.feed(200, 100)
        assertEquals(settled, engine.heard.size)
    }

    @Test
    fun reportsAWakeWordFoundInTheKeptAudio() {
        val gate = SilenceGate(Recorder(wakeOn = quiet.toShort()))
        assertFalse(gate.process(frame(quiet)))
        assertTrue(gate.process(frame(loud)))
    }
}
