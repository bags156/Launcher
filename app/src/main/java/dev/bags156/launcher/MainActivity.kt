package dev.bags156.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.AppsDisplay
import dev.bags156.launcher.data.BackgroundKind
import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.BlockSize
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.data.Profile
import dev.bags156.launcher.data.newId
import dev.bags156.launcher.search.SearchFilter
import dev.bags156.launcher.system.Bluetooth
import dev.bags156.launcher.system.Media
import dev.bags156.launcher.ui.Actions
import dev.bags156.launcher.ui.LauncherRoot
import dev.bags156.launcher.ui.LocalActions
import dev.bags156.launcher.ui.LocalApps
import dev.bags156.launcher.ui.Page
import dev.bags156.launcher.ui.UiState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDateTime

class MainActivity : ComponentActivity() {
    private val ui = UiState()
    private lateinit var actions: Actions
    private val app get() = launcherApp
    /** The widget being set up. Kept on the application so it survives the activity being recreated meanwhile. */
    private var pendingWidgetId: Int
        get() = app.pendingWidgetId
        set(value) { app.pendingWidgetId = value }

    private val bindWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingWidgetId
        android.util.Log.i("LauncherWidgets", "bind result=${result.resultCode} id=$id")
        if (result.resultCode == RESULT_OK && id >= 0) configureOrAdd(id) else dropPending()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        actions = Actions(this, app, ui)
        actions.widgetRequester = { requestWidget(it) }
        // Back on the bare home screen does nothing (a home app never closes). Screens and sheets
        // register their own Back handling on top of this.
        onBackPressedDispatcher.addCallback(this) { }

        if (!app.store.data.settings.onboarded) ui.page = Page.ONBOARDING
        handleIntent(intent, first = true)

        setContent {
            val view = LocalView.current
            SideEffect { actions.rootView = view }
            CompositionLocalProvider(LocalApps provides app.apps, LocalActions provides actions) {
                LauncherRoot(actions, ui)
            }
        }

        // Window: wallpaper shows through only when a mode asks for it; the status bar follows Look.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(app.store.state, Bluetooth.connected) { data, bt ->
                    val mode = ModeResolver.resolve(data, LocalDateTime.now(), bt)
                    Pair(data.backgroundOf(mode).kind == BackgroundKind.WALLPAPER, data.settings.showStatusBar)
                }.distinctUntilChanged().collect { (wallpaper, statusBar) ->
                    window.setBackgroundDrawable(ColorDrawable(if (wallpaper) Color.TRANSPARENT else Color.BLACK))
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    if (statusBar) controller.show(WindowInsetsCompat.Type.statusBars())
                    else {
                        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(WindowInsetsCompat.Type.statusBars())
                    }
                }
            }
        }

        // First run: fill the dock with the phone, messages, browser and camera you already use.
        lifecycleScope.launch {
            app.apps.apps.map { it.isNotEmpty() }.distinctUntilChanged().collect { ready ->
                if (ready && !app.store.data.dockSeeded) seedDock(app.apps.apps.value)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching { app.widgetHost.startListening() }
    }

    override fun onStop() {
        super.onStop()
        runCatching { app.widgetHost.stopListening() }
        app.store.saveNow()
    }

    override fun onResume() {
        super.onResume()
        app.apps.scheduleRefresh()
        Bluetooth.start(this)
        Media.start(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent, first = false)
    }

    private fun handleIntent(intent: Intent?, first: Boolean) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME) && !first) {
            // Home pressed while already home: put everything away.
            ui.reset()
        }
        if (BuildConfig.DEBUG && intent.action == DEMO) Demo.apply(this, app, ui, intent)
    }

    /* ------------------------------------------------------------ Widgets ------------------------------------------------------------ */

    private fun requestWidget(info: AppWidgetProviderInfo) {
        val id = app.widgetHost.allocateAppWidgetId()
        pendingWidgetId = id
        val allowed = runCatching { app.widgetManager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (allowed) configureOrAdd(id)
        else {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            runCatching { bindWidget.launch(intent) }.onFailure { dropPending(); ui.toast("Android didn't allow that widget") }
        }
    }

    private fun configureOrAdd(id: Int) {
        val info = app.widgetManager.getAppWidgetInfo(id)
        val optional = Build.VERSION.SDK_INT >= 31 && info != null &&
            (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        if (info?.configure != null && !optional) {
            try {
                app.widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQUEST_CONFIGURE, null)
                return
            } catch (e: Exception) {
                // No configuration screen we can open: place it as it is.
            }
        }
        addWidgetBlock(id, info)
    }

    @Deprecated("Widget configuration still reports through onActivityResult")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CONFIGURE) {
            val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)?.takeIf { it >= 0 } ?: pendingWidgetId
            android.util.Log.i("LauncherWidgets", "configure result=$resultCode id=$id pending=$pendingWidgetId")
            if (resultCode == RESULT_OK && id >= 0) addWidgetBlock(id, app.widgetManager.getAppWidgetInfo(id)) else dropPending()
        }
    }

    override fun onDestroy() {
        android.util.Log.i("LauncherWidgets", "activity destroyed (finishing=$isFinishing)")
        super.onDestroy()
    }

    private fun addWidgetBlock(id: Int, info: AppWidgetProviderInfo?) {
        val density = resources.displayMetrics.density
        val height = ((info?.minHeight ?: 300) / density).toInt().coerceIn(110, 360)
        val data = app.store.data
        val mode = ModeResolver.resolve(data, LocalDateTime.now(), Bluetooth.connected.value)
        app.store.updateMode(mode.id) { it.copy(blocks = it.blocks + Block(id = newId(), type = BlockType.WIDGET, widgetId = id, heightDp = height)) }
        pendingWidgetId = -1
        ui.toast("Widget added. Long-press it to move it.")
    }

    private fun dropPending() {
        if (pendingWidgetId >= 0) runCatching { app.widgetHost.deleteAppWidgetId(pendingWidgetId) }
        pendingWidgetId = -1
    }

    /* ------------------------------------------------------------- Dock ------------------------------------------------------------- */

    private fun seedDock(apps: List<AppEntry>) {
        val pm = packageManager
        fun pkgFor(intent: Intent): String? = runCatching {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        }.getOrNull()?.takeIf { it != "android" && !it.contains("resolver") }
        val wanted = listOfNotNull(
            pkgFor(Intent(Intent.ACTION_DIAL)),
            runCatching { Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull(),
            pkgFor(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))),
            pkgFor(Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
        ).distinct()
        val dock = wanted.mapNotNull { pkg -> apps.firstOrNull { it.pkg == pkg && it.profile == Profile.PERSONAL }?.key }
        app.store.update { d ->
            d.copy(dockSeeded = true, modes = d.modes.map { m -> if (m.dock.isEmpty()) m.copy(dock = dock) else m })
        }
    }

    companion object {
        const val DEMO = "dev.bags156.launcher.DEMO"
        private const val REQUEST_CONFIGURE = 0x51
    }
}

