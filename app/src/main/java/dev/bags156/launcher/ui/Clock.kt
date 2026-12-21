package dev.bags156.launcher.ui

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.drawText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.bags156.launcher.data.ClockStyle
import dev.bags156.launcher.search.EventHit
import dev.bags156.launcher.search.Providers
import dev.bags156.launcher.search.QuickActions
import dev.bags156.launcher.system.Media
import dev.bags156.launcher.system.MediaInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

/** The current time, updated on the minute. */
@Composable
fun rememberNow(): State<LocalDateTime> = produceState(LocalDateTime.now()) {
    while (true) {
        val now = LocalDateTime.now()
        value = now
        delay(((60 - now.second) * 1000L - now.nano / 1_000_000L).coerceAtLeast(250L))
    }
}

data class Battery(val level: Int, val charging: Boolean)

@Composable
fun rememberBattery(): State<Battery?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Battery?>(null) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                if (level >= 0) state.value = Battery(
                    level * 100 / scale.coerceAtLeast(1),
                    status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
                )
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return state
}

fun greeting(now: LocalDateTime, name: String): String {
    val part = when (now.hour) {
        in 5..11 -> "morning"
        in 12..16 -> "afternoon"
        in 17..21 -> "evening"
        else -> "night"
    }
    return if (name.isBlank()) "Good $part" else part.replaceFirstChar { it.uppercase() } + ", " + name.trim()
}

fun clockText(now: LocalDateTime, h24: Boolean, padHour: Boolean): String {
    val h = if (h24) now.hour else ((now.hour + 11) % 12) + 1
    val hs = if (padHour || h24) "%02d".format(h) else h.toString()
    return "$hs:%02d".format(now.minute)
}

private val numberWords = listOf(
    "", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
    "thirteen", "fourteen", "quarter", "sixteen", "seventeen", "eighteen", "nineteen", "twenty",
)

private fun minutesWords(m: Int): String = when {
    m == 15 -> "quarter"
    m == 30 -> "half"
    m <= 20 -> numberWords[m]
    else -> "twenty-" + numberWords[m - 20]
}

/** "twenty-four past eight", "quarter to nine", "eight o'clock". */
fun clockWords(now: LocalDateTime): String {
    val hourWords = listOf("twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven")
    val m = now.minute
    val h = now.hour % 12
    return when {
        m == 0 -> "${hourWords[h]}\no'clock"
        m <= 30 -> "${minutesWords(m)}\npast ${hourWords[h]}"
        else -> "${minutesWords(60 - m)}\nto ${hourWords[(h + 1) % 12]}"
    }
}

/** Text whose characters roll up when they change, like a departure board on springs. */
@Composable
fun RollingText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Row(modifier) {
        text.forEachIndexed { i, c ->
            androidx.compose.runtime.key(i) {
                AnimatedContent(
                    targetState = c,
                    transitionSpec = {
                        (slideInVertically(Motion.spatial()) { it / 2 } + fadeIn(Motion.effects()))
                            .togetherWith(slideOutVertically(Motion.spatial()) { -it / 2 } + fadeOut(Motion.effects()))
                    },
                    label = "digit",
                ) { ch -> Text(ch.toString(), style = style) }
            }
        }
    }
}

