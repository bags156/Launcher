package dev.bags156.launcher.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.bags156.launcher.data.ActionKind
import dev.bags156.launcher.data.Background
import dev.bags156.launcher.data.BackgroundKind
import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.BlockSize
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.Gesture
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.system.Backgrounds
import dev.bags156.launcher.system.Bluetooth
import dev.bags156.launcher.system.Media
import dev.bags156.launcher.system.NotificationWatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CancellationException
import kotlin.math.abs

/** The whole launcher: background, home, drawer, pages and sheets, layered. */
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
    // The photo, plus a small frosted copy made once for every glass surface to share.
    val photos by produceState<Pair<ImageBitmap, ImageBitmap>?>(null, background.kind, background.photo) {
        value = if (background.kind == BackgroundKind.PHOTO) withContext(Dispatchers.IO) {
            Backgrounds.load(context, background.photo)?.let { it.asImageBitmap() to Backgrounds.frosted(it).asImageBitmap() }
        } else null
    }
    val accent = Color(data.settings.accent.toInt())

    LauncherTheme(accent) {
        val onPhoto = background.kind != BackgroundKind.BLACK
        val appMap = remember(apps) { apps.associateBy { it.key } }
        val smart = rememberSmart(now, media, battery, data.settings.searchCalendar && dev.bags156.launcher.search.Providers.hasCalendar(context))
        val env = HomeEnv(data, mode, appMap, now, smart, media, dots, onPhoto, ui.editing)

        BoxWithConstraints(Modifier.fillMaxSize().background(if (background.kind == BackgroundKind.WALLPAPER) Color.Transparent else Ink.Black)) {
            val density = LocalDensity.current
            val screenW = with(density) { maxWidth.toPx() }
            val screenH = with(density) { maxHeight.toPx() }
            val distance = screenH * 0.42f
            val scope = rememberCoroutineScope()
            val drawer = remember { DrawerProgress(scope) }
            val p = drawer.value
            val pair = photos
            val backdrop = if (background.kind == BackgroundKind.PHOTO && pair != null)
                remember(pair, screenW, screenH, background.dim) { Backdrop(pair.second, screenW, screenH, background.dim / 100f) } else null

            fun openDrawer() = drawer.animateTo(1f)
            fun closeDrawer() = drawer.animateTo(0f) {
                ui.query = ""
                ui.filter = dev.bags156.launcher.search.SearchFilter.ALL
                ui.showAllApps = false
            }

            LaunchedEffect(ui.drawerRequested) { if (ui.drawerRequested > 0) openDrawer() }
            LaunchedEffect(ui.closeRequested) { if (ui.closeRequested > 0) closeDrawer() }
            // The drawer is built quietly a moment after start, so the first swipe doesn't pay for it.
            var drawerBuilt by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(1200); drawerBuilt = true }

            CompositionLocalProvider(LocalBackdrop provides backdrop, LocalOnPhoto provides onPhoto) {
                // Background: your photo, dimmed. As the drawer rises, the frosted copy fades in over it.
                if (pair != null && background.kind == BackgroundKind.PHOTO) {
                    Image(pair.first, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = background.dim / 100f)))
                    if (p > 0.001f) {
                        Image(pair.second, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = p })
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = p }.background(Color.Black.copy(alpha = 0.40f)))
                    }
                } else if (p > 0.001f) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = p }.background(Color.Black.copy(alpha = if (onPhoto) 0.62f else 1f)))
                }

                // Home sinks back and fades as the drawer comes up.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = 1f - 0.07f * p
                            scaleX = s; scaleY = s
                            translationY = -p * 36.dp.toPx()
                            alpha = (1f - p * 1.6f).coerceIn(0f, 1f)
                        }
                ) {
                    HomeScreen(env, ui, actions, drawer, distance, onClose = { closeDrawer() })
                }

                // Drawer: rises like a sheet under your thumb. Kept built once made, so later opens are instant.
                if (drawerBuilt || p > 0.001f) {
                    val openDir = if (data.settings.gestures[Gesture.SWIPE_DOWN]?.kind == ActionKind.DRAWER &&
                        data.settings.gestures[Gesture.SWIPE_UP]?.kind != ActionKind.DRAWER) -1f else 1f
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (p <= 0.001f) {
                                    alpha = 0f
                                    translationY = screenH * 3f // out of reach of touches while closed
                                } else {
                                    alpha = ((p - 0.08f) / 0.55f).coerceIn(0f, 1f)
                                    translationY = (1f - p) * screenH * 0.22f * openDir
                                }
                            }
                            // Taps on empty parts of the drawer stay in the drawer.
                            .pointerInput(Unit) { detectTapGestures { } }
                    ) {
                        Drawer(drawer, distance, data, mode, apps, shortcuts, dots, ui, actions, onClose = { closeDrawer() })
                    }
                }
                PredictiveBackHandler(enabled = p > 0.5f && ui.sheet == null && ui.page == Page.HOME) { events ->
                    try {
                        events.collect { e -> drawer.snap(1f - e.progress * 0.35f) }
                        closeDrawer()
                    } catch (e: CancellationException) {
                        drawer.animateTo(1f)
                        throw e
                    }
                }

                BackHandler(enabled = ui.editing && ui.page == Page.HOME && ui.sheet == null) {
                    if (ui.selectedBlock != null) ui.selectedBlock = null else ui.editing = false
                }

                // Pages slide in from the side, over a frosted copy of your photo.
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
                            if (pair != null && background.kind == BackgroundKind.PHOTO) {
                                Image(pair.second, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.66f)))
                            }
                            Pages(page, data, mode, apps, ui, actions)
                        }
                    }
                }

                Sheets(data, mode, apps, ui, actions)
                Toast(ui.message) { ui.message = null }
            }
        }
    }
}

