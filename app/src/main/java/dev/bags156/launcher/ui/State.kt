package dev.bags156.launcher.ui

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect as ComposeRect
import dev.bags156.launcher.LauncherApp
import dev.bags156.launcher.data.ActionKind
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.Gesture
import dev.bags156.launcher.data.Habits
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.search.SearchFilter
import dev.bags156.launcher.system.SystemActions
import java.time.LocalDateTime
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.system.Bluetooth
import dev.bags156.launcher.system.Dnd
import dev.bags156.launcher.data.DRIVE_MODE_ID
import dev.bags156.launcher.data.DriveTile
import dev.bags156.launcher.data.Profile
import dev.bags156.launcher.data.Settings
import dev.bags156.launcher.system.MediaInfo

enum class Page { HOME, LOOK, MODES, MODE_EDIT, GESTURES, SETTINGS, HIDDEN, SEARCH_SETTINGS, ONBOARDING }

sealed class Sheet {
    data object AddBlock : Sheet()
    data class BlockSettings(val blockId: String) : Sheet()
    data class AppMenu(val appKey: String, val blockId: String? = null, val inDock: Boolean = false) : Sheet()
    data object WidgetPicker : Sheet()
    data class PickApps(val purpose: PickPurpose) : Sheet()
    data object ModeMenu : Sheet()
    data class Folder(val blockId: String) : Sheet()
    data class GesturePick(val gesture: Gesture) : Sheet()
    data class Rename(val appKey: String) : Sheet()
    data class Tags(val appKey: String) : Sheet()
}

sealed class PickPurpose {
    data class BlockApps(val blockId: String) : PickPurpose()
    data object Dock : PickPurpose()
    data object DrawerFavorites : PickPurpose()
    data class FocusApps(val modeId: String) : PickPurpose()
    data class GestureApp(val gesture: Gesture) : PickPurpose()
    data class DriveApp(val tile: DriveTile) : PickPurpose()
    data object PauseApps : PickPurpose()
}

/** Screen-level state that isn't saved: which page or sheet is open, edit mode, the search text. */
class UiState {
    /** A tag chosen in the drawer: shows only that tag's apps. */
    var drawerTag by mutableStateOf<String?>(null)
    var page by mutableStateOf(Page.HOME)
    var editModeId by mutableStateOf("")
    var editing by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    var query by mutableStateOf("")
    var filter by mutableStateOf(SearchFilter.ALL)
    var drawerRequested by mutableStateOf(0)
    var closeRequested by mutableStateOf(0)
    var message by mutableStateOf<String?>(null)
    var showAllApps by mutableStateOf(false)
    /** Set by the dock's search button: open the drawer with the keyboard up. */
    var searchWithKeyboard by mutableStateOf(false)
    /** The block picked in edit mode; its toolbar shows. */
    var selectedBlock by mutableStateOf<String?>(null)
    /** An app waiting behind the pause screen. */
    var pause by mutableStateOf<AppEntry?>(null)
    /** Bumped each time you come back to the home screen from an app. */
    var homeEntered by mutableStateOf(0)

    fun toast(text: String) {
        message = text
    }

    /** Back to the plain home screen: used by the Home button. */
    fun reset() {
        sheet = null
        pause = null
        drawerTag = null
        editing = false
        selectedBlock = null
        page = if (page == Page.ONBOARDING) Page.ONBOARDING else Page.HOME
        closeRequested++
    }
}

/** After opening an app through the pause screen, it opens straight away for this long. */
private const val PAUSE_GRACE_MS = 5 * 60_000L

/** Everything the UI can do to the outside world, in one place. */
class Actions(private val context: Context, val app: LauncherApp, val ui: UiState) {
    val store get() = app.store
    val apps get() = app.apps

    var rootView: View? = null

    /** Set by the activity: binds and configures a widget, then adds it as a block. */
    var widgetRequester: ((android.appwidget.AppWidgetProviderInfo) -> Unit)? = null

    fun requestWidget(info: android.appwidget.AppWidgetProviderInfo) {
        widgetRequester?.invoke(info) ?: ui.toast("Widgets aren't ready yet")
    }

