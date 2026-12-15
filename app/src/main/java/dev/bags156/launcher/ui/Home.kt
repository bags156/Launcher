package dev.bags156.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.bags156.launcher.data.ActionKind
import dev.bags156.launcher.data.BackgroundKind
import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.BlockSize
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.Gesture
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.system.Backgrounds
import dev.bags156.launcher.system.Bluetooth
import dev.bags156.launcher.system.Media
import dev.bags156.launcher.system.NotificationWatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CancellationException
import kotlin.math.abs

/** The whole launcher: home, drawer, pages and sheets, layered. */
@Composable
fun LauncherRoot(actions: Actions, ui: UiState) {
    val app = actions.app
    val data by app.store.state.collectAsState()
    val apps by app.apps.apps.collectAsState()
    val shortcuts by app.apps.shortcuts.collectAsState()
    val dots by NotificationWatcher.dots.collectAsState()
    val media by Media.now.collectAsState()
    val bt by Bluetooth.connected.collectAsState()
    val now by rememberNow()
    val battery by rememberBattery()

    val mode = remember(data, now, bt) { ModeResolver.resolve(data, now, bt) }
    val background = data.backgroundOf(mode)
    val context = LocalContext.current
    val photo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, background.kind, background.photo) {
        value = if (background.kind == BackgroundKind.PHOTO) withContext(Dispatchers.IO) {
            Backgrounds.load(context, background.photo)?.asImageBitmap()
        } else null
    }
    val accent = Color(data.settings.accent.toInt())

    LauncherTheme(accent) {
        val glass = background.kind != BackgroundKind.BLACK
        val appMap = remember(apps) { apps.associateBy { it.key } }
        val smart = rememberSmart(now, media, battery, data.settings.searchCalendar && dev.bags156.launcher.search.Providers.hasCalendar(context))
        val env = HomeEnv(data, mode, appMap, now, smart, media, dots, glass, ui.editing)

        BoxWithConstraints(Modifier.fillMaxSize().background(if (background.kind == BackgroundKind.WALLPAPER) Color.Transparent else Ink.Black)) {
            val density = LocalDensity.current
            val distance = with(density) { (maxHeight * 0.42f).toPx() }
            val drawer = remember { Animatable(0f) }
            val scope = rememberCoroutineScope()
            val p = drawer.value

            fun openDrawer() = scope.launch { drawer.animateTo(1f, Motion.spatial()) }
            fun closeDrawer() = scope.launch {
                drawer.animateTo(0f, Motion.spatial())
                ui.query = ""
                ui.filter = dev.bags156.launcher.search.SearchFilter.ALL
                ui.showAllApps = false
            }

            LaunchedEffect(ui.drawerRequested) { if (ui.drawerRequested > 0) openDrawer() }
            LaunchedEffect(ui.closeRequested) { if (ui.closeRequested > 0) closeDrawer() }

            // Background: your photo, dimmed, blurring as the drawer comes up.
            val bmp = photo
            if (background.kind == BackgroundKind.PHOTO && bmp != null) {
                Image(
                    bmp, null, contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = 1f + 0.04f * p; scaleY = 1f + 0.04f * p }
                        .blur((background.blur * 1.6f * p).dp),
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = background.dim / 100f)))
            }
            if (glass) Box(Modifier.fillMaxSize().graphicsLayer { alpha = p }.background(Color.Black.copy(alpha = 0.55f)))

            // Home
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = 1f - 0.06f * p
                        scaleX = s; scaleY = s
                        alpha = (1f - p * 1.4f).coerceIn(0f, 1f)
                    }
                    .blur((18f * p).dp)
            ) {
                HomeScreen(env, ui, actions, drawer, distance, onOpen = { openDrawer() }, onClose = { closeDrawer() })
            }

            // Drawer
            if (p > 0.001f) {
                val openDir = if (data.settings.gestures[Gesture.SWIPE_DOWN]?.kind == ActionKind.DRAWER &&
                    data.settings.gestures[Gesture.SWIPE_UP]?.kind != ActionKind.DRAWER) -1f else 1f
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = (p * 1.3f).coerceIn(0f, 1f)
                            translationY = (1f - p) * 90.dp.toPx() * openDir
                        }
                        // Taps on empty parts of the drawer stay in the drawer.
                        .pointerInput(Unit) { detectTapGestures { } }
                ) {
                    Drawer(drawer, distance, data, mode, apps, shortcuts, dots, ui, actions, onClose = { closeDrawer() })
                }
                PredictiveBackHandler(enabled = p > 0.5f && ui.sheet == null && ui.page == Page.HOME) { events ->
                    try {
                        events.collect { e -> drawer.snapTo(1f - e.progress * 0.35f) }
                        closeDrawer()
                    } catch (e: CancellationException) {
                        drawer.animateTo(1f, Motion.spatial())
                        throw e
                    }
                }
            }

            BackHandler(enabled = ui.editing && ui.page == Page.HOME && ui.sheet == null) { ui.editing = false }

            // Pages slide in from the side, over everything.
            AnimatedContent(
                targetState = ui.page,
                transitionSpec = {
                    if (targetState == Page.HOME) {
                        (fadeIn(Motion.effects())).togetherWith(slideOutHorizontally(Motion.spatial()) { it / 3 } + fadeOut(Motion.effects()))
                    } else {
                        (slideInHorizontally(Motion.spatial()) { it / 3 } + fadeIn(Motion.effects())).togetherWith(fadeOut(Motion.effects()))
                    }
                },
                label = "pages",
            ) { page ->
                if (page != Page.HOME) {
                    Box(Modifier.fillMaxSize().background(Ink.Black)) {
                        Pages(page, data, mode, apps, ui, actions)
                    }
                }
            }

            Sheets(data, mode, apps, ui, actions)
            Toast(ui.message) { ui.message = null }
        }
    }
}

