package dev.bags156.launcher

import android.app.Application
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import java.time.LocalDateTime
import dev.bags156.launcher.data.AppRepository
import dev.bags156.launcher.data.Store
import dev.bags156.launcher.data.FrequentRow
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.data.QuietSchedule
import dev.bags156.launcher.data.followMovedApps
import dev.bags156.launcher.system.Bluetooth
import dev.bags156.launcher.system.CalendarModes
import dev.bags156.launcher.system.SignalsWatcher
import dev.bags156.launcher.system.Dnd
import dev.bags156.launcher.system.DriveConnection
import dev.bags156.launcher.system.Media
import dev.bags156.launcher.system.ModeLocations
import dev.bags156.launcher.system.QuietHours
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class LauncherApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var store: Store
        private set
    lateinit var apps: AppRepository
        private set
    lateinit var drive: DriveConnection
        private set
    internal lateinit var locations: ModeLocations
        private set
    internal lateinit var calendar: CalendarModes
        private set
    internal lateinit var signals: SignalsWatcher
        private set
    lateinit var widgetHost: AppWidgetHost
        private set
    lateinit var widgetManager: AppWidgetManager
        private set
    /** The live view for each widget, so its size can be passed on when the block resizes. */
    val widgetHostViews = HashMap<Int, AppWidgetHostView>()
    /** A widget waiting for Android's permission or its own setup screen; -1 when none. */
    var pendingWidgetId = -1

    override fun onCreate() {
        super.onCreate()
        store = Store(this, scope)
        apps = AppRepository(this, scope)
        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = AppWidgetHost(this, WIDGET_HOST_ID)
        Bluetooth.start(this)
        drive = DriveConnection(this, store, scope)
        locations = ModeLocations(this, store, scope)
        calendar = CalendarModes(this, store, scope)
        signals = SignalsWatcher(this, scope)
        Media.start(this)
        Dnd.start(this)
        // Quiet hours: re-plan whenever the schedule changes, and catch up on any change missed while
        // the phone was off. Clock and time zone changes re-plan too.
        scope.launch {
            store.state.map { d -> QuietSchedule.mode(d)?.let { Triple(it.days, it.startMin, it.endMin) } }
                .distinctUntilChanged()
                .collect { QuietHours.sync(this@LauncherApp, store.data) }
        }
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = QuietHours.sync(context, store.data)
        }, IntentFilter(Intent.ACTION_TIME_CHANGED).apply { addAction(Intent.ACTION_TIMEZONE_CHANGED) },
            ContextCompat.RECEIVER_NOT_EXPORTED)
        // An app that changes which screen it opens from the launcher (switching its icon, say) keeps its
        // pins, favorites and history instead of vanishing from them (MovedApps).
        scope.launch {
            apps.apps.collect { list ->
                if (list.isEmpty()) return@collect
                val installed = list.mapTo(HashSet()) { it.key }
                if (store.data.followMovedApps(installed) !== store.data) store.update { it.followMovedApps(installed) }
            }
        }
        // "Leave quiet for now" lasts until Do Not Disturb ends; the next time it comes on, so does the quiet look.
        scope.launch {
            Dnd.since.collect { if (it == 0L && store.data.quietDismissed) store.update { d -> d.copy(quietDismissed = false) } }
        }
        // The most-used row only changes while the screen is off or waking, so apps never shift under your thumb.
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        val previousMode = currentMode(store.data)
                        drive.resumeAfterLock()
                        refreshFrequentRow(previousMode)
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        drive.resumeAfterLock()
                        calendar.refresh()
                        refreshFrequentRow()
                    }
                    Intent.ACTION_USER_PRESENT -> drive.resumeAfterLock()
                }
            }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            // Waking can rearm Drive even if screen-off was deferred and no keyguard was shown.
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun currentMode(data: dev.bags156.launcher.data.LauncherData) =
        ModeResolver.resolve(
            data, LocalDateTime.now(), Bluetooth.connected.value, Dnd.since.value, drive.session.value,
            locations.inside.value, calendar.active.value,
        )

    fun refreshFrequentRow(previousMode: dev.bags156.launcher.data.Mode? = null) {
        val installed = apps.apps.value.map { it.key }.toSet()
        if (installed.isEmpty()) return
        store.update { d ->
            val mode = previousMode ?: currentMode(d)
            val ranking = FrequentRow.ranking(d, d.pinnedOf(mode).toSet(), installed, mode.id)
            val row = FrequentRow.update(d.frequent, ranking, d.settings.columns)
            if (row == d.frequent) d else d.copy(frequent = row)
        }
    }

    companion object {
        const val WIDGET_HOST_ID = 0x4C41
    }
}

val Context.launcherApp: LauncherApp get() = applicationContext as LauncherApp
