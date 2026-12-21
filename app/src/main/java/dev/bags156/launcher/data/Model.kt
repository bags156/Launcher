package dev.bags156.launcher.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime

/*
 * Everything the launcher remembers, as plain data. Saved as one JSON file (Store) and in backups.
 * Every field has a default so older files and backups keep loading after the format grows.
 */

enum class ClockStyle { GLASS, THIN, MONO, WORDS, STACKED }
enum class IconStyle { ORIGINAL, THEMED, LETTERS }
enum class IconShape { DEFAULT, CIRCLE, ROUNDED_SQUARE }
enum class BlockType { CLOCK, APPS, NOTE, WIDGET, MEDIA, CALENDAR, FREQUENT, SIGNALS }
enum class BlockSize { HALF, FULL }
enum class AppsDisplay { ROW, GRID, FOLDER }
enum class Gesture { SWIPE_UP, SWIPE_DOWN, DOUBLE_TAP, SWIPE_LEFT, SWIPE_RIGHT, ROWS_LEFT, ROWS_RIGHT, CLOCK_TAP, DATE_TAP }
enum class ActionKind { NONE, DRAWER, SEARCH, NOTIFICATIONS, QUICK_SETTINGS, LOCK, APP, EDIT, MODES, DND, MODE_NEXT, MODE_PREV, ALARMS, CALENDAR }
enum class BackgroundKind { BLACK, PHOTO, WALLPAPER }
enum class TriggerKind { MANUAL, TIME, BLUETOOTH, DND, LOCATION, CALENDAR }

internal const val WORKDAY_MODE_ID = "work"

data class Block(
    val id: String,
    val type: BlockType,
    val size: BlockSize = BlockSize.FULL,
    val title: String = "",
    val apps: List<String> = emptyList(),
    val display: AppsDisplay = AppsDisplay.ROW,
    val text: String = "",
    val widgetId: Int = -1,
    val heightDp: Int = 180,
    val showGreeting: Boolean = true,
    val showSmartLine: Boolean = true,
)

data class Background(
    val kind: BackgroundKind = BackgroundKind.BLACK,
    val photo: String = "",
    val dim: Int = 45,
    val blur: Int = 0,
)

data class ModePlace(val latitude: Double, val longitude: Double, val radiusMeters: Int = 200)

data class Mode(
    val id: String,
    val name: String,
    val icon: String = "home",
    val trigger: TriggerKind = TriggerKind.MANUAL,
    /** Bit 0 is Monday ... bit 6 is Sunday. */
    val days: Int = 0b1111111,
    val startMin: Int = 9 * 60,
    val endMin: Int = 17 * 60,
    val btName: String = "",
    val btAddress: String = "",
    val enabled: Boolean = true,
    val blocks: List<Block> = emptyList(),
    val dock: List<String> = emptyList(),
    /** Null means "same as the first mode". */
    val background: Background? = null,
    /** When not empty, the app drawer shows only these apps until "Show all" is tapped. */
    val focusApps: List<String> = emptyList(),
    /** The minimal look: thin clock and your pinned apps as a list of names, nothing else. */
    val minimal: Boolean = false,
    /** Null follows the default: regular modes share the main mode's pins. */
    val shareMainPins: Boolean? = null,
    val place: ModePlace? = null,
    /** Stays on while Do Not Disturb is on instead of giving way to the Do Not Disturb mode. */
    val keepOnDnd: Boolean = false,
    /**
     * Do Not Disturb trigger: the launcher turns on its own Do Not Disturb on [days] from [startMin]
     * to [endMin], so the Do Not Disturb gesture can always end it (Android only lets an app end
     * Do Not Disturb it started).
     */
    val quietHours: Boolean = false,
    /** Calendar trigger: only events you're busy for (not ones marked free). */
    val eventBusyOnly: Boolean = true,
    /** Calendar trigger: only events whose title contains this. Blank means any event. */
    val eventMatch: String = "",
    /** Opening an app from Settings.pauseApps shows a pause first while this mode is on. */
    val pauseDistracting: Boolean = false,
)

data class GestureAction(val kind: ActionKind, val app: String = "")

data class WebShortcut(val id: String, val name: String, val keyword: String, val template: String)

