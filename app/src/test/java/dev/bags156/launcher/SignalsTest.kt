package dev.bags156.launcher

import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.Signal
import dev.bags156.launcher.data.SignalState
import dev.bags156.launcher.data.Signals
import dev.bags156.launcher.data.blockFromJson
import dev.bags156.launcher.data.drawnBesideClock
import dev.bags156.launcher.data.signalsBesideClock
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

    @Test fun whatNeedsYouComesFirstThenTheUsualOrder() {
        val mug = Signal(ember, "mug", "Mug", "135°F", state = SignalState.BUSY)
        val readiness = Signal(oura, "readiness", "Readiness", "84", state = SignalState.OK)
        val locked = Signal(car, "car", "Car", "Locked", state = SignalState.OK)
        assertEquals(listOf("car", "readiness", "mug"), Signals.ordered(listOf(mug, readiness, locked), Signals.SOURCES).map { it.id })
        val alert = Signal(ember, "mug", "Mug", "Empty", state = SignalState.ATTENTION)
        assertEquals(listOf("mug", "car", "readiness"), Signals.ordered(listOf(readiness, alert, locked), Signals.SOURCES).map { it.id })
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

    @Test fun ringsSitBesideTheClockByDefaultAndOnlyWhenThereIsOne() {
        // 0.6.0 files have no setting yet: their Your apps block moves beside the clock.
        val saved = Block(id = "s", type = BlockType.SIGNALS).toJson().apply { remove("besideClock") }
        assertTrue(blockFromJson(saved).besideClock)
        val cards = Block(id = "s", type = BlockType.SIGNALS, besideClock = false)
        assertFalse(blockFromJson(JSONObject(cards.toJson().toString())).besideClock)

        val clock = Block(id = "c", type = BlockType.CLOCK)
        val rings = Block(id = "s", type = BlockType.SIGNALS)
        val withClock = Mode(id = "everyday", name = "Everyday", blocks = listOf(clock, rings))
        assertTrue(withClock.signalsBesideClock())
        assertTrue(rings.drawnBesideClock(withClock))
        // No clock: the block shows as cards in its own spot.
        val noClock = Mode(id = "bare", name = "Bare", blocks = listOf(rings))
        assertFalse(noClock.signalsBesideClock())
        assertFalse(rings.drawnBesideClock(noClock))
        // Set to cards: nothing beside the clock.
        val asCards = withClock.copy(blocks = listOf(clock, cards))
        assertFalse(asCards.signalsBesideClock())
        assertFalse(cards.drawnBesideClock(asCards))
        assertFalse(clock.drawnBesideClock(withClock))
    }
}
