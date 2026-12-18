package dev.bags156.launcher.data

/** A calendar event happening now, as the calendar trigger sees it. Declined events never get here. */
data class EventNow(val title: String, val busy: Boolean, val allDay: Boolean)

/** Which "During events" modes the events happening now turn on. */
object EventMatch {
    fun matches(mode: Mode, events: List<EventNow>): Boolean {
        val match = mode.eventMatch.trim()
        return events.any { e ->
            !e.allDay && (!mode.eventBusyOnly || e.busy) && (match.isEmpty() || e.title.contains(match, ignoreCase = true))
        }
    }

    fun activeModes(data: LauncherData, events: List<EventNow>): Set<String> =
        data.modes.drop(1).filter { it.enabled && it.trigger == TriggerKind.CALENDAR && matches(it, events) }.map { it.id }.toSet()

    fun watching(data: LauncherData): Boolean = data.modes.drop(1).any { it.enabled && it.trigger == TriggerKind.CALENDAR }
}
