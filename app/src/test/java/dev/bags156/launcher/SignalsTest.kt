package dev.bags156.launcher

import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.Signal
import dev.bags156.launcher.data.SignalState
import dev.bags156.launcher.data.Signals
import dev.bags156.launcher.data.launcherDataFromJson
import dev.bags156.launcher.data.toJson
import dev.bags156.launcher.data.withSignalsBlock
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalsTest {
    private val car = "io.github.bags156.hyundailock"
    private val oura = "io.github.bags156.oura"
    private val ember = "io.github.bags156.embermug"

    @Test fun rowsBecomeSignalsAndBadRowsAreSkipped() {
        val row = mapOf<String, Any?>(
            "id" to "car", "title" to "Car", "value" to "Unlocked", "detail" to "Auto-lock in 2 min",
            "state" to "attention", "progress" to null, "action" to "Lock", "updated" to 1234L,
        )
        val s = Signals.fromRow(car) { row[it] }!!
        assertEquals("Car", s.title)
        assertEquals(SignalState.ATTENTION, s.state)
        assertEquals("Lock", s.action)
        assertNull(s.progress)
        assertEquals(1234L, s.updated)
        // Missing value: skipped. Odd progress and unknown state: clamped and idle.
        assertNull(Signals.fromRow(car) { (row - "value")[it] })
        val odd = Signals.fromRow(oura) { mapOf("id" to "r", "title" to "Readiness", "value" to "84", "progress" to 1.7, "state" to "weird")[it] }!!
        assertEquals(1f, odd.progress)
        assertEquals(SignalState.IDLE, odd.state)
        // An app from before a column existed still works.
        val minimal = Signals.fromRow(ember) { mapOf("id" to "mug", "title" to "Mug", "value" to "135°F")[it] }!!
        assertNull(minimal.action)
        assertNull(minimal.detail)
    }

    @Test fun theWeatherMakesRoomForTheMug() {
        fun sig(pkg: String, id: String) = Signal(pkg = pkg, id = id, title = id, value = "1")
        val oura = sig("io.github.bags156.oura", "readiness")
        val car = sig("io.github.bags156.hyundailock", "car")
        val weather = sig("io.github.bags156.hyundailock", "weather")
        val mug = sig("io.github.bags156.embermug", "mug")
        // mug connected: no weather, and the mug takes its place at the end
        assertEquals(listOf("readiness", "car", "mug"), Signals.ordered(listOf(mug, car, weather, oura), Signals.SOURCES).map { it.id })
        // mug gone: the weather is back
        assertEquals(listOf("readiness", "car", "weather"), Signals.ordered(listOf(car, weather, oura), Signals.SOURCES).map { it.id })
    }

    @Test fun aRowCanOpenYourWeatherApp() {
        val apps = listOf(
            "com.android.chrome" to "Chrome",
            "com.coloros.weather2" to "Weather",
            "com.accuweather.android" to "AccuWeather",
            "io.github.bags156.hyundailock" to "Hyundai Lock",
        )
        // the weather app whose widget is on your home screen wins
        assertEquals("com.accuweather.android", Signals.opener("weather", apps, listOf("com.accuweather.android")))
        // otherwise the one called Weather
        assertEquals("com.coloros.weather2", Signals.opener("weather", apps))
        // a package opens if installed; anything else falls back to the sharing app (null)
        assertEquals("com.android.chrome", Signals.opener("com.android.chrome", apps))
        assertNull(Signals.opener("com.missing.app", apps))
        assertNull(Signals.opener("music", apps))
        assertNull(Signals.opener(null, apps))
        assertNull(Signals.opener("weather", apps.take(1)))
        // read from the row
        val row = mapOf("id" to "weather", "title" to "Weather", "value" to "45°", "opens" to "weather")
        assertEquals("weather", Signals.fromRow("p", { row[it] })?.opens)
    }

    @Test fun valuesKeepTheirPlace() {
        val mug = Signal(ember, "mug", "Mug", "135°F", state = SignalState.BUSY)
        val readiness = Signal(oura, "readiness", "Readiness", "84", state = SignalState.OK)
        val steps = Signal(oura, "steps", "Steps", "6,240", state = SignalState.OK)
        val locked = Signal(car, "car", "Car", "Locked", state = SignalState.OK)
        assertEquals(listOf("readiness", "steps", "car", "mug"), Signals.ordered(listOf(mug, readiness, locked, steps), Signals.SOURCES).map { it.id })
        // Something needing you doesn't jump ahead: it turns red where it is.
        val unlocked = Signal(car, "car", "Car", "Unlocked", state = SignalState.ATTENTION)
        assertEquals(listOf("readiness", "steps", "car", "mug"), Signals.ordered(listOf(unlocked, mug, readiness, steps), Signals.SOURCES).map { it.id })
    }

    @Test fun onlyStandInsAreDrawnSofter() {
        assertTrue(Signals.isPlaceholder("—"))
        assertTrue(Signals.isPlaceholder("…"))
        assertTrue(Signals.isPlaceholder(""))
        assertFalse(Signals.isPlaceholder("37°C"))
        assertFalse(Signals.isPlaceholder("Locked"))
        assertFalse(Signals.isPlaceholder("1,520"))
    }

    @Test fun theStripIsOneLineUpToSeven() {
        assertEquals(emptyList<Int>(), Signals.stripLines(0))
        assertEquals(listOf(1), Signals.stripLines(1))
        assertEquals(listOf(5), Signals.stripLines(5))
        assertEquals(listOf(6), Signals.stripLines(6))
        assertEquals(listOf(7), Signals.stripLines(7))
        assertEquals(listOf(4, 4), Signals.stripLines(8))
        (1..12).forEach { n -> assertEquals(n, Signals.stripLines(n).sum()) }
    }

    @Test fun captionIsOptionalAndShort() {
        val row = mapOf<String, Any?>("id" to "car", "title" to "Car", "value" to "Locked", "caption" to "  4h ago  ")
        assertEquals("4h ago", Signals.fromRow(car) { row[it] }!!.caption)
        assertEquals(null, Signals.fromRow(car) { (row - "caption")[it] }!!.caption)
        val long = row + ("caption" to "a caption far too long")
        assertEquals(14, Signals.fromRow(car) { long[it] }!!.caption!!.length)
    }

    @Test fun theBlockGoesUnderTheClockOnceAndThenStaysWhereYouPutIt() {
        val clock = Block(id = "c", type = BlockType.CLOCK)
        val note = Block(id = "n", type = BlockType.NOTE)
        val modes = listOf(
            Mode(id = "everyday", name = "Everyday", blocks = listOf(clock, note)),
            Mode(id = "quiet", name = "Quiet", minimal = true, blocks = listOf(clock)),
            Mode(id = "drive", name = "Drive", blocks = listOf(clock)),
            Mode(id = "bare", name = "Bare", blocks = listOf(note)),
        )
        val placed = withSignalsBlock(modes)
        assertEquals(listOf(BlockType.CLOCK, BlockType.SIGNALS, BlockType.NOTE), placed[0].blocks.map { it.type })
        assertTrue(placed.drop(1).all { m -> m.blocks.none { it.type == BlockType.SIGNALS } })
        // Loading an older file places it once; after you remove it, it stays removed.
        val old = LauncherData(modes = modes).toJson().apply { remove("signalsBlockAdded") }
        val loaded = launcherDataFromJson(old)
        assertTrue(loaded.signalsBlockAdded)
        assertEquals(BlockType.SIGNALS, loaded.modes[0].blocks[1].type)
        val removed = loaded.copy(modes = loaded.modes.map { m -> m.copy(blocks = m.blocks.filterNot { it.type == BlockType.SIGNALS }) })
        val again = launcherDataFromJson(JSONObject(removed.toJson().toString()))
        assertTrue(again.modes[0].blocks.none { it.type == BlockType.SIGNALS })
    }
}