data class Settings(
    val name: String = "",
    val accent: Long = 0xFF8AB4FF,
    val accentFromPhoto: Boolean = false,
    val clockStyle: ClockStyle = ClockStyle.GLASS,
    val iconStyle: IconStyle = IconStyle.ORIGINAL,
    /** Round by default, so every icon matches; DEFAULT keeps each app's own shape. */
    val iconShape: IconShape = IconShape.CIRCLE,
    /** Icon artwork as a percentage of its usual size; app slots keep their full tap area. */
    val iconSizePercent: Int = 100,
    val columns: Int = 5,
    val showLabels: Boolean = true,
    val showStatusBar: Boolean = true,
    /** Off by default: the dock's search button opens the drawer with the keyboard instead. */
    val keyboardOnOpen: Boolean = false,
    val notificationDots: Boolean = true,
    val gestures: Map<Gesture, GestureAction> = DEFAULT_GESTURES,
    val searchEngine: String = "brave",
    val webShortcuts: List<WebShortcut> = DEFAULT_WEB_SHORTCUTS,
    val onboarded: Boolean = false,
    val searchContacts: Boolean = true,
    val searchCalendar: Boolean = true,
    /** The "glass over your photo" card on the home screen has been answered. */
    val glassHint: Boolean = false,
    /** Rows of apps you pin at the bottom of the home screen. */
    val pinnedRows: Int = 2,
    /** A row of your most used apps under the pinned ones. */
    val frequentRow: Boolean = true,
    /** Rows of favorites at the top of the app drawer, above A to Z. */
    val favoriteRows: Int = 4,
    /** Empty favorite spots fill with apps you use often that aren't already on the home screen. */
    val favoritesAutoFill: Boolean = true,
    /** A to Z in the drawer as an index: one app per line, letters in the margin. Off: a grid. */
    val drawerList: Boolean = true,
    /** The drawer's search bar at the top, as in Kvaesitso. Off: at the bottom, under your thumb. */
    val drawerSearchTop: Boolean = true,
    /** Names under the apps on the home screen. */
    val homeLabels: Boolean = false,
    val driveAndroidAuto: Boolean = true,
    val driveApps: Map<DriveTile, String> = emptyMap(),
    /** Apps that get a pause before opening, in modes with Mode.pauseDistracting. */
    val pauseApps: Set<String> = emptySet(),
    /** After Do Not Disturb, a card on home sums up the notifications that came in. */
    val missedCard: Boolean = true,
)

data class LauncherData(
    val settings: Settings = Settings(),
    val modes: List<Mode> = emptyList(),
    /** A mode picked by hand; it wins over every schedule until cleared. */
    val manualMode: String = "",
    val hidden: Set<String> = emptySet(),
    val renames: Map<String, String> = emptyMap(),
    val tags: Map<String, Set<String>> = emptyMap(),
    val usage: Map<String, Int> = emptyMap(),
    val lastUsed: Map<String, Long> = emptyMap(),
    val dockSeeded: Boolean = false,
    /** When [manualMode] was picked, so a later Do Not Disturb can win over it (and not an earlier one). */
    val manualAt: Long = 0L,
    /**
     * The minimal Do Not Disturb look was left for now: the full home shows while Do Not Disturb
     * stays on (say, from a schedule the launcher isn't allowed to turn off). Cleared when it ends.
     */
    val quietDismissed: Boolean = false,
    /** The most-used row as last shown. It only changes while the screen is off (FrequentRow). */
    val frequent: List<String> = emptyList(),
    /** Apps you put in the drawer's favorites, in order. Separate from the home screen's pinned apps. */
    val drawerFavorites: List<String> = emptyList(),
    /** The last version of Preset applied, so it's applied once. */
    val presetVersion: Int = 0,
    /** When and where you open each app, for the most-used row (Habits). */
    val habits: Map<String, AppHabit> = emptyMap(),
    /** Apps you keep off the most-used row. They stay in the drawer and search. */
    val notFrequent: Set<String> = emptySet(),
    /**
     * The "Your apps" block has been placed under the clock once; after that it's yours to move or
     * remove. Files from before it existed load with false and get it once.
     */
    val signalsBlockAdded: Boolean = true,
) {
    fun mode(id: String): Mode? = modes.firstOrNull { it.id == id }
    /** Regular modes share the first mode's pins unless they have opted out. */
    fun pinnedOwner(mode: Mode): Mode {
        if (mode.id == DRIVE_MODE_ID || mode.shareMainPins == false) return mode
        return modes.firstOrNull() ?: mode
    }
    fun pinnedOf(mode: Mode): List<String> = pinnedOwner(mode).dock
    /** A mode's own saved pins while it shows the main mode's instead, when the two differ. */
    fun hiddenOwnPins(mode: Mode): List<String> =
        if (pinnedOwner(mode).id != mode.id && mode.dock.isNotEmpty() && mode.dock != pinnedOf(mode)) mode.dock else emptyList()
    fun pinnedLimit(): Int = settings.pinnedRows * settings.columns
    fun favoritesLimit(): Int = settings.favoriteRows * settings.columns

    companion object {
        /** Drawer favorites scroll with the list, so they can run long: 20 rows is 100 apps at five across. */
        const val MAX_FAVORITE_ROWS = 20
    }
    fun backgroundOf(mode: Mode): Background = mode.background ?: modes.firstOrNull()?.background ?: Background()
    fun labelOf(key: String, original: String): String = renames[key]?.takeIf { it.isNotBlank() } ?: original
    fun allTags(): List<String> = tags.values.flatten().toSortedSet(String.CASE_INSENSITIVE_ORDER).toList()
}

