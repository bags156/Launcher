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
import dev.bags156.launcher.data.ModePlace
import dev.bags156.launcher.data.Store
import dev.bags156.launcher.data.TriggerKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull

/** Resolves saved places from foreground location fixes. Live fixes are kept only in memory. */
internal class ModeLocations(private val context: Context, store: Store, scope: CoroutineScope) {
    private val manager by lazy { context.getSystemService(LocationManager::class.java) }
    private val current = MutableStateFlow<Location?>(null)
    val inside = combine(store.state, current) { data, location ->
        if (location == null) return@combine emptySet()
        val distance = FloatArray(1)
        data.modes.drop(1).mapNotNullTo(mutableSetOf()) { mode ->
            val place = mode.place ?: return@mapNotNullTo null
            if (!mode.enabled || mode.trigger != TriggerKind.LOCATION || location.accuracy > place.radiusMeters) {
                return@mapNotNullTo null
            }
            Location.distanceBetween(location.latitude, location.longitude, place.latitude, place.longitude, distance)
            mode.id.takeIf { distance[0] <= place.radiusMeters }
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(): Boolean = manager?.isLocationEnabled == true

    suspend fun watch() {
        try {
            fixes(capture = false).collect { fix -> current.value = fix }
        } finally {
            current.value = null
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
        val fused = if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null
        val available = locationManager.allProviders
        val providers = listOfNotNull(
            fused,
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER.takeUnless { fused != null && fused in available },
        ).filter { it in available }
        val interval = if (capture) 1_000L else 15_000L
        val request = LocationRequestCompat.Builder(interval)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build()
        val executor = ContextCompat.getMainExecutor(context)
        var best: Location? = null
        fun accept(fix: Location) {
            if (!fix.hasAccuracy() || !hasPermission() || !locationManager.isLocationEnabled) return
            val age = SystemClock.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos
            val maxAge = if (capture) 5_000_000_000L else 30_000_000_000L
            if (age !in 0..maxAge) return
            val previous = best
            if (previous == null || fix.accuracy <= previous.accuracy ||
                fix.elapsedRealtimeNanos - previous.elapsedRealtimeNanos >= PREFER_ACCURACY_NANOS
            ) {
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

    private companion object {
        const val PREFER_ACCURACY_NANOS = 15_000_000_000L
    }
}