/** Debug builds only: sample content and a starting screen, for CI screenshots. */
object Demo {
    fun apply(activity: MainActivity, app: LauncherApp, ui: UiState, intent: Intent) {
        val apps = app.apps.apps.value
        fun key(vararg pkgs: String) = pkgs.firstNotNullOfOrNull { p -> apps.firstOrNull { it.pkg == p }?.key }
        val dock = listOfNotNull(
            key("com.google.android.dialer", "com.android.dialer"),
            key("com.google.android.apps.messaging", "com.android.messaging"),
            key("com.android.chrome"),
            key("com.android.camera2", "com.google.android.GoogleCamera"),
        )
        val folder = apps.take(6).map { it.key }
        app.store.update { d ->
            val first = d.modes.first()
            val blocks = listOf(
                Block(id = newId(), type = BlockType.CLOCK),
                Block(id = newId(), type = BlockType.NOTE, title = "Today", text = "- [x] Coffee beans\n- [ ] Review Part 1 notes\n- [ ] Return library book"),
                Block(id = newId(), type = BlockType.APPS, title = "Tools", apps = folder, display = AppsDisplay.FOLDER, size = BlockSize.HALF),
                Block(id = newId(), type = BlockType.APPS, title = "Media", apps = apps.drop(6).take(4).map { it.key }, display = AppsDisplay.FOLDER, size = BlockSize.HALF),
                Block(id = newId(), type = BlockType.FREQUENT, title = "Frequent"),
            )
            d.copy(
                settings = d.settings.copy(onboarded = true, name = "Will"),
                modes = listOf(first.copy(blocks = blocks, dock = dock)) + d.modes.drop(1).map { if (it.id == "study") it.copy(enabled = true) else it },
                usage = apps.drop(2).take(5).mapIndexed { i, a -> a.key to (20 - i * 3) }.toMap(),
                dockSeeded = true,
            )
        }
        when (intent.getStringExtra("screen")) {
            "look" -> ui.page = Page.LOOK
            "modes" -> ui.page = Page.MODES
            "gestures" -> ui.page = Page.GESTURES
            "settings" -> ui.page = Page.SETTINGS
            "onboarding" -> ui.page = Page.ONBOARDING
            "edit" -> { ui.page = Page.HOME; ui.editing = true }
            "drawer" -> { ui.page = Page.HOME; ui.drawerRequested++ }
            "search" -> {
                ui.page = Page.HOME
                ui.query = intent.getStringExtra("query").orEmpty()
                ui.filter = SearchFilter.ALL
                ui.drawerRequested++
            }
            else -> ui.page = Page.HOME
        }
        @Suppress("UNUSED_VARIABLE") val unused = activity
    }
}
