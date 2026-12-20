package dev.bags156.launcher.ui

import android.os.Build
import android.os.Bundle
import android.util.SizeF
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.AppsDisplay
import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.ActionKind
import dev.bags156.launcher.data.Gesture
import dev.bags156.launcher.data.ClockStyle
import dev.bags156.launcher.data.BlockSize
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.launcherApp
import dev.bags156.launcher.search.EventHit
import dev.bags156.launcher.search.Providers
import dev.bags156.launcher.system.Media
import dev.bags156.launcher.system.MediaInfo
import dev.bags156.launcher.system.NotificationWatcher
import dev.bags156.launcher.system.SystemActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/** What every block needs to draw itself. */
class HomeEnv(
    val data: LauncherData,
    val mode: Mode,
    val apps: Map<String, AppEntry>,
    val now: LocalDateTime,
    val smart: Smart?,
    val media: MediaInfo?,
    val dots: Set<String>,
    val glass: Boolean,
    val editing: Boolean,
    /** Do Not Disturb is on. */
    val dnd: Boolean = false,
    /** What your apps share: car, readiness, mug. */
    val signals: List<dev.bags156.launcher.data.Signal> = emptyList(),
    /** Signals whose button was just tapped. */
    val signalsPending: Set<String> = emptySet(),
    /** Your apps sit beside the clock in this mode, as rings. */
    val signalsBesideClock: Boolean = false,
) {
    val settings get() = data.settings
    fun label(app: AppEntry) = data.labelOf(app.key, app.label)
}

/**
 * Two-column flow for blocks: full-width blocks take a row, half-width blocks pair up. Each block is
 * a direct child, so it keeps its identity (and slides smoothly) when the order changes.
 */
@Composable
fun BlockFlow(sizes: List<BlockSize>, gap: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val full = constraints.maxWidth
        val half = (full - gapPx) / 2
        val placeables = measurables.mapIndexed { i, m ->
            val w = if (sizes.getOrNull(i) == BlockSize.HALF) half else full
            m.measure(Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = Constraints.Infinity))
        }
        val pos = Array(placeables.size) { IntOffset.Zero }
        var y = 0
        var i = 0
        while (i < placeables.size) {
            val p = placeables[i]
            val pairs = sizes.getOrNull(i) == BlockSize.HALF && sizes.getOrNull(i + 1) == BlockSize.HALF && i + 1 < placeables.size
            if (pairs) {
                val q = placeables[i + 1]
                pos[i] = IntOffset(0, y)
                pos[i + 1] = IntOffset(half + gapPx, y)
                val h = maxOf(p.height, q.height)
                y += h + if (h > 0) gapPx else 0
                i += 2
            } else {
                pos[i] = IntOffset(0, y)
                y += p.height + if (p.height > 0) gapPx else 0
                i++
            }
        }
        val height = (y - gapPx).coerceAtLeast(0).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(full, height) { placeables.forEachIndexed { j, p -> p.place(pos[j]) } }
    }
}

/** Slides a child to its new spot on a spring whenever the layout moves it. */
fun Modifier.animatePlacement(enabled: Boolean = true): Modifier = composed {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(IntOffset.Zero) }
    var anim by remember { mutableStateOf<Animatable<IntOffset, AnimationVector2D>?>(null) }
    this
        .onPlaced {
            val t = it.positionInParent().round()
            if (anim == null) anim = Animatable(t, IntOffset.VectorConverter)
            target = t
        }
        .layout { measurable, constraints ->
            val p = measurable.measure(constraints)
            layout(p.width, p.height) {
                val a = anim
                if (a != null && a.targetValue != target) {
                    val goal = target
                    scope.launch { a.animateTo(goal, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)) }
                }
                val offset = if (enabled && a != null) a.value - target else IntOffset.Zero
                p.place(offset)
            }
        }
}