@Composable
fun ClockFace(style: ClockStyle, now: LocalDateTime, scale: Float = 1f, color: androidx.compose.ui.graphics.Color = Ink.Text) {
    val context = LocalContext.current
    val h24 = remember { DateFormat.is24HourFormat(context) }
    // The clock is sized in dp, so a larger system font size doesn't blow it past the screen edge.
    val d = LocalDensity.current
    fun fixed(v: Float) = with(d) { v.dp.toSp() }
    val shadow = if (LocalOnPhoto.current) photoShadow else null
    when (style) {
        ClockStyle.GLASS -> BoxWithConstraints {
            GlassClock(clockText(now, h24, false), maxWidth * scale, color)
        }
        ClockStyle.THIN -> RollingText(
            clockText(now, h24, false),
            TextStyle(fontFamily = Inter, fontWeight = FontWeight.ExtraLight, fontSize = fixed(88f * scale),
                letterSpacing = fixed(-4f * scale), color = color, fontFeatureSettings = "tnum", shadow = shadow, lineHeight = fixed(92f * scale)),
        )
        ClockStyle.MONO -> RollingText(
            clockText(now, h24, true),
            TextStyle(fontFamily = Mono, fontWeight = FontWeight.Light, fontSize = fixed(66f * scale),
                letterSpacing = fixed(-2f * scale), color = color, shadow = shadow, lineHeight = fixed(76f * scale)),
        )
        ClockStyle.WORDS -> AnimatedContent(
            targetState = clockWords(now),
            transitionSpec = { fadeIn(Motion.spatialSlow()).togetherWith(fadeOut(Motion.effects())) },
            label = "words",
        ) { words ->
            Text(words, style = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Light, fontSize = fixed(38f * scale),
                lineHeight = fixed(44f * scale), letterSpacing = fixed(-0.8f * scale), color = color, shadow = shadow))
        }
        ClockStyle.STACKED -> {
            val text = clockText(now, h24, true)
            val accent = LocalAccent.current
            Column {
                RollingText(text.substringBefore(':'), TextStyle(fontFamily = Inter, fontWeight = FontWeight.ExtraLight,
                    fontSize = fixed(104f * scale), letterSpacing = fixed(-5f * scale), color = color, fontFeatureSettings = "tnum", shadow = shadow, lineHeight = fixed(104f * scale)))
                RollingText(text.substringAfter(':'), TextStyle(fontFamily = Inter, fontWeight = FontWeight.ExtraLight,
                    fontSize = fixed(104f * scale), letterSpacing = fixed(-5f * scale), color = accent, fontFeatureSettings = "tnum", shadow = shadow, lineHeight = fixed(104f * scale)),
                    Modifier.offset(y = (-14 * scale).dp))
            }
        }
    }
}

sealed class Smart {
    data class Playing(val media: MediaInfo) : Smart()
    data class Alarm(val text: String) : Smart()
    data class Power(val text: String) : Smart()
    data class Next(val event: EventHit, val text: String) : Smart()
}

/** What the line under the clock should mention, most useful first (like Kvaesitso's clock). */
@Composable
fun rememberSmart(now: LocalDateTime, media: MediaInfo?, battery: Battery?, calendar: Boolean): Smart? {
    val context = LocalContext.current
    val alarm = remember(now) {
        val am = context.getSystemService(AlarmManager::class.java)
        am?.nextAlarmClock?.triggerTime
    }
    var next by remember { mutableStateOf<EventHit?>(null) }
    LaunchedEffect(calendar, now.hour, now.minute / 5) {
        next = if (calendar) withContext(Dispatchers.IO) { Providers.upcoming(context, days = 1, limit = 3) }
            .firstOrNull { !it.allDay && it.begin > System.currentTimeMillis() && it.begin - System.currentTimeMillis() < 3 * 3600_000L } else null
    }
    return when {
        media != null && media.playing -> Smart.Playing(media)
        alarm != null && alarm - System.currentTimeMillis() in 0..(12 * 3600_000L) -> {
            val t = java.time.Instant.ofEpochMilli(alarm).atZone(java.time.ZoneId.systemDefault())
            Smart.Alarm("Alarm " + QuickActions.clock(t.hour, t.minute))
        }
        battery != null && battery.charging -> Smart.Power(if (battery.level >= 100) "Charged" else "Charging · ${battery.level}%")
        battery != null && battery.level <= 15 -> Smart.Power("Battery ${battery.level}%")
        next != null -> {
            val mins = ((next!!.begin - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0)
            Smart.Next(next!!, "${next!!.title} · " + if (mins < 60) "in $mins min" else "at " +
                java.time.Instant.ofEpochMilli(next!!.begin).atZone(java.time.ZoneId.systemDefault()).let { QuickActions.clock(it.hour, it.minute) })
        }
        else -> null
    }
}

fun dateText(now: LocalDateTime): String =
    now.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()) + ", " +
        now.month.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()) + " " + now.dayOfMonth

