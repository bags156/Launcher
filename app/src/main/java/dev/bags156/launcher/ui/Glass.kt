package dev.bags156.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The photo behind everything, pre-blurred once. Glass surfaces paint the part of it that sits
 * behind them, so cards look frosted without any per-frame blur.
 */
class Backdrop(val frosted: ImageBitmap, val screenW: Float, val screenH: Float, val dim: Float)

val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** True over a photo or the wallpaper: text gets a soft shadow and surfaces turn translucent. */
val LocalOnPhoto = staticCompositionLocalOf { false }

private val glassEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.06f)))

/**
 * Draws the slice of the frosted photo that lies under a surface at [pos] (window coordinates).
 * [area] is the part of the surface to cover, in its own coordinates (all of it by default).
 */
fun DrawScope.drawFrosted(
    b: Backdrop,
    pos: Offset,
    blendMode: androidx.compose.ui.graphics.BlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
    alpha: Float = 1f,
    area: androidx.compose.ui.geometry.Rect = androidx.compose.ui.geometry.Rect(Offset.Zero, size),
) {
    if (area.width < 1f || area.height < 1f) return
    val img = b.frosted
    val scale = max(b.screenW / img.width, b.screenH / img.height)
    val offX = (b.screenW - img.width * scale) / 2f
    val offY = (b.screenH - img.height * scale) / 2f
    val srcW = (area.width / scale).coerceIn(1f, img.width.toFloat())
    val srcH = (area.height / scale).coerceIn(1f, img.height.toFloat())
    val sx = ((pos.x + area.left - offX) / scale).coerceIn(0f, img.width - srcW)
    val sy = ((pos.y + area.top - offY) / scale).coerceIn(0f, img.height - srcH)
    drawImage(
        img,
        srcOffset = IntOffset(sx.roundToInt(), sy.roundToInt()),
        srcSize = IntSize(srcW.roundToInt().coerceAtLeast(1), srcH.roundToInt().coerceAtLeast(1)),
        dstOffset = IntOffset(area.left.roundToInt(), area.top.roundToInt()),
        dstSize = IntSize(area.width.roundToInt(), area.height.roundToInt()),
        alpha = alpha,
        colorFilter = colorFilter,
        blendMode = blendMode,
        filterQuality = FilterQuality.Low,
    )
}

/**
 * A glass surface. Over your photo it's real frosted glass with a light top edge; over the
 * wallpaper it's tinted translucent; on pure black it falls back to a solid card.
 *
 * [weight] darkens the glass: 1 for cards, higher for bars that carry lots of text.
 */
fun Modifier.glass(shape: Shape, weight: Float = 1f, solid: Color = Ink.Surface, edge: Boolean = true, edgeColor: Color? = null): Modifier =
    composed {
        val b = LocalBackdrop.current
        val onPhoto = LocalOnPhoto.current
        var pos by remember { mutableStateOf(Offset.Zero) }
        var m = this
            .onGloballyPositioned { pos = it.positionInWindow() }
            .clip(shape)
        m = if (b != null) m.drawBehind {
            drawFrosted(b, pos)
            drawRect(Color.Black.copy(alpha = ((0.10f + b.dim * 0.40f) * weight).coerceAtMost(0.85f)))
            // Lit from above, like the glass clock.
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.White.copy(alpha = 0.10f), 0.6f to Color.White.copy(alpha = 0.02f)))
        } else m.background(if (onPhoto) Color.Black.copy(alpha = (0.42f * weight).coerceAtMost(0.85f)) else solid)
        if (edge) {
            m = when {
                edgeColor != null -> m.border(1.dp, SolidColor(edgeColor), shape)
                b != null || onPhoto -> m.border(1.dp, glassEdge, shape)
                else -> m.border(1.dp, SolidColor(Ink.Line), shape)
            }
        }
        m
    }

/** A soft shadow under text that sits straight on a photo. */
val photoShadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), blurRadius = 14f)

fun TextStyle.onPhoto(on: Boolean): TextStyle = if (on) copy(shadow = photoShadow) else this

/**
 * Makes a picked photo the everyday background: glass over it, the accent taken from it.
 * Returns false if the photo couldn't be read.
 */
suspend fun usePhoto(context: android.content.Context, uri: android.net.Uri, actions: Actions): Boolean {
    val name = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.bags156.launcher.system.Backgrounds.import(context, uri) } ?: return false
    val color = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        dev.bags156.launcher.system.Backgrounds.load(context, name)?.let { dev.bags156.launcher.system.Backgrounds.accentFrom(it) }
    }
    val first = actions.store.data.modes.first()
    actions.store.updateMode(first.id) {
        it.copy(background = (it.background ?: dev.bags156.launcher.data.Background()).copy(
            kind = dev.bags156.launcher.data.BackgroundKind.PHOTO, photo = name, dim = 30))
    }
    actions.store.updateSettings { s ->
        s.copy(glassHint = true, accentFromPhoto = color != null, accent = color?.let { it.toLong() and 0xFFFFFFFFL } ?: s.accent)
    }
    return true
}