@Composable
fun BlockView(block: Block, env: HomeEnv, ui: UiState, actions: Actions) {
    when (block.type) {
        BlockType.CLOCK -> ClockBlock(block, env, ui, actions)
        BlockType.APPS -> AppsBlock(block, env, ui, actions)
        BlockType.NOTE -> NoteBlock(block, env, actions)
        BlockType.WIDGET -> WidgetBlock(block, env)
        BlockType.MEDIA -> MediaBlock(env, ui)
        BlockType.CALENDAR -> CalendarBlock(env, actions)
        BlockType.FREQUENT -> FrequentBlock(block, env, ui, actions)
        BlockType.SIGNALS -> if (env.signalsBesideClock && block.besideClock) SignalsBesideNote(env) else SignalsBlock(env, actions)
    }
}

@Composable
private fun ClockBlock(block: Block, env: HomeEnv, ui: UiState, actions: Actions) {
    // Tap the time for your alarms, the date for your calendar (both changeable in Gestures).
    // While arranging, taps belong to edit mode instead.
    fun Modifier.gesture(g: Gesture, label: String) =
        if (env.editing || env.settings.gestures[g]?.kind in setOf(null, ActionKind.NONE)) this
        else this.tap(label = label) { actions.gesture(g, env.data) }
    val glassStyle = env.settings.clockStyle == ClockStyle.GLASS
    val greetingLine: (@Composable () -> Unit)? = if (!block.showGreeting) null else {
        { Text(greeting(env.now, env.settings.name), style = Type.body.copy(color = if (env.glass) Ink.Text2 else Ink.Muted)) }
    }
    val face: @Composable () -> Unit = {
        Box(Modifier.gesture(Gesture.CLOCK_TAP, "Open alarms")) { ClockFace(env.settings.clockStyle, env.now) }
    }
    val below: (@Composable () -> Unit)? = when {
        // The glass clock gets the date written out under it, in the same voice.
        glassStyle -> {
            {
                Column(Modifier.gesture(Gesture.DATE_TAP, "Open calendar")) {
                    Text(longDate(env.now), style = Type.dateline.onPhoto(env.glass), modifier = Modifier.padding(start = 2.dp))
                    if (block.showSmartLine) {
                        Spacer(Modifier.height(4.dp))
                        SmartLine(env.now, env.smart, if (env.glass) Ink.Text2 else Ink.Muted, showDate = false)
                    }
                }
            }
        }
        block.showSmartLine -> {
            { Box(Modifier.gesture(Gesture.DATE_TAP, "Open calendar")) { SmartLine(env.now, env.smart, if (env.glass) Ink.Text2 else Ink.Muted) } }
        }
        else -> null
    }
    val rings: (@Composable () -> Unit)? =
        if (env.signalsBesideClock && env.signals.isNotEmpty()) ({ SignalRings(env, actions) }) else null
    ClockLayout(
        greetingLine, face, below, rings,
        belowGap = if (glassStyle) 10.dp else 8.dp,
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 4.dp, bottom = 6.dp),
    )
}

/**
 * The clock block's parts, top to bottom: greeting, time, date line. Your apps' rings, when they sit
 * here, take the space to the right of the time: a column held to the right edge, centred on the
 * digits, so it doesn't shift as the minutes change width. When the time leaves no room (a long
 * clock in words), the rings go in a row under everything instead.
 */
