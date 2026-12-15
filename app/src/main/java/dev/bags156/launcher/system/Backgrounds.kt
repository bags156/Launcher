package dev.bags156.launcher.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Size
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Your own background photos, copied into the launcher's private storage at screen size. */
object Backgrounds {
    private fun dir(context: Context) = File(context.filesDir, "backgrounds").apply { mkdirs() }

    fun file(context: Context, name: String): File = File(dir(context), name)

    /** Copies a picked photo in, scaled to the screen. Returns its file name, or null if it couldn't be read. */
    fun import(context: Context, uri: Uri): String? = try {
        val metrics = context.resources.displayMetrics
        val targetLong = max(metrics.widthPixels, metrics.heightPixels)
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val size: Size = info.size
            val longSide = max(size.width, size.height)
            if (longSide > targetLong * 1.25f) {
                val scale = targetLong * 1.25f / longSide
                decoder.setTargetSize((size.width * scale).toInt(), (size.height * scale).toInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val name = "bg_${System.currentTimeMillis()}.jpg"
        file(context, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        name
    } catch (e: Exception) {
        null
    }

    fun load(context: Context, name: String): Bitmap? {
        if (name.isBlank()) return null
        val f = file(context, name)
        if (!f.exists()) return null
        return runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()
    }

    /** Removes photos no mode uses any more. */
    fun prune(context: Context, inUse: Set<String>) {
        dir(context).listFiles()?.forEach { if (it.name !in inUse) it.delete() }
    }

    /**
     * A vivid color from the photo for the accent: the most common saturated hue, lifted so it reads
     * on black. Falls back to null for grey photos.
     */
    fun accentFrom(bitmap: Bitmap): Int? {
        val small = Bitmap.createScaledBitmap(bitmap, 48, 48 * bitmap.height / max(1, bitmap.width), true)
        val buckets = IntArray(36)
        val hsv = FloatArray(3)
        val sums = Array(36) { FloatArray(3) }
        for (y in 0 until small.height) for (x in 0 until small.width) {
            android.graphics.Color.colorToHSV(small.getPixel(x, y), hsv)
            if (hsv[1] < 0.28f || hsv[2] < 0.22f) continue
            val b = min(35, (hsv[0] / 10f).toInt())
            buckets[b]++
            sums[b][0] += hsv[0]; sums[b][1] += hsv[1]; sums[b][2] += hsv[2]
        }
        val best = buckets.indices.maxByOrNull { buckets[it] } ?: return null
        val n = buckets[best]
        if (n < 12) return null
        val hue = sums[best][0] / n
        val sat = (sums[best][1] / n).coerceIn(0.35f, 0.6f)
        return android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, 1f))
    }
}
