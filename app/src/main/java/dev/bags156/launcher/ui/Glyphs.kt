package dev.bags156.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Line icons on a 24-unit grid, drawn as strokes so they match the type weight. The same set the
 * mockups use; no icon library.
 */
object Glyph {
    const val search = "M11 4.5a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13M16 16l4 4"
    const val close = "M6 6l12 12M18 6L6 18"
    const val plus = "M12 5v14M5 12h14"
    const val minus = "M5 12h14"
    const val pencil = "M4 20h4L19 9l-4-4L4 16zM13.5 6.5l4 4"
    /** A funnel, for search filters. */
    const val filter = "M4 5h16l-6 7.5V19l-4-2v-4.5z"
    /** Three dots stacked: more options. */
    const val more = "M12 5.5v.01M12 12v.01M12 18.5v.01"
    const val check = "M5 12.5l4.5 4.5L19 7.5"
    const val chevronRight = "M9 6l6 6-6 6"
    const val chevronDown = "M6 9l6 6 6-6"
    const val chevronLeft = "M15 6l-6 6 6 6"
    const val chevronUp = "M6 15l6-6 6 6"
    const val back = "M19 12H5M11 6l-6 6 6 6"
    const val moon = "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"
    /** Do Not Disturb: a circle with a bar. */
    const val quiet = "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17M8 12h8"
    const val sunrise = "M3 18h18M6.3 14a6 6 0 0 1 11.4 0M12 4v3M4.9 7.9l2.1 2.1M19.1 7.9L17 10"
    const val sun = "M12 7.5a4.5 4.5 0 1 0 0 9a4.5 4.5 0 1 0 0-9M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"
    const val briefcase = "M3 8h18v11H3zM9 8V5h6v3M3 13h18"
    const val book = "M4 5.5A2.5 2.5 0 0 1 6.5 3H20v15H6.5A2.5 2.5 0 0 0 4 20.5zM4 20.5A2.5 2.5 0 0 0 6.5 21H20"
    const val car = "M4 16v-3l2-5h12l2 5v3zM4 13h16M7 16v2M17 16v2"
    const val home = "M4 11l8-7 8 7M6 9.5V20h12V9.5"
    const val star = "M12 3l2.6 5.6 6.1.7-4.5 4.2 1.2 6L12 16.6 6.6 19.5l1.2-6L3.3 9.3l6.1-.7z"
    const val heart = "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z"
    const val dumbbell = "M6 7v10M3 9.5v5M18 7v10M21 9.5v5M6 12h12"
    const val coffee = "M5 8h11v7a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4zM16 10h2a2 2 0 0 1 0 4h-2M8 3.5v2M11 3.5v2"
    const val gamepad = "M7 8h10a4 4 0 0 1 4 4v1.5a3.5 3.5 0 0 1-6.3 2.1L14 14.5h-4l-.7 1.1A3.5 3.5 0 0 1 3 13.5V12a4 4 0 0 1 4-4zM7.5 11v3M6 12.5h3"
    const val phone = "M5 4h3l2 5-2.5 1.5a11 11 0 0 0 5 5L14 13l5 2v3a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2"
    const val message = "M4 5h16v11H9l-5 4z"
    const val globe = "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M3 12h18M12 3c3 3.5 3 14.5 0 18M12 3c-3 3.5-3 14.5 0 18"
    const val camera = "M3 9.5A2.5 2.5 0 0 1 5.5 7H8l2-3h4l2 3h2.5A2.5 2.5 0 0 1 21 9.5v8a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 17.5zM12 10a3.5 3.5 0 1 0 0 7a3.5 3.5 0 1 0 0-7"
    const val mail = "M3.5 6h17v12h-17zM3.5 6.5l8.5 6.5 8.5-6.5"
    const val person = "M12 4a4 4 0 1 0 0 8a4 4 0 1 0 0-8M4.5 20a7.5 7.5 0 0 1 15 0"
    const val personPlus = "M10 4a4 4 0 1 0 0 8a4 4 0 1 0 0-8M3 20a7 7 0 0 1 12.5-4.3M18 14v6M15 17h6"
    const val link = "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"
    const val alarm = "M12 5.5a7.5 7.5 0 1 0 0 15a7.5 7.5 0 1 0 0-15M12 9v4l2.5 2M5 4L3 6M19 4l2 2"
    const val timer = "M12 6a7.5 7.5 0 1 0 0 15a7.5 7.5 0 1 0 0-15M12 10v4M10 2.5h4M18.5 6.5l1.5-1.5"
    const val calendar = "M3.5 5h17v15h-17zM3.5 10h17M8 3v4M16 3v4"
    const val bolt = "M13 3L5 13h6l-1 8 8-10h-6z"
    const val tag = "M3 12V4h8l10 10-8 8zM7.5 7.2a1.3 1.3 0 1 0 0 2.6a1.3 1.3 0 1 0 0-2.6"
    const val folder = "M3 6.5A1.5 1.5 0 0 1 4.5 5H9l2 2.5h8.5A1.5 1.5 0 0 1 21 9v9.5a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 18.5z"
    const val widgets = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"
    const val note = "M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6"
    const val image = "M3.5 5h17v14h-17zM3.5 15.5l5-5 4 4 3-3 5 5M15.5 8.5a1.2 1.2 0 1 0 0 2.4a1.2 1.2 0 1 0 0-2.4"
    const val palette = "M12 3a9 9 0 1 0 0 18c1.2 0 1.8-.8 1.8-1.7 0-1.4-1.3-1.6-1.3-2.8 0-1 .8-1.5 1.8-1.5H17a4 4 0 0 0 4-4C21 6.6 17 3 12 3zM7.5 10a1 1 0 1 0 0 2a1 1 0 1 0 0-2M10.5 6.5a1 1 0 1 0 0 2a1 1 0 1 0 0-2M15 6.5a1 1 0 1 0 0 2a1 1 0 1 0 0-2"
    const val hand = "M9 11V5.5a1.5 1.5 0 0 1 3 0V11M12 10.5V9.5a1.5 1.5 0 0 1 3 0V11M15 10.5a1.5 1.5 0 0 1 3 0V15a6 6 0 0 1-6 6h-.5a6 6 0 0 1-5-2.7L4 14.5a1.5 1.5 0 0 1 2.4-1.8L9 15"
    const val sliders = "M4 7h10M18 7h2M4 17h4M12 17h8M14 4.5v5M8 14.5v5"
    const val gear = "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"
    const val eyeOff = "M3 3l18 18M10.6 6.1A9.8 9.8 0 0 1 12 6c5 0 8.5 4 9.5 6a12 12 0 0 1-2.6 3.4M6.2 7.6A12.5 12.5 0 0 0 2.5 12c1 2 4.5 6 9.5 6a9.6 9.6 0 0 0 4.3-1"
    const val eye = "M2.5 12c1-2 4.5-6 9.5-6s8.5 4 9.5 6c-1 2-4.5 6-9.5 6s-8.5-4-9.5-6zM12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6"
    const val trash = "M4 7h16M10 7V4.5h4V7M6.5 7l1 13h9l1-13"
    const val info = "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 11v5M12 7.5v.5"
    const val lock = "M5 11h14v10H5zM8 11V8a4 4 0 0 1 8 0v3"
    const val music = "M9 18V5l11-2v13M6.5 15.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5M17.5 13.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5"
    const val play = "M7 4.5v15l13-7.5z"
    const val pause = "M7 5h3.5v14H7zM13.5 5H17v14h-3.5z"
    const val next = "M5 5l10 7-10 7zM17.5 5v14"
    const val prev = "M19 5L9 12l10 7zM6.5 5v14"
    const val grid = "M6 6h.01M12 6h.01M18 6h.01M6 12h.01M12 12h.01M18 12h.01M6 18h.01M12 18h.01M18 18h.01"
    const val swap = "M4 8h14l-3-3M20 16H6l3 3"
    const val calc = "M5 3h14v18H5zM8 7h8M8 12h.01M12 12h.01M16 12h.01M8 16h.01M12 16h.01M16 16h.01"
    const val download = "M12 4v11M7 10l5 5 5-5M5 20h14"
    const val upload = "M12 20V9M7 14l5-5 5 5M5 4h14"
    const val bell = "M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15zM10 20a2 2 0 0 0 4 0"
    const val apps = "M5 5h4v4H5zM15 5h4v4h-4zM5 15h4v4H5zM15 15h4v4h-4z"
    const val shield = "M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6z"
    const val keyboard = "M3 7h18v11H3zM7 11h.01M11 11h.01M15 11h.01M7 14.5h10"
    const val bluetooth = "M7 7l10 10-5 4V3l5 4L7 17"
    const val clock = "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 7v5l3 2"
    const val sparkle = "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z"
    const val resize = "M20 10L10 20M20 16l-4 4"
    const val battery = "M3 8h15v8H3zM21 11v2"
    const val drag = "M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01"
    const val wallpaper = "M4 4h16v16H4zM4 15l4.5-4.5 3.5 3.5 2.5-2.5L20 17"

