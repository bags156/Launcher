package dev.bags156.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * The photo behind everything, pre-blurred once. Glass surfaces paint the part of it that sits
 * behind them, so cards look frosted without any per-frame blur.
 *
 * The shared blur reaches past a surface's edges, so a dark shape just outside one (hair under the
 * strip) bleeds into its border. Once a surface stops moving it gets its own frosted slice, blurred
 * from [sharp] inside its own outline only ([region]).
 */
class Backdrop(val frosted: ImageBitmap, val screenW: Float, val screenH: Float, val dim: Float, val sharp: ImageBitmap? = null) {
    private val pixels: IntArray by lazy {
        IntArray(frosted.width * frosted.height).also { frosted.readPixels(it) }
    }
    private val regions = android.util.LruCache<String, ImageBitmap>(32)

    /** Average color (ARGB) of the frosted photo under a rectangle in window coordinates. */
    fun average(r: androidx.compose.ui.geometry.Rect): Int {
        val p = GlassMath.photoRect(r.left, r.top, r.width, r.height, screenW, screenH, frosted.width, frosted.height)
            ?: return 0xFF000000.toInt()
        return GlassMath.average(pixels, frosted.width, frosted.height, p[0], p[1], p[0] + p[2], p[1] + p[3])
    }

    private fun key(r: androidx.compose.ui.geometry.Rect) =
        "${r.left.roundToInt()},${r.top.roundToInt()},${r.width.roundToInt()},${r.height.roundToInt()}"

    fun cachedRegion(r: androidx.compose.ui.geometry.Rect): ImageBitmap? = regions.get(key(r))

    /** The frosted slice for a surface at [r], blurred from its own part of the photo only. */
    suspend fun region(r: androidx.compose.ui.geometry.Rect): ImageBitmap? {
        cachedRegion(r)?.let { return it }
        val photo = sharp ?: return null
        val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val bmp = photo.asAndroidBitmap()
            val p = GlassMath.photoRect(r.left, r.top, r.width, r.height, screenW, screenH, bmp.width, bmp.height, whole = true)
                ?: return@withContext null
            runCatching { dev.bags156.launcher.system.Backgrounds.frostedRegion(bmp, p[0], p[1], p[2], p[3]).asImageBitmap() }.getOrNull()
        } ?: return null
        regions.put(key(r), made)
        return made
    }
}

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
        var box by remember { mutableStateOf(IntSize.Zero) }
        var slice by remember(b) { mutableStateOf<Pair<androidx.compose.ui.geometry.Rect, ImageBitmap>?>(null) }
        // Once the surface has been still for a moment, swap in its own frosted slice. Positions are
        // read inside the flow, so moving surfaces don't recompose every frame.
        LaunchedEffect(b) {
            if (b == null) return@LaunchedEffect
            snapshotFlow { androidx.compose.ui.geometry.Rect(pos, androidx.compose.ui.geometry.Size(box.width.toFloat(), box.height.toFloat())) }
                .collectLatest { r ->
                    if (r.width < 1f || r.height < 1f) return@collectLatest
                    b.cachedRegion(r)?.let { slice = r to it; return@collectLatest }
                    delay(140)
                    b.region(r)?.let { slice = r to it }
                }
        }
        var m = this
            .onGloballyPositioned { pos = it.positionInWindow(); box = it.size }
            .clip(shape)
        m = if (b != null) m.drawBehind {
            val here = androidx.compose.ui.geometry.Rect(pos, size)
            val own = slice
            if (own != null && abs(own.first.left - here.left) < 1.5f && abs(own.first.top - here.top) < 1.5f &&
                abs(own.first.width - here.width) < 1.5f && abs(own.first.height - here.height) < 1.5f
            ) {
                drawImage(own.second, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Low)
            } else drawFrosted(b, pos)
            drawRect(Color.Black.copy(alpha = ((0.10f + b.dim * 0.40f) * weight).coerceAtMost(0.85f)))
            // Over a dark part of the photo, a little white frost so it still reads as glass.
            val lift = GlassMath.liftAlpha(GlassMath.luminance(b.average(here)))
            if (lift > 0.005f) drawRect(Color.White.copy(alpha = lift))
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