/** The home screen: header, blocks, dock. Owns the swipe gestures and edit mode. */
@Composable
private fun HomeScreen(
    env: HomeEnv,
    ui: UiState,
    actions: Actions,
    drawer: DrawerProgress,
    distance: Float,
    onClose: () -> Unit,
) {
    val data = env.data
    val mode = env.mode
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val pullThreshold = with(density) { 72.dp.toPx() }
    val gestures = data.settings.gestures
    val upOpens = gestures[Gesture.SWIPE_UP]?.kind.let { it == ActionKind.DRAWER || it == ActionKind.SEARCH }
    val downOpens = !upOpens && gestures[Gesture.SWIPE_DOWN]?.kind.let { it == ActionKind.DRAWER || it == ActionKind.SEARCH }
    val editing by rememberUpdatedState(ui.editing)

    var pull by remember { mutableStateOf(0f) }
    var fired by remember { mutableStateOf(false) }

    val connection = remember(upOpens, downOpens, distance, data.settings.gestures) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (editing || source != NestedScrollSource.UserInput) return Offset.Zero
                val p = drawer.value
                if (p > 0f) {
                    // Dragging back toward closed while the drawer is part-way open.
                    val delta = if (upOpens) -available.y else available.y
                    drawer.snap(p + delta / distance)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (editing || source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                val opening = (upOpens && available.y < 0) || (downOpens && available.y > 0)
                debugLog { "home post-scroll y=${available.y} opening=$opening p=${drawer.value}" }
                if (opening) {
                    drawer.dragBy(abs(available.y) / distance)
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
                debugLog { "home fling vy=${available.y} p=$p" }
                if (p > 0f && p < 1f) {
                    val towardOpen = if (upOpens) -available.y else available.y
                    val open = if (abs(available.y) > 900f) towardOpen > 0 else p > 0.3f
                    if (open) {
                        Haptics.confirm(view)
                        drawer.animateTo(1f, towardOpen / distance)
                    } else onClose()
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    // Edit-mode dragging state, all in root coordinates.
    val scroll = rememberScrollState()
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    var dragId by remember { mutableStateOf<String?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var grab by remember { mutableStateOf(Offset.Zero) }
    var lastSwap by remember { mutableLongStateOf(0L) }
    val edge = with(density) { 90.dp.toPx() }

    // Moves the dragged block once its middle crosses the middle of the block it's over, in the
    // direction it's travelling. Crossing back is needed to undo it, so blocks never flicker.
    fun reorder(id: String) {
        val now = System.currentTimeMillis()
        if (now - lastSwap < 120) return
        val slot = bounds[id] ?: return
        val center = Offset(pointer.x - grab.x + slot.width / 2f, pointer.y - grab.y + slot.height / 2f)
        val order = actions.store.data.modes.firstOrNull { it.id == mode.id }?.blocks?.map { it.id } ?: return
        val from = order.indexOf(id)
        if (from < 0) return
        // The block in the row under the dragged card's middle that's nearest sideways (a full-width
        // card passes between two half-width ones, so it can't require containing the point).
        val over = order.withIndex()
            .filter { (_, other) -> other != id && bounds[other]?.let { center.y in it.top..it.bottom } == true }
            .minByOrNull { (_, other) -> abs(bounds.getValue(other).center.x - center.x) } ?: return
        val r = bounds.getValue(over.value)
        val sameRow = abs(r.top - slot.top) < 2f
        val crossed = if (over.index > from) {
            if (sameRow) center.x > r.center.x else center.y > r.center.y
        } else {
            if (sameRow) center.x < r.center.x else center.y < r.center.y
        }
        if (!crossed) return
        val target = over.value
        debugLog { "reorder $id -> before/after $target" }
        lastSwap = now
        Haptics.tick(view)
        actions.store.updateMode(mode.id) { m ->
            val list = m.blocks.toMutableList()
            val f = list.indexOfFirst { it.id == id }
            val t = list.indexOfFirst { it.id == target }
            if (f < 0 || t < 0) m else {
                val b = list.removeAt(f)
                list.add(t, b)
                m.copy(blocks = list)
            }
        }
    }

    fun autoScroll(at: Offset) {
        if (viewport == Rect.Zero) return
        val step = when {
            at.y > viewport.bottom - edge -> 14f
            at.y < viewport.top + edge -> -14f
            else -> 0f
        }
        if (step != 0f) scope.launch { scroll.scrollBy(step) }
    }

    // Dragging on the dock or the header always moves the drawer, even when the blocks can scroll.
    val dragOpen = Modifier.pointerInput(upOpens, downOpens, distance) {
        if (!upOpens && !downOpens) return@pointerInput
        detectVerticalDragGestures(
            onDragEnd = {
                val p = drawer.value
                if (p > 0f && p < 1f) {
                    if (p > 0.3f) { Haptics.confirm(view); drawer.animateTo(1f) } else onClose()
                }
            },
            onDragCancel = { if (drawer.value < 1f) onClose() },
        ) { change, dy ->
            if (editing) return@detectVerticalDragGestures
            val delta = if (upOpens) -dy else dy
            if (delta > 0 || drawer.value > 0f) {
                change.consume()
                drawer.dragBy(delta / distance)
            }
        }
    }

    // Coming back from an app: the home screen settles into place.
    val settle = remember { Animatable(1f) }
    LaunchedEffect(ui.homeEntered) {
        if (ui.homeEntered > 0) {
            settle.snapTo(0f)
            settle.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 340f))
        }
    }

    // The one-time "glass over your photo" card, for anyone still on pure black.
    val scopeIo = rememberCoroutineScope()
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scopeIo.launch { if (!usePhoto(context, uri, actions)) ui.toast("Couldn't read that photo") }
    }
    val showHint = !data.settings.glassHint && data.backgroundOf(data.modes.first()).kind == BackgroundKind.BLACK && !ui.editing

    val editAmount by animateFloatAsState(if (ui.editing) 1f else 0f, Motion.spatial(), label = "edit")
    val accent = LocalAccent.current
    val showBar = data.settings.showStatusBar
    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val s = 0.94f + 0.06f * settle.value
                scaleX = s; scaleY = s
                alpha = 0.35f + 0.65f * settle.value
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { if (!editing) actions.gesture(Gesture.DOUBLE_TAP, data) },
                    onLongPress = {
                        if (!editing) {
                            Haptics.press(view)
                            ui.editing = true
                        }
                    },
                    onTap = {
                        if (editing) {
                            if (ui.selectedBlock != null) ui.selectedBlock = null else ui.editing = false
                        }
                    },
                )
            }
            .pointerInput(data.settings.gestures) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (!editing && abs(total) > 120f) {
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
        Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { viewport = it.boundsInRoot() }) {
            Column(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(connection)
                    .verticalScroll(scroll)
                    .padding(horizontal = 16.dp)
                    .padding(top = 18.dp, bottom = 24.dp)
            ) {
                if (showHint) {
                    GlassHint(
                        onChoose = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        onDismiss = { actions.store.updateSettings { it.copy(glassHint = true) } },
                    )
                    Spacer(Modifier.height(14.dp))
                }
                // A new mode's blocks rise in gently.
                val appear = remember(mode.id) { Animatable(0f) }
                LaunchedEffect(mode.id) { appear.animateTo(1f, Motion.spatialSlow()) }
                Box(Modifier.graphicsLayer { alpha = appear.value; translationY = (1f - appear.value) * 24.dp.toPx() }) {
                    BlockFlow(mode.blocks.map { it.size }, gap = 14.dp, modifier = Modifier.fillMaxWidth()) {
                        mode.blocks.forEach { block ->
                            androidx.compose.runtime.key(block.id) {
                                val dragging = dragId == block.id
                                val selected = ui.editing && ui.selectedBlock == block.id
                                Box(
                                    Modifier
                                        .onGloballyPositioned { bounds[block.id] = it.boundsInRoot() }
                                        .animatePlacement(enabled = !dragging)
                                        // One gesture: in edit mode a block drags as soon as you move it;
                                        // otherwise a long-press picks it up and you keep dragging.
                                        .pointerInput(block.id) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                val start = (if (editing) {
                                                    awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                                } else {
                                                    // A little longer than an app icon's own long-press, so its menu wins.
                                                    awaitHold(down, extraMillis = 120L)?.takeIf { ui.sheet == null }?.also {
                                                        if (!ui.editing) Haptics.press(view) else Haptics.tick(view)
                                                        ui.editing = true
                                                    }
                                                }) ?: return@awaitEachGesture
                                                val r = bounds[block.id] ?: return@awaitEachGesture
                                                dragId = block.id
                                                ui.selectedBlock = block.id
                                                grab = down.position
                                                pointer = r.topLeft + start.position
                                                drag(start.id) { change ->
                                                    change.consume()
                                                    val now = bounds[block.id] ?: r
                                                    pointer = now.topLeft + change.position
                                                    reorder(block.id)
                                                    autoScroll(pointer)
                                                }
                                                dragId = null
                                            }
                                        }
                                        .zIndex(if (dragging) 2f else if (selected) 1f else 0f)
                                        .graphicsLayer {
                                            if (dragging) {
                                                val r = bounds[block.id]
                                                if (r != null) {
                                                    translationX = pointer.x - grab.x - r.left
                                                    translationY = pointer.y - grab.y - r.top
                                                }
                                                scaleX = 1.04f; scaleY = 1.04f
                                            }
                                        }
                                        .drawWithContent {
                                            drawContent()
                                            if (editAmount > 0.01f) {
                                                val c = if (selected || dragging) accent else Color.White.copy(alpha = 0.22f)
                                                drawRoundRect(
                                                    color = c.copy(alpha = c.alpha * editAmount),
                                                    cornerRadius = CornerRadius(26.dp.toPx()),
                                                    style = Stroke(width = (if (selected) 1.8f else 1.1f).dp.toPx()),
                                                )
                                            }
                                        }
                                ) {
                                    Box(Modifier.graphicsLayer { val s = 1f - 0.06f * editAmount; scaleX = s; scaleY = s }) {
                                        BlockView(block, env, ui, actions)
                                    }
                                    if (ui.editing) {
                                        // While arranging, taps pick blocks instead of reaching apps and widgets.
                                        Box(
                                            Modifier.matchParentSize().clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) { ui.selectedBlock = if (selected) null else block.id }
                                        )
                                        val tools by animateFloatAsState(if (selected && !dragging) 1f else 0f, Motion.bouncy(), label = "tools")
                                        if (tools > 0.01f) {
                                            Box(
                                                Modifier.align(Alignment.TopEnd).padding(8.dp).graphicsLayer {
                                                    alpha = tools.coerceIn(0f, 1f)
                                                    val s = 0.8f + 0.2f * tools
                                                    scaleX = s; scaleY = s
                                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
                                                }
                                            ) { BlockTools(block, mode, ui, actions) }
                                        }
                                    }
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
            Dock(env, ui, actions) {
                ui.searchWithKeyboard = true
                ui.drawerRequested++
            }
        }
    }
}

@Composable
private fun GlassHint(onChoose: () -> Unit, onDismiss: () -> Unit) {
    val accent = LocalAccent.current
    Card(modifier = Modifier.fillMaxWidth(), border = accent.dim(0.6f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                LineIcon(Glyph.image, size = 20.dp, color = accent)
            }
            Column(Modifier.weight(1f)) {
                Text("Glass over your photo", style = Type.body.copy(fontWeight = FontWeight.Medium))
                Text("Pick a photo: cards turn to frosted glass and the accent matches it.", style = Type.tiny.copy(lineHeight = 16.sp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("Not now", Modifier.weight(1f), onClick = onDismiss)
            PrimaryButton("Choose a photo", Modifier.weight(1.4f), onClick = onChoose)
        }
    }
}

@Composable
private fun Header(env: HomeEnv, ui: UiState) {
    val accent = LocalAccent.current
    val enabledModes = env.data.modes.count { it.enabled }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(targetState = ui.editing, label = "header") { editing ->
            if (editing) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ARRANGING", style = Type.label.copy(color = Ink.Text2).onPhoto(env.glass))
                        Text(env.mode.name, style = Type.title.copy(fontSize = 22.sp).onPhoto(env.glass))
                    }
                    PrimaryButton("Done", Modifier.height(40.dp)) { ui.selectedBlock = null; ui.editing = false }
                }
            } else if (enabledModes > 1 || env.data.manualMode.isNotEmpty()) {
                Row(
                    Modifier
                        .height(36.dp)
                        .glass(RoundedCornerShape(18.dp), edgeColor = if (env.data.manualMode.isNotEmpty()) accent.dim() else null)
                        .tap(label = "Modes") { ui.sheet = Sheet.ModeMenu }
                        .padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    LineIcon(Glyph.mode(env.mode.icon), size = 15.dp, color = accent, stroke = 1.8f)
                    Text(env.mode.name, style = Type.small.copy(color = Ink.Text))
                    LineIcon(Glyph.chevronDown, size = 13.dp, color = Ink.Text2, stroke = 2f)
                }
            } else Spacer(Modifier.height(36.dp))
        }
    }
}