    /** Icons offered for modes. */
    val modeIcons: List<Pair<String, String>> = listOf(
        "home" to home, "sunrise" to sunrise, "sun" to sun, "briefcase" to briefcase, "book" to book,
        "car" to car, "moon" to moon, "star" to star, "heart" to heart, "dumbbell" to dumbbell,
        "coffee" to coffee, "gamepad" to gamepad, "quiet" to quiet,
    )

    fun mode(name: String): String = modeIcons.firstOrNull { it.first == name }?.second ?: home

    /** Shapes drawn filled rather than stroked. */
    val filled = setOf(play, pause, next, prev)
    /** Dots drawn as round points. */
    val dotted = setOf(grid, drag)
}

@Composable
fun LineIcon(path: String, modifier: Modifier = Modifier, size: Dp = 20.dp, color: Color = Ink.Text, stroke: Float = 1.7f) {
    val parsed: Path = remember(path) { PathParser().parsePathString(path).toPath() }
    val fill = path in Glyph.filled
    val dots = path in Glyph.dotted
    Canvas(modifier.size(size)) {
        val f = this.size.minDimension / 24f
        scale(f, f, pivot = Offset.Zero) {
            when {
                fill -> drawPath(parsed, color, style = Fill)
                dots -> drawPath(parsed, color, style = Stroke(width = 3.4f, cap = StrokeCap.Round))
                else -> drawPath(parsed, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
