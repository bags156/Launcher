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
import dev.bags156.launcher.data.BackgroundKind
import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.Preset
import dev.bags156.launcher.data.Background
import dev.bags156.launcher.system.Backgrounds
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.data.DRIVE_MODE_ID
import dev.bags156.launcher.data.Profile
import dev.bags156.launcher.data.newId
import dev.bags156.launcher.data.seedMinimalPins
import dev.bags156.launcher.data.TriggerKind
import dev.bags156.launcher.search.SearchFilter
import dev.bags156.launcher.system.Bluetooth
import dev.bags156.launcher.system.Dnd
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                app.locations.watch()
            }
        }
        lifecycleScope.launch {
            // Coming back (say, from granting Do Not Disturb access) catches quiet hours up.
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                dev.bags156.launcher.system.QuietHours.sync(this@MainActivity, app.store.data)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.signals.watch()
            }
        }

        // Window: wallpaper shows through only when a mode asks for it; the status bar follows Look.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val context = combine(app.locations.inside, app.calendar.active) { places, events -> places to events }
                combine(app.store.state, Bluetooth.connected, Dnd.since, app.drive.session, context) { data, bt, dnd, drive, (places, events) ->
                    val mode = ModeResolver.resolve(data, LocalDateTime.now(), bt, dnd, drive, places, events)
                    val wallpaper = mode.id != DRIVE_MODE_ID && data.backgroundOf(mode).kind == BackgroundKind.WALLPAPER
                    Pair(wallpaper, data.settings.showStatusBar)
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

        // Will's apps from Kvaesitso, set up once: two pinned rows on home, all of them as drawer favorites.
        lifecycleScope.launch {
            val list = app.apps.apps.first { it.isNotEmpty() }
            if (app.store.data.presetVersion >= Preset.VERSION) return@launch
            val installed = list.map { Preset.App(it.key, it.label, it.pkg, it.profile == Profile.PERSONAL) }
            val renames = app.store.data.renames
            val home = Preset.resolve(Preset.home, installed, renames)
            val favorites = Preset.resolve(Preset.favorites, installed, renames)
            app.store.update { d ->
                if (d.presetVersion >= Preset.VERSION) d
                else if (home.size < 3) d.copy(presetVersion = Preset.VERSION)
                else d.copy(
                    presetVersion = Preset.VERSION,
                    dockSeeded = true,
                    settings = d.settings.copy(columns = 5, pinnedRows = 2, favoriteRows = 7),
                    modes = seedMinimalPins(d.modes.mapIndexed { i, m -> if (i == 0) m.copy(dock = home) else m }, home, 5),
                    drawerFavorites = favorites,
                )
            }
        }

        // Icons for the drawer load in the background shortly after start.
        lifecycleScope.launch {
            val list = app.apps.apps.first { it.isNotEmpty() }
            delay(900)
            val s = app.store.data.settings
            val sorted = list.filter { it.key !in app.store.data.hidden }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { app.store.data.labelOf(it.key, it.label) })
            app.apps.prewarm(sorted, s.iconStyle, s.accent.toInt(), shape = s.iconShape)
        }

        // First run: fill the dock with the phone, messages, browser and camera you already use.
        lifecycleScope.launch {
            app.apps.apps.map { it.isNotEmpty() }.distinctUntilChanged().collect { ready ->
                if (ready && !app.store.data.dockSeeded) seedDock(app.apps.apps.value)
            }
        }
    }

    override fun onRestart() {
        super.onRestart()
        // Coming back from an app: the home screen settles in.
        if (ui.page == Page.HOME && ui.sheet == null) ui.homeEntered++
    }

    override fun onStart() {
        super.onStart()
        app.locations.prepareForHome()
        app.calendar.refresh()
        dev.bags156.launcher.system.Missed.refresh()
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
        Dnd.refresh(this)
        if (app.store.data.frequent.isEmpty()) app.refreshFrequentRow()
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
        if (intent.action == android.app.NotificationManager.ACTION_AUTOMATIC_ZEN_RULE) {
            // From your phone's Do Not Disturb settings: the mode that keeps quiet hours.
            app.store.data.modes.firstOrNull { it.trigger == dev.bags156.launcher.data.TriggerKind.DND }?.let {
                ui.editModeId = it.id
                ui.page = Page.MODE_EDIT
            }
        }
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
        val mode = app.currentMode(data)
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
            val seeded = d.modes.map { m -> if (m.dock.isEmpty() && !m.minimal) m.copy(dock = dock) else m }
            d.copy(dockSeeded = true, modes = seedMinimalPins(seeded, dock, dock.size))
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
        if (intent.hasExtra("signals")) {
            // Debug builds: the stand-in app's car, readiness and mug, with a "Your apps" block under the clock.
            // "on", "five" (without the mug), "seven" (everything, one line) or "off".
            val which = intent.getStringExtra("signals").orEmpty()
            val on = which == "on" || which == "five" || which == "seven"
            runCatching {
                activity.contentResolver.call(
                    android.net.Uri.parse("content://${activity.packageName}.debugsignals/signals"), "demo", if (on) which else "off", null,
                )
            }
            if (on) app.store.update { d -> d.copy(modes = dev.bags156.launcher.data.withSignalsBlock(d.modes)) }
            ui.reset()
            return
        }
        if (intent.hasExtra("calendarEvent")) {
            // A pretend event happening now ("none" for none), for the calendar trigger.
            val title = intent.getStringExtra("calendarEvent").orEmpty()
            app.calendar.simulated = if (title.isEmpty() || title == "none") emptyList()
            else listOf(dev.bags156.launcher.data.EventNow(title, busy = true, allDay = false))
            ui.reset()
            return
        }
        if (intent.hasExtra("pauseApp")) {
            // Marks an app distracting and turns the pause on in the main mode ("none" undoes it).
            val pkg = intent.getStringExtra("pauseApp").orEmpty()
            val key = app.apps.apps.value.firstOrNull { it.pkg == pkg }?.key
            app.store.update { d ->
                d.copy(
                    settings = d.settings.copy(pauseApps = setOfNotNull(key)),
                    modes = d.modes.mapIndexed { i, m -> if (i == 0) m.copy(pauseDistracting = key != null) else m },
                )
            }
            ui.reset()
            return
        }
        if (intent.hasExtra("androidAuto")) {
            app.store.updateMode(DRIVE_MODE_ID) { it.copy(enabled = !intent.getBooleanExtra("disableDrive", false)) }
            app.drive.simulateProjection(intent.getBooleanExtra("androidAuto", false))
            ui.reset()
            return
        }
        val apps = app.apps.apps.value
        fun key(vararg pkgs: String) = pkgs.firstNotNullOfOrNull { p -> apps.firstOrNull { it.pkg == p }?.key }
        val first4 = listOfNotNull(
            key("com.google.android.dialer", "com.android.dialer"),
            key("com.google.android.apps.messaging", "com.android.messaging"),
            key("com.android.chrome"),
            key("com.android.camera2", "com.google.android.GoogleCamera"),
        )
        // Two rows of pinned apps, and a few others used often enough to fill the most-used row.
        val others = apps.map { it.key }.filterNot { it in first4 }
        val dock = first4 + others.take(8 - first4.size)
        val used = others.drop(8 - first4.size).take(6)
        app.store.update { d ->
            val first = d.modes.first()
            val blocks = listOf(
                Block(id = newId(), type = BlockType.CLOCK),
                Block(id = newId(), type = BlockType.NOTE, title = "Today", text = "- [x] Coffee beans\n- [ ] Review Part 1 notes\n- [ ] Return library book"),
            )
            d.copy(
                settings = d.settings.copy(onboarded = true, name = "Will"),
                modes = listOf(first.copy(blocks = blocks, dock = dock)) + d.modes.drop(1).map {
                    when {
                        it.id == "study" -> it.copy(enabled = true)
                        it.trigger == TriggerKind.DND -> it.copy(dock = first4)
                        else -> it
                    }
                },
                usage = used.mapIndexed { i, k -> k to (30 - i * 4) }.toMap() + (dock.firstOrNull()?.let { mapOf(it to 50) } ?: emptyMap()),
                frequent = emptyList(),
                drawerFavorites = others.drop(8).take(3),
                presetVersion = Preset.VERSION,
                tags = buildMap {
                    listOfNotNull(key("com.google.android.gm"), key("com.google.android.calendar"), key("com.google.android.apps.docs"))
                        .forEach { put(it, setOf("Work")) }
                    listOfNotNull(key("com.google.android.youtube"), key("com.google.android.apps.photos"), key("com.google.android.apps.youtube.music"))
                        .forEach { put(it, setOf("Fun")) }
                },
                manualMode = "",
                dockSeeded = true,
            )
        }
        // A painted dusk landscape stands in for your photo on the test emulator.
        when (intent.getStringExtra("background")) {
            "photo" -> {
                val name = "demo-dusk.jpg"
                val file = Backgrounds.file(activity, name)
                if (!file.exists()) file.outputStream().use { DemoPhoto.paint(1080, 2400).compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                val color = Backgrounds.load(activity, name)?.let { Backgrounds.accentFrom(it) }
                app.store.update { d ->
                    d.copy(
                        modes = d.modes.mapIndexed { i, m -> if (i == 0) m.copy(background = Background(BackgroundKind.PHOTO, name, dim = 30)) else m },
                        settings = d.settings.copy(glassHint = true, accentFromPhoto = color != null, accent = color?.let { it.toLong() and 0xFFFFFFFFL } ?: d.settings.accent),
                    )
                }
            }
            "black" -> app.store.update { d ->
                d.copy(
                    modes = d.modes.mapIndexed { i, m -> if (i == 0) m.copy(background = Background()) else m },
                    settings = d.settings.copy(glassHint = false, accentFromPhoto = false, accent = 0xFF8AB4FF),
                )
            }
        }
        // A gesture set for a test, as NAME=KIND.
        intent.getStringExtra("gesture")?.split("=")?.takeIf { it.size == 2 }?.let { (g, k) ->
            runCatching {
                val gesture = dev.bags156.launcher.data.Gesture.valueOf(g)
                val kind = dev.bags156.launcher.data.ActionKind.valueOf(k)
                app.store.updateSettings { st -> st.copy(gestures = st.gestures + (gesture to dev.bags156.launcher.data.GestureAction(kind))) }
            }
        }
        when (intent.getStringExtra("screen")) {
            "look" -> ui.page = Page.LOOK
            "modes" -> ui.page = Page.MODES
            "gestures" -> ui.page = Page.GESTURES
            "settings" -> ui.page = Page.SETTINGS
            "onboarding" -> ui.page = Page.ONBOARDING
            "edit" -> {
                ui.page = Page.HOME
                ui.editing = true
                ui.selectedBlock = if (intent.getBooleanExtra("select", false))
                    app.store.data.modes.first().blocks.firstOrNull { it.type == BlockType.NOTE }?.id else null
            }
            "drawer" -> { ui.page = Page.HOME; ui.drawerRequested++ }
            "quiet" -> {
                // The Do Not Disturb mode with quiet hours on, at its settings.
                val quiet = app.store.data.modes.firstOrNull { it.trigger == dev.bags156.launcher.data.TriggerKind.DND }
                if (quiet != null && intent.getBooleanExtra("off", false)) {
                    app.store.updateMode(quiet.id) { it.copy(quietHours = false) }
                    ui.page = Page.HOME
                } else if (quiet != null) {
                    app.store.updateMode(quiet.id) { it.copy(quietHours = true, startMin = 22 * 60 + 30, endMin = 6 * 60 + 30) }
                    ui.editModeId = quiet.id
                    ui.page = Page.MODE_EDIT
                }
            }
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

/** Paints a dusk landscape: sky gradient, low sun, layered hills, a lake. Debug screenshots only. */
private object DemoPhoto {
    fun paint(w: Int, h: Int): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h * 0.62f,
            intArrayOf(0xFF0B1630.toInt(), 0xFF27305E.toInt(), 0xFF7A4A7A.toInt(), 0xFFE0876A.toInt(), 0xFFF4C27A.toInt()),
            floatArrayOf(0f, 0.3f, 0.6f, 0.86f, 1f), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = android.graphics.RadialGradient(w * 0.62f, h * 0.55f, w * 0.55f,
            intArrayOf(0xCCFFE2A8.toInt(), 0x33FFB37A, 0x00FFB37A), floatArrayOf(0f, 0.35f, 1f), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        p.color = 0xFFFFE9C2.toInt()
        c.drawCircle(w * 0.62f, h * 0.555f, w * 0.07f, p)
        fun hill(base: Float, amp: Float, phase: Float, color: Int) {
            val path = android.graphics.Path()
            path.moveTo(0f, h.toFloat())
            var x = 0f
            while (x <= w) {
                val y = base + amp * kotlin.math.sin((x / w) * 6.1f + phase) + amp * 0.45f * kotlin.math.sin((x / w) * 13.7f + phase * 2f)
                path.lineTo(x, y)
                x += 8f
            }
            path.lineTo(w.toFloat(), h.toFloat())
            path.close()
            p.color = color
            c.drawPath(path, p)
        }
        hill(h * 0.56f, h * 0.018f, 0.4f, 0xFF8A5A78.toInt())
        hill(h * 0.6f, h * 0.022f, 2.1f, 0xFF4E3A62.toInt())
        // Lake, reflecting the sky.
        p.shader = android.graphics.LinearGradient(0f, h * 0.64f, 0f, h * 0.78f,
            intArrayOf(0xFFB97A7A.toInt(), 0xFF3A3358.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, h * 0.635f, w.toFloat(), h * 0.8f, p)
        p.shader = null
        p.color = 0x66FFE2A8
        var y = h * 0.645f
        while (y < h * 0.72f) {
            val half = w * 0.06f * (1f - (y - h * 0.645f) / (h * 0.08f))
            c.drawRect(w * 0.62f - half, y, w * 0.62f + half, y + 4f, p)
            y += 14f
        }
        hill(h * 0.74f, h * 0.02f, 4.2f, 0xFF231C33.toInt())
        hill(h * 0.82f, h * 0.03f, 1.3f, 0xFF120E1C.toInt())
        return bmp
    }
}
