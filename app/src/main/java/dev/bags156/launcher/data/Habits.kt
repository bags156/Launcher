package dev.bags156.launcher.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDateTime
import kotlin.math.pow

/**
 * When and where you open an app, fading with time. Launches count for half as much after
 * [Habits.HALF_LIFE_MS], so last month's habits give way to this week's.
 *
 * [hours] has 48 slots: the hours of a weekday, then the hours of a weekend day. [modes] is
 * launches per mode, which also covers places, since a place turns its mode on.
 */
data class AppHabit(
    val score: Double,
    val updated: Long,
    val hours: List<Double> = List(Habits.SLOTS) { 0.0 },
    val modes: Map<String, Double> = emptyMap(),
)

object Habits {
    const val SLOTS = 48
    const val HALF_LIFE_MS = 14L * 24 * 3600_000
    /** Habits that have faded below this are dropped when saving. */
    private const val FORGET_BELOW = 0.05
    /** Context needs this many (faded) launches before it counts. */
    private const val CONTEXT_MIN = 3.0

    fun slotOf(time: LocalDateTime): Int {
        val weekend = time.dayOfWeek == DayOfWeek.SATURDAY || time.dayOfWeek == DayOfWeek.SUNDAY
        return (if (weekend) 24 else 0) + time.hour
    }

    private fun fade(ms: Long): Double = 0.5.pow(ms.coerceAtLeast(0L).toDouble() / HALF_LIFE_MS)

    /** What an app's old launch count is worth before any habits were kept. */
    fun seed(count: Int, lastUsed: Long?, now: Long): AppHabit? {
        if (count <= 0) return null
        return AppHabit(score = count.coerceAtMost(150).toDouble(), updated = lastUsed ?: (now - 30L * 24 * 3600_000))
    }

    /** One more launch at [time] in [modeId]. */
    fun record(old: AppHabit?, now: Long, time: LocalDateTime, modeId: String): AppHabit {
        val f = if (old == null) 1.0 else fade(now - old.updated)
        val hours = (old?.hours?.takeIf { it.size == SLOTS } ?: List(SLOTS) { 0.0 }).map { it * f }.toMutableList()
        val slot = slotOf(time)
        val base = slot - slot % 24
        hours[slot] += 1.0
        hours[base + (slot - base + 1) % 24] += 0.5
        hours[base + (slot - base + 23) % 24] += 0.5
        val modes = (old?.modes ?: emptyMap()).mapValues { it.value * f }.toMutableMap()
        if (modeId.isNotEmpty()) modes[modeId] = (modes[modeId] ?: 0.0) + 1.0
        return AppHabit((old?.score ?: 0.0) * f + 1.0, now, hours, modes)
    }

    /**
     * How likely you are to want the app now. Faded launches, lifted when you usually open it
     * at this hour (weekday and weekend apart) and in this mode, lowered when you don't.
     */
    fun score(h: AppHabit, now: Long, time: LocalDateTime, modeId: String, modeShare: Double = 0.0): Double {
        val faded = h.score * fade(now - h.updated)
        if (faded < 0.01) return 0.0
        return faded * (0.4 + 0.6 * hourLift(h, time)) * (0.6 + 0.4 * modeLift(h, modeId, modeShare))
    }

    /** 1 means a typical hour; up to 6 for an app you open only around now. */
    internal fun hourLift(h: AppHabit, time: LocalDateTime): Double {
        if (h.hours.size != SLOTS) return 1.0
        val slot = slotOf(time)
        val base = slot - slot % 24
        val half = h.hours.subList(base, base + 24).sum()
        val (at, total) = if (half >= CONTEXT_MIN) h.hours[slot] to half
        else (h.hours[slot % 24] + h.hours[24 + slot % 24]) to h.hours.sum()
        if (total < CONTEXT_MIN) return 1.0
        return (at / total * 24.0).coerceAtMost(6.0)
    }

    /**
     * 1 means typical. [modeShare] is the part of all your launches made in this mode, so an app
     * you open mostly in Workday is lifted in Workday and lowered elsewhere.
     */
    internal fun modeLift(h: AppHabit, modeId: String, modeShare: Double): Double {
        val total = h.modes.values.sum()
        if (total < CONTEXT_MIN || modeShare <= 0.0) return 1.0
        return ((h.modes[modeId] ?: 0.0) / total / modeShare).coerceAtMost(3.0)
    }

    /** The part of all launches, faded to [now], that were made in [modeId]. */
    internal fun modeShare(habits: Collection<AppHabit>, now: Long, modeId: String): Double {
        var inMode = 0.0
        var all = 0.0
        for (h in habits) {
            val f = fade(now - h.updated)
            inMode += (h.modes[modeId] ?: 0.0) * f
            all += h.modes.values.sum() * f
        }
        return if (all < CONTEXT_MIN) 0.0 else inMode / all
    }

    /** Every app with a habit, or only old launch counts, best first. */
    fun ranking(data: LauncherData, candidates: Collection<String>, now: Long, time: LocalDateTime, modeId: String): List<String> {
        val share = modeShare(data.habits.values, now, modeId)
        return candidates.asSequence()
            .mapNotNull { key ->
                val h = data.habits[key] ?: seed(data.usage[key] ?: 0, data.lastUsed[key], now) ?: return@mapNotNull null
                val s = score(h, now, time, modeId, share)
                if (s <= 0.0) null else Triple(key, s, data.lastUsed[key] ?: 0L)
            }
            .sortedWith(compareByDescending<Triple<String, Double, Long>> { it.second }.thenByDescending { it.third })
            .map { it.first }
            .toList()
    }

    fun toJson(habits: Map<String, AppHabit>, now: Long): JSONObject = JSONObject().also { o ->
        for ((key, h) in habits) {
            if (h.score * fade(now - h.updated) < FORGET_BELOW) continue
            o.put(key, JSONObject()
                .put("s", round(h.score))
                .put("u", h.updated)
                .put("h", JSONArray().also { a -> h.hours.forEach { a.put(round(it)) } })
                .put("m", JSONObject().also { m -> h.modes.forEach { (k, v) -> if (v >= 0.01) m.put(k, round(v)) } }))
        }
    }

    fun fromJson(o: JSONObject?): Map<String, AppHabit> {
        if (o == null) return emptyMap()
        val out = mutableMapOf<String, AppHabit>()
        o.keys().forEach { key ->
            val h = o.optJSONObject(key) ?: return@forEach
            val score = h.optDouble("s", 0.0)
            if (score.isNaN() || score <= 0.0) return@forEach
            val hoursJson = h.optJSONArray("h")
            val hours = if (hoursJson != null && hoursJson.length() == SLOTS) {
                (0 until SLOTS).map { hoursJson.optDouble(it, 0.0).takeUnless(Double::isNaN)?.coerceAtLeast(0.0) ?: 0.0 }
            } else List(SLOTS) { 0.0 }
            val modes = mutableMapOf<String, Double>()
            h.optJSONObject("m")?.let { m -> m.keys().forEach { k -> m.optDouble(k, 0.0).takeIf { it > 0.0 }?.let { modes[k] = it } } }
            out[key] = AppHabit(score, h.optLong("u", 0L), hours, modes)
        }
        return out
    }

    private fun round(v: Double): Double = Math.round(v * 1000.0) / 1000.0
}
