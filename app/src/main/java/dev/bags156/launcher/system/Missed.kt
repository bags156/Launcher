package dev.bags156.launcher.system

import android.app.Notification
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Notifications from one app that came in during Do Not Disturb and are still in the shade. */
data class MissedApp(val pkg: String, val count: Int)

/**
 * What came in while Do Not Disturb was on, for the card on home once it ends. Only counts what's
 * still in the notification shade, so clearing a notification takes it off the card too.
 */
object Missed {
    private const val SHOW_FOR_MS = 3 * 3600_000L
    private var start = 0L
    private var end = 0L
    private var latest: List<StatusBarNotification> = emptyList()
    private val _apps = MutableStateFlow<List<MissedApp>>(emptyList())
    val apps: StateFlow<List<MissedApp>> = _apps.asStateFlow()

    /** Do Not Disturb that began at [since] just ended. */
    fun quietEnded(since: Long, now: Long = System.currentTimeMillis()) {
        start = since
        end = now
        publish()
    }

    /** Do Not Disturb came on again: the last summary no longer applies. */
    fun quietStarted() = dismiss()

    fun dismiss() {
        start = 0L
        end = 0L
        publish()
    }

    internal fun update(active: List<StatusBarNotification>, ownPackage: String) {
        latest = active.filter { it.packageName != ownPackage }
        publish()
    }

    private fun publish(now: Long = System.currentTimeMillis()) {
        if (start == 0L || now - end > SHOW_FOR_MS) {
            _apps.value = emptyList()
            return
        }
        _apps.value = latest.asSequence()
            .filter { sbn ->
                sbn.isClearable && !sbn.isOngoing && sbn.postTime in start..end &&
                    (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
            }
            .groupingBy { it.packageName }
            .eachCount()
            .map { (pkg, count) -> MissedApp(pkg, count) }
            .sortedByDescending { it.count }
    }

    /** Re-checks the time limit, for when Home comes back. */
    fun refresh() = publish()
}
