package dev.bags156.launcher.data

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A location reading reduced to what place matching needs. [elapsedNanos] is on the boot clock. */
internal data class PlaceFix(val latitude: Double, val longitude: Double, val accuracyMeters: Float, val elapsedNanos: Long)

internal enum class PlaceVerdict {
    /** Not newer than the reading already used. */
    IGNORED,
    /** Used, but too rough or too close to an edge to say whether you're at every place. */
    UNDECIDED,
    /** Settled every place: you're clearly at it or clearly away from it. */
    DECIDED,
}

/**
 * Decides which saved places you're at.
 *
 * A reading only changes the answer when it's clear: inside a place with an accuracy circle no
 * bigger than the place, or away from it by more than the place's margin. Rough readings and
 * readings near the edge keep the previous answer, so a match doesn't flicker while you stay put.
 * Old readings can confirm a match or end one, but never start one.
 */
internal class PlaceMatcher {
    var matches: Set<String> = emptySet()
        private set
    var lastFix: PlaceFix? = null
        private set

    /** Boot-clock time of the newest reading that kept or started a match. */
    private var confirmedNanos = 0L

    fun consider(fix: PlaceFix, places: Map<String, ModePlace>, nowNanos: Long): PlaceVerdict {
        val previous = lastFix
        if (previous != null && fix.elapsedNanos <= previous.elapsedNanos) return PlaceVerdict.IGNORED
        lastFix = fix
        return apply(fix, places, nowNanos)
    }

    /** The saved places changed: judge them again from the last reading. */
    fun refresh(places: Map<String, ModePlace>, nowNanos: Long) {
        matches = matches intersect places.keys
        val fix = lastFix ?: return
        apply(fix, places, nowNanos)
    }

    /** No reading has settled things for a while, so stop claiming a match. */
    fun expire() {
        matches = emptySet()
    }

    /** Location is off or no longer allowed. */
    fun forget() {
        matches = emptySet()
        lastFix = null
        confirmedNanos = 0L
    }

    /** Drops a match nothing has confirmed for [maxAgeNanos], such as overnight with the phone locked. */
    fun dropIfUnconfirmedFor(maxAgeNanos: Long, nowNanos: Long) {
        if (matches.isNotEmpty() && nowNanos - confirmedNanos > maxAgeNanos) matches = emptySet()
    }

    private fun apply(fix: PlaceFix, places: Map<String, ModePlace>, nowNanos: Long): PlaceVerdict {
        val fresh = nowNanos - fix.elapsedNanos <= MAX_START_AGE_NANOS
        var decided = true
        var confirmed = false
        val next = mutableSetOf<String>()
        for ((id, place) in places) {
            when (stateOf(fix, place)) {
                PlaceState.INSIDE -> if (fresh || id in matches) {
                    next += id
                    confirmed = true
                } else decided = false
                PlaceState.OUTSIDE -> Unit
                PlaceState.UNKNOWN -> {
                    decided = false
                    if (id in matches) next += id
                }
            }
        }
        matches = next
        if (confirmed) confirmedNanos = maxOf(confirmedNanos, fix.elapsedNanos)
        return if (decided) PlaceVerdict.DECIDED else PlaceVerdict.UNDECIDED
    }

    companion object {
        /** A reading older than this can't start a match. */
        const val MAX_START_AGE_NANOS = 5 * 60 * 1_000_000_000L

        internal enum class PlaceState { INSIDE, OUTSIDE, UNKNOWN }

        internal fun stateOf(fix: PlaceFix, place: ModePlace): PlaceState {
            val radius = place.radiusMeters.toDouble()
            val accuracy = fix.accuracyMeters.toDouble()
            val distance = distanceMeters(fix.latitude, fix.longitude, place.latitude, place.longitude)
            return when {
                distance <= radius && accuracy <= radius -> PlaceState.INSIDE
                // Even the nearest point of the reading's accuracy circle is past the margin.
                distance - min(accuracy, distance) > radius + marginOf(place) -> PlaceState.OUTSIDE
                else -> PlaceState.UNKNOWN
            }
        }

        /** The band just outside a place where readings neither start nor end a match. */
        internal fun marginOf(place: ModePlace): Double = place.radiusMeters * 0.25

        /** Great-circle distance; within a few meters of the ellipsoid at these distances. */
        internal fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val p1 = Math.toRadians(lat1)
            val p2 = Math.toRadians(lat2)
            val dp = p2 - p1
            val dl = Math.toRadians(lon2 - lon1)
            val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
            return 2 * EARTH_RADIUS_METERS * asin(sqrt(h.coerceIn(0.0, 1.0)))
        }

        private const val EARTH_RADIUS_METERS = 6_371_008.8
    }
}
