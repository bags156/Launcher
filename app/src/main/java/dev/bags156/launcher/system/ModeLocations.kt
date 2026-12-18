package dev.bags156.launcher.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.ModePlace
import dev.bags156.launcher.data.PlaceFix
import dev.bags156.launcher.data.PlaceMatcher
import dev.bags156.launcher.data.PlaceVerdict
import dev.bags156.launcher.data.Store
import dev.bags156.launcher.data.TriggerKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Resolves saved places from location readings taken while Home is visible. Readings are kept
 * only in memory.
 *
 * Watching starts with the low-power fused provider (Wi-Fi and cell). It switches to satellites
 * only when those readings can't settle whether you're at a place, or when a place is small.
 */
internal class ModeLocations(private val context: Context, private val store: Store, scope: CoroutineScope) {
    private val manager by lazy { context.getSystemService(LocationManager::class.java) }
    private val matcher = PlaceMatcher()
    private val _inside = MutableStateFlow<Set<String>>(emptySet())
    val inside = _inside.asStateFlow()

    init {
        scope.launch {
            store.state.map { it.savedPlaces() }.distinctUntilChanged().collect { places ->
                matcher.refresh(places, nowNanos())
                publish()
            }
        }
    }

    private fun LauncherData.savedPlaces(): Map<String, ModePlace> = buildMap {
        for (mode in modes.drop(1)) {
            val place = mode.place
            if (mode.enabled && mode.trigger == TriggerKind.LOCATION && place != null) put(mode.id, place)
        }
    }

    private fun publish() {
        _inside.value = matcher.matches
    }

