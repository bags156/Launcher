package dev.bags156.launcher.data

/** How a signal wants to be shown. */
enum class SignalState {
    /** All good, like a locked car. */
    OK,
    /** Needs you, like an unlocked car. Shown first, in warm red. */
    ATTENTION,
    /** Something is happening, like a lock in progress or a mug heating up. */
    BUSY,
    /** Nothing to report, like a score that hasn't synced yet. */
    IDLE;

    companion object {
        fun parse(text: String?): SignalState = when (text?.trim()?.lowercase()) {
            "ok" -> OK
            "attention" -> ATTENTION
            "busy" -> BUSY
            else -> IDLE
        }
    }
}

/** One live value an app of yours shares with the launcher. The contract is in docs/signals.md. */
data class Signal(
    val pkg: String,
    val id: String,
    val title: String,
    val value: String,
    val detail: String? = null,
    /** A few words for under the value where room is tight, like "4h ago"; the title when absent. */
    val caption: String? = null,
    val state: SignalState = SignalState.IDLE,
    /** 0 to 1 for the ring around the icon, or null for no ring. */
    val progress: Float? = null,
    /** A button label, such as "Lock". Tapping it asks the app to do it. */
    val action: String? = null,
    val updated: Long = 0L,
    /**
     * What a tap opens instead of the sharing app: a package name, or a kind of app the launcher
     * finds for you ("weather"). See [opener].
     */
    val opens: String? = null,
) {
    val key: String get() = "$pkg/$id"
}

/** An app that shares signals, and where to read them. */
data class SignalSource(val pkg: String, val authority: String, val name: String)

object Signals {
    const val PATH = "signals"
    const val METHOD_ACTION = "action"

    /** Your apps that share signals, in the order the strip shows them. */
    /** In tile order: Oura's numbers first, then the car, then the mug. */
    val SOURCES = listOf(
        SignalSource("io.github.bags156.oura", "io.github.bags156.oura.signals", "Oura Ring"),
        SignalSource("io.github.bags156.hyundailock", "io.github.bags156.hyundailock.signals", "Hyundai Lock"),
        SignalSource("io.github.bags156.embermug", "io.github.bags156.embermug.signals", "Ember Mug"),
    )

    /**
     * Values that step aside while another is showing, as (hidden, while showing) row ids: the
     * weather makes room for the mug while it's connected, so the strip keeps six roomy values.
     * The mug sits right where the weather was, at the end.
     */
    val YIELDS = listOf("weather" to "mug")

    /**
     * The order of [sources], and each app's own order within it, so values never trade places.
     * One that needs you turns red where it is. Values in [YIELDS] step aside while their
     * replacement is showing.
     */
    fun ordered(signals: List<Signal>, sources: List<SignalSource>): List<Signal> {
        fun place(s: Signal) = sources.indexOfFirst { it.pkg == s.pkg }.let { if (it < 0) Int.MAX_VALUE else it }
        val ids = signals.map { it.id }.toSet()
        val hidden = YIELDS.filter { (_, showing) -> showing in ids }.map { it.first }.toSet()
        return signals.filter { it.id !in hidden }.sortedBy { place(it) }
    }

    /**
     * How many of [n] values go in each line of the strip: one line up to seven (cells size to
     * their text, so seven still fit), then two, the first one fuller.
     */
    /**
     * True for a stand-in like "—" or "…" that holds a value's place until there is one: nothing to
     * read, so the strip draws it softer. A real reading ("37°C", "Locked", "84") is always drawn
     * at full strength, whatever its state, so it stays readable over a bright photo.
     */
    fun isPlaceholder(value: String): Boolean = value.none { it.isLetterOrDigit() }

    fun stripLines(n: Int): List<Int> = when {
        n <= 0 -> emptyList()
        n <= 7 -> listOf(n)
        else -> listOf((n + 1) / 2, n / 2)
    }

    /**
     * One row of an app's signals cursor as a [Signal], or null when a required column is missing.
     * [column] returns a column's value by name, or null when the column isn't there.
     */
    /**
     * The package a tap on a value opens, for a row that asks for something other than its own app.
     * A package name opens that app if it's installed. "weather" opens your weather app: the one
     * whose widget you placed, else one called Weather, else any app with weather in its name.
     * Null means open the sharing app. [apps] are (package, label) of your apps.
     */
    fun opener(opens: String?, apps: List<Pair<String, String>>, widgetPackages: Collection<String> = emptyList()): String? {
        val want = opens?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val installed = apps.map { it.first }.toSet()
        if ('.' in want) return want.takeIf { it in installed }
        if (!want.equals("weather", ignoreCase = true)) return null
        val weathery = apps.filter { (pkg, label) -> "weather" in pkg.lowercase() || "weather" in label.lowercase() }
        return widgetPackages.firstOrNull { w -> weathery.any { it.first == w } }
            ?: weathery.firstOrNull { it.second.equals("Weather", ignoreCase = true) }?.first
            ?: weathery.sortedBy { it.second.lowercase() }.firstOrNull()?.first
    }

    fun fromRow(pkg: String, column: (String) -> Any?): Signal? {
        fun text(name: String, max: Int): String? = (column(name) as? String)?.trim()?.take(max)?.takeIf { it.isNotEmpty() }
        val id = text("id", 40) ?: return null
        val title = text("title", 24) ?: return null
        val value = text("value", 24) ?: return null
        val progress = when (val p = column("progress")) {
            is Number -> p.toFloat()
            is String -> p.toFloatOrNull()
            else -> null
        }?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
        val updated = when (val u = column("updated")) {
            is Number -> u.toLong()
            is String -> u.toLongOrNull() ?: 0L
            else -> 0L
        }
        return Signal(
            pkg = pkg,
            id = id,
            title = title,
            value = value,
            detail = text("detail", 40),
            caption = text("caption", 14),
            state = SignalState.parse(column("state") as? String),
            progress = progress,
            action = text("action", 14),
            updated = updated,
            opens = text("opens", 120),
        )
    }
}