val DEFAULT_GESTURES: Map<Gesture, GestureAction> = mapOf(
    Gesture.SWIPE_UP to GestureAction(ActionKind.DRAWER),
    Gesture.SWIPE_DOWN to GestureAction(ActionKind.NOTIFICATIONS),
    Gesture.DOUBLE_TAP to GestureAction(ActionKind.LOCK),
    Gesture.SWIPE_LEFT to GestureAction(ActionKind.NONE),
    Gesture.SWIPE_RIGHT to GestureAction(ActionKind.NONE),
    // On the app rows: flip through your modes, like pages.
    Gesture.ROWS_LEFT to GestureAction(ActionKind.MODE_NEXT),
    Gesture.ROWS_RIGHT to GestureAction(ActionKind.MODE_PREV),
    // Tapping the clock opens your alarms; tapping the date opens your calendar.
    Gesture.CLOCK_TAP to GestureAction(ActionKind.ALARMS),
    Gesture.DATE_TAP to GestureAction(ActionKind.CALENDAR),
)

val DEFAULT_WEB_SHORTCUTS: List<WebShortcut> = listOf(
    WebShortcut("yt", "YouTube", "yt", "https://www.youtube.com/results?search_query=%s"),
    WebShortcut("maps", "Maps", "m", "geo:0,0?q=%s"),
    WebShortcut("wiki", "Wikipedia", "w", "https://en.wikipedia.org/wiki/Special:Search?search=%s"),
    WebShortcut("gh", "GitHub", "gh", "https://github.com/search?q=%s"),
)

/** Web search engines the launcher hands a query to. The launcher itself never goes online. */
val SEARCH_ENGINES: List<Pair<String, Pair<String, String>>> = listOf(
    "brave" to ("Brave Search" to "https://search.brave.com/search?q=%s"),
    "ddg" to ("DuckDuckGo" to "https://duckduckgo.com/?q=%s"),
    "google" to ("Google" to "https://www.google.com/search?q=%s"),
    "startpage" to ("Startpage" to "https://www.startpage.com/do/search?q=%s"),
    "kagi" to ("Kagi" to "https://kagi.com/search?q=%s"),
)

fun engineName(key: String): String = SEARCH_ENGINES.firstOrNull { it.first == key }?.second?.first ?: "the web"
fun engineTemplate(key: String): String =
    SEARCH_ENGINES.firstOrNull { it.first == key }?.second?.second ?: SEARCH_ENGINES.first().second.second

/** Accent colors offered in Look. */
val ACCENTS: List<Pair<String, Long>> = listOf(
    "Blue" to 0xFF8AB4FF,
    "Amber" to 0xFFF5B971,
    "Mint" to 0xFF7EE0B5,
    "Rose" to 0xFFF19BB0,
    "Violet" to 0xFFC3A6FF,
    "Coral" to 0xFFFF8A73,
    "Lime" to 0xFFC5E36B,
    "White" to 0xFFE6E6E6,
)

fun newId(prefix: String = "b"): String = prefix + java.lang.Long.toString(System.nanoTime() and 0xFFFFFFFFFFL, 36) +
    Integer.toString((Math.random() * 1296).toInt(), 36)

fun defaultBlocks(): List<Block> = listOf(
    Block(id = newId(), type = BlockType.CLOCK),
    Block(id = newId(), type = BlockType.MEDIA),
)

/**
 * Minimal modes with a pin list of their own that's still empty start with the first [count] of
 * [source], usually the main mode's first row.
 */
fun seedMinimalPins(modes: List<Mode>, source: List<String>, count: Int): List<Mode> = modes.mapIndexed { i, m ->
    if (i > 0 && m.minimal && m.shareMainPins == false && m.dock.isEmpty()) m.copy(dock = source.take(count)) else m
}

