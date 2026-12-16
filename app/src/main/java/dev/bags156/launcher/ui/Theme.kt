package dev.bags156.launcher.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.bags156.launcher.R
import dev.bags156.launcher.data.IconShape

/* Pure black first: depth comes from tone, never shadows. One accent, chosen in Look. */
object Ink {
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF0D0D0D)
    val Raised = Color(0xFF141414)
    val Tile = Color(0xFF121212)
    val Pressed = Color(0xFF1C1C1C)
    val Line = Color(0xFF1F1F1F)
    val Line2 = Color(0xFF2A2A2A)
    val Line3 = Color(0xFF3A3A3A)
    val Text = Color(0xFFF2F2F2)
    val Text2 = Color(0xFFD6D6D6)
    val Muted = Color(0xFF9A9A9A)
    val Faint = Color(0xFF8C8C8C)
    val Ghost = Color(0xFF5A5A5A)
    val Scrim = Color(0xB3000000)
    /** Cards over a photo background are glass rather than solid. */
    val Glass = Color(0xBF0A0A0A)
    val GlassLine = Color(0x14FFFFFF)
}

val Inter = FontFamily(
    Font(R.font.inter_200, FontWeight.ExtraLight),
    Font(R.font.inter_300, FontWeight.Light),
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
)

val Mono = FontFamily(Font(R.font.jetbrains_mono_300, FontWeight.Light))

/**
 * Bricolage Grotesque (OFL): the launcher's own voice for big type, titles and the minimal look.
 * Static cuts made from the variable font: 300 and 600 at display size, and a narrow 800 for the clock.
 */
val Display = FontFamily(
    Font(R.font.display_300, FontWeight.Light),
    Font(R.font.display_600, FontWeight.SemiBold),
)
val ClockFont = FontFamily(Font(R.font.display_clock, FontWeight.ExtraBold))

object Type {
    val body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, color = Ink.Text, fontFeatureSettings = "tnum")
    val small = body.copy(fontSize = 13.sp, color = Ink.Muted)
    val tiny = body.copy(fontSize = 12.sp, color = Ink.Muted)
    /** Section names: sentence case, a step quieter than body text. */
    val label = body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink.Faint)
    val title = body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium)
    val heading = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 36.sp,
        letterSpacing = (-0.6).sp, color = Ink.Text)
    /** The date under the clock, page titles' little sibling. */
    val dateline = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp,
        letterSpacing = (-0.2).sp, color = Ink.Text)
    val big = body.copy(fontSize = 40.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp)
}

/** Springs, not durations (Material 3 Expressive). Spatial for movement, effects for fades. */
object Motion {
    fun <T> spatial(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 420f)
    fun <T> spatialSlow(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 260f)
    fun <T> snappy(): SpringSpec<T> = spring(dampingRatio = 0.8f, stiffness = 900f)
    fun <T> bouncy(): SpringSpec<T> = spring(dampingRatio = 0.62f, stiffness = 520f)
    fun <T> effects(): SpringSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1200f)
}

object Haptics {
    fun tick(view: View) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK)
    }

    fun confirm(view: View) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun press(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun threshold(view: View) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.CONTEXT_CLICK)
    }
}

val LocalAccent = staticCompositionLocalOf { Color(0xFF8AB4FF) }
val LocalAppIconScale = compositionLocalOf { 1f }
val LocalAppIconShape = compositionLocalOf { IconShape.DEFAULT }

@Composable
fun LauncherTheme(
    accent: Color,
    iconSizePercent: Int = 100,
    iconShape: IconShape = IconShape.DEFAULT,
    content: @Composable () -> Unit,
) {
    val scheme = darkColorScheme(
        primary = accent,
        onPrimary = Ink.Black,
        secondary = accent,
        onSecondary = Ink.Black,
        tertiary = accent,
        background = Ink.Black,
        onBackground = Ink.Text,
        surface = Ink.Surface,
        onSurface = Ink.Text,
        surfaceVariant = Ink.Raised,
        onSurfaceVariant = Ink.Muted,
        surfaceContainerLowest = Ink.Black,
        surfaceContainerLow = Ink.Surface,
        surfaceContainer = Ink.Raised,
        surfaceContainerHigh = Color(0xFF181818),
        surfaceContainerHighest = Color(0xFF202020),
        outline = Ink.Line2,
        outlineVariant = Ink.Line,
    )
    CompositionLocalProvider(
        LocalAccent provides accent,
        LocalAppIconScale provides (iconSizePercent.coerceIn(60, 100) / 100f),
        LocalAppIconShape provides iconShape,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** A softer border shade of the accent, used for selected outlines. */
fun Color.dim(f: Float = 0.45f): Color = Color(red * f, green * f, blue * f, alpha)