@Composable
private fun ClockLayout(
    greeting: (@Composable () -> Unit)?,
    face: @Composable () -> Unit,
    below: (@Composable () -> Unit)?,
    rings: (@Composable () -> Unit)?,
    belowGap: Dp,
    modifier: Modifier = Modifier,
) {
    val none: @Composable () -> Unit = {}
    Layout(
        contents = listOf(greeting ?: none, face, below ?: none, rings ?: none),
        modifier = modifier,
    ) { (greetingM, faceM, belowM, ringsM), constraints ->
        val width = constraints.maxWidth
        val loose = Constraints(maxWidth = width)
        val gap = 16.dp.roundToPx()
        val top = greetingM.firstOrNull()?.measure(loose)
        val faceY = if (top != null) top.height + 2.dp.roundToPx() else 0
        val clock = faceM.first().measure(loose)
        val belowY = faceY + clock.height + if (belowM.isEmpty()) 0 else belowGap.roundToPx()

        val ringsColumn = RingsColumn.roundToPx()
        val room = width - clock.width - gap
        val besideTime = ringsM.isNotEmpty() && room >= RingsMin.roundToPx()
        val ringsPlaceable = ringsM.firstOrNull()?.measure(
            if (besideTime) Constraints(maxWidth = minOf(room, ringsColumn))
            else Constraints(minWidth = width, maxWidth = width), // a row under the clock
        )
        var ringsX = 0
        var ringsY = 0
        var bottomLimit = width
        if (ringsPlaceable != null && besideTime) {
            ringsX = width - ringsPlaceable.width
            // Centred on the digits, never above the block, and below the greeting if it reaches over.
            ringsY = (faceY + clock.height / 2 - ringsPlaceable.height / 2).coerceAtLeast(0)
            if (top != null && ringsY < faceY && top.width > ringsX - gap) ringsY = faceY
            // The date line wraps short of the rings if they reach down beside it.
            if (ringsY + ringsPlaceable.height > belowY) bottomLimit = ringsX - gap
        }
        val bottom = belowM.firstOrNull()?.measure(Constraints(maxWidth = bottomLimit.coerceAtLeast(0)))
        val leftHeight = belowY + (bottom?.height ?: 0)
        if (ringsPlaceable != null && !besideTime) ringsY = leftHeight + 14.dp.roundToPx()
        val height = maxOf(leftHeight, if (ringsPlaceable != null) ringsY + ringsPlaceable.height else 0)
            .coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            top?.place(0, 0)
            clock.place(0, faceY)
            bottom?.place(0, belowY)
            ringsPlaceable?.place(ringsX, ringsY)
        }
    }
}

/** How wide the column of rings beside the clock is, at most and at least. */
private val RingsColumn = 80.dp
private val RingsMin = 64.dp

private fun visibleApps(block: Block, env: HomeEnv): List<AppEntry> =
    block.apps.mapNotNull { env.apps[it] }.filter { it.key !in env.data.hidden || env.editing }

@Composable
private fun AppsBlock(block: Block, env: HomeEnv, ui: UiState, actions: Actions) {
    val apps = visibleApps(block, env)
    if (apps.isEmpty()) {
        EmptySlot("Choose apps", Glyph.apps, env) { ui.sheet = Sheet.PickApps(PickPurpose.BlockApps(block.id)) }
        return
    }
    when (block.display) {
        AppsDisplay.FOLDER -> FolderTile(block, apps, env) { ui.sheet = Sheet.Folder(block.id) }
        AppsDisplay.ROW, AppsDisplay.GRID -> {
            val perRow = if (block.size == BlockSize.HALF) 2 else if (block.display == AppsDisplay.ROW) 5 else env.settings.columns
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                if (block.title.isNotBlank()) SectionLabel(block.title)
                val rows = if (block.display == AppsDisplay.ROW) apps.take(perRow).chunked(perRow) else apps.chunked(perRow)
                rows.forEachIndexed { r, row ->
                    if (r > 0) Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { app ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                AppIcon(
                                    app, env.label(app), 56.dp, env.settings.iconStyle,
                                    showLabel = env.settings.showLabels,
                                    dot = env.settings.notificationDots && app.pkg in env.dots,
                                    labelColor = if (env.glass) Ink.Text else Ink.Text2,
                                    onLongClick = { ui.sheet = Sheet.AppMenu(app.key, blockId = block.id) },
                                ) { bounds -> actions.launch(app, bounds) }
                            }
                        }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
fun FolderTile(block: Block, apps: List<AppEntry>, env: HomeEnv, onOpen: () -> Unit) {
    Card(glass = env.glass, padding = 14.dp, modifier = Modifier.fillMaxWidth().tap(label = block.title.ifBlank { "Folder" }, onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                apps.take(4).chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pair.forEach { app ->
                            AppIcon(app, env.label(app), 22.dp, env.settings.iconStyle, showLabel = false) { onOpen() }
                        }
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Text(block.title.ifBlank { "Folder" }, style = Type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${apps.size} apps", style = Type.tiny)
            }
        }
    }
}

@Composable
fun EmptySlot(text: String, icon: String, env: HomeEnv, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(24.dp))
            .dashed(Ink.Line3)
            .tap(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        LineIcon(icon, size = 17.dp, color = Ink.Muted)
        Text(text, style = Type.small.copy(color = if (env.glass) Ink.Text2 else Ink.Muted))
    }
}

/* ---------------------------------------------------------------- Note ---------------------------------------------------------------- */

@Composable
private fun NoteBlock(block: Block, env: HomeEnv, actions: Actions) {
    var editing by remember { mutableStateOf(false) }
    var text by remember(block.id) { mutableStateOf(block.text) }
    val accent = LocalAccent.current
    Card(glass = env.glass, modifier = Modifier.fillMaxWidth().animateContentSize(Motion.spatial())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(block.title.ifBlank { "Note" }, style = Type.label.copy(color = Ink.Text2), modifier = Modifier.weight(1f))
            Box(
                Modifier.size(32.dp).clip(CircleShape).tap(label = if (editing) "Done" else "Edit note") {
                    if (editing) actions.store.updateBlock(env.mode.id, block.id) { it.copy(text = text) }
                    editing = !editing
                },
                contentAlignment = Alignment.Center,
            ) { LineIcon(if (editing) Glyph.check else Glyph.pencil, size = 16.dp, color = if (editing) accent else Ink.Muted) }
        }
        Spacer(Modifier.height(6.dp))
        if (editing) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = Type.body.copy(lineHeight = 22.sp),
                cursorBrush = SolidColor(accent),
                modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
            )
            Text("Use - [ ] for a checklist, # for a heading, **bold**.", style = Type.tiny, modifier = Modifier.padding(top = 8.dp))
        } else if (block.text.isBlank()) {
            Text("Tap the pencil to write something.", style = Type.small)
        } else {
            Markdown(block.text) { lineIndex ->
                val lines = block.text.lines().toMutableList()
                val l = lines[lineIndex]
                lines[lineIndex] = when {
                    l.trimStart().startsWith("- [ ]") -> l.replaceFirst("- [ ]", "- [x]")
                    l.trimStart().startsWith("- [x]", ignoreCase = true) -> l.replaceFirst(Regex("- \\[[xX]]"), "- [ ]")
                    else -> l
                }
                val updated = lines.joinToString("\n")
                text = updated
                actions.store.updateBlock(env.mode.id, block.id) { it.copy(text = updated) }
            }
        }
    }
}

