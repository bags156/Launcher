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
import androidx.compose.foundation.layout.fillMaxHeight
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
        BlockType.SIGNALS -> SignalsBlock(env, actions)
    }
}

@Composable
private fun ClockBlock(block: Block, env: HomeEnv, ui: UiState, actions: Actions) {
    // Tap the time for your alarms, the date for your calendar (both changeable in Gestures).
    // While arranging, taps belong to edit mode instead.
    fun Modifier.gesture(g: Gesture, label: String) =
        if (env.editing || env.settings.gestures[g]?.kind in setOf(null, ActionKind.NONE)) this
        else this.tap(label = label) { actions.gesture(g, env.data) }
    Column(Modifier.fillMaxWidth().padding(start = 6.dp, top = 2.dp, bottom = 2.dp)) {
        if (block.showGreeting) {
            Text(greeting(env.now, env.settings.name), style = Type.body.copy(color = if (env.glass) Ink.Text2 else Ink.Muted))
            Spacer(Modifier.height(2.dp))
        }
        Box(Modifier.gesture(Gesture.CLOCK_TAP, "Open alarms")) { ClockFace(env.settings.clockStyle, env.now) }
        if (env.settings.clockStyle == ClockStyle.GLASS) {
            // The glass clock gets the date written out under it, in the same voice.
            Spacer(Modifier.height(8.dp))
            Column(Modifier.gesture(Gesture.DATE_TAP, "Open calendar")) {
                Text(longDate(env.now), style = Type.dateline.onPhoto(env.glass), modifier = Modifier.padding(start = 2.dp))
                if (block.showSmartLine) {
                    Spacer(Modifier.height(4.dp))
                    SmartLine(env.now, env.smart, if (env.glass) Ink.Text2 else Ink.Muted, showDate = false)
                }
            }
        } else if (block.showSmartLine) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.gesture(Gesture.DATE_TAP, "Open calendar")) { SmartLine(env.now, env.smart, if (env.glass) Ink.Text2 else Ink.Muted) }
        }
    }
}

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
                            if (NotificationWatcher.isAllowed(context)) "Shows up while music or a podcast plays, and for 5 minutes after you pause"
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
    // As frosted as the Your apps strip, so the artist stays readable over a bright sky.
    // A tap anywhere but the buttons opens the player.
    Card(glass = env.glass, padding = 12.dp, weight = 1.5f,
        modifier = Modifier.fillMaxWidth().tap(label = "Open player") { Media.openApp(context) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(Ink.Raised),
                contentAlignment = Alignment.Center,
            ) {
                val art = remember(media.art) { media.art?.asImageBitmap() }
                if (art != null) Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else LineIcon(Glyph.music, size = 22.dp, color = Ink.Muted)
            }
            Column(Modifier.weight(1f)) {
                Text(media.title, style = Type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (media.artist.isNotBlank()) Text(media.artist, style = Type.small.copy(color = Ink.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
 * "Your apps": live values your own apps share (readiness, sleep, activity and steps from Oura, the
 * car, the mug), in one slim frosted strip under the clock: each value over a few words, like
 * "84 / Readiness" or "Locked / 4h ago". Up to six in a line. A value turns red only when it needs
 * you, and its button (like Lock) takes the place of its words. Tap a value to open its app. Shows
 * nothing until one of your apps shares a signal.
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
                                "Your readiness, sleep, activity, steps, car and mug show here once those apps update"
                            else "Shows Oura Ring's scores and steps, your car from Hyundai Lock and your mug from Ember Mug",
                            style = Type.tiny,
                        )
                    }
                }
            }
        }
        return
    }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(22.dp), weight = 1.5f)
            .semantics { contentDescription = "Your apps" }
            .padding(horizontal = 4.dp, vertical = 10.dp),
    ) {
        val total = maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var next = 0
            dev.bags156.launcher.data.Signals.stripLines(env.signals.size).forEach { count ->
                val line = env.signals.subList(next, next + count)
                next += count
                val avail = with(density) { (total - StripDivider * (count - 1)).toPx() }
                val pad = with(density) { 8.dp.toPx() }
                // Each cell is as wide as its own value or caption needs (a "65" needs less than
                // "Bentonville"); room to spare is shared out evenly, and if there's too little,
                // every cell gives some up and its text shrinks to fit.
                val widths = remember(line.map { Triple(it.value, it.caption ?: it.title, it.action) }, avail) {
                    val natural = line.map { s ->
                        val value = measurer.measure(s.value, stripStyle(s.value), maxLines = 1, softWrap = false).size.width.toFloat()
                        val under = s.action?.let { measurer.measure(it, Type.tiny.copy(fontWeight = FontWeight.Medium), maxLines = 1).size.width + pad * 3 }
                            ?: measurer.measure(s.caption ?: s.title, Type.tiny.copy(fontSize = 12.sp), maxLines = 1, softWrap = false).size.width.toFloat()
                        maxOf(value, under) + pad
                    }
                    val sum = natural.sum()
                    if (sum <= avail) natural.map { it + (avail - sum) / count } else natural.map { it * avail / sum }
                }
                // Captions share one size per line, the largest at which all of them fit.
                val captionSize = remember(widths, line.map { it.caption ?: it.title }) {
                    line.indices.filter { line[it].action == null }
                        .minOfOrNull { fitCaption(measurer, line[it].caption ?: line[it].title, widths[it] - pad) } ?: 12f
                }
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                    line.forEachIndexed { i, signal ->
                        if (i > 0) Box(Modifier.width(StripDivider).height(30.dp).background(Color.White.copy(alpha = 0.14f)))
                        androidx.compose.runtime.key(signal.key) {
                            val size = remember(signal.value, widths[i]) { fitStripValue(measurer, signal.value, widths[i] - pad) }
                            SignalCell(signal, env, actions, Modifier.weight(widths[i].coerceAtLeast(1f)), size, captionSize)
                        }
                    }
                }
            }
        }
    }
}