    private fun options(bounds: ComposeRect?): android.os.Bundle? {
        val v = rootView ?: return null
        if (bounds == null) return null
        return runCatching {
            ActivityOptions.makeClipRevealAnimation(v, bounds.left.toInt(), bounds.top.toInt(), bounds.width.toInt(), bounds.height.toInt()).toBundle()
        }.getOrNull()
    }

    private fun ComposeRect.toAndroid() = Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())

    /** When each app was last opened through the pause screen, so it doesn't pause again straight away. */
    private val pausedThrough = HashMap<String, Long>()

    /** Opens an app, or first shows the pause screen for an app you marked distracting. */
    fun launch(entry: AppEntry, bounds: ComposeRect? = null, afterPause: Boolean = false) {
        if (!afterPause && needsPause(entry)) {
            ui.pause = entry
            return
        }
        if (afterPause) pausedThrough[entry.key] = SystemClock.elapsedRealtime()
        if (apps.launch(entry, bounds?.toAndroid(), options(bounds))) {
            recordUse(entry.key)
        } else {
            ui.toast("Couldn't open ${entry.label}")
        }
    }

    private fun needsPause(entry: AppEntry): Boolean {
        val data = store.data
        if (entry.key !in data.settings.pauseApps || !app.currentMode(data).pauseDistracting) return false
        val last = pausedThrough[entry.key] ?: return true
        return SystemClock.elapsedRealtime() - last > PAUSE_GRACE_MS
    }

    fun recordUse(key: String) {
        val now = System.currentTimeMillis()
        val time = LocalDateTime.now()
        store.update { d ->
            val old = d.habits[key] ?: Habits.seed(d.usage[key] ?: 0, d.lastUsed[key], now)
            d.copy(
                usage = d.usage + (key to ((d.usage[key] ?: 0) + 1)),
                lastUsed = d.lastUsed + (key to now),
                habits = d.habits + (key to Habits.record(old, now, time, app.currentMode(d).id)),
            )
        }
    }

    fun leaveDrive(skipTrip: Boolean) {
        if (skipTrip) {
            app.drive.skipTrip()
            if (store.data.manualMode == DRIVE_MODE_ID) store.update { it.copy(manualMode = "") }
        } else {
            app.drive.usePhone()
        }
        ui.reset()
    }

    fun openDriveTile(tile: DriveTile, settings: Settings, media: MediaInfo?) {
        val configured = settings.driveApps[tile]
        if (configured != null) {
            val entry = apps.byKey(configured)
            if (entry != null) launch(entry)
            else ui.sheet = Sheet.PickApps(PickPurpose.DriveApp(tile))
            return
        }
        val packages = when (tile) {
            DriveTile.MAPS -> listOf("com.google.android.apps.maps", "com.waze")
            DriveTile.MUSIC -> listOfNotNull(media?.pkg, "com.spotify.music", "com.google.android.apps.youtube.music")
            else -> emptyList()
        }
        val installed = apps.apps.value
        val entry = packages.firstNotNullOfOrNull { pkg ->
            installed.firstOrNull { it.pkg == pkg && it.profile == Profile.PERSONAL && it.key !in store.data.hidden }
        }
        if (entry != null) {
            launch(entry)
            return
        }
        val intents = when (tile) {
            DriveTile.MAPS -> listOf(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS))
            DriveTile.MUSIC -> listOf(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
            DriveTile.PHONE -> listOf(Intent(Intent.ACTION_DIAL))
            DriveTile.VOICE -> listOf(Intent(Intent.ACTION_VOICE_COMMAND), Intent(Intent.ACTION_ASSIST))
        }
        for (intent in intents) {
            val opened = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (opened) return
        }
        ui.sheet = Sheet.PickApps(PickPurpose.DriveApp(tile))
    }

    fun launchShortcut(info: ShortcutInfo, bounds: ComposeRect? = null) {
        if (!apps.startShortcut(info, bounds?.toAndroid(), options(bounds))) ui.toast("Couldn't open that shortcut")
    }

    fun open(intent: Intent, failure: String = "No app can open that") {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            ui.toast(failure)
        } catch (e: SecurityException) {
            ui.toast(failure)
        }
    }

    /** Runs what a gesture is set to. Returns true if something happened. */
    fun gesture(gesture: Gesture, data: LauncherData): Boolean {
        val action = data.settings.gestures[gesture] ?: return false
        return when (action.kind) {
            ActionKind.NONE -> false
            ActionKind.DRAWER -> { ui.drawerRequested++; true }
            ActionKind.SEARCH -> { ui.drawerRequested++; true }
            ActionKind.NOTIFICATIONS -> SystemActions.notifications(context).also { if (!it) ui.toast("Turn on Launcher in Accessibility to open notifications") }
            ActionKind.QUICK_SETTINGS -> SystemActions.quickSettings(context).also { if (!it) ui.toast("Turn on Launcher in Accessibility to open quick settings") }
            ActionKind.LOCK -> SystemActions.lock().also {
                if (!it) ui.toast("To lock with a double tap, turn on Launcher in Settings › Accessibility")
            }
            ActionKind.APP -> apps.byKey(action.app)?.let { launch(it); true } ?: false
            ActionKind.EDIT -> { ui.editing = true; true }
            ActionKind.MODES -> { ui.sheet = Sheet.ModeMenu; true }
            ActionKind.DND -> {
                val wasOn = Dnd.since.value > 0L
                // Turning it off always leaves the quiet look straight away, even if Do Not Disturb stays on.
                if (wasOn) leaveQuiet()
                when (val nowOn = SystemActions.toggleDnd(context)) {
                    null -> {
                        if (wasOn) ui.toast("Showing your full home screen. To turn Do Not Disturb off too, allow Launcher under Do Not Disturb access.")
                        else { ui.toast("Allow Launcher under Do Not Disturb access to turn it on and off"); SystemActions.openDndAccess(context) }
                        wasOn
                    }
                    true -> {
                        store.update { it.copy(quietDismissed = false) }
                        ui.toast("Do Not Disturb on")
                        true
                    }
                    false -> {
                        // Android 15 and newer only let an app turn off Do Not Disturb it turned on itself.
                        // If it came from Quick Settings (or a schedule, or another app), it stays on: say
                        // so and open Quick Settings, where one tap turns it off. The full home shows meanwhile.
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                            Dnd.refresh(context)
                            if (Dnd.since.value == 0L) ui.toast("Do Not Disturb off")
                            else if (SystemActions.quickSettings(context)) ui.toast("This Do Not Disturb didn't come from Launcher, so only Quick Settings can turn it off. Tap it there.")
                            else ui.toast("Showing your full home screen. This Do Not Disturb didn't come from Launcher, so only Quick Settings can turn it off.")
                        }, 500)
                        true
                    }
                }
            }
            ActionKind.ALARMS -> {
                open(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), "No clock app can show alarms")
                true
            }
            ActionKind.CALENDAR -> {
                // Opens the calendar at today.
                val today = android.provider.CalendarContract.CONTENT_URI.buildUpon()
                    .appendPath("time").appendPath(System.currentTimeMillis().toString()).build()
                open(Intent(Intent.ACTION_VIEW, today), "No calendar app found")
                true
            }
            ActionKind.MODE_NEXT, ActionKind.MODE_PREV -> {
                val id = ModeResolver.step(data, LocalDateTime.now(), Bluetooth.connected.value, Dnd.since.value,
                    if (action.kind == ActionKind.MODE_NEXT) 1 else -1, app.drive.session.value, app.locations.inside.value,
                    app.calendar.active.value)
                if (id == data.manualMode) false else {
                    store.update { it.copy(manualMode = id, manualAt = System.currentTimeMillis()) }
                    val shown = app.currentMode(store.data)
                    ui.toast(if (id.isEmpty()) "${shown.name} · automatic" else shown.name)
                    true
                }
            }
        }
    }

    /** Shows the full home while Do Not Disturb stays on, until it next turns off. */
    fun leaveQuiet() {
        store.update { it.copy(quietDismissed = true) }
    }

    /** Goes back to the quiet look while Do Not Disturb is still on. */
    fun backToQuiet() {
        store.update { it.copy(quietDismissed = false) }
    }

    fun switchMode(mode: Mode?) {
        if (mode?.id == DRIVE_MODE_ID) app.drive.resume()
        store.update { it.copy(manualMode = mode?.id.orEmpty(), manualAt = System.currentTimeMillis()) }
    }
}