private fun inline(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    val pattern = Regex("""\*\*(.+?)\*\*|`(.+?)`|\*(.+?)\*""")
    for (m in pattern.findAll(text)) {
        append(text.substring(i, m.range.first))
        when {
            m.groupValues[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(m.groupValues[1]) }
            m.groupValues[2].isNotEmpty() -> withStyle(SpanStyle(fontFamily = Mono)) { append(m.groupValues[2]) }
            else -> withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) { append(m.groupValues[3]) }
        }
        i = m.range.last + 1
    }
    append(text.substring(i))
}

/** A small Markdown subset: headings, bullets, checkboxes, quotes, bold, italic and code. */
@Composable
fun Markdown(text: String, onToggle: (Int) -> Unit) {
    val accent = LocalAccent.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        text.lines().forEachIndexed { index, raw ->
            val line = raw.trimEnd()
            val t = line.trimStart()
            when {
                t.isEmpty() -> Spacer(Modifier.height(4.dp))
                t.startsWith("#") -> Text(inline(t.trimStart('#').trim()), style = Type.title)
                t.startsWith("- [ ]") || t.startsWith("- [x]", ignoreCase = true) -> {
                    val done = !t.startsWith("- [ ]")
                    Row(Modifier.fillMaxWidth().tap { onToggle(index) }, verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.size(18.dp).clip(RoundedCornerShape(6.dp))
                                .background(if (done) accent else Color.Transparent)
                                .border(1.5.dp, if (done) accent else Ink.Line3, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) { if (done) LineIcon(Glyph.check, size = 13.dp, color = Ink.Black, stroke = 2.6f) }
                        Text(
                            inline(t.substring(5).trim()),
                            style = Type.body.copy(
                                color = if (done) Ink.Muted else Ink.Text,
                                textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                            ),
                        )
                    }
                }
                t.startsWith("- ") || t.startsWith("* ") -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("•", style = Type.body.copy(color = accent))
                    Text(inline(t.substring(2)), style = Type.body)
                }
                t.startsWith(">") -> Text(inline(t.removePrefix(">").trim()), style = Type.body.copy(color = Ink.Muted,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                else -> Text(inline(t), style = Type.body.copy(lineHeight = 21.sp))
            }
        }
    }
}

