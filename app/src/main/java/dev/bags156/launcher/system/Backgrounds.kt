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
     * A small, heavily blurred and slightly more saturated copy of the photo: frosted glass. Drawn
     * scaled up behind cards and the drawer, it costs almost nothing per frame (no live blur).
     */
    fun frosted(src: Bitmap): Bitmap {
        val w = max(18, src.width / 12)
        val h = max(18, src.height / 12)
        val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(1.35f) })
        }
        android.graphics.Canvas(small).drawBitmap(src, null, android.graphics.Rect(0, 0, w, h), paint)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(3) {
            boxPass(px, tmp, w, h, 5, horizontal = true)
            boxPass(tmp, px, w, h, 5, horizontal = false)
        }
        small.setPixels(px, 0, w, 0, 0, w, h)
        return small
    }

    /**
     * Frosted glass for one surface: the part of the photo at (x, y, w, h), shrunk and blurred the
     * same way as [frosted], but only from inside that part, so nothing outside bleeds in.
     */
    fun frostedRegion(src: Bitmap, x: Int, y: Int, w: Int, h: Int): Bitmap {
        val sw = max(2, w / 12)
        val sh = max(2, h / 12)
        val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(1.35f) })
        }
        android.graphics.Canvas(small).drawBitmap(src, android.graphics.Rect(x, y, x + w, y + h), android.graphics.Rect(0, 0, sw, sh), paint)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        val tmp = IntArray(sw * sh)
        // Edges repeat their own pixels (the passes clamp), so the blur stays inside the surface.
        repeat(3) {
            boxPass(px, tmp, sw, sh, 5, horizontal = true)
            boxPass(tmp, px, sw, sh, 5, horizontal = false)
        }
        small.setPixels(px, 0, sw, 0, 0, sw, sh)
        return small
    }

    /** One box-blur pass over rows or columns; three of each approximate a Gaussian. */
    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val span = 2 * r + 1
        for (line in 0 until lines) {
            var a = 0; var rr = 0; var g = 0; var b = 0
            fun at(i: Int): Int {
                val c = i.coerceIn(0, len - 1)
                return if (horizontal) src[line * w + c] else src[c * w + line]
            }
            for (i in -r..r) {
                val c = at(i)
                a += c ushr 24; rr += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255
            }
            for (i in 0 until len) {
                val idx = if (horizontal) line * w + i else i * w + line
                dst[idx] = ((a / span) shl 24) or ((rr / span) shl 16) or ((g / span) shl 8) or (b / span)
                val out = at(i - r)
                val inc = at(i + r + 1)
                a += (inc ushr 24) - (out ushr 24)
                rr += ((inc shr 16) and 255) - ((out shr 16) and 255)
                g += ((inc shr 8) and 255) - ((out shr 8) and 255)
                b += (inc and 255) - (out and 255)
            }
        }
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