/** The minimal layout for Do Not Disturb, with its own short list of apps. */
fun quietMode(): Mode = Mode(
    id = "quiet", name = "Quiet", icon = "quiet", trigger = TriggerKind.DND, minimal = true, shareMainPins = false,
    background = Background(BackgroundKind.BLACK), blocks = listOf(Block(id = newId(), type = BlockType.CLOCK)),
)

fun defaultModes(): List<Mode> {
    val blocks = defaultBlocks()
    return listOf(
        Mode(id = "everyday", name = "Everyday", icon = "home", blocks = blocks, background = Background()),
        Mode(id = "morning", name = "Morning", icon = "sunrise", trigger = TriggerKind.TIME,
            startMin = 6 * 60, endMin = 9 * 60, enabled = false, blocks = blocks.map { it.copy(id = newId()) }),
        Mode(id = WORKDAY_MODE_ID, name = "Workday", icon = "briefcase", trigger = TriggerKind.TIME,
            days = 0b0011111, startMin = 9 * 60, endMin = 17 * 60, enabled = false, keepOnDnd = true,
            blocks = blocks.map { it.copy(id = newId()) }),
        Mode(id = "study", name = "Study", icon = "book", blocks = listOf(Block(id = newId(), type = BlockType.CLOCK))),
        Mode(id = "drive", name = "Drive", icon = "car", trigger = TriggerKind.BLUETOOTH, enabled = false, keepOnDnd = true,
            blocks = listOf(
                Block(id = newId(), type = BlockType.CLOCK, showGreeting = false),
                Block(id = newId(), type = BlockType.MEDIA),
            )),
        Mode(id = "night", name = "Night", icon = "moon", trigger = TriggerKind.TIME,
            startMin = 23 * 60, endMin = 6 * 60, enabled = false,
            blocks = listOf(Block(id = newId(), type = BlockType.CLOCK, showGreeting = false))),
        quietMode(),
    )
}

/* ---------------------------------------------------------------- JSON ---------------------------------------------------------------- */

private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: fallback

private fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optString(it, null) }
}

private fun List<String>.toJsonArray(): JSONArray = JSONArray().also { a -> forEach { a.put(it) } }

fun Block.toJson(): JSONObject = JSONObject()
    .put("id", id).put("type", type.name).put("size", size.name).put("title", title)
    .put("apps", apps.toJsonArray()).put("display", display.name).put("text", text)
    .put("widgetId", widgetId).put("heightDp", heightDp)
    .put("showGreeting", showGreeting).put("showSmartLine", showSmartLine)

fun blockFromJson(o: JSONObject): Block = Block(
    id = o.optString("id").ifBlank { newId() },
    type = enumOr(o.optString("type"), BlockType.NOTE),
    size = enumOr(o.optString("size"), BlockSize.FULL),
    title = o.optString("title"),
    apps = o.optJSONArray("apps").strings(),
    display = enumOr(o.optString("display"), AppsDisplay.ROW),
    text = o.optString("text"),
    widgetId = o.optInt("widgetId", -1),
    heightDp = o.optInt("heightDp", 180).coerceIn(60, 600),
    showGreeting = o.optBoolean("showGreeting", true),
    showSmartLine = o.optBoolean("showSmartLine", true),
)

fun Background.toJson(): JSONObject = JSONObject()
    .put("kind", kind.name).put("photo", photo).put("dim", dim).put("blur", blur)

fun backgroundFromJson(o: JSONObject?): Background? = o?.let {
    Background(
        kind = enumOr(it.optString("kind"), BackgroundKind.BLACK),
        photo = it.optString("photo"),
        dim = it.optInt("dim", 45).coerceIn(0, 90),
        blur = it.optInt("blur", 0).coerceIn(0, 25),
    )
}

fun Mode.toJson(): JSONObject = JSONObject()
    .put("id", id).put("name", name).put("icon", icon).put("trigger", trigger.name)
    .put("days", days).put("startMin", startMin).put("endMin", endMin)
    .put("btName", btName).put("btAddress", btAddress).put("enabled", enabled)
    .put("blocks", JSONArray().also { a -> blocks.forEach { a.put(it.toJson()) } })
    .put("dock", dock.toJsonArray())
    .put("background", background?.toJson() ?: JSONObject.NULL)
    .put("focusApps", focusApps.toJsonArray())
    .put("minimal", minimal)
    .put("shareMainPins", shareMainPins ?: JSONObject.NULL)
    .put("place", place?.let {
        JSONObject().put("latitude", it.latitude).put("longitude", it.longitude).put("radiusMeters", it.radiusMeters)
    } ?: JSONObject.NULL)
    .put("keepOnDnd", keepOnDnd)
    .put("quietHours", quietHours)
    .put("eventBusyOnly", eventBusyOnly).put("eventMatch", eventMatch)
    .put("pauseDistracting", pauseDistracting)