/* --------------------------------------------------------------- Widget --------------------------------------------------------------- */

@Composable
private fun WidgetBlock(block: Block, env: HomeEnv) {
    val context = LocalContext.current
    val app = context.launcherApp
    val info = remember(block.widgetId) { runCatching { app.widgetManager.getAppWidgetInfo(block.widgetId) }.getOrNull() }
    if (info == null) {
        Card(glass = env.glass, modifier = Modifier.fillMaxWidth()) {
            Text("This widget is no longer available.", style = Type.small)
        }
        return
    }
    val density = LocalDensity.current
    Box(Modifier.fillMaxWidth().height(block.heightDp.dp).clip(RoundedCornerShape(22.dp))) {
        AndroidView(
            factory = { ctx ->
                app.widgetHost.createView(ctx, block.widgetId, info).apply {
                    setPadding(0, 0, 0, 0)
                }.also { app.widgetHostViews[block.widgetId] = it }
            },
            modifier = Modifier.fillMaxSize().onSizeChanged { size ->
                // Tell the widget how big it really is, so it can pick the right layout.
                val wDp = with(density) { size.width.toDp().value }
                val hDp = with(density) { size.height.toDp().value }
                if (wDp > 0 && hDp > 0) {
                    runCatching {
                        val hostView = app.widgetHostViews[block.widgetId]
                        if (Build.VERSION.SDK_INT >= 31) hostView?.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp, hDp)))
                        else @Suppress("DEPRECATION") hostView?.updateAppWidgetSize(null, wDp.toInt(), hDp.toInt(), wDp.toInt(), hDp.toInt())
                    }
                }
            },
        )
        if (env.editing) {
            // While arranging, the widget shouldn't take taps.
            Box(Modifier.fillMaxSize().pointerInput(Unit) { })
        }
    }
}

/* ---------------------------------------------------------------- Media --------------------------------------------------------------- */

@Composable
private fun MediaBlock(env: HomeEnv, ui: UiState) {
    val context = LocalContext.current
    val media = env.media
    if (media == null) {
        if (env.editing) {
            Card(glass = env.glass, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LineIcon(Glyph.music, size = 20.dp, color = Ink.Muted)
                    Column(Modifier.weight(1f)) {
                        Text("Now playing", style = Type.body)
                        Text(
                            if (NotificationWatcher.isAllowed(context)) "Shows up while music or a podcast plays"
                            else "Needs notification access. Tap to allow.",
                            style = Type.tiny,
                        )
                    }
                }
                if (!NotificationWatcher.isAllowed(context)) {
                    Spacer(Modifier.height(10.dp))
                    GhostButton("Allow notification access", icon = Glyph.bell) { SystemActions.openNotificationAccess(context) }
                }
            }
        }
        return
    }
    Card(glass = env.glass, padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(Ink.Raised).tap { Media.openApp(context) },
                contentAlignment = Alignment.Center,
            ) {
                val art = remember(media.art) { media.art?.asImageBitmap() }
                if (art != null) Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else LineIcon(Glyph.music, size = 22.dp, color = Ink.Muted)
            }
            Column(Modifier.weight(1f).tap { Media.openApp(context) }) {
                Text(media.title, style = Type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (media.artist.isNotBlank()) Text(media.artist, style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MediaButton(Glyph.prev, "Previous") { Media.previous() }
            MediaButton(if (media.playing) Glyph.pause else Glyph.play, if (media.playing) "Pause" else "Play", big = true) { Media.playPause() }
            MediaButton(Glyph.next, "Next") { Media.next() }
        }
    }
}