/** The home screen: header, blocks, dock. Owns the swipe gestures and edit mode. */
@Composable
private fun HomeScreen(
    env: HomeEnv,
    ui: UiState,
    actions: Actions,
    drawer: Animatable<Float, AnimationVector1D>,
    distance: Float,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    val data = env.data
    val mode = env.mode
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val pullThreshold = with(density) { 72.dp.toPx() }
    val gestures = data.settings.gestures
    val upOpens = gestures[Gesture.SWIPE_UP]?.kind.let { it == ActionKind.DRAWER || it == ActionKind.SEARCH }
    val downOpens = !upOpens && gestures[Gesture.SWIPE_DOWN]?.kind.let { it == ActionKind.DRAWER || it == ActionKind.SEARCH }

    var pull by remember { mutableStateOf(0f) }
    var fired by remember { mutableStateOf(false) }

    val connection = remember(upOpens, downOpens, distance, ui.editing, data.settings.gestures) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (ui.editing || source != NestedScrollSource.UserInput) return Offset.Zero
                val p = drawer.value
                if (p > 0f) {
                    // Dragging back toward closed while the drawer is part-way open.
                    val delta = if (upOpens) -available.y else available.y
                    val next = (p + delta / distance).coerceIn(0f, 1f)
                    scope.launch { drawer.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (ui.editing || source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                val opening = (upOpens && available.y < 0) || (downOpens && available.y > 0)
                if (opening) {
                    val next = (drawer.value + abs(available.y) / distance).coerceIn(0f, 1f)
                    scope.launch { drawer.snapTo(next) }
                    return Offset(0f, available.y)
                }
                // The other direction triggers its own gesture once it passes a threshold.
                pull += available.y
                if (!fired && abs(pull) > pullThreshold) {
                    fired = true
                    Haptics.threshold(view)
                    actions.gesture(if (pull > 0) Gesture.SWIPE_DOWN else Gesture.SWIPE_UP, data)
                }
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pull = 0f
                fired = false
                val p = drawer.value
                if (p > 0f && p < 1f) {
                    val towardOpen = if (upOpens) -available.y else available.y
                    val open = if (abs(available.y) > 900f) towardOpen > 0 else p > 0.3f
                    if (open) {
                        Haptics.confirm(view)
                        drawer.animateTo(1f, Motion.spatial(), initialVelocity = towardOpen / distance)
                    } else onClose()
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    // Edit-mode dragging state.
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    var dragId by remember { mutableStateOf<String?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var grab by remember { mutableStateOf(Offset.Zero) }
    var lastSwap by remember { mutableLongStateOf(0L) }

    fun reorder(id: String, at: Offset) {
        val now = System.currentTimeMillis()
        if (now - lastSwap < 220) return
        val target = bounds.entries.firstOrNull { it.key != id && it.value.contains(at) }?.key ?: return
        lastSwap = now
        Haptics.tick(view)
        actions.store.updateMode(mode.id) { m ->
            val list = m.blocks.toMutableList()
            val from = list.indexOfFirst { it.id == id }
            val to = list.indexOfFirst { it.id == target }
            if (from < 0 || to < 0) m else {
                val b = list.removeAt(from)
                list.add(to, b)
                m.copy(blocks = list)
            }
        }
    }

    // Dragging on the dock or the header always moves the drawer, even when the blocks can scroll.
    val dragOpen = Modifier.pointerInput(upOpens, downOpens, distance, ui.editing) {
        if (ui.editing || (!upOpens && !downOpens)) return@pointerInput
        detectVerticalDragGestures(
            onDragEnd = {
                val p = drawer.value
                if (p > 0f && p < 1f) {
                    if (p > 0.3f) { Haptics.confirm(view); scope.launch { drawer.animateTo(1f, Motion.spatial()) } } else onClose()
                }
            },
            onDragCancel = { if (drawer.value < 1f) onClose() },
        ) { change, dy ->
            val delta = if (upOpens) -dy else dy
            if (delta > 0 || drawer.value > 0f) {
                change.consume()
                scope.launch { drawer.snapTo((drawer.value + delta / distance).coerceIn(0f, 1f)) }
            }
        }
    }

    val showBar = data.settings.showStatusBar
    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(ui.editing, data.settings.gestures) {
                detectTapGestures(
                    onDoubleTap = { if (!ui.editing) actions.gesture(Gesture.DOUBLE_TAP, data) },
                    onLongPress = {
                        if (!ui.editing) {
                            Haptics.press(view)
                            ui.editing = true
                        }
                    },
                    onTap = { if (ui.editing) ui.editing = false },
                )
            }
            .pointerInput(ui.editing, data.settings.gestures) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (!ui.editing && abs(total) > 120f) {
                            Haptics.threshold(view)
                            actions.gesture(if (total > 0) Gesture.SWIPE_RIGHT else Gesture.SWIPE_LEFT, data)
                        }
                    },
                ) { _, amount -> total += amount }
            }
            .then(if (showBar) Modifier.statusBarsPadding() else Modifier.padding(top = 28.dp))
            .navigationBarsPadding()
    ) {
        Box(dragOpen) { Header(env, ui) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(connection)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 14.dp, bottom = 24.dp)
            ) {
                // A new mode's blocks rise in gently.
                val appear = remember(mode.id) { Animatable(0f) }
                LaunchedEffect(mode.id) { appear.animateTo(1f, Motion.spatialSlow()) }
                Box(Modifier.graphicsLayer { alpha = appear.value; translationY = (1f - appear.value) * 24.dp.toPx() }) {
                    BlockFlow(mode.blocks.map { it.size }, gap = 14.dp, modifier = Modifier.fillMaxWidth()) {
                        mode.blocks.forEach { block ->
                            androidx.compose.runtime.key(block.id) {
                                val dragging = dragId == block.id
                                Box(
                                    Modifier
                                        .onGloballyPositioned { bounds[block.id] = it.boundsInRoot() }
                                        .animatePlacement(enabled = !dragging)
                                        .zIndex(if (dragging) 2f else 0f)
                                        .graphicsLayer {
                                            if (dragging) {
                                                val r = bounds[block.id]
                                                if (r != null) {
                                                    translationX = pointer.x - grab.x - r.left
                                                    translationY = pointer.y - grab.y - r.top
                                                }
                                                scaleX = 1.03f; scaleY = 1.03f
                                                alpha = 0.92f
                                            }
                                        }
                                        .pointerInput(block.id, ui.editing) {
                                            if (!ui.editing) return@pointerInput
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { local ->
                                                    val r = bounds[block.id]
                                                    if (r != null) {
                                                        Haptics.press(view)
                                                        dragId = block.id
                                                        grab = local
                                                        pointer = r.topLeft + local
                                                    }
                                                },
                                                onDragEnd = { dragId = null },
                                                onDragCancel = { dragId = null },
                                            ) { change, amount ->
                                                change.consume()
                                                pointer += amount
                                                reorder(block.id, pointer)
                                            }
                                        }
                                ) {
                                    EditFrame(block, mode, ui, actions) { BlockView(block, env, ui, actions) }
                                }
                            }
                        }
                    }
                }
                if (mode.blocks.isEmpty()) {
                    Spacer(Modifier.height(40.dp))
                    EmptySlot("Long-press to add blocks", Glyph.plus, env) { ui.editing = true; ui.sheet = Sheet.AddBlock }
                }
            }
        }
        AnimatedVisibility(
            visible = ui.editing,
            enter = slideInVertically(Motion.spatial()) { it } + fadeIn(Motion.effects()),
            exit = slideOutVertically(Motion.spatial()) { it } + fadeOut(Motion.effects()),
        ) { EditBar(ui) }
        AnimatedVisibility(visible = !ui.editing, enter = fadeIn(Motion.effects()), exit = fadeOut(Motion.effects()), modifier = dragOpen) {
            Dock(env, ui, actions)
        }
    }
}

