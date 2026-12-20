package dev.bags156.launcher.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * Holds [LauncherData] in memory and saves it to one JSON file, a moment after each change.
 * Writes go to a temporary file first, so a crash mid-save never leaves a broken layout.
 */
class Store(context: Context, private val scope: CoroutineScope) {
    private val file = File(context.filesDir, "launcher.json")
    private val _state = MutableStateFlow(load())
    val state: StateFlow<LauncherData> = _state.asStateFlow()
    val data: LauncherData get() = _state.value
    private var pending: Job? = null

    private fun load(): LauncherData = try {
        if (file.exists()) launcherDataFromJson(JSONObject(file.readText())) else LauncherData(modes = withSignalsBlock(defaultModes()), signalsBlockAdded = true)
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't read the saved layout; starting fresh", e)
        File(file.parentFile, "launcher.broken.json").let { runCatching { file.copyTo(it, overwrite = true) } }
        LauncherData(modes = withSignalsBlock(defaultModes()), signalsBlockAdded = true)
    }

    fun update(transform: (LauncherData) -> LauncherData) {
        while (true) {
            val before = _state.value
            val after = transform(before)
            if (_state.compareAndSet(before, after)) break
        }
        scheduleSave()
    }

    fun updateSettings(transform: (Settings) -> Settings) = update { it.copy(settings = transform(it.settings)) }

    fun updateMode(id: String, transform: (Mode) -> Mode) = update { d ->
        d.copy(modes = d.modes.map { if (it.id == id) transform(it) else it })
    }

    fun updateBlock(modeId: String, blockId: String, transform: (Block) -> Block) = updateMode(modeId) { m ->
        m.copy(blocks = m.blocks.map { if (it.id == blockId) transform(it) else it })
    }

    private fun scheduleSave() {
        pending?.cancel()
        pending = scope.launch(Dispatchers.IO) {
            delay(400)
            saveNow()
        }
    }

    fun saveNow() {
        try {
            val tmp = File(file.parentFile, "launcher.json.tmp")
            tmp.writeText(_state.value.toJson().toString())
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't save the layout", e)
        }
    }

    fun exportJson(): String = _state.value.toJson().toString(2)

    /** Replaces everything with a backup. Returns false (and changes nothing) if it isn't one of ours. */
    fun importJson(text: String): Boolean = try {
        val o = JSONObject(text)
        if (!o.has("modes") || !o.has("settings")) false else {
            val restored = launcherDataFromJson(o)
            update { restored.copy(settings = restored.settings.copy(onboarded = true)) }
            true
        }
    } catch (e: Exception) {
        false
    }

    companion object {
        private const val TAG = "LauncherStore"
    }
}
