package dev.bags156.launcher.system

import android.app.KeyguardManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import androidx.car.app.connection.CarConnection
import dev.bags156.launcher.BuildConfig
import dev.bags156.launcher.data.DRIVE_MODE_ID
import dev.bags156.launcher.data.DriveLink
import dev.bags156.launcher.data.DrivePause
import dev.bags156.launcher.data.DriveSession
import dev.bags156.launcher.data.Store
import dev.bags156.launcher.data.TriggerKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Tracks the car session independently of the activity, including while the screen is off. */
class DriveConnection(context: Context, store: Store, scope: CoroutineScope) {
    private data class Reading(val known: Boolean, val link: DriveLink?)

    private val prefs = context.getSharedPreferences("drive_session", Context.MODE_PRIVATE)
    private val projection = MutableStateFlow<Boolean?>(null)
    private val demoProjection = MutableStateFlow<Boolean?>(null)
    private val _session = MutableStateFlow(
        DriveSession(pause = if (prefs.getBoolean("skipped", false)) DrivePause.UNTIL_RECONNECT else DrivePause.NONE),
    )
    val session = _session.asStateFlow()

    init {
        watchPhoneDisplay(context)
        // The observer lives for the application process, so an open app needn't be Launcher.
        runCatching {
            CarConnection(context.applicationContext).type.observeForever {
                projection.value = it == CarConnection.CONNECTION_TYPE_PROJECTION
            }
        }.onFailure { projection.value = false }
        scope.launch {
            val projected = combine(projection, demoProjection) { actual, demo -> demo ?: actual }
            combine(store.state, Bluetooth.connected, projected) { data, bluetooth, connected ->
                val drive = data.mode(DRIVE_MODE_ID)
                if (drive == null || !drive.enabled) {
                    Reading(true, null)
                } else if (data.settings.driveAndroidAuto && connected == true) {
                    Reading(true, DriveLink.ANDROID_AUTO)
                } else if (drive.trigger == TriggerKind.BLUETOOTH && drive.btAddress.isNotBlank() &&
                    bluetooth.any { it.equals(drive.btAddress, ignoreCase = true) }
                ) {
                    Reading(true, DriveLink.BLUETOOTH)
                } else {
                    Reading(!data.settings.driveAndroidAuto || connected != null, null)
                }
            }.distinctUntilChanged().collectLatest { reading ->
                if (!reading.known) return@collectLatest
                // Ignore brief wireless dropouts, which otherwise clear Skip this trip.
                if (reading.link == null ||
                    (_session.value.link == DriveLink.ANDROID_AUTO && reading.link != DriveLink.ANDROID_AUTO)
                ) delay(DISCONNECT_GRACE_MS)
                val previous = _session.value
                update(previous.withLink(reading.link))
                if (previous.link != null && reading.link == null && store.data.manualMode == DRIVE_MODE_ID) {
                    store.update { it.copy(manualMode = "") }
                }
            }
        }
    }

    private fun watchPhoneDisplay(context: Context) {
        val displays = context.getSystemService(DisplayManager::class.java) ?: return
        val power = context.getSystemService(PowerManager::class.java) ?: return
        val keyguard = context.getSystemService(KeyguardManager::class.java) ?: return
        // The handset can sleep and wake even if the system's overall interactive state stays on.
        val listener = object : DisplayManager.DisplayListener {
            private var phoneSlept = false

            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit

            override fun onDisplayChanged(displayId: Int) {
                if (displayId != Display.DEFAULT_DISPLAY) return
                when (displays.getDisplay(displayId)?.state) {
                    Display.STATE_DOZE, Display.STATE_DOZE_SUSPEND -> phoneSlept = true
                    Display.STATE_OFF -> {
                        // A proximity sensor can blank the display during a call without locking it.
                        if (!power.isInteractive || keyguard.isKeyguardLocked) phoneSlept = true
                    }
                    Display.STATE_ON -> {
                        if (phoneSlept) resumeAfterLock()
                        phoneSlept = false
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            displays.registerDisplayListener(context.mainExecutor, DisplayManager.EVENT_TYPE_DISPLAY_STATE, listener)
        } else {
            displays.registerDisplayListener(listener, null)
        }
    }

    fun usePhone() = update(_session.value.pauseFor(DrivePause.UNTIL_LOCK))
    fun skipTrip() = update(_session.value.pauseFor(DrivePause.UNTIL_RECONNECT))
    fun resumeAfterLock() = update(_session.value.resumeAfterLock())
    fun resume() = update(_session.value.copy(pause = DrivePause.NONE))

    internal fun simulateProjection(connected: Boolean) {
        if (BuildConfig.DEBUG) demoProjection.value = connected
    }

    private fun update(next: DriveSession) {
        val previous = _session.value
        _session.value = next
        val skipped = next.pause == DrivePause.UNTIL_RECONNECT
        if (skipped != (previous.pause == DrivePause.UNTIL_RECONNECT)) {
            prefs.edit().putBoolean("skipped", skipped).apply()
        }
    }

    private companion object {
        const val DISCONNECT_GRACE_MS = 3_000L
    }
}
