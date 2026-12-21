package dev.bags156.launcher.ui

import kotlin.math.max
import kotlin.math.roundToInt

/** The plain arithmetic behind the glass: where a surface sits on the photo, and how light it is. */
internal object GlassMath {
    /**
     * The part of a photo under a screen rectangle, with the photo filling the screen and cropped
     * at the center (like the home screen draws it). Returns x, y, width, height in photo pixels,
     * clamped to the photo, or null if the rectangle misses it. With [whole], also null when the
     * rectangle runs off the photo, so a slice is never stretched to fit.
     */
    fun photoRect(left: Float, top: Float, width: Float, height: Float, screenW: Float, screenH: Float, photoW: Int, photoH: Int, whole: Boolean = false): IntArray? {
        if (width < 1f || height < 1f || photoW < 1 || photoH < 1) return null
        val scale = max(screenW / photoW, screenH / photoH)
        val offX = (screenW - photoW * scale) / 2f
        val offY = (screenH - photoH * scale) / 2f
        val x0 = ((left - offX) / scale).roundToInt().coerceIn(0, photoW)
        val y0 = ((top - offY) / scale).roundToInt().coerceIn(0, photoH)
        val x1 = ((left + width - offX) / scale).roundToInt().coerceIn(0, photoW)
        val y1 = ((top + height - offY) / scale).roundToInt().coerceIn(0, photoH)
        if (x1 - x0 < 1 || y1 - y0 < 1) return null
        if (whole) {
            val fullW = width / scale
            val fullH = height / scale
            if (x1 - x0 < fullW - 2f || y1 - y0 < fullH - 2f) return null
        }
        return intArrayOf(x0, y0, x1 - x0, y1 - y0)
    }

    /** Average color (ARGB) of a pixel rectangle; [x1] and [y1] are exclusive. */
    fun average(px: IntArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        val ax = x0.coerceIn(0, w - 1)
        val ay = y0.coerceIn(0, h - 1)
        val bx = x1.coerceIn(ax + 1, w)
        val by = y1.coerceIn(ay + 1, h)
        var r = 0L; var g = 0L; var b = 0L; var n = 0L
        for (y in ay until by) for (x in ax until bx) {
            val c = px[y * w + x]
            r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++
        }
        if (n == 0L) return 0xFF000000.toInt()
        return (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
    }

    /** Perceived lightness of a color, 0 (black) to 1 (white). */
    fun luminance(argb: Int): Float {
        val r = ((argb shr 16) and 255) / 255f
        val g = ((argb shr 8) and 255) / 255f
        val b = (argb and 255) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    /**
     * How much white frost a surface gets over a dark part of the photo, so it still reads as
     * frosted glass instead of a dark slab: none over light areas, up to 24% over dark ones.
     */
    fun liftAlpha(luminance: Float): Float = ((0.55f - luminance) * 0.6f).coerceIn(0f, 0.24f)

    /** The glass clock's brightening (×1.45, +16) applied to one color. */
    fun brighten(argb: Int): Int {
        fun ch(v: Int) = (v * 1.45f + 16f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch((argb shr 16) and 255) shl 16) or (ch((argb shr 8) and 255) shl 8) or ch(argb and 255)
    }
}
