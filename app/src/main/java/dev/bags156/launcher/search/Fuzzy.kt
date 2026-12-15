package dev.bags156.launcher.search

import java.text.Normalizer

/**
 * Scores how well a name matches what was typed. Higher is better; 0 means no match.
 * Order of preference: exact name, start of the name, start of a word, initials ("gm" for
 * Google Maps), anywhere in the name, then letters in order with gaps.
 */
object Fuzzy {
    private val marks = Regex("\\p{Mn}+")

    fun normalize(s: String): String =
        marks.replace(Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD), "")

    fun score(query: String, name: String): Int {
        val q = normalize(query).trim()
        if (q.isEmpty()) return 0
        val n = normalize(name)
        if (n == q) return 1000
        if (n.startsWith(q)) return 900 - (n.length - q.length).coerceAtMost(80)
        val words = n.split(' ', '-', '_', '.', '&', '/').filter { it.isNotEmpty() }
        if (words.any { it.startsWith(q) }) return 700 - (n.length - q.length).coerceAtMost(80)
        val compact = n.replace(" ", "")
        if (compact.startsWith(q.replace(" ", ""))) return 650
        val initials = words.joinToString("") { it.take(1) }
        if (q.length >= 2 && initials.startsWith(q)) return 600
        val idx = n.indexOf(q)
        if (idx >= 0) return 500 - idx.coerceAtMost(60)
        if (q.length < 2) return 0
        // Letters in order, preferring fewer gaps.
        var gaps = 0
        var j = 0
        var last = -1
        for (c in q) {
            if (c == ' ') continue
            val found = n.indexOf(c, j)
            if (found < 0) return 0
            if (last >= 0 && found != last + 1) gaps++
            last = found
            j = found + 1
        }
        return (300 - gaps * 40).coerceAtLeast(50)
    }
}
