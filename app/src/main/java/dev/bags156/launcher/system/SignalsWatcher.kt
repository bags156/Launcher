package dev.bags156.launcher.system

import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import dev.bags156.launcher.BuildConfig
import dev.bags156.launcher.data.Signal
import dev.bags156.launcher.data.SignalSource
import dev.bags156.launcher.data.Signals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reads the signals your apps share (car, readiness, mug) while Home is visible: when it opens,
 * whenever an app says its values changed, and every half minute so times stay current.
 * Nothing is read in the background and nothing leaves the phone.
 */
internal class SignalsWatcher(private val context: Context, private val scope: CoroutineScope) {
    /** In debug builds, a stand-in app inside the launcher for the CI walkthrough. */
    private val sources: List<SignalSource> = Signals.SOURCES + listOfNotNull(
        if (BuildConfig.DEBUG) SignalSource(context.packageName, "${context.packageName}.debugsignals", "Launcher test") else null
    )
    private val _items = MutableStateFlow<List<Signal>>(emptyList())
    val items = _items.asStateFlow()
    private val _pending = MutableStateFlow<Set<String>>(emptySet())
    /** Signals whose button was just tapped and haven't answered yet. */
    val pending = _pending.asStateFlow()
    private var reading: Job? = null

    private fun uri(source: SignalSource): Uri = Uri.parse("content://${source.authority}/${Signals.PATH}")

    fun refresh() {
        reading?.cancel()
        reading = scope.launch {
            val read = withContext(Dispatchers.IO) { sources.flatMap(::read) }
            _items.value = Signals.ordered(read, sources)
        }
    }

    /** Runs while Home is visible. */
    suspend fun watch() {
        val handler = Handler(Looper.getMainLooper())
        val debounced = Runnable { refresh() }
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacks(debounced)
                handler.postDelayed(debounced, 300L)
            }
        }
        val watched = sources.filter { installed(it.pkg) }
        watched.forEach { source ->
            runCatching { context.contentResolver.registerContentObserver(uri(source), true, observer) }
        }
        try {
            while (true) {
                refresh()
                delay(REFRESH_MS)
            }
        } finally {
            handler.removeCallbacks(debounced)
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    /** Asks the app to do the signal's action, like locking the car. */
    fun act(signal: Signal, onResult: (ok: Boolean, message: String?) -> Unit) {
        val source = sources.firstOrNull { it.pkg == signal.pkg } ?: return
        _pending.value = _pending.value + signal.key
        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.call(uri(source), Signals.METHOD_ACTION, signal.id, null) }.getOrNull()
            }
            _pending.value = _pending.value - signal.key
            refresh()
            if (reply == null) onResult(false, "${source.name} didn't answer. Open it to check.")
            else onResult(reply.getBoolean("ok", false), reply.getString("message"))
        }
    }

    private fun installed(pkg: String): Boolean = pkg == context.packageName ||
        runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    private fun read(source: SignalSource): List<Signal> {
        if (!installed(source.pkg)) return emptyList()
        // An app that hasn't been updated yet, or that turns the launcher away, simply shows nothing.
        return runCatching {
            context.contentResolver.query(uri(source), null, null, null, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        Signals.fromRow(source.pkg) { name -> c.value(name) }?.let(::add)
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun Cursor.value(name: String): Any? {
        val i = getColumnIndex(name)
        if (i < 0) return null
        return when (getType(i)) {
            Cursor.FIELD_TYPE_NULL -> null
            Cursor.FIELD_TYPE_INTEGER -> getLong(i)
            Cursor.FIELD_TYPE_FLOAT -> getDouble(i)
            Cursor.FIELD_TYPE_STRING -> getString(i)
            else -> null
        }
    }

    private companion object {
        const val REFRESH_MS = 30_000L
    }
}

/** Whether any app that shares signals is installed, for the block's empty state. */
internal fun anySignalAppInstalled(pm: PackageManager): Boolean = Signals.SOURCES.any {
    runCatching { pm.getPackageInfo(it.pkg, 0) }.isSuccess
}
