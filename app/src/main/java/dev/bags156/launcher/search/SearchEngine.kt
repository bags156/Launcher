package dev.bags156.launcher.search

import android.content.Context
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.ShortcutEntry
import dev.bags156.launcher.data.engineName
import dev.bags156.launcher.data.engineTemplate

enum class SearchFilter(val label: String) { ALL("All"), APPS("Apps"), PEOPLE("People"), CALENDAR("Calendar"), SHORTCUTS("Shortcuts"), SETTINGS("Settings") }

data class WebTarget(val label: String, val template: String, val query: String)

data class SearchResults(
    val query: String = "",
    val calc: Calculator.Result? = null,
    val conversion: UnitConverter.Conversion? = null,
    val actions: List<QuickAction> = emptyList(),
    val apps: List<AppEntry> = emptyList(),
    val tags: List<Pair<String, List<AppEntry>>> = emptyList(),
    val shortcuts: List<ShortcutEntry> = emptyList(),
    val contacts: List<ContactHit> = emptyList(),
    val events: List<EventHit> = emptyList(),
    val settings: List<SettingHit> = emptyList(),
    val web: List<WebTarget> = emptyList(),
    val hiddenMatches: List<AppEntry> = emptyList(),
) {
    val isEmpty: Boolean
        get() = calc == null && conversion == null && actions.isEmpty() && apps.isEmpty() && tags.isEmpty() &&
            shortcuts.isEmpty() && contacts.isEmpty() && events.isEmpty() && settings.isEmpty()
}

/** Everything search looks through, in one place. The launcher has no internet access: web results hand off to your browser. */
object SearchEngine {
    fun run(
        context: Context,
        query: String,
        data: LauncherData,
        apps: List<AppEntry>,
        shortcuts: List<ShortcutEntry>,
        filter: SearchFilter,
        allowedApps: Set<String>?,
    ): SearchResults {
        val q = query.trim()
        if (q.isEmpty()) return SearchResults()
        val all = filter == SearchFilter.ALL

        val visible = apps.filter { it.key !in data.hidden && (allowedApps == null || it.key in allowedApps) }
        val scored = if (all || filter == SearchFilter.APPS) visible.map { app ->
            val label = data.labelOf(app.key, app.label)
            var s = maxOf(Fuzzy.score(q, label), if (label != app.label) Fuzzy.score(q, app.label) - 30 else 0)
            data.tags[app.key]?.let { tags -> s = maxOf(s, tags.maxOf { Fuzzy.score(q, it) } - 150) }
            if (s > 0) s += (data.usage[app.key] ?: 0).coerceAtMost(40) * 3
            app to s
        }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first } else emptyList()

        val tagHits = if (all || filter == SearchFilter.APPS) data.allTags()
            .filter { Fuzzy.score(q, it) >= 700 }
            .take(2)
            .map { tag -> tag to visible.filter { data.tags[it.key]?.any { t -> t.equals(tag, true) } == true } }
            .filter { it.second.isNotEmpty() } else emptyList()

        val hiddenMatches = if (all || filter == SearchFilter.APPS) apps.filter {
            it.key in data.hidden && Fuzzy.score(q, data.labelOf(it.key, it.label)) >= 700
        }.take(3) else emptyList()

        val shortcutHits = if (all || filter == SearchFilter.SHORTCUTS) shortcuts.asSequence()
            .map { it to maxOf(Fuzzy.score(q, it.label), Fuzzy.score(q, it.longLabel) - 20) }
            .filter { it.second >= (if (all) 500 else 300) }
            .sortedByDescending { it.second }
            .take(if (all) 3 else 20)
            .map { it.first }.toList() else emptyList()

        val contacts = if ((all || filter == SearchFilter.PEOPLE) && data.settings.searchContacts && q.length >= 2)
            Providers.contacts(context, q, if (all) 3 else 12) else emptyList()
        val events = if ((all || filter == SearchFilter.CALENDAR) && data.settings.searchCalendar && q.length >= 3)
            Providers.searchEvents(context, q, if (all) 3 else 12) else emptyList()
        val settings = if (all || filter == SearchFilter.SETTINGS) Providers.matchSettings(q, if (all) 2 else 10) else emptyList()

        val web = ArrayList<WebTarget>()
        val keyword = data.settings.webShortcuts.firstOrNull { q.startsWith(it.keyword + " ", ignoreCase = true) }
        if (keyword != null) web += WebTarget(keyword.name, keyword.template, q.substring(keyword.keyword.length + 1))
        web += WebTarget(engineName(data.settings.searchEngine), engineTemplate(data.settings.searchEngine), q)

        return SearchResults(
            query = q,
            calc = if (all) Calculator.evaluate(q) else null,
            conversion = if (all) UnitConverter.convert(q) else null,
            actions = if (all) QuickActions.parse(q) else emptyList(),
            apps = scored.take(if (all) 12 else 60),
            tags = tagHits,
            shortcuts = shortcutHits,
            contacts = contacts,
            events = events,
            settings = settings,
            web = web,
            hiddenMatches = hiddenMatches,
        )
    }
}
