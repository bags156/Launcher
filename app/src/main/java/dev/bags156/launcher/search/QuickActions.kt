package dev.bags156.launcher.search

import java.time.LocalDateTime

/** One-tap actions offered for what was typed: a phone number, an address, a time, a timespan, a link. */
sealed class QuickAction {
    data class Call(val number: String) : QuickAction()
    data class Message(val number: String) : QuickAction()
    data class Email(val address: String) : QuickAction()
    data class AddContact(val phone: String?, val email: String?) : QuickAction()
    data class OpenUrl(val url: String) : QuickAction()
    data class Alarm(val hour: Int, val minute: Int) : QuickAction()
    data class Timer(val seconds: Int) : QuickAction()
    data class Event(val hour: Int, val minute: Int, val tomorrow: Boolean) : QuickAction()
}

object QuickActions {
    private val phone = Regex("""^\+?[\d\s().-]{6,20}$""")
    private val email = Regex("""^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+$""")
    private val url = Regex("""^(https?://)?([A-Za-z0-9-]+\.)+[A-Za-z]{2,24}(:\d+)?(/\S*)?$""", RegexOption.IGNORE_CASE)
    private val time = Regex("""^(?:alarm\s+)?(?:at\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm|a|p)?$""", RegexOption.IGNORE_CASE)
    private val timer = Regex(
        """^(timer\s+)?(?:(\d+)\s*(?:h|hr|hrs|hour|hours))?\s*(?:(\d+)\s*(?:m|min|mins|minute|minutes))?\s*(?:(\d+)\s*(?:s|sec|secs|second|seconds))?$""",
        RegexOption.IGNORE_CASE
    )
    private val commonTlds = setOf(
        "com", "org", "net", "io", "dev", "app", "co", "me", "ai", "edu", "gov", "us", "uk", "de", "fr", "ca", "au",
        "info", "xyz", "tv", "gg", "so", "sh", "to", "ly", "fm", "news", "blog", "site", "page", "link", "tech", "store",
    )

    fun parse(query: String, now: LocalDateTime = LocalDateTime.now()): List<QuickAction> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<QuickAction>()

        if (email.matches(q)) {
            out += QuickAction.Email(q)
            out += QuickAction.AddContact(null, q)
            return out
        }

        val digits = q.count { it.isDigit() }
        if (phone.matches(q) && digits in 7..15 && !q.contains(':')) {
            val number = q.filter { it.isDigit() || it == '+' }
            out += QuickAction.Call(number)
            out += QuickAction.Message(number)
            out += QuickAction.AddContact(number, null)
            return out
        }

        if (!q.contains(' ') && url.matches(q) && !q.all { it.isDigit() || it == '.' }) {
            val tld = q.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':')
                .substringAfterLast('.').lowercase()
            if (q.startsWith("http", ignoreCase = true) || tld in commonTlds) {
                out += QuickAction.OpenUrl(if (q.startsWith("http", ignoreCase = true)) q else "https://$q")
            }
        }

        time.matchEntire(q)?.let { m ->
            val hasColon = m.groupValues[2].isNotEmpty()
            val suffix = m.groupValues[3].lowercase()
            if (hasColon || suffix.isNotEmpty() || q.lowercase().startsWith("alarm")) {
                var h = m.groupValues[1].toInt()
                val min = m.groupValues[2].ifEmpty { "0" }.toInt()
                if (suffix.startsWith("p") && h in 1..11) h += 12
                if (suffix.startsWith("a") && h == 12) h = 0
                if (h in 0..23 && min in 0..59 && (suffix.isEmpty() || m.groupValues[1].toInt() in 1..12)) {
                    // "6:30" with no am/pm means the next 6:30 to come.
                    if (suffix.isEmpty() && h in 1..11) {
                        val nowMin = now.hour * 60 + now.minute
                        if (h * 60 + min <= nowMin && (h + 12) * 60 + min > nowMin) h += 12
                    }
                    out += QuickAction.Alarm(h, min)
                    val tomorrow = h * 60 + min <= now.hour * 60 + now.minute
                    out += QuickAction.Event(h, min, tomorrow)
                }
            }
        }

        timer.matchEntire(q)?.let { m ->
            val h = m.groupValues[2].toIntOrNull() ?: 0
            val min = m.groupValues[3].toIntOrNull() ?: 0
            val s = m.groupValues[4].toIntOrNull() ?: 0
            val total = h * 3600 + min * 60 + s
            if (total in 1 until 24 * 3600) out += QuickAction.Timer(total)
        }
        return out
    }

    fun clock(hour: Int, minute: Int): String {
        val h12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return "%d:%02d %s".format(h12, minute, if (hour < 12) "AM" else "PM")
    }

    fun span(seconds: Int): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return listOfNotNull(
            if (h > 0) "$h h" else null,
            if (m > 0) "$m min" else null,
            if (s > 0) "$s s" else null,
        ).joinToString(" ")
    }
}
