package app.wakeword.schedule

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

const val MINUTES_PER_DAY = 24 * 60

/**
 * A window in minutes after midnight, start inclusive and end exclusive.
 * An end earlier than the start runs overnight into the next day; an end of 0 means midnight.
 */
data class Window(val start: Int, val end: Int) {
    init {
        require(start in 0 until MINUTES_PER_DAY) { "start out of range: $start" }
        require(end in 0 until MINUTES_PER_DAY) { "end out of range: $end" }
        require(start != end) { "start and end must differ" }
    }

    val overnight: Boolean get() = end < start
}

enum class DayMode { ALWAYS, NEVER, WINDOWS }

/** [windows] is kept while the mode is ALWAYS or NEVER so switching back does not lose them. */
data class DaySchedule(val mode: DayMode = DayMode.ALWAYS, val windows: List<Window> = emptyList())

data class WeekSchedule(val days: Map<DayOfWeek, DaySchedule> = emptyMap()) {

    fun day(day: DayOfWeek): DaySchedule = days[day] ?: DaySchedule()

    fun with(day: DayOfWeek, schedule: DaySchedule) = WeekSchedule(days + (day to schedule))

    /**
     * Rules:
     * - ALWAYS and NEVER cover the whole calendar day and override anything from the day before.
     * - A WINDOWS day is active inside its own windows, plus the after-midnight part of the
     *   previous day's overnight windows.
     */
    fun isActive(at: LocalDateTime): Boolean {
        val today = day(at.dayOfWeek)
        when (today.mode) {
            DayMode.ALWAYS -> return true
            DayMode.NEVER -> return false
            DayMode.WINDOWS -> Unit
        }
        val minute = at.hour * 60 + at.minute
        val ownWindow = today.windows.any {
            if (it.overnight) minute >= it.start else minute >= it.start && minute < it.end
        }
        if (ownWindow) return true
        val yesterday = day(at.dayOfWeek.minus(1))
        return yesterday.mode == DayMode.WINDOWS &&
            yesterday.windows.any { it.overnight && minute < it.end }
    }

    fun isActive(now: Instant, zone: ZoneId): Boolean = isActive(LocalDateTime.ofInstant(now, zone))

    /** The next instant after [now] at which [isActive] flips, or null if it never does. */
    fun nextChange(now: Instant, zone: ZoneId): Instant? {
        val current = isActive(now, zone)
        val rules = zone.rules
        val today = now.atZone(zone).toLocalDate()
        val candidates = sortedSetOf<Instant>()
        // The schedule repeats weekly, so eight days of boundaries cover every change.
        for (offset in 0L..8L) {
            val date = today.plusDays(offset)
            val minutes = buildSet {
                add(0)
                for (d in listOf(date.dayOfWeek, date.dayOfWeek.minus(1))) {
                    day(d).windows.forEach { add(it.start); add(it.end) }
                }
            }
            for (minute in minutes) {
                val local = date.atTime(LocalTime.of(minute / 60, minute % 60))
                // Two offsets when clocks go back, none when they jump forward.
                val offsets = rules.getValidOffsets(local)
                if (offsets.isEmpty()) {
                    candidates.add(rules.getTransition(local).instant)
                } else {
                    offsets.forEach { candidates.add(local.toInstant(it)) }
                }
            }
        }
        // A clock change can itself move local time across a boundary.
        var transition = rules.nextTransition(now)
        val horizon = now.plusSeconds(9L * 24 * 3600)
        while (transition != null && transition.instant.isBefore(horizon)) {
            candidates.add(transition.instant)
            transition = rules.nextTransition(transition.instant)
        }
        return candidates.firstOrNull { it.isAfter(now) && isActive(it, zone) != current }
    }
}