private fun placeFromJson(o: JSONObject?): ModePlace? {
    if (o == null) return null
    val lat = o.optDouble("latitude")
    val lon = o.optDouble("longitude")
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    return ModePlace(lat, lon, o.optInt("radiusMeters", 200).coerceIn(100, 1000))
}

fun modeFromJson(o: JSONObject): Mode {
    val blocksJson = o.optJSONArray("blocks")
    return Mode(
        id = o.optString("id").ifBlank { newId("m") },
        name = o.optString("name").ifBlank { "Mode" },
        icon = o.optString("icon").ifBlank { "home" },
        trigger = enumOr(o.optString("trigger"), TriggerKind.MANUAL),
        days = o.optInt("days", 0b1111111) and 0b1111111,
        startMin = o.optInt("startMin", 540).coerceIn(0, 1439),
        endMin = o.optInt("endMin", 1020).coerceIn(0, 1439),
        btName = o.optString("btName"),
        btAddress = o.optString("btAddress"),
        enabled = o.optBoolean("enabled", true),
        blocks = if (blocksJson == null) emptyList() else (0 until blocksJson.length()).mapNotNull {
            blocksJson.optJSONObject(it)?.let(::blockFromJson)
        },
        dock = o.optJSONArray("dock").strings(),
        background = if (o.isNull("background")) null else backgroundFromJson(o.optJSONObject("background")),
        focusApps = o.optJSONArray("focusApps").strings(),
        minimal = o.optBoolean("minimal", false),
        shareMainPins = if (o.isNull("shareMainPins")) null else o.optBoolean("shareMainPins"),
        place = placeFromJson(o.optJSONObject("place")),
        keepOnDnd = o.optBoolean("keepOnDnd", false),
        quietHours = o.optBoolean("quietHours", false),
        eventBusyOnly = o.optBoolean("eventBusyOnly", true),
        eventMatch = o.optString("eventMatch").trim().take(80),
        pauseDistracting = o.optBoolean("pauseDistracting", false),
    )
}

fun Settings.toJson(): JSONObject = JSONObject()
    .put("name", name).put("accent", accent).put("accentFromPhoto", accentFromPhoto)
    .put("clockStyle", clockStyle.name).put("iconStyle", iconStyle.name).put("columns", columns)
    .put("iconSizePercent", iconSizePercent)
    .put("iconShape", iconShape.name).put("iconShapeV2", true)
    .put("showLabels", showLabels).put("showStatusBar", showStatusBar).put("keyboardOnOpen", keyboardOnOpen)
    .put("notificationDots", notificationDots)
    .put("gestures", JSONObject().also { g ->
        gestures.forEach { (k, v) -> g.put(k.name, JSONObject().put("kind", v.kind.name).put("app", v.app)) }
    })
    .put("searchEngine", searchEngine)
    .put("webShortcuts", JSONArray().also { a ->
        webShortcuts.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("keyword", it.keyword).put("template", it.template))
        }
    })
    .put("onboarded", onboarded).put("searchContacts", searchContacts).put("searchCalendar", searchCalendar)
    .put("glassHint", glassHint)
    .put("pinnedRows", pinnedRows).put("frequentRow", frequentRow)
    .put("favoriteRows", favoriteRows).put("favoritesAutoFill", favoritesAutoFill)
    .put("drawerList", drawerList).put("drawerSearchTop", drawerSearchTop).put("homeLabels", homeLabels)
    .put("driveAndroidAuto", driveAndroidAuto)
    .put("driveApps", JSONObject().also { apps -> driveApps.forEach { (tile, key) -> apps.put(tile.name, key) } })
    .put("pauseApps", pauseApps.toList().toJsonArray())
    .put("missedCard", missedCard)

