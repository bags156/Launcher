package dev.bags156.launcher.system

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MediaInfo(
    val pkg: String,
    val title: String,
    val artist: String,
    val playing: Boolean,
    val art: Bitmap?,
    /** When it was paused, in [android.os.SystemClock.elapsedRealtime]; 0 while playing. */
    val pausedAt: Long = 0L,
)

/**
 * Notification access, if you allow it: which apps have notifications (for dots) and what's
 * playing (for the music block and the line under the clock). Nothing is stored or sent anywhere.
 */
class NotificationWatcher : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
        publish()
        Media.start(this)
    }

    override fun onListenerDisconnected() {
        instance = null
        _dots.value = emptySet()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = publish()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = publish()

    private fun publish() {
        val list = runCatching { activeNotifications }.getOrNull() ?: return
        Missed.update(list.toList(), packageName)
        _dots.value = list.asSequence()
            .filter { it.isClearable && !it.isOngoing }
            .map { it.packageName }
            .toSet()
    }

    companion object {
        @Volatile var instance: NotificationWatcher? = null
        private val _dots = MutableStateFlow<Set<String>>(emptySet())
        val dots: StateFlow<Set<String>> = _dots.asStateFlow()

        fun isAllowed(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
}

/** Follows the active media session through the notification listener's permission. */
object Media {
    private val _now = MutableStateFlow<MediaInfo?>(null)
    val now: StateFlow<MediaInfo?> = _now.asStateFlow()
    private var controller: MediaController? = null
    private var started = false
    // What was last published, to tell when playback paused (or a paused track changed).
    private var lastPlaying: Boolean? = null
    private var lastTitle: String? = null
    private var pausedAt = 0L
    private val main = Handler(Looper.getMainLooper())

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() {
            controller = null
            _now.value = null
        }
    }

    fun start(context: Context) {
        if (!NotificationWatcher.isAllowed(context)) return
        val manager = context.getSystemService(MediaSessionManager::class.java) ?: return
        val component = ComponentName(context, NotificationWatcher::class.java)
        if (!started) {
            runCatching {
                manager.addOnActiveSessionsChangedListener({ list -> pick(list.orEmpty()) }, component, main)
                started = true
            }
        }
        runCatching { pick(manager.getActiveSessions(component)) }
    }

    private fun pick(sessions: List<MediaController>) {
        val best = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = best
            best?.registerCallback(callback, main)
        }
        publish()
    }

    private fun publish() {
        val c = controller
        val meta = c?.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        if (c == null || title.isBlank()) {
            _now.value = null
            lastPlaying = null
            lastTitle = null
            return
        }
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        pausedAt = when {
            playing -> 0L
            // Seen playing, or a new track while paused: paused now.
            lastPlaying == true || (lastTitle != null && lastTitle != title) -> SystemClock.elapsedRealtime()
            // Already paused when the launcher started: the player's own last update says when
            // (as good as it gets after a restart), and with nothing to go on, long ago.
            pausedAt == 0L -> c.playbackState?.lastPositionUpdateTime?.takeIf { it > 0 } ?: 1L
            else -> pausedAt
        }
        lastPlaying = playing
        lastTitle = title
        val art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        _now.value = MediaInfo(
            pkg = c.packageName,
            title = title,
            artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty(),
            playing = playing,
            art = art,
            pausedAt = pausedAt,
        )
    }

    fun playPause() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }

    fun next() = controller?.transportControls?.skipToNext()
    fun previous() = controller?.transportControls?.skipToPrevious()
    /**
     * Opens the player's own screen (its session link), else the app itself. Since Android 14 a link
     * another app made only opens a screen when the sender says it may: without that, send() still
     * "works" but Android drops the start, so a tap did nothing and the fallback never ran.
     */
    fun openApp(context: Context) {
        val c = controller ?: return
        val sent = c.sessionActivity?.let { link ->
            runCatching { link.send(context, 0, null, null, null, null, visibleSender()) }.isSuccess
        } ?: false
        if (!sent) {
            context.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
                it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(it) }
            }
        }
    }

    /** Lets a link fired from the home screen open its app while the launcher is on screen (Android 14+). */
    private fun visibleSender(): android.os.Bundle? {
        if (android.os.Build.VERSION.SDK_INT < 34) return null
        val mode = if (android.os.Build.VERSION.SDK_INT >= 36) {
            android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
        } else {
            @Suppress("DEPRECATION")
            android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        }
        val options = android.app.ActivityOptions.makeBasic()
        options.setPendingIntentBackgroundActivityStartMode(mode)
        return options.toBundle()
    }
}
