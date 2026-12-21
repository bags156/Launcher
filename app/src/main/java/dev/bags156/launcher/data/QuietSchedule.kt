package dev.bags156.launcher.data

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * When the launcher's own Do Not Disturb starts and ends, from a Do Not Disturb mode's days and
 * times. A night that starts on Monday at 22:30 ends on Tuesday morning; the days are the days a
 * quiet time starts.
 */
object QuietSchedule {
    /** One start (on = true) or end (on = false). */
    data class Change(val at: LocalDateTime, val on: Boolean)

    /** The mode whose quiet hours the launcher keeps, if any. */
    fun mode(data: LauncherData): Mode? =
        data.modes.drop(1).firstOrNull { it.enabled && it.trigger == TriggerKind.DND && it.quietHours }

    private fun changesAround(mode: Mode, day: LocalDate): List<Change> {
        if (mode.startMin == mode.endMin || mode.days and 0b1111111 == 0) return emptyList()
        return (-8L..8L).flatMap { offset ->
            val d = day.plusDays(offset)
            if (mode.days and (1 shl (d.dayOfWeek.value - 1)) == 0) return@flatMap emptyList()
            val start = d.atStartOfDay().plusMinutes(mode.startMin.toLong())
            val endDay = if (mode.endMin <= mode.startMin) d.plusDays(1) else d
            val end = endDay.atStartOfDay().plusMinutes(mode.endMin.toLong())
            listOf(Change(start, true), Change(end, false))
        }.sortedBy { it.at }
    }

    /** The latest start or end at or before [now]. */
    fun last(mode: Mode, now: LocalDateTime): Change? =
        changesAround(mode, now.toLocalDate()).lastOrNull { !it.at.isAfter(now) }

    /** The next start or end after [now]. */
    fun next(mode: Mode, now: LocalDateTime): Change? =
        changesAround(mode, now.toLocalDate()).firstOrNull { it.at.isAfter(now) }

    /** "10:30 PM – 6:30 AM, every day" for the system's Modes list. */
    fun describe(mode: Mode): String {
        val days = ModeResolver.days(mode.days).let { if (it in setOf("Every day", "Weekdays", "Weekends")) it.lowercase() else it }
        return "${ModeResolver.clock(mode.startMin)} – ${ModeResolver.clock(mode.endMin)}, $days"
    }
}