/** The selected block's tools: width, settings, remove. */
@Composable
private fun BlockTools(block: Block, mode: Mode, ui: UiState, actions: Actions) {
    val configurable = block.type in setOf(BlockType.APPS, BlockType.NOTE, BlockType.WIDGET, BlockType.CLOCK, BlockType.FREQUENT)
    val canHalf = block.type !in setOf(BlockType.CLOCK, BlockType.MEDIA, BlockType.CALENDAR)
    Row(
        Modifier.height(44.dp).glass(RoundedCornerShape(22.dp), weight = 1.8f).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canHalf) ToolButton(Glyph.resize, if (block.size == BlockSize.HALF) "Full width" else "Half width") {
            actions.store.updateBlock(mode.id, block.id) { it.copy(size = if (it.size == BlockSize.HALF) BlockSize.FULL else BlockSize.HALF) }
        }
        if (configurable) ToolButton(Glyph.gear, "Block settings") { ui.sheet = Sheet.BlockSettings(block.id) }
        ToolButton(Glyph.trash, "Remove block", tint = Color(0xFFFF8A80)) {
            if (block.type == BlockType.WIDGET && block.widgetId >= 0) {
                runCatching { actions.app.widgetHost.deleteAppWidgetId(block.widgetId) }
            }
            ui.selectedBlock = null
            actions.store.updateMode(mode.id) { m -> m.copy(blocks = m.blocks.filterNot { it.id == block.id }) }
        }
    }
}

