package dev.bags156.launcher.data

/**
 * Will's apps, as he had them in Kvaesitso: the first two rows go on the home screen and all of them
 * become the drawer's favorites, in this order. Apps are found by the name the phone shows (names cut
 * short in his screenshot match by their start), with the package as a second way to find the
 * well-known ones. Apps that aren't installed are skipped.
 */
object Preset {
    const val VERSION = 1

    class Want(val label: String, val prefix: Boolean = false, vararg val packages: String)

    val favorites: List<Want> = listOf(
        Want("Message Ce", prefix = true), Want("Camera"), Want("Calculator"), Want("Play Store", false, "com.android.vending"), Want("Phone"),
        Want("My Files"), Want("Find Hub", false, "com.google.android.apps.adm"), Want("MyHyundai"), Want("Brave", false, "com.brave.browser"), Want("Weather"),
        Want("Obtainium", false, "dev.imranr.obtainium"), Want("ESPN", false, "com.espn.score_center"), Want("YouTube", false, "com.google.android.youtube"),
        Want("Fantasy"), Want("Oura", false, "com.ouraring.oura"),
        Want("Settings"), Want("Amazon Sh", true, "com.amazon.mShop.android.shopping"), Want("xBloom Cof", prefix = true), Want("Ember Mug"), Want("Notes"),
        Want("IMDb", false, "com.imdb.mobile"), Want("Hyundai Lo", prefix = true), Want("Docs", false, "com.google.android.apps.docs.editors.docs"),
        Want("AnyList", false, "com.purplecover.anylist"), Want("Sheets", false, "com.google.android.apps.docs.editors.sheets"),
        Want("Audible", false, "com.audible.application"), Want("Daily Facts"), Want("Boardgame", prefix = true),
        Want("YT TV", false, "com.google.android.apps.youtube.unplugged"), Want("Authentica", true, "com.google.android.apps.authenticator2"),
        Want("Chooser"), Want("Photos", false, "com.google.android.apps.photos"), Want("Claude", false, "com.anthropic.claude"),
        Want("ChatGPT", false, "com.openai.chatgpt"), Want("Gmail", false, "com.google.android.gm"),
    )

    /** The home screen's pinned rows: the first two rows of the favorites. */
    val home: List<Want> = favorites.take(10)

    /** An installed app as the preset sees it. */
    data class App(val key: String, val label: String, val pkg: String, val mainProfile: Boolean = true)

    /** The keys of the wanted apps that are installed, in order, each app at most once. */
    fun resolve(wants: List<Want>, apps: List<App>, renames: Map<String, String> = emptyMap()): List<String> {
        val pool = apps.sortedBy { if (it.mainProfile) 0 else 1 }
        val used = HashSet<String>()
        fun names(a: App) = listOfNotNull(a.label, renames[a.key]).map { it.trim().lowercase() }
        return wants.mapNotNull { w ->
            val want = w.label.trim().lowercase()
            val free = pool.filter { it.key !in used }
            val found = free.firstOrNull { want in names(it) }
                ?: free.firstOrNull { it.pkg in w.packages }
                ?: if (w.prefix) free.firstOrNull { a -> names(a).any { it.startsWith(want) } } else null
            found?.key?.also { used += it }
        }
    }
}
