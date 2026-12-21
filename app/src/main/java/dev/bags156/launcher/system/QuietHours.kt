package dev.bags156.launcher.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.QuietSchedule
import dev.bags156.launcher.launcherApp
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Keeps the Do Not Disturb mode's quiet hours: at each start and end it turns the launcher's own
 * Do Not Disturb ([QuietRule]) on or off, and sets an alarm for the next one.
 *
 * Each start or end acts once. Ending quiet early with the gesture holds until the next start, and
 * a change missed while the phone was off is caught up the next time the launcher runs.
 */
object QuietHours {
    private const val PREFS = "quiet_hours"
    private const val REQUEST = 0x5149

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun epoch(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Whether Android allows on-the-minute alarms. Without them a change can run a few minutes late. */
    fun exactAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun sync(context: Context, data: LauncherData, now: LocalDateTime = LocalDateTime.now()) {
        val mode = QuietSchedule.mode(data)
        val p = prefs(context)
        if (mode == null) {
            cancel(context)
            // Turning quiet hours off ends quiet time the schedule started.
            if (p.getBoolean("scheduled_on", false)) {
                if (QuietRule.isOn(context)) QuietRule.set(context, false, byUser = false)
                p.edit().putBoolean("scheduled_on", false).remove("applied").apply()
            }
            return
        }
        if (QuietRule.ensure(context, QuietSchedule.describe(mode)) == null) {
            cancel(context)
            return
        }
        // A schedule changed since the last start or end applied starts fresh.
        val key = "${mode.days}/${mode.startMin}/${mode.endMin}"
        if (p.getString("schedule", null) != key) p.edit().putString("schedule", key).remove("applied").apply()
        QuietSchedule.last(mode, now)?.let { change ->
            val at = epoch(change.at)
            if (p.getLong("applied", 0L) < at) {
                val already = QuietRule.isOn(context)
                // Starting a schedule mid-way doesn't end quiet time you turned on yourself.
                if (change.on || p.getBoolean("scheduled_on", false) || !already) {
                    if (change.on != already) QuietRule.set(context, change.on, byUser = false)
                    p.edit().putBoolean("scheduled_on", change.on).apply()
                }
                p.edit().putLong("applied", at).apply()
            }
        }
        QuietSchedule.next(mode, now)?.let { schedule(context, epoch(it.at)) } ?: cancel(context)
    }

    /** You ended or started quiet time yourself: the schedule leaves it alone until its next change. */
    fun userChanged(context: Context) {
        prefs(context).edit().putBoolean("scheduled_on", false).apply()
    }

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, QuietHoursReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun schedule(context: Context, atMillis: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = intent(context)
        runCatching {
            if (exactAllowed(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }

    private fun cancel(context: Context) {
        runCatching { context.getSystemService(AlarmManager::class.java).cancel(intent(context)) }
    }
}

/** Wakes up at a quiet-hours start or end. */
class QuietHoursReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.launcherApp
        QuietHours.sync(context, app.store.data)
    }
}