@Composable
private fun Header(env: HomeEnv, ui: UiState) {
    val accent = LocalAccent.current
    val enabledModes = env.data.modes.count { it.enabled }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp).heightIn(min = 38.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(targetState = ui.editing, label = "header") { editing ->
            if (editing) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("EDITING", style = Type.label)
                        Text(env.mode.name, style = Type.title.copy(fontSize = 22.sp))
                    }
                    PrimaryButton("Done", Modifier.height(40.dp)) { ui.editing = false }
                }
            } else if (enabledModes > 1 || env.data.manualMode.isNotEmpty()) {
                Row(
                    Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(if (env.glass) Ink.Glass else Ink.Surface)
                        .border(1.dp, if (env.data.manualMode.isNotEmpty()) accent.dim() else Ink.Line2, RoundedCornerShape(17.dp))
                        .tap(label = "Modes") { ui.sheet = Sheet.ModeMenu }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    LineIcon(Glyph.mode(env.mode.icon), size = 15.dp, color = accent, stroke = 1.8f)
                    Text(env.mode.name, style = Type.small.copy(color = Ink.Text2))
                    LineIcon(Glyph.chevronDown, size = 13.dp, color = Ink.Muted, stroke = 2f)
                }
            } else Spacer(Modifier.height(34.dp))
        }
    }
}

