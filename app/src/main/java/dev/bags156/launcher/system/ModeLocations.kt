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
import dev.bags156.launcher.data.Store
import dev.bags156.launcher.data.TriggerKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Resolves saved places from foreground location fixes. Live fixes are kept only in memory. */
internal class ModeLocations(private val context: Context, private val store: Store, scope: CoroutineScope) {
    private val manager by lazy { context.getSystemService(LocationManager::class.java) }
    private var current: Location? = null
    private val _inside = MutableStateFlow<Set<String>>(emptySet())
    val inside = _inside.asStateFlow()

    init {
        scope.launch {
            store.state.map { it.savedPlaces() }.distinctUntilChanged().collect { publishMatches(it) }
        }
    }

    private fun LauncherData.savedPlaces(): Map<String, ModePlace> = buildMap {
        for (mode in modes.drop(1)) {
            val place = mode.place
            if (mode.enabled && mode.trigger == TriggerKind.LOCATION && place != null) put(mode.id, place)
        }
    }

    private fun publishMatches(places: Map<String, ModePlace> = store.data.savedPlaces()) {
        val location = current
        if (location == null || places.isEmpty()) {
            _inside.value = emptySet()
            return
        }
        val distance = FloatArray(1)
        _inside.value = places.filterValues { place ->
            if (location.accuracy > place.radiusMeters) return@filterValues false
            Location.distanceBetween(location.latitude, location.longitude, place.latitude, place.longitude, distance)
            distance[0] <= place.radiusMeters
        }.keys
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(): Boolean = manager?.isLocationEnabled == true

    @SuppressLint("MissingPermission") // Check before reading the system cache.
    fun prepareForHome() {
        val places = store.data.savedPlaces()
        if (places.isEmpty() || !hasPermission() || !isLocationEnabled()) {
            current = null
        } else {
            manager?.let { locationManager ->
                for (provider in locationManager.modeProviders()) {
                    val fix = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
                    if (fix != null && fix.isRecent(capture = false) && fix.isBetterThan(current)) current = fix
                }
            }
        }
        publishMatches(places)
    }

    suspend fun watch() {
        store.state.map { it.savedPlaces().isNotEmpty() }.distinctUntilChanged().collectLatest { enabled ->
            if (!enabled || !hasPermission()) {
                current = null
                publishMatches()
                return@collectLatest
            }
            // Keep the last match when the lifecycle stops this collection. On return, let a
            // fresh fix replace it, or expire it if the device can't get a reading.
            fixes(capture = false).onStart { emit(current) }.collectLatest { fix ->
                current = fix
                publishMatches()
                if (fix != null) {
                    delay(MATCH_GRACE_MS)
                    current = null
                    publishMatches()
                }
            }
        }
    }

    suspend fun capture(): ModePlace? = withTimeoutOrNull(20_000L) {
        fixes(capture = true).filterNotNull().firstOrNull { it.accuracy <= 80f }?.let {
            ModePlace(it.latitude, it.longitude)
        }
    }

    @SuppressLint("MissingPermission") // The check is shared with the mode editor.
    private fun fixes(capture: Boolean) = callbackFlow<Location?> {
        val locationManager = manager
        if (locationManager == null || !hasPermission()) {
            close()
            return@callbackFlow
        }
        val providers = locationManager.modeProviders()
        val interval = if (capture) 1_000L else 15_000L
        val request = LocationRequestCompat.Builder(interval)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build()
        val executor = ContextCompat.getMainExecutor(context)
        var best = if (capture) null else current
        fun accept(fix: Location) {
            if (!hasPermission() || !locationManager.isLocationEnabled) return
            if (fix.isRecent(capture) && fix.isBetterThan(best)) {
                best = fix
                trySend(fix)
            }
        }
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) = accept(location)

            override fun onProviderDisabled(provider: String) {
                if (!locationManager.isLocationEnabled || providers.none(locationManager::isProviderEnabled)) {
                    best = null
                    trySend(null)
                }
            }
        }
        var registered = false
        for (provider in providers) {
            runCatching {
                LocationManagerCompat.requestLocationUpdates(locationManager, provider, request, executor, listener)
            }.onSuccess {
                registered = true
                runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()?.let(::accept)
            }
        }
        if (!registered) close()
        awaitClose { LocationManagerCompat.removeUpdates(locationManager, listener) }
    }

    private fun LocationManager.modeProviders(): List<String> {
        val fused = if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null
        val available = allProviders
        return listOfNotNull(
            fused,
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER.takeUnless { fused != null && fused in available },
        ).filter { it in available }
    }

    private fun Location.isRecent(capture: Boolean): Boolean {
        val maxAge = if (capture) 5_000_000_000L else 30_000_000_000L
        return hasAccuracy() && SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos in 0..maxAge
    }

    private fun Location.isBetterThan(previous: Location?): Boolean {
        if (previous == null) return true
        val newerBy = elapsedRealtimeNanos - previous.elapsedRealtimeNanos
        return newerBy >= 0 && (accuracy <= previous.accuracy || newerBy >= PREFER_ACCURACY_NANOS)
    }

    private companion object {
        const val MATCH_GRACE_MS = 30_000L
        const val PREFER_ACCURACY_NANOS = 15_000_000_000L
    }
}
