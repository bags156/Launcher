package dev.bags156.launcher.system

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether Do Not Disturb is on, and since when. Android announces every change, so the home screen
 * can go minimal the moment it turns on. Reading it needs no permission.
 */
object Dnd {
    private val _since = MutableStateFlow(0L)
    /** When Do Not Disturb came on, or 0 while it's off. */
    val since: StateFlow<Long> = _since
    private var started = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh(context)
    }

    fun start(context: Context) {
        refresh(context)
        if (started) return
        started = true
        ContextCompat.registerReceiver(
            context.applicationContext, receiver,
            IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun refresh(context: Context) {
        val filter = runCatching { context.getSystemService(NotificationManager::class.java).currentInterruptionFilter }
            .getOrDefault(NotificationManager.INTERRUPTION_FILTER_ALL)
        val on = filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        if (on && _since.value == 0L) {
            _since.value = System.currentTimeMillis()
            Missed.quietStarted()
        }
        if (!on && _since.value != 0L) {
            Missed.quietEnded(_since.value)
            _since.value = 0L
        }
    }
}
