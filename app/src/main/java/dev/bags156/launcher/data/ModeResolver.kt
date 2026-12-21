package dev.bags156.launcher.data

import java.time.LocalDateTime

/**
 * Android Auto can select Drive first. While Do Not Disturb is on, its mode (Quiet) replaces the
 * usual one, unless that mode is set to stay on during Do Not Disturb or was picked after Do Not
 * Disturb began.
 *
 * [dndSince] is when Do Not Disturb came on, or 0 while it's off.
 */
object ModeResolver {
    fun resolve(
        data: LauncherData,
        now: LocalDateTime,
        connectedBt: Set<String>,
        dndSince: Long = 0L,
        drive: DriveSession = DriveSession(),
        places: Set<String> = emptySet(),
        events: Set<String> = emptySet(),
    ): Mode {
        val modes = if (drive.paused) data.modes.filterNot { it.id == DRIVE_MODE_ID } else data.modes
        if (modes.isEmpty()) return Mode(id = "everyday", name = "Everyday")
        if (drive.link == DriveLink.ANDROID_AUTO && data.settings.driveAndroidAuto) {
            modes.firstOrNull { it.id == DRIVE_MODE_ID && it.enabled }?.let { return it }
        }
        val manual = if (data.manualMode.isNotEmpty()) modes.firstOrNull { it.id == data.manualMode } else null
        val quiet = if (dndSince > 0L && !data.quietDismissed) modes.drop(1).firstOrNull { it.enabled && it.trigger == TriggerKind.DND } else null
        if (manual != null && (quiet == null || manual.keepOnDnd || data.manualAt >= dndSince)) return manual
        val automatic = modes.drop(1).firstOrNull {
            it.enabled && it.trigger == TriggerKind.BLUETOOTH && it.btAddress.isNotEmpty() &&
                connectedBt.any { a -> a.equals(it.btAddress, ignoreCase = true) }
        } ?: modes.drop(1).firstOrNull {
            it.enabled && it.trigger == TriggerKind.CALENDAR && it.id in events
        } ?: modes.drop(1).firstOrNull {
            it.enabled && it.trigger == TriggerKind.LOCATION && it.place != null && it.id in places
        } ?: modes.drop(1).firstOrNull { it.enabled && it.trigger == TriggerKind.TIME && inWindow(it, now) }
        if (automatic?.keepOnDnd == true) return automatic
        return quiet ?: automatic ?: modes.first()
    }

    /** Whether [now] falls in the mode's daily window. Windows may cross midnight (23:00 to 6:00). */
    fun inWindow(mode: Mode, now: LocalDateTime): Boolean {
        val minute = now.hour * 60 + now.minute
        val today = now.dayOfWeek.value - 1 // Monday = 0
        val yesterday = (today + 6) % 7
        fun on(day: Int) = mode.days and (1 shl day) != 0
        val start = mode.startMin
        val end = mode.endMin
        return when {
            start == end -> on(today)
            start < end -> on(today) && minute >= start && minute < end
            else -> (on(today) && minute >= start) || (on(yesterday) && minute < end)
        }
    }

    /**
     * The mode one step forward (1) or back (-1) among the enabled modes, from the one showing now.
     * Returns the id to pick by hand, or "" when that step lands on the mode that would show anyway,
     * so stepping back to it hands control back to your schedules and triggers.
     */
    fun step(
        data: LauncherData, now: LocalDateTime, connectedBt: Set<String>, dndSince: Long, direction: Int,
        drive: DriveSession = DriveSession(), places: Set<String> = emptySet(), events: Set<String> = emptySet(),
    ): String {
        val enabled = data.modes.filterIndexed { i, m ->
            (m.enabled || i == 0) && (!drive.paused || m.id != DRIVE_MODE_ID)
        }
        if (enabled.size < 2) return data.manualMode
        val current = resolve(data, now, connectedBt, dndSince, drive, places, events)
        val i = enabled.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
        val next = enabled[(i + direction).mod(enabled.size)]
        val automatic = resolve(data.copy(manualMode = ""), now, connectedBt, dndSince, drive, places, events)
        return if (next.id == automatic.id) "" else next.id
    }

    fun describe(mode: Mode, driveAndroidAuto: Boolean = true): String {
        if (mode.id == DRIVE_MODE_ID && driveAndroidAuto) {
            return if (mode.trigger == TriggerKind.BLUETOOTH && mode.btName.isNotBlank()) {
                "Android Auto or ${mode.btName}"
            } else "When Android Auto connects"
        }
        return when (mode.trigger) {
            TriggerKind.MANUAL -> "When you pick it"
            TriggerKind.BLUETOOTH -> if (mode.btName.isNotBlank()) "When ${mode.btName} connects" else "When your car connects"
            TriggerKind.TIME -> "${days(mode.days)}, ${clock(mode.startMin)} to ${clock(mode.endMin)}"
            TriggerKind.DND -> "When Do Not Disturb is on"
            TriggerKind.LOCATION -> if (mode.place == null) "Choose a place" else "At your saved place"
            TriggerKind.CALENDAR -> if (mode.eventMatch.isBlank()) "During calendar events"
            else "During events with “${mode.eventMatch.trim()}”"
        }
    }

    fun days(mask: Int): String {
        val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        return when (mask and 0b1111111) {
            0b1111111 -> "Every day"
            0b0011111 -> "Weekdays"
            0b1100000 -> "Weekends"
            0 -> "Never"
            else -> names.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString(", ")
        }
    }

    fun clock(minuteOfDay: Int): String {
        val h = minuteOfDay / 60
        val m = minuteOfDay % 60
        val h12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        return if (m == 0) "$h12 ${if (h < 12) "AM" else "PM"}" else "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
    }
}
