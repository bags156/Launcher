package dev.bags156.launcher

import android.app.Application
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import dev.bags156.launcher.data.AppRepository
import dev.bags156.launcher.data.Store
import dev.bags156.launcher.system.Bluetooth
import dev.bags156.launcher.system.Media
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class LauncherApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var store: Store
        private set
    lateinit var apps: AppRepository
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
        Media.start(this)
    }

    companion object {
        const val WIDGET_HOST_ID = 0x4C41
    }
}

val Context.launcherApp: LauncherApp get() = applicationContext as LauncherApp
