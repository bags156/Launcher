package dev.bags156.launcher

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * Debug builds only: a stand-in for your apps, so the CI walkthrough can show the "Your apps" block
 * and press its Lock button. It follows the same contract as the real apps (docs/signals.md).
 * Empty until the walkthrough turns it on.
 */
class DebugSignalsProvider : ContentProvider() {
    private val uri: Uri by lazy { Uri.parse("content://${context!!.packageName}.debugsignals/signals") }
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(): Boolean = true

    override fun query(u: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val c = MatrixCursor(arrayOf("id", "title", "value", "detail", "state", "progress", "action", "updated", "caption", "opens"))
        if (!on) return c
        val now = System.currentTimeMillis()
        // Oura's four numbers, then the car, then the mug: the real apps' order.
        c.addRow(arrayOf<Any?>("readiness", "Readiness", "84", "Optimal", "ok", 0.84, null, now, null, null))
        c.addRow(arrayOf<Any?>("sleep", "Sleep", "88", "7h 41m", "ok", 0.88, null, now, null, null))
        c.addRow(arrayOf<Any?>("activity", "Activity", "72", "312 cal", "ok", 0.72, null, now, null, null))
        c.addRow(arrayOf<Any?>("steps", "Steps", "6,240", "Goal 8,000", "ok", 0.78, null, now, null, null))
        when (car) {
            "unlocked" -> c.addRow(arrayOf<Any?>("car", "Car", "Unlocked", "Auto-lock in 2 min", "attention", null, "Lock", now, "Locks in 2m", null))
            "locking" -> c.addRow(arrayOf<Any?>("car", "Car", "Locking…", null, "busy", null, null, now, null, null))
            else -> c.addRow(arrayOf<Any?>("car", "Car", "Locked", "Updated 12 min ago", "ok", null, null, now, "12m ago", null))
        }
        if (!mug || seven) c.addRow(arrayOf<Any?>("weather", "Weather", "43°", "Rogers, Arkansas", "ok", null, null, now, "Bentonville", "weather"))
        if (mug) c.addRow(arrayOf<Any?>("mug", "Mug", if (seven) "54°C" else "131°F", "Heating to 135°F", "ok", 0.82, null, now, null, null))
        return c
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        when (method) {
            "demo" -> {
                // "on": everything with the mug; "five": like the phone, the car and weather instead of the mug;
                // "seven": the phone with the mug on too, all in one line; "off": nothing.
                on = arg == "on" || arg == "five" || arg == "seven"
                mug = arg != "five"
                seven = arg == "seven"
                if (arg != "five" && arg != "seven") car = "unlocked"
            }
            "action" -> {
                if (arg != "car" || car != "unlocked") return Bundle().apply { putBoolean("ok", false); putString("message", "Nothing to do") }
                car = "locking"
                main.postDelayed({ car = "locked"; changed() }, 1_500L)
            }
            else -> return null
        }
        changed()
        return Bundle().apply { putBoolean("ok", true) }
    }

    private fun changed() = context?.contentResolver?.notifyChange(uri, null)

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        @Volatile var on = false
        @Volatile var car = "unlocked"
        @Volatile var mug = true
        @Volatile var seven = false
    }
}
