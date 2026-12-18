package dev.bags156.launcher

import dev.bags156.launcher.data.ModePlace
import dev.bags156.launcher.data.PlaceFix
import dev.bags156.launcher.data.PlaceMatcher
import dev.bags156.launcher.data.PlaceVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceMatcherTest {
    private val office = ModePlace(10.25, -20.5, 200)
    private val places = mapOf("work" to office)
    private val second = 1_000_000_000L
    private val minute = 60 * second

    /** A reading [north] meters north of the office, taken at [at]. */
    private fun fix(north: Double, accuracy: Float, at: Long) =
        PlaceFix(office.latitude + north / 111_195.0, office.longitude, accuracy, at)

    @Test fun distanceIsAccurateAtPlaceScale() {
        val d = PlaceMatcher.distanceMeters(10.25, -20.5, 10.25 + 200 / 111_195.0, -20.5)
        assertEquals(200.0, d, 1.0)
    }

    @Test fun roughOrEdgeReadingsKeepTheMatch() {
        val m = PlaceMatcher()
        assertEquals(PlaceVerdict.DECIDED, m.consider(fix(20.0, 15f, 10 * minute), places, 10 * minute))
        assertEquals(setOf("work"), m.matches)
        // A Wi-Fi reading rougher than the place, and one in the margin just outside it.
        assertEquals(PlaceVerdict.UNDECIDED, m.consider(fix(60.0, 900f, 10 * minute + 15 * second), places, 10 * minute + 15 * second))
        assertEquals(PlaceVerdict.UNDECIDED, m.consider(fix(230.0, 10f, 10 * minute + 30 * second), places, 10 * minute + 30 * second))
        assertEquals(setOf("work"), m.matches)
        // Clearly away ends it, and the margin doesn't start it again.
        assertEquals(PlaceVerdict.DECIDED, m.consider(fix(400.0, 20f, 11 * minute), places, 11 * minute))
        assertTrue(m.matches.isEmpty())
        m.consider(fix(230.0, 10f, 11 * minute + 15 * second), places, 11 * minute + 15 * second)
        assertTrue(m.matches.isEmpty())
    }

    @Test fun farReadingsEndTheMatchEvenWhenRough() {
        val m = PlaceMatcher()
        m.consider(fix(0.0, 10f, minute), places, minute)
        assertEquals(PlaceVerdict.DECIDED, m.consider(fix(5_000.0, 1_500f, 2 * minute), places, 2 * minute))
        assertTrue(m.matches.isEmpty())
    }

    @Test fun olderReadingsAreIgnoredAndCantStartAMatch() {
        val m = PlaceMatcher()
        m.consider(fix(500.0, 10f, 20 * minute), places, 20 * minute)
        assertEquals(PlaceVerdict.IGNORED, m.consider(fix(0.0, 10f, 19 * minute), places, 20 * minute))
        assertTrue(m.matches.isEmpty())
        // Newer than the last reading but ten minutes old when Home opens: not enough to switch.
        val now = 32 * minute
        assertEquals(PlaceVerdict.UNDECIDED, m.consider(fix(0.0, 10f, 22 * minute), places, now))
        assertTrue(m.matches.isEmpty())
        assertEquals(PlaceVerdict.DECIDED, m.consider(fix(0.0, 10f, now), places, now))
        assertEquals(setOf("work"), m.matches)
    }

    @Test fun oldReadingsCanEndOrConfirmAMatch() {
        val m = PlaceMatcher()
        m.consider(fix(0.0, 10f, minute), places, minute)
        // Opening Home an hour later: a newer cached reading from the drive home ends Workday.
        assertEquals(PlaceVerdict.DECIDED, m.consider(fix(3_000.0, 30f, 20 * minute), places, 60 * minute))
        assertTrue(m.matches.isEmpty())

        val stayed = PlaceMatcher()
        stayed.consider(fix(0.0, 10f, minute), places, minute)
        stayed.consider(fix(10.0, 12f, 20 * minute), places, 60 * minute)
        assertEquals(setOf("work"), stayed.matches)
    }

    @Test fun unconfirmedMatchesEndAfterTheRetentionWindow() {
        val m = PlaceMatcher()
        m.consider(fix(0.0, 10f, minute), places, minute)
        m.dropIfUnconfirmedFor(8 * 60 * minute, 4 * 60 * minute)
        assertEquals(setOf("work"), m.matches)
        m.dropIfUnconfirmedFor(8 * 60 * minute, 10 * 60 * minute)
        assertTrue(m.matches.isEmpty())
    }

    @Test fun changedPlacesAreJudgedAgainFromTheLastReading() {
        val m = PlaceMatcher()
        m.consider(fix(150.0, 10f, minute), places, minute)
        assertEquals(setOf("work"), m.matches)
        m.refresh(mapOf("work" to office.copy(radiusMeters = 100)), minute + second)
        assertTrue(m.matches.isEmpty())
        // A place saved where you are now matches straight away.
        m.refresh(mapOf("gym" to ModePlace(office.latitude + 150 / 111_195.0, office.longitude, 100)), minute + 2 * second)
        assertEquals(setOf("gym"), m.matches)
        m.refresh(emptyMap(), minute + 3 * second)
        assertTrue(m.matches.isEmpty())
    }

    @Test fun forgettingClearsTheReadingToo() {
        val m = PlaceMatcher()
        m.consider(fix(0.0, 10f, minute), places, minute)
        m.forget()
        assertTrue(m.matches.isEmpty())
        m.refresh(places, minute + second)
        assertTrue(m.matches.isEmpty())
    }
}
