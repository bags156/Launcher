package dev.bags156.launcher.data

/**
 * Keeps an app in its place when it changes which screen it opens from the launcher, as an app does
 * when it switches its home-screen icon or renames that screen in an update. A saved key that's no
 * longer installed moves to the same app's one current key, in the same profile. Keys of apps that are
 * gone entirely stay as they are, so a paused work profile or an app mid-update comes back where it
 * was. An app with several launcher screens is left alone, since there's no telling which one is meant.
 */
object MovedApps {
    private fun pkgOf(key: String) = key.substringBefore('/')
    private fun serialOf(key: String) = key.substringAfterLast('#', "")

    /** Saved key → that app's current key, for each saved key whose app moved. */
    fun moves(saved: Collection<String>, installed: Set<String>): Map<String, String> {
        if (installed.isEmpty()) return emptyMap()
        val byApp = installed.groupBy { pkgOf(it) to serialOf(it) }
        val out = HashMap<String, String>()
        for (key in saved) {
            if (key.isEmpty() || key in installed || '/' !in key) continue
            val now = byApp[pkgOf(key) to serialOf(key)]?.singleOrNull() ?: continue
            out[key] = now
        }
        return out
    }
}

private fun LauncherData.savedAppKeys(): Set<String> = buildSet {
    modes.forEach { m -> addAll(m.dock); addAll(m.focusApps); m.blocks.forEach { addAll(it.apps) } }
    addAll(frequent); addAll(drawerFavorites); addAll(hidden); addAll(notFrequent)
    addAll(renames.keys); addAll(tags.keys); addAll(usage.keys); addAll(lastUsed.keys); addAll(habits.keys)
    addAll(settings.pauseApps); addAll(settings.driveApps.values)
    settings.gestures.values.forEach { if (it.app.isNotEmpty()) add(it.app) }
}

/** This layout with every moved app's saved key changed to its current one (MovedApps); itself if none moved. */
fun LauncherData.followMovedApps(installed: Set<String>): LauncherData {
    val moves = MovedApps.moves(savedAppKeys(), installed)
    if (moves.isEmpty()) return this
    fun k(key: String) = moves[key] ?: key
    fun list(l: List<String>) = l.map(::k).distinct()
    fun set(s: Set<String>) = s.mapTo(LinkedHashSet(), ::k)
    // An entry already under the current key wins (or is combined), so moving never loses what's there.
    fun <V> map(m: Map<String, V>, merge: (kept: V, moved: V) -> V): Map<String, V> {
        val out = LinkedHashMap<String, V>()
        m.forEach { (key, v) -> if (key !in moves) out[key] = v }
        m.forEach { (key, v) -> moves[key]?.let { now -> out[now] = out[now]?.let { merge(it, v) } ?: v } }
        return out
    }
    return copy(
        modes = modes.map { m ->
            m.copy(dock = list(m.dock), focusApps = list(m.focusApps), blocks = m.blocks.map { b -> b.copy(apps = list(b.apps)) })
        },
        frequent = list(frequent),
        drawerFavorites = list(drawerFavorites),
        hidden = set(hidden),
        notFrequent = set(notFrequent),
        renames = map(renames) { kept, _ -> kept },
        tags = map(tags) { kept, moved -> kept + moved },
        usage = map(usage) { kept, moved -> kept + moved },
        lastUsed = map(lastUsed) { kept, moved -> maxOf(kept, moved) },
        habits = map(habits) { kept, _ -> kept },
        settings = settings.copy(
            pauseApps = set(settings.pauseApps),
            driveApps = settings.driveApps.mapValues { (_, key) -> k(key) },
            gestures = settings.gestures.mapValues { (_, g) -> if (g.app.isEmpty()) g else g.copy(app = k(g.app)) },
        ),
    )
}
