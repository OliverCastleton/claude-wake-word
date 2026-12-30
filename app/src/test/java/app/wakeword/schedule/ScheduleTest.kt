package app.wakeword.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleTest {
    private val rome = ZoneId.of("Europe/Rome")
    private val never = DaySchedule(DayMode.NEVER)

    private fun hm(h: Int, m: Int = 0) = h * 60 + m
    private fun hours(vararg windows: Window) = DaySchedule(DayMode.WINDOWS, windows.toList())

    /** Every day off except the ones given. */
    private fun week(vararg days: Pair<DayOfWeek, DaySchedule>) =
        WeekSchedule(DayOfWeek.entries.associateWith { never } + days)

    // 4 January 2027 is a Monday.
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2027, 1, day, h, m)
    private fun instant(day: Int, h: Int, m: Int = 0) = at(day, h, m).atZone(rome).toInstant()

    @Test
    fun startIsInclusiveAndEndExclusive() {
        val s = week(DayOfWeek.MONDAY to hours(Window(hm(9), hm(18))))
        assertFalse(s.isActive(at(4, 8, 59)))
        assertTrue(s.isActive(at(4, 9)))
        assertTrue(s.isActive(at(4, 17, 59)))
        assertFalse(s.isActive(at(4, 18)))
    }

    @Test
    fun severalWindowsInOneDay() {
        val s = week(DayOfWeek.MONDAY to hours(Window(hm(7), hm(9)), Window(hm(18), hm(23))))
        assertTrue(s.isActive(at(4, 8)))
        assertFalse(s.isActive(at(4, 12)))
        assertTrue(s.isActive(at(4, 20)))
    }

    @Test
    fun overnightWindowRunsIntoNextDay() {
        val s = week(
            DayOfWeek.MONDAY to hours(Window(hm(22), hm(2))),
            DayOfWeek.TUESDAY to hours(),
        )
        assertFalse(s.isActive(at(4, 1))) // Monday early: Sunday is off, so nothing carries in.
        assertFalse(s.isActive(at(4, 21, 59)))
        assertTrue(s.isActive(at(4, 22)))
        assertTrue(s.isActive(at(4, 23, 59)))
        assertTrue(s.isActive(at(5, 0)))
        assertTrue(s.isActive(at(5, 1, 59)))
        assertFalse(s.isActive(at(5, 2)))
        assertFalse(s.isActive(at(5, 23)))
    }

    @Test
    fun overnightWindowWrapsFromSundayToMonday() {
        val s = week(
            DayOfWeek.SUNDAY to hours(Window(hm(23), hm(1))),
            DayOfWeek.MONDAY to hours(),
        )
        assertTrue(s.isActive(at(4, 0, 30)))
        assertFalse(s.isActive(at(4, 1)))
    }

    @Test
    fun endAtMidnightStopsAtMidnight() {
        val s = week(DayOfWeek.MONDAY to hours(Window(hm(18), 0)), DayOfWeek.TUESDAY to hours())
        assertTrue(s.isActive(at(4, 23, 59)))
        assertFalse(s.isActive(at(5, 0)))
    }

    @Test
    fun inactiveDayBlocksCarryOver() {
        val s = week(DayOfWeek.MONDAY to hours(Window(hm(22), hm(2))), DayOfWeek.TUESDAY to never)
        assertFalse(s.isActive(at(5, 1)))
    }

    @Test
    fun fullyActiveDayCoversEverything() {
        val s = week(DayOfWeek.MONDAY to DaySchedule(DayMode.ALWAYS))
        assertTrue(s.isActive(at(4, 0)))
        assertTrue(s.isActive(at(4, 23, 59)))
        assertFalse(s.isActive(at(5, 0)))
    }

    @Test
    fun windowsAreIgnoredOnAlwaysAndNeverDays() {
        val kept = listOf(Window(hm(22), hm(2)))
        val s = week(
            DayOfWeek.MONDAY to DaySchedule(DayMode.NEVER, kept),
            DayOfWeek.TUESDAY to hours(),
        )
        assertFalse(s.isActive(at(4, 23)))
        assertFalse(s.isActive(at(5, 1)))
    }

    @Test
    fun defaultIsAlwaysOnAndNeverChanges() {
        val s = WeekSchedule()
        assertTrue(s.isActive(at(4, 3)))
        assertNull(s.nextChange(instant(4, 3), rome))
    }

    @Test
    fun nextChangeFindsStartThenEnd() {
        val s = week(DayOfWeek.MONDAY to hours(Window(hm(9), hm(18))))
        assertEquals(instant(4, 9), s.nextChange(instant(4, 7), rome))
        assertEquals(instant(4, 18), s.nextChange(instant(4, 9), rome))
        // A week later.
        assertEquals(instant(11, 9), s.nextChange(instant(4, 18), rome))
    }

    @Test
    fun nextChangeSkipsMidnightInsideAnOvernightWindow() {
        val s = week(DayOfWeek.MONDAY to hours(Window(hm(22), hm(2))), DayOfWeek.TUESDAY to hours())
        assertEquals(instant(5, 2), s.nextChange(instant(4, 23), rome))
    }

    @Test
    fun nextChangeSkipsBackToBackDays() {
        val always = DaySchedule(DayMode.ALWAYS)
        val s = week(DayOfWeek.MONDAY to always, DayOfWeek.TUESDAY to always)
        assertEquals(instant(6, 0), s.nextChange(instant(4, 12), rome))
    }

    @Test
    fun springForwardGap() {
        // 28 March 2027: 02:00 jumps to 03:00, so a 02:30 start happens at the jump.
        val s = week(DayOfWeek.SUNDAY to hours(Window(hm(2, 30), hm(4))))
        val before = ZonedDateTime.of(2027, 3, 28, 1, 0, 0, 0, rome).toInstant()
        val jump = ZonedDateTime.of(2027, 3, 28, 3, 0, 0, 0, rome).toInstant()
        assertEquals(jump, s.nextChange(before, rome))
    }

    @Test
    fun fallBackRepeatsAnHour() {
        // 31 October 2027: 03:00 goes back to 02:00, so 02:00-02:30 happens twice.
        val s = week(DayOfWeek.SUNDAY to hours(Window(hm(2), hm(2, 30))))
        val first = ZonedDateTime.of(2027, 10, 31, 2, 0, 0, 0, rome).withEarlierOffsetAtOverlap().toInstant()
        val changes = generateSequence(s.nextChange(first.minusSeconds(60), rome)) { s.nextChange(it, rome) }
            .take(4).toList()
        assertEquals(listOf(0L, 30L, 60L, 90L), changes.map { (it.epochSecond - first.epochSecond) / 60 })
    }

    @Test
    fun codecRoundTripAndBadInput() {
        val s = week(
            DayOfWeek.MONDAY to hours(Window(hm(9), hm(12)), Window(hm(22), hm(2))),
            DayOfWeek.FRIDAY to DaySchedule(DayMode.ALWAYS),
        )
        assertEquals(s, ScheduleCodec.decode(ScheduleCodec.encode(s)))
        assertEquals(WeekSchedule(), ScheduleCodec.decode(null))
        assertEquals(WeekSchedule(), ScheduleCodec.decode("garbage;MONDAY=WINDOWS:5-5"))
    }

    @Test
    fun emptyWindowIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { Window(60, 60) }
    }
}
