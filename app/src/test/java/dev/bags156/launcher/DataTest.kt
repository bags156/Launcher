package dev.bags156.launcher

import dev.bags156.launcher.data.ActionKind
import dev.bags156.launcher.data.AppsDisplay
import dev.bags156.launcher.data.Background
import dev.bags156.launcher.data.BackgroundKind
import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.BlockSize
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.Gesture
import dev.bags156.launcher.data.GestureAction
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.data.TriggerKind
import dev.bags156.launcher.data.defaultModes
import dev.bags156.launcher.data.launcherDataFromJson
import dev.bags156.launcher.data.toJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class DataTest {
    @Test fun roundTripKeepsEverything() {
        val modes = defaultModes().toMutableList()
        modes[0] = modes[0].copy(
            blocks = modes[0].blocks + Block(id = "f1", type = BlockType.APPS, size = BlockSize.HALF, title = "Games",
                apps = listOf("a/b#0", "c/d#0"), display = AppsDisplay.FOLDER),
            dock = listOf("x/y#0"),
            background = Background(BackgroundKind.PHOTO, "bg1.jpg", 60, 12),
        )
        val data = LauncherData(
            modes = modes,
            hidden = setOf("h/i#0"),
            renames = mapOf("a/b#0" to "Games!"),
            tags = mapOf("a/b#0" to setOf("fun", "coffee")),
            usage = mapOf("a/b#0" to 7),
        ).let { it.copy(settings = it.settings.copy(name = "Will", columns = 5, glassHint = true, keyboardOnOpen = true,
            gestures = it.settings.gestures + (Gesture.SWIPE_DOWN to GestureAction(ActionKind.DRAWER)))) }
        val back = launcherDataFromJson(JSONObject(data.toJson().toString()))
        assertEquals(data.settings, back.settings)
        assertEquals(data.modes, back.modes)
        assertEquals(data.hidden, back.hidden)
        assertEquals(data.renames, back.renames)
        assertEquals(data.tags, back.tags)
        assertEquals(data.usage, back.usage)
    }

    @Test fun oldOrPartialFilesStillLoad() {
        val back = launcherDataFromJson(JSONObject("""{"settings":{"name":"Will"}}"""))
        assertEquals("Will", back.settings.name)
        assertTrue(back.modes.isNotEmpty())
        assertEquals(TriggerKind.MANUAL, back.modes.first().trigger)
    }

    @Test fun olderFilesGetTheNewKeyboardDefault() {
        val old = launcherDataFromJson(JSONObject("""{"format":1,"settings":{"keyboardOnOpen":true}}"""))
        assertFalse(old.settings.keyboardOnOpen)
        val current = launcherDataFromJson(JSONObject("""{"format":2,"settings":{"keyboardOnOpen":true}}"""))
        assertTrue(current.settings.keyboardOnOpen)
    }

    @Test fun modeWindows() {
        val night = defaultModes().first { it.id == "night" }.copy(enabled = true)
        val mondayLate = LocalDateTime.of(2026, 12, 14, 23, 30)
        val tuesdayEarly = LocalDateTime.of(2026, 12, 15, 5, 59)
        val tuesdayMorning = LocalDateTime.of(2026, 12, 15, 6, 0)
        assertTrue(ModeResolver.inWindow(night, mondayLate))
        assertTrue(ModeResolver.inWindow(night, tuesdayEarly))
        assertFalse(ModeResolver.inWindow(night, tuesdayMorning))
        val work = defaultModes().first { it.id == "work" }.copy(enabled = true)
        assertTrue(ModeResolver.inWindow(work, LocalDateTime.of(2026, 12, 14, 10, 0)))
        assertFalse(ModeResolver.inWindow(work, LocalDateTime.of(2026, 12, 19, 10, 0))) // Saturday
    }

    @Test fun resolverOrder() {
        val modes = defaultModes().map {
            when (it.id) {
                "work" -> it.copy(enabled = true)
                "drive" -> it.copy(enabled = true, btAddress = "AA:BB:CC:DD:EE:FF", btName = "Car")
                else -> it
            }
        }
        val data = LauncherData(modes = modes)
        val weekdayMorning = LocalDateTime.of(2026, 12, 14, 10, 0)
        assertEquals("work", ModeResolver.resolve(data, weekdayMorning, emptySet()).id)
        assertEquals("drive", ModeResolver.resolve(data, weekdayMorning, setOf("aa:bb:cc:dd:ee:ff")).id)
        assertEquals("study", ModeResolver.resolve(data.copy(manualMode = "study"), weekdayMorning, setOf("AA:BB:CC:DD:EE:FF")).id)
        assertEquals("everyday", ModeResolver.resolve(data, LocalDateTime.of(2026, 12, 14, 20, 0), emptySet()).id)
        assertEquals("Weekdays, 9 AM to 5 PM", ModeResolver.describe(modes.first { it.id == "work" }))
    }
}
