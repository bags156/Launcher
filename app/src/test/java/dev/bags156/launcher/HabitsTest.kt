package dev.bags156.launcher

import dev.bags156.launcher.data.AppHabit
import dev.bags156.launcher.data.EventMatch
import dev.bags156.launcher.data.EventNow
import dev.bags156.launcher.data.FrequentRow
import dev.bags156.launcher.data.Habits
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.ModePlace
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.data.Settings
import dev.bags156.launcher.data.TriggerKind
import dev.bags156.launcher.data.launcherDataFromJson
import dev.bags156.launcher.data.toJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class HabitsTest {
    private val day = 24 * 3600_000L
    private val monday = LocalDateTime.of(2026, 12, 14, 9, 0)
    private fun ms(t: LocalDateTime) = t.toInstant(ZoneOffset.UTC).toEpochMilli()

    /** [times] launches at [hour] on each of the [days] days before [end], in [mode]. */
    private fun habit(hour: Int, times: Int, days: Int, end: LocalDateTime, mode: String = "everyday"): AppHabit {
        var h: AppHabit? = null
        for (d in days downTo 1) {
            val at = end.minusDays(d.toLong()).withHour(hour)
            repeat(times) { h = Habits.record(h, ms(at), at, mode) }
        }
        return h!!
    }

    @Test fun theHourDecidesBetweenMorningAndEveningApps() {
        val news = habit(hour = 9, times = 1, days = 10, end = monday)
        val games = habit(hour = 21, times = 3, days = 10, end = monday)
        val data = LauncherData(habits = mapOf("news" to news, "games" to games))
        val morning = monday
        val evening = monday.withHour(21)
        assertEquals(listOf("news", "games"), Habits.ranking(data, listOf("news", "games"), ms(morning), morning, "everyday"))
        assertEquals(listOf("games", "news"), Habits.ranking(data, listOf("news", "games"), ms(evening), evening, "everyday"))
    }

    @Test fun oldHabitsFade() {
        val now = monday
        val old = habit(hour = 9, times = 10, days = 10, end = now.minusDays(60))
        val recent = habit(hour = 9, times = 1, days = 5, end = now)
        val data = LauncherData(habits = mapOf("old" to old, "recent" to recent))
        assertEquals(listOf("recent", "old"), Habits.ranking(data, listOf("old", "recent"), ms(now), now, "everyday"))
    }

    @Test fun theModeLiftsAppsYouUseInIt() {
        val now = monday.withHour(14)
        val sheets = habit(hour = 14, times = 2, days = 8, end = now, mode = "work")
        val music = (1..8).fold(null as AppHabit?) { h, d ->
            val at = now.minusDays(d.toLong())
            val a = Habits.record(h, ms(at), at, "everyday")
            val b = Habits.record(a, ms(at), at, "everyday")
            Habits.record(b, ms(at), at, "work")
        }!!
        val data = LauncherData(habits = mapOf("sheets" to sheets, "music" to music))
        assertEquals("sheets", Habits.ranking(data, listOf("sheets", "music"), ms(now), now, "work").first())
        assertEquals("music", Habits.ranking(data, listOf("sheets", "music"), ms(now), now, "everyday").first())
    }

    @Test fun oldCountsStillRankBeforeAnyHabits() {
        val now = monday
        val data = LauncherData(usage = mapOf("a" to 3, "b" to 30), lastUsed = mapOf("a" to ms(now) - day))
        assertEquals(listOf("b", "a"), Habits.ranking(data, listOf("a", "b"), ms(now), now, ""))
        // A first launch after updating builds on the old count instead of starting from one.
        val seeded = Habits.record(Habits.seed(30, ms(now) - day, ms(now)), ms(now), now, "everyday")
        assertTrue(seeded.score > 20)
    }

    @Test fun habitsSurviveBackupAndFadedOnesAreDropped() {
        val now = LocalDateTime.now()
        val kept = habit(hour = 8, times = 2, days = 3, end = now, mode = "work")
        val faded = AppHabit(score = 1.0, updated = System.currentTimeMillis() - 400 * day)
        val back = launcherDataFromJson(JSONObject(LauncherData(habits = mapOf("kept" to kept, "faded" to faded)).toJson().toString()))
        assertEquals(setOf("kept"), back.habits.keys)
        val restored = back.habits.getValue("kept")
        assertEquals(kept.score, restored.score, 0.001)
        assertEquals(kept.hours.size, restored.hours.size)
        assertEquals(kept.modes.getValue("work"), restored.modes.getValue("work"), 0.001)
    }

    @Test fun morePagesContinueTheRanking() {
        val ranking = listOf("a", "b", "c", "d", "e", "f", "g", "h")
        assertEquals(listOf(listOf("c", "d", "f"), listOf("g", "h")), FrequentRow.morePages(listOf("a", "b", "e"), ranking, 3, 2))
        assertEquals(listOf(listOf("c")), FrequentRow.morePages(listOf("a", "b"), listOf("a", "b", "c"), 5, 2))
        assertTrue(FrequentRow.morePages(listOf("a"), listOf("a"), 5, 2).isEmpty())
    }

    @Test fun calendarModesFollowTheirFilters() {
        val meeting = Mode(id = "meet", name = "Meeting", trigger = TriggerKind.CALENDAR)
        val client = Mode(id = "client", name = "Client", trigger = TriggerKind.CALENDAR, eventMatch = "client", eventBusyOnly = false)
        val data = LauncherData(modes = listOf(Mode(id = "everyday", name = "Everyday"), meeting, client))
        val busy = EventNow("Team sync", busy = true, allDay = false)
        val free = EventNow("Client lunch", busy = false, allDay = false)
        val allDay = EventNow("Client offsite", busy = true, allDay = true)
        assertEquals(setOf("meet"), EventMatch.activeModes(data, listOf(busy)))
        assertEquals(setOf("client"), EventMatch.activeModes(data, listOf(free)))
        assertTrue(EventMatch.activeModes(data, listOf(allDay)).isEmpty())
        assertTrue(EventMatch.watching(data))
        assertTrue(!EventMatch.watching(data.copy(modes = data.modes.map { it.copy(enabled = it.id == "everyday") })))
        assertEquals("During calendar events", ModeResolver.describe(meeting))
        assertEquals("During events with \u201cclient\u201d", ModeResolver.describe(client))
    }

    @Test fun anEventWinsOverAPlaceAndASchedule() {
        val everyday = Mode(id = "everyday", name = "Everyday")
        val work = Mode(id = "work", name = "Workday", trigger = TriggerKind.LOCATION, place = ModePlace(10.0, 20.0))
        val scheduled = Mode(id = "morning", name = "Morning", trigger = TriggerKind.TIME, startMin = 0, endMin = 23 * 60)
        val meeting = Mode(id = "meet", name = "Meeting", trigger = TriggerKind.CALENDAR)
        val data = LauncherData(modes = listOf(everyday, scheduled, work, meeting))
        val now = monday.withHour(10)
        assertEquals("meet", ModeResolver.resolve(data, now, emptySet(), places = setOf("work"), events = setOf("meet")).id)
        assertEquals("work", ModeResolver.resolve(data, now, emptySet(), places = setOf("work")).id)
        assertEquals("morning", ModeResolver.resolve(data, now, emptySet()).id)
    }

    @Test fun newSettingsAndModeFieldsSurviveBackup() {
        val mode = Mode(id = "m", name = "M", trigger = TriggerKind.CALENDAR, eventMatch = "Client", eventBusyOnly = false, pauseDistracting = true)
        val data = LauncherData(
            settings = Settings(pauseApps = setOf("yt/Main#0"), missedCard = false),
            modes = listOf(Mode(id = "everyday", name = "Everyday"), mode),
        )
        val back = launcherDataFromJson(JSONObject(data.toJson().toString()))
        assertEquals(data.settings.pauseApps, back.settings.pauseApps)
        assertEquals(false, back.settings.missedCard)
        assertEquals(mode, back.mode("m"))
        // Older files: no pauses, the card on, calendar modes match every busy event.
        val old = data.toJson()
        old.getJSONObject("settings").apply { remove("pauseApps"); remove("missedCard") }
        old.getJSONArray("modes").getJSONObject(1).apply { remove("eventMatch"); remove("eventBusyOnly"); remove("pauseDistracting") }
        val oldBack = launcherDataFromJson(old)
        assertTrue(oldBack.settings.pauseApps.isEmpty())
        assertTrue(oldBack.settings.missedCard)
        val m = oldBack.mode("m")!!
        assertEquals("", m.eventMatch)
        assertTrue(m.eventBusyOnly)
        assertTrue(!m.pauseDistracting)
    }
}
