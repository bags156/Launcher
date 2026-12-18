package dev.bags156.launcher.system

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import dev.bags156.launcher.data.EventMatch
import dev.bags156.launcher.data.EventNow
import dev.bags156.launcher.data.Store
import dev.bags156.launcher.search.Providers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Which "During events" modes are on now. Reads the calendar only while such a mode is enabled,
 * and again when an event starts or ends, when the calendar changes, and when the screen wakes.
 */
internal class CalendarModes(private val context: Context, private val store: Store, private val scope: CoroutineScope) {
    private val _active = MutableStateFlow<Set<String>>(emptySet())
    val active = _active.asStateFlow()
    private var events: List<EventNow> = emptyList()
    private var watching = false
    private var reading: Job? = null
    private var next: Job? = null
    private var observer: ContentObserver? = null
    private val debounced = Runnable { refresh() }

    /** Debug builds only: events from the CI walkthrough in place of the calendar. */
    var simulated: List<EventNow>? = null
        set(value) {
            field = value
            refresh()
        }

    init {
        scope.launch {
            store.state.map { EventMatch.watching(it) }.distinctUntilChanged().collect { on ->
                watching = on
                if (on) {
                    observe()
                    refresh()
                } else {
                    stop()
                }
            }
        }
        // A changed title filter or busy setting applies straight away to the events already read.
        scope.launch {
            store.state.map { d -> d.modes.map { Triple(it.id, it.enabled to it.trigger, it.eventMatch to it.eventBusyOnly) } }
                .distinctUntilChanged().collect { publish() }
        }
    }

    fun refresh() {
        if (!watching) return
        reading?.cancel()
        reading = scope.launch {
            val now = System.currentTimeMillis()
            val read = simulated?.let { it to null } ?: withContext(Dispatchers.IO) { read(now) }
            events = read.first
            publish()
            schedule(read.second, now)
        }
    }

    private fun publish() {
        _active.value = if (watching) EventMatch.activeModes(store.data, events) else emptySet()
    }

    /** Reads again when the next event starts or the current one ends, or in 30 minutes at most. */
    private fun schedule(boundary: Long?, now: Long) {
        next?.cancel()
        val wait = ((boundary ?: (now + MAX_WAIT_MS)) - now + 1_000L).coerceIn(5_000L, MAX_WAIT_MS)
        next = scope.launch {
            delay(wait)
            refresh()
        }
    }

    private fun observe() {
        if (observer != null) return
        val handler = Handler(Looper.getMainLooper())
        val o = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacks(debounced)
                handler.postDelayed(debounced, 1_500L)
            }
        }
        if (runCatching { context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, o) }.isSuccess) observer = o
    }

    private fun stop() {
        reading?.cancel()
        next?.cancel()
        observer?.let { runCatching { context.contentResolver.unregisterContentObserver(it) } }
        observer = null
        events = emptyList()
        publish()
    }

    /** Events happening at [now], and the next time one starts or ends within a day. */
    private fun read(now: Long): Pair<List<EventNow>, Long?> {
        if (!Providers.hasCalendar(context)) return emptyList<EventNow>() to null
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now - DAY_MS)
            ContentUris.appendId(it, now + DAY_MS)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.AVAILABILITY, CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        )
        val selection = "${CalendarContract.Instances.VISIBLE} = 1"
        val found = ArrayList<EventNow>()
        var boundary: Long? = null
        runCatching {
            context.contentResolver.query(uri, cols, selection, null, null)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(5) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val allDay = c.getInt(3) == 1
                    if (allDay) continue
                    val begin = c.getLong(1)
                    val end = c.getLong(2)
                    if (begin > now) boundary = minOf(boundary ?: begin, begin)
                    if (end > now) boundary = minOf(boundary ?: end, end)
                    if (begin <= now && now < end) {
                        found += EventNow(
                            title = c.getString(0).orEmpty(),
                            busy = c.getInt(4) != CalendarContract.Instances.AVAILABILITY_FREE,
                            allDay = false,
                        )
                    }
                }
            }
        }
        return found to boundary
    }

    private companion object {
        const val DAY_MS = 24L * 3600_000
        const val MAX_WAIT_MS = 30L * 60_000
    }
}
