package app.wakeword.watch

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallStartsTest {
    private val calls = CallStarts()

    @Test
    fun reportsEachCallOnce() {
        assertFalse(calls.update(false, 0))
        assertTrue(calls.update(true, 1_000))
        assertFalse(calls.update(true, 2_000)) // muted and unmuted
        assertFalse(calls.update(false, 60_000))
        assertTrue(calls.update(true, 90_000))
    }

    @Test
    fun aRepostedNotificationIsNotANewCall() {
        calls.update(true, 0)
        calls.update(false, 5_000)
        assertFalse(calls.update(true, 5_500))
    }
}