@Composable
fun SmartLine(now: LocalDateTime, smart: Smart?, color: androidx.compose.ui.graphics.Color = Ink.Muted, showDate: Boolean = true) {
    val actions = LocalActions.current
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val onPhoto = LocalOnPhoto.current
        if (showDate) Text(dateText(now), style = Type.small.copy(fontSize = 14.sp, color = color).onPhoto(onPhoto))
        AnimatedContent(
            targetState = smart,
            transitionSpec = { fadeIn(Motion.effects()).togetherWith(fadeOut(Motion.effects())) },
            label = "smart",
        ) { s ->
            if (s != null) {
                val (icon, text) = when (s) {
                    is Smart.Playing -> Glyph.music to (s.media.title + if (s.media.artist.isNotBlank()) " · ${s.media.artist}" else "")
                    is Smart.Alarm -> Glyph.alarm to s.text
                    is Smart.Power -> Glyph.battery to s.text
                    is Smart.Next -> Glyph.calendar to s.text
                }
                Row(
                    Modifier.tap {
                        when (s) {
                            is Smart.Playing -> Media.openApp(context)
                            is Smart.Alarm -> actions?.open(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                            is Smart.Next -> actions?.open(Providers.eventIntent(s.event))
                            is Smart.Power -> actions?.open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
                        }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showDate) Text("·", style = Type.small.copy(fontSize = 14.sp, color = Ink.Ghost))
                    LineIcon(icon, size = 14.dp, color = color)
                    Text(text, style = Type.small.copy(fontSize = 14.sp, color = color).onPhoto(LocalOnPhoto.current), maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(end = 4.dp))
                }
            }
        }
    }
}

/**
 * The glass clock: the time in heavy, narrow letters, each one a window of frosted glass cut from
 * your own photo, lit from above, with a light edge and a soft shadow under it. Without a photo the
 * letters are solid.
 */
