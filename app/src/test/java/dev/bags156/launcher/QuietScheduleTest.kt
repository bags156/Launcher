package dev.bags156.launcher

import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.QuietSchedule
import dev.bags156.launcher.data.TriggerKind
import dev.bags156.launcher.data.defaultModes
import dev.bags156.launcher.data.launcherDataFromJson
import dev.bags156.launcher.data.toJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class QuietScheduleTest {
    // 22:30 to 06:30, weekdays only (Monday = bit 0)
    private val quiet = Mode(id = "quiet", name = "Quiet", trigger = TriggerKind.DND, quietHours = true,
        days = 0b0011111, startMin = 22 * 60 + 30, endMin = 6 * 60 + 30)

    // 2026-12-21 is a Monday
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m)

    @Test fun overnightQuietEndsTheNextMorning() {
        assertEquals(QuietSchedule.Change(at(21, 22, 30), true), QuietSchedule.next(quiet, at(21, 20)))
        assertEquals(QuietSchedule.Change(at(22, 6, 30), false), QuietSchedule.next(quiet, at(21, 23)))
        assertEquals(QuietSchedule.Change(at(21, 22, 30), true), QuietSchedule.last(quiet, at(22, 3)))
        // Friday night's quiet still ends Saturday morning, then nothing until Monday night
        assertEquals(QuietSchedule.Change(at(26, 6, 30), false), QuietSchedule.next(quiet, at(25, 23)))
        assertEquals(QuietSchedule.Change(at(28, 22, 30), true), QuietSchedule.next(quiet, at(26, 7)))
        // a start at exactly now counts as the last change, not the next
        assertEquals(true, QuietSchedule.last(quiet, at(21, 22, 30))?.on)
    }

    @Test fun daytimeQuietAndEmptySchedules() {
        val nap = quiet.copy(days = 0b1111111, startMin = 13 * 60, endMin = 14 * 60)
        assertEquals(QuietSchedule.Change(at(21, 14), false), QuietSchedule.next(nap, at(21, 13, 30)))
        assertNull(QuietSchedule.next(quiet.copy(days = 0), at(21, 12)))
        assertNull(QuietSchedule.next(quiet.copy(endMin = quiet.startMin), at(21, 12)))
        assertEquals("10:30 PM – 6:30 AM, weekdays", QuietSchedule.describe(quiet).replace(' ', ' '))
    }

    @Test fun onlyAnEnabledDoNotDisturbModeKeepsQuietHours() {
        val modes = defaultModes().map { if (it.trigger == TriggerKind.DND) it.copy(quietHours = true) else it }
        assertEquals("quiet", QuietSchedule.mode(LauncherData(modes = modes))?.id)
        assertNull(QuietSchedule.mode(LauncherData(modes = defaultModes())))
        assertNull(QuietSchedule.mode(LauncherData(modes = modes.map { it.copy(enabled = it.trigger != TriggerKind.DND) })))
    }

    @Test fun quietHoursSurviveBackupsAndOldFilesLoadWithout() {
        val data = LauncherData(modes = defaultModes().map { if (it.trigger == TriggerKind.DND) it.copy(quietHours = true, startMin = 1350, endMin = 390) else it })
        val back = launcherDataFromJson(JSONObject(data.toJson().toString()))
        val q = back.modes.first { it.trigger == TriggerKind.DND }
        assertTrue(q.quietHours)
        assertEquals(1350, q.startMin)
        val old = launcherDataFromJson(JSONObject(data.toJson().toString().replace("\"quietHours\":true", "\"x\":0")))
        assertEquals(false, old.modes.first { it.trigger == TriggerKind.DND }.quietHours)
    }
}