    private fun consider(location: Location, places: Map<String, ModePlace> = store.data.savedPlaces()): PlaceVerdict {
        if (!location.hasAccuracy()) return PlaceVerdict.IGNORED
        val fix = PlaceFix(location.latitude, location.longitude, location.accuracy, location.elapsedRealtimeNanos)
        val verdict = matcher.consider(fix, places, nowNanos())
        if (verdict != PlaceVerdict.IGNORED) publish()
        return verdict
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(): Boolean = manager?.isLocationEnabled == true

    /**
     * Before Home draws: keep the last match, so Home opens in the right mode after unlock, but
     * first apply any newer reading the system took while Home was hidden. Navigation on the way
     * out of a place usually leaves one, which ends the match before Home appears.
     */
    @SuppressLint("MissingPermission") // Checked first.
    fun prepareForHome() {
        val places = store.data.savedPlaces()
        if (places.isEmpty() || !hasPermission() || !isLocationEnabled()) {
            matcher.forget()
        } else {
            matcher.dropIfUnconfirmedFor(RETAIN_MAX_NANOS, nowNanos())
            manager?.let { locationManager ->
                locationManager.allProviders
                    .mapNotNull { runCatching { locationManager.getLastKnownLocation(it) }.getOrNull() }
                    .sortedBy { it.elapsedRealtimeNanos }
                    .forEach { consider(it, places) }
            }
        }
        publish()
    }

    /** Runs while Home is visible. */
    suspend fun watch() {
        store.state.map { data ->
            val places = data.savedPlaces()
            places.isNotEmpty() to places.values.any { it.radiusMeters <= PRECISE_RADIUS_METERS }
        }.distinctUntilChanged().collectLatest { (enabled, smallPlace) ->
            if (!enabled || !hasPermission()) {
                matcher.forget()
                publish()
                return@collectLatest
            }
            val precise = MutableStateFlow(smallPlace)
            var settledAt = SystemClock.elapsedRealtime()
            coroutineScope {
                launch {
                    precise.collectLatest { high ->
                        fixes(if (high) Accuracy.PRECISE else Accuracy.LIGHT).collect { fix ->
                            if (fix == null) {
                                matcher.forget()
                                publish()
                                settledAt = SystemClock.elapsedRealtime()
                            } else if (consider(fix) == PlaceVerdict.DECIDED) {
                                settledAt = SystemClock.elapsedRealtime()
                            }
                        }
                    }
                }
                while (true) {
                    delay(TICK_MS)
                    val waited = SystemClock.elapsedRealtime() - settledAt
                    // Stays precise for the rest of this visit, so satellites don't cycle on and off.
                    if (waited >= ESCALATE_AFTER_MS) precise.value = true
                    if (waited >= EXPIRE_AFTER_MS && matcher.matches.isNotEmpty()) {
                        matcher.expire()
                        publish()
                    }
                }
            }
        }
    }

    suspend fun capture(): ModePlace? {
        val fix = withTimeoutOrNull(20_000L) {
            fixes(Accuracy.CAPTURE).filterNotNull().firstOrNull {
                it.accuracy <= 80f && nowNanos() - it.elapsedRealtimeNanos in 0..CAPTURE_MAX_AGE_NANOS
            }
        } ?: return null
        consider(fix)
        return ModePlace(fix.latitude, fix.longitude)
    }

    private enum class Accuracy { LIGHT, PRECISE, CAPTURE }

    /** Location readings, or null when location turns off. */
    @SuppressLint("MissingPermission") // The check is shared with the mode editor.
    private fun fixes(accuracy: Accuracy) = callbackFlow<Location?> {
        val locationManager = manager
        if (locationManager == null || !hasPermission()) {
            close()
            return@callbackFlow
        }
        val providers = locationManager.providersFor(accuracy)
        val request = LocationRequestCompat.Builder(if (accuracy == Accuracy.CAPTURE) 1_000L else 15_000L)
            .setQuality(
                if (accuracy == Accuracy.LIGHT) LocationRequestCompat.QUALITY_BALANCED_POWER_ACCURACY
                else LocationRequestCompat.QUALITY_HIGH_ACCURACY
            )
            .build()
        val executor = ContextCompat.getMainExecutor(context)
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) {
                if (hasPermission() && locationManager.isLocationEnabled && location.hasAccuracy()) trySend(location)
            }

            override fun onProviderDisabled(provider: String) {
                if (!locationManager.isLocationEnabled || providers.none(locationManager::isProviderEnabled)) trySend(null)
            }
        }
        var registered = false
        for (provider in providers) {
            runCatching {
                LocationManagerCompat.requestLocationUpdates(locationManager, provider, request, executor, listener)
            }.onSuccess {
                registered = true
                runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()?.let(listener::onLocationChanged)
            }
        }
        if (!registered) close()
        awaitClose { LocationManagerCompat.removeUpdates(locationManager, listener) }
    }

    private fun LocationManager.providersFor(accuracy: Accuracy): List<String> {
        val available = allProviders
        val gps = LocationManager.GPS_PROVIDER
        val network = LocationManager.NETWORK_PROVIDER
        val fused = if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER.takeIf { it in available } else null
        val wanted = when {
            // Fused alone, at balanced power, uses Wi-Fi and cell and leaves satellites off.
            accuracy == Accuracy.LIGHT && fused != null -> listOf(fused)
            accuracy == Accuracy.LIGHT -> if (network in available) listOf(network) else listOf(gps)
            fused != null -> listOf(fused, gps)
            else -> listOf(gps, network)
        }
        return wanted.filter { it in available }
    }

    private fun nowNanos() = SystemClock.elapsedRealtimeNanos()

    private companion object {
        /** Places this small start with satellites, since Wi-Fi readings are often rougher. */
        const val PRECISE_RADIUS_METERS = 100
        const val TICK_MS = 2_000L
        /** Low-power readings that can't settle things for this long bring in satellites. */
        const val ESCALATE_AFTER_MS = 8_000L
        /** A match no reading has settled for this long, while Home is visible, ends. */
        const val EXPIRE_AFTER_MS = 60_000L
        /** A match nothing has confirmed for this long ends when Home next opens. */
        const val RETAIN_MAX_NANOS = 8 * 60 * 60 * 1_000_000_000L
        const val CAPTURE_MAX_AGE_NANOS = 5_000_000_000L
    }
}
