package dev.bags156.launcher.data

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build

/** Renders adaptive layers before choosing a mask. */
internal object IconRendering {
    fun render(drawable: Drawable, size: Int, shape: IconShape = IconShape.DEFAULT): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (drawable !is AdaptiveIconDrawable || shape == IconShape.DEFAULT) {
            draw(drawable, canvas, 0, size)
            return bitmap
        }
        // Android's 108 dp layers include overscan outside the 72 dp viewport.
        val inset = (size * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
        drawable.background?.let { draw(it, canvas, -inset, size + inset) }
        drawable.foreground?.let { draw(it, canvas, -inset, size + inset) }
        return masked(bitmap, shape)
    }

    /**
     * An icon that can't be reshaped (not adaptive) in [shape]: one that fills its square is cut to
     * the shape directly; one with its own outline sits on a white tile of the shape.
     */
    fun plated(drawable: Drawable, size: Int, shape: IconShape): Bitmap {
        val full = render(drawable, size)
        if (shape == IconShape.DEFAULT) return full
        val px = IntArray(size * size)
        full.getPixels(px, 0, size, 0, 0, size, size)
        if (IconMath.fillsSquare(px, size)) {
            // Slightly larger, so the cut lands inside the icon's own edge.
            val grown = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val pad = (size * 0.04f).toInt()
            Canvas(grown).drawBitmap(full, null, Rect(-pad, -pad, size + pad, size + pad), Paint(Paint.FILTER_BITMAP_FLAG))
            return masked(grown, shape)
        }
        val plate = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(plate)
        canvas.drawColor(0xFFFFFFFF.toInt())
        val inner = (size * 0.68f).toInt()
        val offset = (size - inner) / 2
        canvas.drawBitmap(full, null, Rect(offset, offset, offset + inner, offset + inner), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return masked(plate, shape)
    }

    fun themed(drawable: Drawable, size: Int, accent: Int, shape: IconShape): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF161616.toInt())
        val mono = if (Build.VERSION.SDK_INT >= 33 && drawable is AdaptiveIconDrawable) drawable.monochrome else null
        if (mono != null) {
            val oldFilter = mono.colorFilter
            try {
                mono.colorFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN)
                val inset = (size * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
                draw(mono, canvas, -inset, size + inset)
            } finally {
                mono.colorFilter = oldFilter
            }
        } else {
            val inner = render(drawable, (size * 0.62f).toInt())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                alpha = 230
            }
            val offset = (size - inner.width) / 2f
            canvas.drawBitmap(inner, offset, offset, paint)
        }
        val mask = if (drawable is AdaptiveIconDrawable && shape == IconShape.ROUNDED_SQUARE) {
            IconShape.ROUNDED_SQUARE
        } else {
            IconShape.CIRCLE
        }
        return masked(bitmap, mask)
    }

    private fun draw(drawable: Drawable, canvas: Canvas, start: Int, end: Int) {
        val oldBounds = Rect(drawable.bounds)
        try {
            drawable.setBounds(start, start, end, end)
            drawable.draw(canvas)
        } finally {
            drawable.bounds = oldBounds
        }
    }

    private fun masked(source: Bitmap, shape: IconShape): Bitmap {
        val size = source.width.toFloat()
        val path = Path().apply {
            if (shape == IconShape.ROUNDED_SQUARE) {
                val radius = size * 0.25f
                addRoundRect(0f, 0f, size, size, radius, radius, Path.Direction.CW)
            } else {
                addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW)
            }
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        return Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawPath(path, paint)
        }
    }
}