fun settingsFromJson(o: JSONObject?): Settings {
    if (o == null) return Settings()
    val d = Settings()
    val gestures = DEFAULT_GESTURES.toMutableMap()
    o.optJSONObject("gestures")?.let { g ->
        Gesture.entries.forEach { gesture ->
            g.optJSONObject(gesture.name)?.let {
                gestures[gesture] = GestureAction(enumOr(it.optString("kind"), ActionKind.NONE), it.optString("app"))
            }
        }
    }
    val shortcuts = o.optJSONArray("webShortcuts")?.let { a ->
        (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let {
                WebShortcut(it.optString("id").ifBlank { newId("w") }, it.optString("name"), it.optString("keyword"), it.optString("template"))
            }
        }.filter { it.name.isNotBlank() && it.template.contains("%s") }
    } ?: d.webShortcuts
    return Settings(
        name = o.optString("name"),
        accent = o.optLong("accent", d.accent),
        accentFromPhoto = o.optBoolean("accentFromPhoto", false),
        clockStyle = enumOr(o.optString("clockStyle"), d.clockStyle),
        iconStyle = enumOr(o.optString("iconStyle"), d.iconStyle),
        // Before v2, "Default" was simply the default rather than a choice, so it becomes round once.
        iconShape = enumOr(o.optString("iconShape"), d.iconShape).let {
            if (it == IconShape.DEFAULT && !o.optBoolean("iconShapeV2", false)) IconShape.CIRCLE else it
        },
        iconSizePercent = o.optInt("iconSizePercent", d.iconSizePercent).coerceIn(60, 100),
        columns = o.optInt("columns", d.columns).coerceIn(3, 6),
        showLabels = o.optBoolean("showLabels", d.showLabels),
        showStatusBar = o.optBoolean("showStatusBar", d.showStatusBar),
        keyboardOnOpen = o.optBoolean("keyboardOnOpen", d.keyboardOnOpen),
        notificationDots = o.optBoolean("notificationDots", d.notificationDots),
        gestures = gestures,
        searchEngine = o.optString("searchEngine").ifBlank { d.searchEngine },
        webShortcuts = shortcuts,
        onboarded = o.optBoolean("onboarded", false),
        searchContacts = o.optBoolean("searchContacts", true),
        searchCalendar = o.optBoolean("searchCalendar", true),
        glassHint = o.optBoolean("glassHint", false),
        pinnedRows = o.optInt("pinnedRows", d.pinnedRows).coerceIn(1, 3),
        frequentRow = o.optBoolean("frequentRow", d.frequentRow),
        favoriteRows = o.optInt("favoriteRows", d.favoriteRows).coerceIn(1, LauncherData.MAX_FAVORITE_ROWS),
        favoritesAutoFill = o.optBoolean("favoritesAutoFill", d.favoritesAutoFill),
        drawerList = o.optBoolean("drawerList", d.drawerList),
        drawerSearchTop = o.optBoolean("drawerSearchTop", d.drawerSearchTop),
        homeLabels = o.optBoolean("homeLabels", d.homeLabels),
        driveAndroidAuto = o.optBoolean("driveAndroidAuto", d.driveAndroidAuto),
        driveApps = buildMap {
            val apps = o.optJSONObject("driveApps")
            for (tile in DriveTile.entries) {
                val key = apps?.optString(tile.name).orEmpty()
                if (key.isNotBlank()) put(tile, key)
            }
        },
        pauseApps = o.optJSONArray("pauseApps").strings().filter { it.isNotBlank() }.toSet(),
        missedCard = o.optBoolean("missedCard", d.missedCard),
    )
}

fun LauncherData.toJson(): JSONObject = JSONObject()
    .put("format", FORMAT)
    .put("settings", settings.toJson())
    .put("modes", JSONArray().also { a -> modes.forEach { a.put(it.toJson()) } })
    .put("manualMode", manualMode)
    .put("hidden", hidden.toList().toJsonArray())
    .put("renames", JSONObject().also { r -> renames.forEach { (k, v) -> r.put(k, v) } })
    .put("tags", JSONObject().also { t -> tags.forEach { (k, v) -> t.put(k, v.toList().toJsonArray()) } })
    .put("usage", JSONObject().also { u -> usage.forEach { (k, v) -> u.put(k, v) } })
    .put("lastUsed", JSONObject().also { u -> lastUsed.forEach { (k, v) -> u.put(k, v) } })
    .put("dockSeeded", dockSeeded)
    .put("manualAt", manualAt)
    .put("quietDismissed", quietDismissed)
    .put("frequent", frequent.toJsonArray())
    .put("drawerFavorites", drawerFavorites.toJsonArray())
    .put("presetVersion", presetVersion)
    .put("habits", Habits.toJson(habits, System.currentTimeMillis()))
    .put("notFrequent", notFrequent.toList().toJsonArray())
    .put("signalsBlockAdded", signalsBlockAdded)