@Composable
private fun MediaButton(icon: String, label: String, big: Boolean = false, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Box(
        Modifier.size(if (big) 44.dp else 36.dp).clip(CircleShape)
            .background(if (big) accent else Color.Transparent)
            .tap(label = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { LineIcon(icon, size = if (big) 18.dp else 16.dp, color = if (big) Ink.Black else Ink.Text2) }
}

/* -------------------------------------------------------------- Calendar -------------------------------------------------------------- */

@Composable
private fun CalendarBlock(env: HomeEnv, actions: Actions) {
    val context = LocalContext.current
    val allowed = Providers.hasCalendar(context)
    val events by produceState<List<EventHit>>(emptyList(), allowed, env.now.hour, env.now.minute / 5) {
        value = if (allowed) withContext(Dispatchers.IO) { Providers.upcoming(context, days = 7, limit = 4) } else emptyList()
    }
    Card(glass = env.glass, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("COMING UP", style = Type.label, modifier = Modifier.weight(1f))
            LineIcon(Glyph.calendar, size = 16.dp, color = Ink.Muted)
        }
        Spacer(Modifier.height(10.dp))
        when {
            !allowed -> Text("Allow calendar access in Settings › Search to see your next events here.", style = Type.small)
            events.isEmpty() -> Text("Nothing in the next 7 days.", style = Type.small)
            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                events.forEach { e ->
                    Row(Modifier.fillMaxWidth().tap { actions.open(Providers.eventIntent(e)) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.width(3.dp).height(30.dp).clip(CircleShape).background(LocalAccent.current))
                        Column(Modifier.weight(1f)) {
                            Text(e.title, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Providers.whenText(e) + if (e.location.isNotBlank()) " · ${e.location}" else "", style = Type.tiny,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/* -------------------------------------------------------------- Frequent -------------------------------------------------------------- */

fun frequentApps(env: HomeEnv, count: Int): List<AppEntry> {
    val skip = env.data.pinnedOf(env.mode).toSet()
    return env.data.usage.entries
        .asSequence()
        .filter { it.key !in env.data.hidden && it.key !in skip }
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { env.data.lastUsed[it.key] ?: 0L })
        .mapNotNull { env.apps[it.key] }
        .take(count)
        .toList()
}

@Composable
private fun FrequentBlock(block: Block, env: HomeEnv, ui: UiState, actions: Actions) {
    val perRow = if (block.size == BlockSize.HALF) 2 else 5
    val apps = frequentApps(env, perRow)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (block.title.isNotBlank()) SectionLabel(block.title)
        if (apps.isEmpty()) {
            Text("The apps you open most will gather here.", style = Type.small.copy(color = if (env.glass) Ink.Text2 else Ink.Muted),
                modifier = Modifier.padding(start = 4.dp))
        } else {
            Row(Modifier.fillMaxWidth()) {
                apps.forEach { app ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        AppIcon(
                            app, env.label(app), 56.dp, env.settings.iconStyle,
                            showLabel = env.settings.showLabels,
                            dot = env.settings.notificationDots && app.pkg in env.dots,
                            labelColor = if (env.glass) Ink.Text else Ink.Text2,
                            onLongClick = { ui.sheet = Sheet.AppMenu(app.key) },
                        ) { bounds -> actions.launch(app, bounds) }
                    }
                }
                repeat(perRow - apps.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Warm red for a signal that needs you, readable on glass and on black. */
private val SignalAlert = Color(0xFFFF8A7A)

/**
 * "Your apps": live values your own apps share (car, readiness, mug), each a small glass chip with
 * a ring around the app's icon. Tap a chip to open the app; tap its button (like Lock) to act.
 * Shows nothing until one of your apps shares a signal.
 */
@Composable
private fun SignalsBlock(env: HomeEnv, actions: Actions) {
    val context = LocalContext.current
    if (env.signals.isEmpty()) {
        if (env.editing) {
            Card(glass = env.glass, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LineIcon(Glyph.bolt, size = 20.dp, color = Ink.Muted)
                    Column(Modifier.weight(1f)) {
                        Text("Your apps", style = Type.body)
                        Text(
                            if (dev.bags156.launcher.system.anySignalAppInstalled(context.packageManager))
                                "Your car, readiness and mug show here once those apps update"
                            else "Shows your car, readiness and mug from Hyundai Lock, Oura Ring and Ember Mug",
                            style = Type.tiny,
                        )
                    }
                }
            }
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .semantics { contentDescription = "Your apps" },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        env.signals.forEach { signal -> SignalChip(signal, env, actions) }
    }
}

@Composable
private fun SignalChip(signal: dev.bags156.launcher.data.Signal, env: HomeEnv, actions: Actions) {
    val accent = LocalAccent.current
    val app = remember(env.apps, signal.pkg) {
        env.apps.values.firstOrNull { it.pkg == signal.pkg && it.profile == dev.bags156.launcher.data.Profile.PERSONAL }
            ?: env.apps.values.firstOrNull { it.pkg == signal.pkg }
    }
    val attention = signal.state == dev.bags156.launcher.data.SignalState.ATTENTION
    val pending = signal.key in env.signalsPending
    val busy = pending || signal.state == dev.bags156.launcher.data.SignalState.BUSY
    val tint = when {
        attention -> SignalAlert
        signal.state == dev.bags156.launcher.data.SignalState.IDLE -> Ink.Faint
        else -> accent
    }
    val open: () -> Unit = { if (app != null && !env.editing) actions.launch(app) }
    Row(
        Modifier
            .clip(RoundedCornerShape(22.dp))
            .then(if (env.glass) Modifier.glass(RoundedCornerShape(22.dp), weight = 1.2f) else Modifier.background(Ink.Raised))
            .semantics { contentDescription = "${signal.title}, ${signal.value}" }
            .tap(label = signal.title, onClick = open)
            .padding(start = 8.dp, end = if (signal.action != null) 8.dp else 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SignalRing(signal.progress, tint, busy, attention) {
            if (app != null) AppIcon(app, env.label(app), 20.dp, env.settings.iconStyle, showLabel = false) { _ -> open() }
            else Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
        }
        Column {
            Text(signal.title, style = Type.tiny.copy(color = if (env.glass) Ink.Text2 else Ink.Muted), maxLines = 1)
            Text(
                signal.value,
                style = Type.body.copy(color = if (attention) SignalAlert else Ink.Text, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            signal.detail?.let {
                Text(it, style = Type.tiny.copy(color = if (env.glass) Ink.Text2 else Ink.Faint), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val action = signal.action
        if (action != null) {
            Box(
                Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(if (pending) Ink.Line2 else if (attention) SignalAlert else accent)
                    .semantics { contentDescription = "$action ${signal.title}" }
                    .then(
                        if (pending || env.editing) Modifier
                        else Modifier.tap(label = action) {
                            actions.app.signals.act(signal) { ok, message ->
                                if (!ok || message != null) actions.ui.toast(message ?: "$action didn't go through")
                            }
                        }
                    )
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (pending) "…" else action, style = Type.small.copy(color = Ink.Black, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/** While arranging: the Your apps block stands in for the rings it puts beside the clock. */
@Composable
private fun SignalsBesideNote(env: HomeEnv) {
    val context = LocalContext.current
    Card(glass = env.glass, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LineIcon(Glyph.bolt, size = 20.dp, color = Ink.Muted)
            Column(Modifier.weight(1f)) {
                Text("Your apps", style = Type.body)
                Text(
                    when {
                        env.signals.isNotEmpty() -> "Beside the clock. Its settings can show them as cards here instead."
                        dev.bags156.launcher.system.anySignalAppInstalled(context.packageManager) ->
                            "Your car, readiness and mug show beside the clock once those apps update"
                        else -> "Shows your car, readiness and mug beside the clock, from Hyundai Lock, Oura Ring and Ember Mug"
                    },
                    style = Type.tiny,
                )
            }
        }
    }
}

/**
 * Your apps beside the clock: one ring per app in a column, or a row when the clock hands down a
 * minimum width (no room beside the time). Each ring is centred in the column, so they line up.
 */
@Composable
private fun SignalRings(env: HomeEnv, actions: Actions) {
    Layout(
        content = { env.signals.forEach { androidx.compose.runtime.key(it.key) { SignalDial(it, env, actions) } } },
        modifier = Modifier.semantics { contentDescription = "Your apps" },
    ) { measurables, constraints ->
        val inRow = constraints.minWidth > 0
        val width = constraints.maxWidth
        val placeables = measurables.map { it.measure(Constraints(maxWidth = width)) }
        val positions = ArrayList<IntOffset>(placeables.size)
        var height = 0
        if (inRow) {
            val gapX = 18.dp.roundToPx()
            val gapY = 12.dp.roundToPx()
            var x = 0
            var y = 0
            var rowHeight = 0
            placeables.forEach { p ->
                if (x > 0 && x + p.width > width) { x = 0; y += rowHeight + gapY; rowHeight = 0 }
                positions += IntOffset(x, y)
                x += p.width + gapX
                rowHeight = maxOf(rowHeight, p.height)
            }
            height = y + rowHeight
        } else {
            val gap = 12.dp.roundToPx()
            placeables.forEachIndexed { i, p ->
                if (i > 0) height += gap
                positions += IntOffset((width - p.width) / 2, height)
                height += p.height
            }
        }
        layout(width, height) { placeables.forEachIndexed { i, p -> p.place(positions[i]) } }
    }
}

/** One app beside the clock: its icon in a frosted disc ringed by its progress, the value under it, and its button (like Lock) when it has one. */
@Composable
private fun SignalDial(signal: dev.bags156.launcher.data.Signal, env: HomeEnv, actions: Actions) {
    val accent = LocalAccent.current
    val app = remember(env.apps, signal.pkg) {
        env.apps.values.firstOrNull { it.pkg == signal.pkg && it.profile == dev.bags156.launcher.data.Profile.PERSONAL }
            ?: env.apps.values.firstOrNull { it.pkg == signal.pkg }
    }
    val attention = signal.state == dev.bags156.launcher.data.SignalState.ATTENTION
    val pending = signal.key in env.signalsPending
    val busy = pending || signal.state == dev.bags156.launcher.data.SignalState.BUSY
    val tint = when {
        attention -> SignalAlert
        signal.state == dev.bags156.launcher.data.SignalState.IDLE -> Ink.Faint
        else -> accent
    }
    val open: () -> Unit = { if (app != null && !env.editing) actions.launch(app) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .semantics { contentDescription = "${signal.title}, ${signal.value}" }
                .tap(label = signal.title, onClick = open)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SignalRing(
                signal.progress, tint, busy, attention, diameter = 46.dp,
                modifier = Modifier.clip(CircleShape)
                    .then(if (env.glass) Modifier.glass(CircleShape, weight = 1.2f) else Modifier.background(Ink.Raised)),
            ) {
                if (app != null) AppIcon(app, env.label(app), 24.dp, env.settings.iconStyle, showLabel = false) { _ -> open() }
                else Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
            }
            Spacer(Modifier.height(5.dp))
            Text(
                signal.value,
                style = Type.small.copy(color = if (attention) SignalAlert else Ink.Text, fontWeight = FontWeight.Medium).onPhoto(env.glass),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val action = signal.action
        if (action != null) {
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (pending) Ink.Line2 else if (attention) SignalAlert else accent)
                    .semantics { contentDescription = "$action ${signal.title}" }
                    .then(
                        if (pending || env.editing) Modifier
                        else Modifier.tap(label = action) {
                            actions.app.signals.act(signal) { ok, message ->
                                if (!ok || message != null) actions.ui.toast(message ?: "$action didn't go through")
                            }
                        }
                    )
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (pending) "…" else action, style = Type.tiny.copy(color = Ink.Black, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/** A thin ring around the icon: filled to [progress], spinning while busy, a soft halo when it needs you. */
@Composable
private fun SignalRing(
    progress: Float?,
    tint: Color,
    busy: Boolean,
    attention: Boolean,
    diameter: Dp = 36.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val spin = if (busy) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "signal-busy")
        t.animateFloat(
            0f, 360f,
            androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1_100, easing = androidx.compose.animation.core.LinearEasing)),
            label = "signal-spin",
        ).value
    } else 0f
    Box(Modifier.size(diameter).then(modifier), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val stroke = (diameter * 0.07f).toPx()
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            if (attention) drawCircle(tint.copy(alpha = 0.16f))
            drawArc(Color.White.copy(alpha = 0.12f), 0f, 360f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            when {
                busy -> drawArc(tint, spin - 90f, 90f, false, topLeft, arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                progress != null -> drawArc(tint, -90f, 360f * progress, false, topLeft, arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                attention -> drawArc(tint, 0f, 360f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            }
        }
        content()
    }
}
