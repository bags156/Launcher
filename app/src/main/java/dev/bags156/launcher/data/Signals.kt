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
    val state: SignalState = SignalState.IDLE,
    /** 0 to 1 for the ring around the icon, or null for no ring. */
    val progress: Float? = null,
    /** A button label, such as "Lock". Tapping it asks the app to do it. */
    val action: String? = null,
    val updated: Long = 0L,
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
     * The order of [sources], and each app's own order within it, so tiles never trade places. A
     * tile that needs you says so in red where it is.
     */
    fun ordered(signals: List<Signal>, sources: List<SignalSource>): List<Signal> {
        fun place(s: Signal) = sources.indexOfFirst { it.pkg == s.pkg }.let { if (it < 0) Int.MAX_VALUE else it }
        return signals.sortedBy { place(it) }
    }

    /**
     * How [n] tiles fill rows: (tiles in the row, its columns). Up to four to a row and balanced, so
     * no row is left with one straggler (five is three and two); one or two tiles stay a third wide
     * instead of stretching across.
     */
    fun tileRows(n: Int): List<Pair<Int, Int>> {
        if (n <= 0) return emptyList()
        if (n <= 2) return listOf(n to 3)
        val rows = (n + 3) / 4
        val base = n / rows
        val extra = n % rows
        return List(rows) { i -> (base + if (i < extra) 1 else 0).let { it to it } }
    }

    /**
     * One row of an app's signals cursor as a [Signal], or null when a required column is missing.
     * [column] returns a column's value by name, or null when the column isn't there.
     */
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
            state = SignalState.parse(column("state") as? String),
            progress = progress,
            action = text("action", 14),
            updated = updated,
        )
    }
}