/**
 * 2: the keyboard no longer opens with every swipe into the drawer (0.2.0).
 * 3: apps pinned in rows at the bottom; the most-used row replaces Frequent blocks; a Quiet mode
 *    goes minimal with Do Not Disturb (0.3.0).
 * 4: the glass clock replaces the thin one as the default (0.4.0).
 * 5: the keyboard comes up only from search, so "Keyboard opens with the drawer" is reset (0.4.3).
 * 6: "Stay on during Do Not Disturb" is a setting per mode, on for Workday and Drive (0.4.15).
 */
const val FORMAT = 6

fun launcherDataFromJson(o: JSONObject): LauncherData {
    val format = o.optInt("format", 1)
    val modesJson = o.optJSONArray("modes")
    var modes = if (modesJson == null) emptyList() else (0 until modesJson.length()).mapNotNull {
        modesJson.optJSONObject(it)?.let(::modeFromJson)
    }
    if (modes.isEmpty()) modes = defaultModes()
    else if (format < 3) {
        modes = modes.map { m -> m.copy(blocks = m.blocks.filterNot { it.type == BlockType.FREQUENT }) }
        if (modes.none { it.trigger == TriggerKind.DND }) modes = modes + quietMode()
    }
    if (format < 6) {
        // Workday and Drive used to stay on during Do Not Disturb because of their ids.
        modes = modes.map { if (it.id == WORKDAY_MODE_ID || it.id == "drive") it.copy(keepOnDnd = true) else it }
        // Quiet gets a short list of its own, starting from the first row of the main pins.
        modes = modes.map { if (it.trigger == TriggerKind.DND && it.minimal && it.shareMainPins == null) it.copy(shareMainPins = false) else it }
        modes = seedMinimalPins(modes, modes.first().dock, settingsFromJson(o.optJSONObject("settings")).columns)
    }
    // The first mode is the fallback for every schedule, so it never has a trigger and is always on.
    modes = listOf(modes.first().copy(trigger = TriggerKind.MANUAL, enabled = true,
        background = modes.first().background ?: Background())) + modes.drop(1)
    fun obj(name: String) = o.optJSONObject(name)
    val renames = mutableMapOf<String, String>()
    obj("renames")?.let { r -> r.keys().forEach { k -> r.optString(k).takeIf { it.isNotBlank() }?.let { renames[k] = it } } }
    val tags = mutableMapOf<String, Set<String>>()
    obj("tags")?.let { t -> t.keys().forEach { k -> t.optJSONArray(k).strings().filter { it.isNotBlank() }.toSet().takeIf { it.isNotEmpty() }?.let { tags[k] = it } } }
    val usage = mutableMapOf<String, Int>()
    obj("usage")?.let { u -> u.keys().forEach { k -> usage[k] = u.optInt(k) } }
    val lastUsed = mutableMapOf<String, Long>()
    obj("lastUsed")?.let { u -> u.keys().forEach { k -> lastUsed[k] = u.optLong(k) } }
    return LauncherData(
        settings = settingsFromJson(obj("settings"))
            .let { if (format < 2) it.copy(keyboardOnOpen = false) else it }
            .let { if (format < 4 && it.clockStyle == ClockStyle.THIN) it.copy(clockStyle = ClockStyle.GLASS) else it }
            .let { if (format < 5) it.copy(keyboardOnOpen = false) else it },
        modes = modes,
        manualMode = o.optString("manualMode"),
        hidden = o.optJSONArray("hidden").strings().toSet(),
        renames = renames,
        tags = tags,
        usage = usage,
        lastUsed = lastUsed,
        dockSeeded = o.optBoolean("dockSeeded", false),
        manualAt = o.optLong("manualAt", 0L),
        quietDismissed = o.optBoolean("quietDismissed", false),
        frequent = o.optJSONArray("frequent").strings(),
        drawerFavorites = o.optJSONArray("drawerFavorites").strings(),
        presetVersion = o.optInt("presetVersion", 0),
        habits = Habits.fromJson(o.optJSONObject("habits")),
        notFrequent = o.optJSONArray("notFrequent").strings().filter { it.isNotBlank() }.toSet(),
        signalsBlockAdded = o.optBoolean("signalsBlockAdded", false),
    ).let { if (it.signalsBlockAdded) it else it.copy(modes = withSignalsBlock(it.modes), signalsBlockAdded = true) }
}

