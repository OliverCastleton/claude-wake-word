package app.wakeword.schedule

import java.time.DayOfWeek

/** Stores a week as text such as `MONDAY=WINDOWS:540-1020,1320-120;SUNDAY=NEVER:`. */
object ScheduleCodec {

    fun encode(schedule: WeekSchedule): String = DayOfWeek.entries.joinToString(";") { day ->
        val d = schedule.day(day)
        "${day.name}=${d.mode.name}:" + d.windows.joinToString(",") { "${it.start}-${it.end}" }
    }

    /** Unreadable parts are dropped, so a bad value falls back to the default for that day. */
    fun decode(text: String?): WeekSchedule {
        if (text.isNullOrBlank()) return WeekSchedule()
        val days = text.split(";").mapNotNull { entry ->
            runCatching {
                val (name, rest) = entry.split("=", limit = 2)
                val (mode, list) = rest.split(":", limit = 2)
                val windows = list.split(",").filter { it.isNotBlank() }.map {
                    val (start, end) = it.split("-")
                    Window(start.toInt(), end.toInt())
                }
                DayOfWeek.valueOf(name) to DaySchedule(DayMode.valueOf(mode), windows)
            }.getOrNull()
        }.toMap()
        return WeekSchedule(days)
    }
}