@Composable
private fun ToolButton(icon: String, label: String, tint: Color = Ink.Text, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).semantics { contentDescription = label }.tap(label = label, onClick = onClick), contentAlignment = Alignment.Center) {
        LineIcon(icon, size = 17.dp, color = tint, stroke = 1.9f)
    }
}

@Composable
private fun EditBar(ui: UiState) {
    val accent = LocalAccent.current
    Row(
        Modifier
            .padding(horizontal = 14.dp)
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .height(76.dp)
            .glass(RoundedCornerShape(30.dp), weight = 1.4f),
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
                LineIcon(icon, size = 21.dp, color = if (i == 0) accent else Ink.Text)
                Text(label, style = Type.tiny.copy(color = Ink.Text2))
            }
        }
    }
}

/** A floating glass capsule: search on the left, your dock apps beside it. */
@Composable
private fun Dock(env: HomeEnv, ui: UiState, actions: Actions, onSearch: () -> Unit) {
    val apps = env.mode.dock.mapNotNull { env.apps[it] }.take(5)
    Row(
        Modifier
            .padding(horizontal = 14.dp)
            .padding(top = 6.dp, bottom = 12.dp)
            .fillMaxWidth()
            .height(78.dp)
            .glass(RoundedCornerShape(30.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(54.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.09f))
                .semantics { contentDescription = "Search" }
                .tap(label = "Search", onClick = onSearch),
            contentAlignment = Alignment.Center,
        ) { LineIcon(Glyph.search, size = 22.dp, color = Ink.Text, stroke = 1.9f) }
        Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height(34.dp).background(Color.White.copy(alpha = 0.12f)))
        if (apps.isEmpty()) {
            Text("Long-press an app › Add to dock", style = Type.tiny.copy(color = Ink.Text2), modifier = Modifier.weight(1f))
        } else {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                apps.forEach { app ->
                    AppIcon(
                        app, env.label(app), 52.dp, env.settings.iconStyle,
                        showLabel = false,
                        dot = env.settings.notificationDots && app.pkg in env.dots,
                        onLongClick = { ui.sheet = Sheet.AppMenu(app.key, inDock = true) },
                    ) { bounds -> actions.launch(app, bounds) }
                }
            }
        }
    }
}

/**
 * Waits for the finger to stay put for a long-press plus [extraMillis]. Returns the latest change if
 * it did, or null if it lifted, moved away (a scroll) or the gesture ended.
 */
private suspend fun AwaitPointerEventScope.awaitHold(down: PointerInputChange, extraMillis: Long): PointerInputChange? {
    val slop = viewConfiguration.touchSlop
    var last = down
    val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis + extraMillis) {
        var done = false
        while (!done) {
            val event = awaitPointerEvent()
            val c = event.changes.firstOrNull { it.id == down.id }
            done = c == null || !c.pressed || (c.position - down.position).getDistance() > slop
            if (c != null) last = c
        }
        true
    }
    return if (ended == null) last else null
}

internal inline fun debugLog(message: () -> String) {
    if (dev.bags156.launcher.BuildConfig.DEBUG) android.util.Log.d("LauncherGestures", message())
}