/**
 * Puts a "Your apps" block right under the clock in each full home that has a clock and none yet.
 * It shows nothing until one of your apps shares a signal.
 */
fun withSignalsBlock(modes: List<Mode>): List<Mode> = modes.map { m ->
    val clock = m.blocks.indexOfFirst { it.type == BlockType.CLOCK }
    if (m.minimal || m.id == "drive" || clock < 0 || m.blocks.any { it.type == BlockType.SIGNALS }) m
    else m.copy(blocks = m.blocks.toMutableList().apply { add(clock + 1, Block(id = newId(), type = BlockType.SIGNALS)) })
}

/**
 * The drawer's favorites page: the apps you put there, in your order, then (if auto-fill is on)
 * the apps you use most that aren't already on the home screen, until the page is full.
 */
object DrawerFavorites {
    fun shown(data: LauncherData, onHome: Set<String>, installed: Set<String>, size: Int): List<String> {
        val mine = data.drawerFavorites.filter { it in installed && it !in data.hidden }.distinct().take(size)
        if (!data.settings.favoritesAutoFill || mine.size >= size) return mine
        val fill = FrequentRow.lifetime(data, onHome + mine, installed).take(size - mine.size)
        return mine + fill
    }

    /**
     * Your list after dragging [key] onto position [target] of the page as shown. Everything up to
     * the last app you placed is kept in that order, so it stays where you put it.
     */
    fun move(shown: List<String>, mine: List<String>, key: String, target: Int): List<String> {
        val list = shown.toMutableList()
        if (!list.remove(key)) return mine
        list.add(target.coerceIn(0, list.size), key)
        val keep = mine.toSet() + key
        val last = list.indexOfLast { it in keep }
        return list.take(last + 1)
    }
}

/**
 * The most-used row, kept steady: an app that stays among the top few keeps its slot, and only
 * the slots of apps that dropped out are refilled, in order of use.
 */
object FrequentRow {
    /** All-time launch counts. Steady, for the drawer's favorites. */
    fun lifetime(data: LauncherData, skip: Set<String>, installed: Set<String>): List<String> =
        data.usage.entries.asSequence()
            .filter { it.key !in data.hidden && it.key !in skip && it.key in installed && it.value > 0 }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { data.lastUsed[it.key] ?: 0L })
            .map { it.key }
            .toList()

    /** For the most-used row: what you open at this hour and in this mode, recent habits first. */
    fun ranking(
        data: LauncherData, skip: Set<String>, installed: Set<String>,
        modeId: String = "", time: LocalDateTime = LocalDateTime.now(), now: Long = System.currentTimeMillis(),
    ): List<String> {
        val candidates = (data.habits.keys + data.usage.keys)
            .filter { it !in data.hidden && it !in data.notFrequent && it !in skip && it in installed }
        return Habits.ranking(data, candidates, now, time, modeId)
    }

    /** The pages after the row: the next apps in the ranking, [size] at a time, at most [count] pages. */
    fun morePages(shown: List<String>, ranking: List<String>, size: Int, count: Int): List<List<String>> =
        ranking.filterNot { it in shown }.chunked(size.coerceAtLeast(1)).take(count)

    fun update(old: List<String>, ranking: List<String>, size: Int): List<String> {
        val top = ranking.take(size)
        val kept: MutableList<String?> = old.take(size).map { if (it in top) it else null }.toMutableList()
        while (kept.size < size) kept.add(null)
        val fresh = top.filterNot { it in kept }.iterator()
        for (i in kept.indices) if (kept[i] == null && fresh.hasNext()) kept[i] = fresh.next()
        return kept.filterNotNull()
    }

    /**
     * What to show now: the saved row, with apps since pinned, hidden or uninstalled replaced in
     * their slot by the next in the ranking, as [update] will do, so nothing else moves.
     */
    fun shown(
        saved: List<String>, ranking: List<String>, skip: Set<String>, installed: Set<String>, size: Int,
        hidden: Set<String> = emptySet(),
    ): List<String> {
        fun ok(key: String) = key !in skip && key !in hidden && key in installed
        val slots: MutableList<String?> = saved.take(size).map { key -> key.takeIf { ok(it) } }.toMutableList()
        val fresh = ranking.filter { ok(it) && it !in slots }.iterator()
        for (i in slots.indices) if (slots[i] == null && fresh.hasNext()) slots[i] = fresh.next()
        while (slots.size < size && fresh.hasNext()) slots.add(fresh.next())
        return slots.filterNotNull()
    }
}
