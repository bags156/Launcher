package dev.bags156.launcher.system

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import dev.bags156.launcher.MainActivity
import dev.bags156.launcher.R

/**
 * The launcher's own Do Not Disturb mode, called Quiet. Since Android 15 an app may only end Do
 * Not Disturb that it started, so quiet time the launcher starts (on its schedule or from the
 * gesture) runs through this rule, and the launcher can always end it. It also shows in your
 * phone's Do Not Disturb settings and Quick Settings, using your Do Not Disturb exceptions.
 */
object QuietRule {
    private val CONDITION: Uri = Uri.parse("condition://dev.bags156.launcher/quiet")
    private const val NAME = "Quiet"
    private const val PREFS = "quiet_rule"

    private fun nm(context: Context) = context.getSystemService(NotificationManager::class.java)
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun allowed(context: Context): Boolean = runCatching { nm(context).isNotificationPolicyAccessGranted }.getOrDefault(false)

    private fun build(context: Context, description: String?): AutomaticZenRule {
        val config = ComponentName(context, MainActivity::class.java)
        return if (Build.VERSION.SDK_INT >= 35) {
            AutomaticZenRule.Builder(NAME, CONDITION)
                .setType(AutomaticZenRule.TYPE_SCHEDULE_TIME)
                .setConfigurationActivity(config)
                .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                .setIconResId(R.drawable.ic_quiet)
                .setManualInvocationAllowed(true)
                .apply { if (description != null) setTriggerDescription(description) }
                .build()
        } else {
            @Suppress("DEPRECATION")
            AutomaticZenRule(NAME, null, config, CONDITION, null, NotificationManager.INTERRUPTION_FILTER_PRIORITY, true)
        }
    }

    /** The rule's id, adding the rule first if it isn't there. Null without Do Not Disturb access. */
    fun ensure(context: Context, description: String? = null): String? {
        if (!allowed(context)) return null
        val nm = nm(context)
        val saved = prefs(context).getString("id", null)
        if (saved != null && runCatching { nm.getAutomaticZenRule(saved) }.getOrNull() != null) {
            if (description != null && Build.VERSION.SDK_INT >= 35) {
                runCatching { nm.updateAutomaticZenRule(saved, build(context, description)) }
            }
            return saved
        }
        val id = runCatching { nm.addAutomaticZenRule(build(context, description)) }.getOrNull() ?: return null
        prefs(context).edit().putString("id", id).apply()
        return id
    }

    /**
     * Turns the launcher's quiet time on or off. [byUser] tells Android whether you did it (the
     * gesture) or the schedule did. Returns false if the launcher isn't allowed.
     */
    fun set(context: Context, on: Boolean, byUser: Boolean): Boolean {
        val id = ensure(context) ?: return false
        val state = if (on) Condition.STATE_TRUE else Condition.STATE_FALSE
        val summary = if (on) "On" else "Off"
        val condition = if (Build.VERSION.SDK_INT >= 35) {
            Condition(CONDITION, summary, state, if (byUser) Condition.SOURCE_USER_ACTION else Condition.SOURCE_SCHEDULE)
        } else {
            Condition(CONDITION, summary, state)
        }
        val ok = runCatching { nm(context).setAutomaticZenRuleState(id, condition) }.isSuccess
        if (ok) prefs(context).edit().putBoolean("on", on).apply()
        return ok
    }

    /** Whether the launcher's quiet time is on right now. */
    fun isOn(context: Context): Boolean {
        val id = prefs(context).getString("id", null) ?: return false
        if (Build.VERSION.SDK_INT >= 35) {
            return runCatching { nm(context).getAutomaticZenRuleState(id) == Condition.STATE_TRUE }.getOrDefault(false)
        }
        return prefs(context).getBoolean("on", false)
    }
}
