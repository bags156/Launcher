package dev.bags156.launcher.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lets double-tap lock the phone and open the notification shade. Accessibility is the only way
 * a regular app can lock the screen without turning off fingerprint unlock for the next unlock.
 * It reads nothing on screen.
 */
class LockService : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        @Volatile var instance: LockService? = null

        fun isOn(context: Context): Boolean {
            if (instance != null) return true
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            return enabled.split(':').any { it.startsWith(context.packageName + "/") }
        }
    }
}

object SystemActions {
    /** Locks the screen. Returns false when the accessibility switch is off. */
    fun lock(): Boolean = LockService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) == true

    @SuppressLint("WrongConstant")
    fun notifications(context: Context): Boolean = expand(context, "expandNotificationsPanel") ||
        LockService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) == true

    @SuppressLint("WrongConstant")
    fun quickSettings(context: Context): Boolean = expand(context, "expandSettingsPanel") ||
        LockService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS) == true

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expand(context: Context, method: String): Boolean = try {
        val service = context.getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod(method).invoke(service)
        true
    } catch (e: Throwable) {
        false
    }

    /** Whether the launcher may turn Do Not Disturb on and off. */
    fun canToggleDnd(context: Context): Boolean =
        context.getSystemService(android.app.NotificationManager::class.java).isNotificationPolicyAccessGranted ||
            NotificationWatcher.instance != null

    /**
     * Turns Do Not Disturb on (priority only, so your exceptions still ring) or off. Returns the new
     * state, or null if the launcher isn't allowed to change it.
     *
     * Turning it on starts the launcher's own Quiet mode ([QuietRule]), which the launcher can
     * always end again. Do Not Disturb started elsewhere (Quick Settings, Bedtime, another app)
     * can't be ended by any app on Android 15 and newer, so it may stay on: the caller checks.
     */
    fun toggleDnd(context: Context): Boolean? {
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        val on = nm.currentInterruptionFilter.let {
            it != android.app.NotificationManager.INTERRUPTION_FILTER_ALL && it != android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }
        val target = if (on) android.app.NotificationManager.INTERRUPTION_FILTER_ALL else android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
        if (nm.isNotificationPolicyAccessGranted) {
            // You chose: quiet hours leave it alone until their next start or end.
            QuietHours.userChanged(context)
            return if (on) {
                if (QuietRule.isOn(context)) QuietRule.set(context, false, byUser = true)
                // Also ends Do Not Disturb that older versions of the launcher started directly.
                runCatching { nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL) }
                false
            } else {
                if (QuietRule.set(context, true, byUser = true)) true
                else runCatching { nm.setInterruptionFilter(target); true }.getOrNull()
            }
        }
        return when {
            NotificationWatcher.instance != null -> runCatching { NotificationWatcher.instance?.requestInterruptionFilter(target); !on }.getOrNull()
            else -> null
        }
    }

    /** Your phone's Do Not Disturb settings, where its own schedules (like Bedtime) live. */
    fun openZenSettings(context: Context) {
        val tries = listOf(Intent("android.settings.ZEN_MODE_SETTINGS"), Intent(Settings.ACTION_SOUND_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        for (i in tries) if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }

    /** Android's "Alarms & reminders" switch for the launcher, so quiet hours run on the minute. */
    fun openExactAlarms(context: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { openAppDetails(context) }
    }

    fun openDndAccess(context: Context) {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openAccessibilitySettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openNotificationAccess(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                android.content.ComponentName(context, NotificationWatcher::class.java).flattenToString()
            )
        } else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun openAppDetails(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openHomeSettings(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
    }

    fun isDefaultHome(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return info?.activityInfo?.packageName == context.packageName
    }
}

/** Which Bluetooth devices are connected, for modes that switch on in the car. */
object Bluetooth {
    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    val connected: StateFlow<Set<String>> = _connected.asStateFlow()
    private var registered = false

    data class Device(val name: String, val address: String)

    fun hasPermission(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(context: Context) {
        if (!hasPermission(context)) return
        val app = context.applicationContext
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            }
            ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val address = device?.address ?: return
                    _connected.value = if (intent.action == BluetoothDevice.ACTION_ACL_CONNECTED) {
                        _connected.value + address
                    } else _connected.value - address
                }
            }, filter, ContextCompat.RECEIVER_EXPORTED)
            registered = true
        }
        refresh(app)
    }

    /** Checks bonded devices directly, for devices that were connected before the launcher started. */
    @SuppressLint("MissingPermission")
    fun refresh(context: Context) {
        if (!hasPermission(context)) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        val now = bonded.filter { d ->
            runCatching { d.javaClass.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(false)
        }.map { it.address }.toSet()
        _connected.value = now
    }

    @SuppressLint("MissingPermission")
    fun bonded(context: Context): List<Device> {
        if (!hasPermission(context)) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
            .map { Device(runCatching { it.name }.getOrNull() ?: it.address, it.address) }
            .sortedBy { it.name.lowercase() }
    }
}