private val StripDivider = 1.dp

/** Numbers (and temperatures, steps, "—") in the date's typeface; a word like "Locked" smaller, in the body face. */
private fun stripStyle(value: String): androidx.compose.ui.text.TextStyle =
    if (value.all { it.isDigit() || it in ",.%°FC—- " }) androidx.compose.ui.text.TextStyle(
        fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, fontFeatureSettings = "tnum",
    ) else Type.body.copy(fontWeight = FontWeight.Medium, fontSize = 15.sp)

/** The size, from the value's own size down to 11 sp, at which it fits on one line in [width] px. */
private fun fitStripValue(measurer: androidx.compose.ui.text.TextMeasurer, value: String, width: Float): Float {
    val style = stripStyle(value)
    var size = style.fontSize.value
    while (size > 11f && measurer.measure(value, style.copy(fontSize = size.sp), maxLines = 1, softWrap = false).size.width > width) size -= 1f
    return size
}

/** The caption's size, 12 sp down to 10 sp, at which it fits in [width] px (beyond that it ends in "…"). */
private fun fitCaption(measurer: androidx.compose.ui.text.TextMeasurer, caption: String, width: Float): Float {
    var size = 12f
    while (size > 10f && measurer.measure(caption, Type.tiny.copy(fontSize = size.sp), maxLines = 1, softWrap = false).size.width > width) size -= 0.5f
    return size
}

@Composable
private fun SignalCell(
    signal: dev.bags156.launcher.data.Signal,
    env: HomeEnv,
    actions: Actions,
    modifier: Modifier,
    valueSize: Float,
    captionSize: Float,
) {
    val accent = LocalAccent.current
    val context = LocalContext.current
    val app = remember(env.apps, signal.pkg, signal.opens) {
        // A row may ask to open another app (the temperature opens your weather app).
        val widgets = if (signal.opens == null) emptyList() else runCatching {
            val awm = android.appwidget.AppWidgetManager.getInstance(context)
            env.data.modes.flatMap { it.blocks }
                .filter { it.type == dev.bags156.launcher.data.BlockType.WIDGET && it.widgetId >= 0 }
                .mapNotNull { awm.getAppWidgetInfo(it.widgetId)?.provider?.packageName }
        }.getOrDefault(emptyList())
        val personal = env.apps.values.filter { it.profile == dev.bags156.launcher.data.Profile.PERSONAL }
        val target = dev.bags156.launcher.data.Signals.opener(signal.opens, personal.map { it.pkg to it.label }, widgets) ?: signal.pkg
        personal.firstOrNull { it.pkg == target } ?: env.apps.values.firstOrNull { it.pkg == target }
            ?: env.apps.values.firstOrNull { it.pkg == signal.pkg }
    }
    val attention = signal.state == dev.bags156.launcher.data.SignalState.ATTENTION
    val pending = signal.key in env.signalsPending
    val open: () -> Unit = { if (app != null && !env.editing) actions.launch(app) }
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .semantics { contentDescription = "${signal.title}, ${signal.value}" }
            .tap(label = signal.title, onClick = open)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) {
            val style = stripStyle(signal.value)
            Text(
                signal.value,
                style = style.copy(
                    fontSize = valueSize.sp,
                    lineHeight = (valueSize * 1.15f).sp,
                    // Only a stand-in like "—" is softer, and only to the caption's grey: the old
                    // dim grey (idle values) vanished over bright skies.
                    color = when {
                        attention -> SignalAlert
                        dev.bags156.launcher.data.Signals.isPlaceholder(signal.value) -> Ink.Text2
                        else -> Ink.Text
                    },
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
        // Its words, or its button in their place: the strip stays the same height either way.
        Box(Modifier.height(22.dp), contentAlignment = Alignment.Center) {
            val action = signal.action
            if (action == null) {
                Text(
                    signal.caption ?: signal.title,
                    style = Type.tiny.copy(color = Ink.Text2, fontSize = captionSize.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Box(
                    Modifier
                        .height(22.dp)
                        .clip(RoundedCornerShape(11.dp))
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
}