@Composable
fun GlassClock(text: String, width: androidx.compose.ui.unit.Dp, color: androidx.compose.ui.graphics.Color = Ink.Text) {
    val d = LocalDensity.current
    val context = LocalContext.current
    // Leave room beside the time, even with four wide digits, and for your photo below it.
    val sizeDp = (width.value / 1.9f).coerceIn(64f, 184f) * 0.77f
    val fontPx = with(d) { sizeDp.dp.toPx() }
    val typeface = remember { androidx.core.content.res.ResourcesCompat.getFont(context, dev.bags156.launcher.R.font.display_clock) }
    // In this font the digits run from 0.673 em above the baseline to 0.014 below, so with the
    // baseline at 0.673 em the box hugs them exactly.
    val inkTop = 0.673f * fontPx
    val inkHeight = (0.673f + 0.016f) * fontPx

    // When the minute turns, only the digits that change move: the old one drifts up and fades as
    // the new one rises into place. The rest of the clock stays exactly as it is.
    var current by remember { mutableStateOf(text) }
    var previous by remember { mutableStateOf<String?>(null) }
    val turn = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(text) {
        if (text != current) {
            previous = current
            current = text
            turn.snapTo(0f)
            turn.animateTo(1f, tween(560, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            previous = null
        }
    }
    val now = remember(current, fontPx, typeface) { clockGlyphs(current, fontPx, inkTop, typeface) }
    val before = remember(previous, fontPx, typeface) { previous?.let { clockGlyphs(it, fontPx, inkTop, typeface) } }

    val backdrop = LocalBackdrop.current
    var pos by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    val brighten = remember {
        androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(floatArrayOf(
            1.45f, 0f, 0f, 0f, 16f,
            0f, 1.45f, 0f, 0f, 16f,
            0f, 0f, 1.45f, 0f, 16f,
            0f, 0f, 0f, 1f, 0f,
        )))
    }
    val shadowPaint = remember(d) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = android.graphics.Color.BLACK }
    }
    val shadowBlur = with(d) { 16.dp.toPx() }
    val shadowDrop = with(d) { 4.dp.toPx() }
    val edge = with(d) { 1.1.dp.toPx() }
    Box(
        Modifier
            .size(with(d) { now.width.toDp() }, with(d) { inkHeight.toDp() })
            .semantics { contentDescription = current }
            .onGloballyPositioned { pos = it.positionInWindow() }
            .drawBehind {
                val t = turn.value
                val roll = inkHeight * 0.24f
                // Under the clock's glass is one tone: the photo's average behind the whole time, so a
                // digit over a bright cloud matches one over plain sky. A little of the photo shows through.
                val tone = backdrop?.let { androidx.compose.ui.graphics.Color(GlassMath.brighten(it.average(androidx.compose.ui.geometry.Rect(pos, size)))) }
                val light = androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to androidx.compose.ui.graphics.Color.White.copy(alpha = 0.30f),
                    1f to androidx.compose.ui.graphics.Color.Transparent,
                    startY = 0f, endY = size.height * 0.6f,
                )
                // One glyph: soft shadow, frosted photo inside it, a little light, a thin edge.
                fun glyph(g: ClockGlyph, alpha: Float, dy: Float) {
                    if (alpha <= 0.01f) return
                    val native = drawContext.canvas.nativeCanvas
                    shadowPaint.alpha = (72 * alpha).toInt()
                    shadowPaint.setShadowLayer(shadowBlur, 0f, shadowDrop, android.graphics.Color.argb((62 * alpha).toInt(), 0, 0, 0))
                    native.save(); native.translate(0f, dy); native.drawPath(g.native, shadowPaint); native.restore()
                    translate(top = dy) {
                        if (backdrop != null) {
                            clipPath(g.path) {
                                val area = g.bounds.inflate(2f)
                                if (tone != null) drawRect(tone.copy(alpha = alpha), topLeft = area.topLeft, size = area.size)
                                drawFrosted(backdrop, pos + androidx.compose.ui.geometry.Offset(0f, dy), colorFilter = brighten, alpha = 0.3f * alpha, area = area)
                                drawRect(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f * alpha), topLeft = area.topLeft, size = area.size)
                                drawRect(light, topLeft = area.topLeft, size = area.size, alpha = alpha)
                            }
                            drawPath(g.path, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.5f * alpha),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = edge))
                        } else {
                            drawPath(g.path, color.copy(alpha = color.alpha * alpha))
                        }
                    }
                }
                val old = before
                if (old == null || t >= 1f) {
                    now.glyphs.forEach { glyph(it, 1f, 0f) }
                } else {
                    val sameShape = old.glyphs.size == now.glyphs.size
                    // The moving digits stay inside the clock's own band, like numbers on a wheel.
                    clipRect(left = -size.width, top = -2f, right = size.width * 2f, bottom = size.height + 2f) {
                        now.glyphs.forEachIndexed { i, g ->
                            val was = old.glyphs.getOrNull(i)
                            if (sameShape && was != null && was.char == g.char) {
                                glyph(g, 1f, 0f)
                            } else {
                                glyph(g, t, roll * (1f - t))
                            }
                        }
                        old.glyphs.forEachIndexed { i, was ->
                            val g = now.glyphs.getOrNull(i)
                            if (!(sameShape && g != null && g.char == was.char)) glyph(was, 1f - t, -roll * t)
                        }
                    }
                }
            },
    )
}

/** One character of the clock: its outline, where it sits, and what it is. */
private class ClockGlyph(val char: Char, val native: android.graphics.Path) {
    val path = native.asComposePath()
    val bounds: androidx.compose.ui.geometry.Rect = android.graphics.RectF().let { r ->
        native.computeBounds(r, true)
        androidx.compose.ui.geometry.Rect(r.left, r.top, r.right, r.bottom)
    }
}

private class ClockGlyphs(val glyphs: List<ClockGlyph>, val width: Float)

/** The time as one outline per character, with extra room on both sides of the colon. */
private fun clockGlyphs(text: String, fontPx: Float, baseline: Float, typeface: android.graphics.Typeface?): ClockGlyphs {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = fontPx
        letterSpacing = -0.012f
    }
    val colonPadding = fontPx * 0.04f
    var extraWidth = 0f
    val glyphs = text.mapIndexed { i, char ->
        val padding = if (char == ':') colonPadding else 0f
        val path = android.graphics.Path()
        val x = paint.measureText(text, 0, i) + extraWidth + padding
        paint.getTextPath(text, i, i + 1, x, baseline, path)
        extraWidth += padding * 2
        ClockGlyph(char, path)
    }
    return ClockGlyphs(glyphs, paint.measureText(text) + extraWidth)
}

/** The date under the glass clock, written out: "Tuesday, December 15". */
fun longDate(now: LocalDateTime): String = now.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM d"))