/** Around each block in edit mode: a dashed outline, remove, resize, and settings. */
@Composable
private fun EditFrame(block: Block, mode: Mode, ui: UiState, actions: Actions, content: @Composable () -> Unit) {
    val accent = LocalAccent.current
    val editing = ui.editing
    val configurable = block.type in setOf(BlockType.APPS, BlockType.NOTE, BlockType.WIDGET, BlockType.CLOCK, BlockType.FREQUENT)
    val canHalf = block.type !in setOf(BlockType.CLOCK, BlockType.MEDIA, BlockType.CALENDAR)
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (editing) Modifier.dashed(accent.dim(0.6f)).padding(8.dp) else Modifier)
    ) {
        content()
        if (editing) {
            Row(
                Modifier.align(Alignment.TopEnd).offset(x = 14.dp, y = (-14).dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (configurable) RoundTool(Glyph.gear, "Block settings") { ui.sheet = Sheet.BlockSettings(block.id) }
                RoundTool(Glyph.close, "Remove block") {
                    if (block.type == BlockType.WIDGET && block.widgetId >= 0) {
                        runCatching { actions.app.widgetHost.deleteAppWidgetId(block.widgetId) }
                    }
                    actions.store.updateMode(mode.id) { m -> m.copy(blocks = m.blocks.filterNot { it.id == block.id }) }
                }
            }
            if (canHalf) {
                Box(Modifier.align(Alignment.BottomEnd).offset(x = 14.dp, y = 14.dp)) {
                    RoundTool(Glyph.resize, if (block.size == BlockSize.HALF) "Make full width" else "Make half width") {
                        actions.store.updateBlock(mode.id, block.id) {
                            it.copy(size = if (it.size == BlockSize.HALF) BlockSize.FULL else BlockSize.HALF)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundTool(icon: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(Color(0xFF1C1C1C))
            .border(1.dp, Ink.Line3, CircleShape)
            .tap(label = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { LineIcon(icon, size = 13.dp, color = Ink.Text, stroke = 2.2f) }
}

@Composable
private fun EditBar(ui: UiState) {
    val accent = LocalAccent.current
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .height(74.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.Line2, RoundedCornerShape(26.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            Triple(Glyph.plus, "Add block") { ui.sheet = Sheet.AddBlock },
            Triple(Glyph.palette, "Look") { ui.page = Page.LOOK },
            Triple(Glyph.hand, "Gestures") { ui.page = Page.GESTURES },
            Triple(Glyph.moon, "Modes") { ui.page = Page.MODES },
            Triple(Glyph.sliders, "Settings") { ui.page = Page.SETTINGS },
        ).forEachIndexed { i, (icon, label, onClick) ->
            Column(
                Modifier.weight(1f).tap(label = label, onClick = onClick),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LineIcon(icon, size = 20.dp, color = if (i == 0) accent else Ink.Text2)
                Text(label, style = Type.tiny.copy(color = Ink.Text2))
            }
        }
    }
}

@Composable
private fun Dock(env: HomeEnv, ui: UiState, actions: Actions) {
    val apps = env.mode.dock.mapNotNull { env.apps[it] }.take(5)
    if (apps.isEmpty()) {
        Spacer(Modifier.height(20.dp))
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 6.dp, bottom = 18.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        apps.forEach { app ->
            AppIcon(
                app, env.label(app), 56.dp, env.settings.iconStyle,
                showLabel = false,
                dot = env.settings.notificationDots && app.pkg in env.dots,
                onLongClick = { ui.sheet = Sheet.AppMenu(app.key, inDock = true) },
            ) { bounds -> actions.launch(app, bounds) }
        }
    }
}
