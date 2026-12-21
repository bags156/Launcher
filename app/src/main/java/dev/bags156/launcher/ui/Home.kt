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
import dev.bags156.launcher.system.Dnd
import dev.bags156.launcher.data.TriggerKind
import dev.bags156.launcher.data.FrequentRow
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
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
import dev.bags156.launcher.data.DRIVE_MODE_ID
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
    // The Now playing card steps aside a few minutes after you pause, counted from the pause itself
    // (so a launcher restart or update doesn't start the wait over), and comes back when you play.
    var pauseCheck by remember { mutableStateOf(0) }
    LaunchedEffect(media?.playing, media?.pausedAt) {
        val m = media ?: return@LaunchedEffect
        if (!m.playing) {
            val left = PAUSED_CARD_MS - (android.os.SystemClock.elapsedRealtime() - m.pausedAt)
            if (left > 0) delay(left)
            pauseCheck++
        }
    }
    val cardMedia = media?.takeIf {
        pauseCheck >= 0 && (it.playing || android.os.SystemClock.elapsedRealtime() - it.pausedAt < PAUSED_CARD_MS)
    }
    val signals by app.signals.items.collectAsState()
    val signalsPending by app.signals.pending.collectAsState()
    val bt by Bluetooth.connected.collectAsState()
    val dnd by Dnd.since.collectAsState()
    val drive by app.drive.session.collectAsState()
    val places by app.locations.inside.collectAsState()
    val events by app.calendar.active.collectAsState()
    val now by rememberNow()
    val battery by rememberBattery()

    val mode = remember(data, now, bt, dnd, drive, places, events) { ModeResolver.resolve(data, now, bt, dnd, drive, places, events) }
    val driving = mode.id == DRIVE_MODE_ID
    val background = if (driving) dev.bags156.launcher.data.Background() else data.backgroundOf(mode)
    val context = LocalContext.current
    // The photo, plus a small frosted copy made once for every glass surface to share.
    val photos by produceState<Pair<ImageBitmap, ImageBitmap>?>(null, background.kind, background.photo) {
        value = if (background.kind == BackgroundKind.PHOTO) withContext(Dispatchers.IO) {
            Backgrounds.load(context, background.photo)?.let { it.asImageBitmap() to Backgrounds.frosted(it).asImageBitmap() }
        } else null
    }
    // The last photo is kept so it can fade out when a mode turns to black (Do Not Disturb at night).
    var lastPhotos by remember { mutableStateOf<Pair<ImageBitmap, ImageBitmap>?>(null) }
    var lastDim by remember { mutableStateOf(background.dim / 100f) }
    LaunchedEffect(photos, background.dim) { photos?.let { lastPhotos = it; lastDim = background.dim / 100f } }
    val photoShown by animateFloatAsState(
        if (background.kind == BackgroundKind.PHOTO && photos != null) 1f else 0f, tween(900), label = "photo",
    )
    val accent = Color(data.settings.accent.toInt())

    LauncherTheme(accent, iconSizePercent = data.settings.iconSizePercent, iconShape = data.settings.iconShape) {
        val onPhoto = background.kind != BackgroundKind.BLACK
        val appMap = remember(apps) { apps.associateBy { it.key } }
        // With a Now playing block in this mode, the song shows there; the line under the date moves
        // on to the next alarm, event or battery instead of repeating it.
        val songInBlock = mode.blocks.any { it.type == BlockType.MEDIA }
        val smart = rememberSmart(now, if (songInBlock) null else media, battery, data.settings.searchCalendar && dev.bags156.launcher.search.Providers.hasCalendar(context))
        val env = HomeEnv(data, mode, appMap, now, smart, cardMedia, dots, onPhoto, ui.editing, dnd = dnd > 0L,
            signals = signals, signalsPending = signalsPending)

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
                remember(pair, screenW, screenH, background.dim) { Backdrop(pair.second, screenW, screenH, background.dim / 100f, sharp = pair.first) } else null

            fun openDrawer() = drawer.animateTo(1f)
            fun closeDrawer() = drawer.animateTo(0f) {
                ui.drawerTag = null
                ui.query = ""
                ui.filter = dev.bags156.launcher.search.SearchFilter.ALL
                ui.showAllApps = false
            }

            LaunchedEffect(ui.drawerRequested) { if (!driving && ui.drawerRequested > 0) openDrawer() }
            LaunchedEffect(ui.closeRequested) { if (ui.closeRequested > 0) closeDrawer() }
            LaunchedEffect(driving) {
                if (driving) {
                    closeDrawer()
                    ui.editing = false
                    ui.selectedBlock = null
                }
            }
            // The drawer is built quietly a moment after start, so the first swipe doesn't pay for it.
            var drawerBuilt by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(1200); drawerBuilt = true }

            CompositionLocalProvider(LocalBackdrop provides backdrop, LocalOnPhoto provides onPhoto) {
                // Background: your photo, dimmed. As the drawer rises, the frosted copy fades in over it.
                val shownPair = pair ?: lastPhotos
                if (shownPair != null && photoShown > 0.001f) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = photoShown }) {
                        Image(shownPair.first, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (pair != null) background.dim / 100f else lastDim)))
                        if (p > 0.001f) {
                            Image(shownPair.second, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = p })
                            // Dark enough that white text reads even over a bright sky.
                            Box(Modifier.fillMaxSize().graphicsLayer { alpha = p }.background(Color.Black.copy(alpha = 0.52f)))
                        }
                    }
                }
                if (p > 0.001f && background.kind != BackgroundKind.PHOTO) {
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
                    if (driving) DriveHome(data, apps, now, media, drive, actions)
                    else HomeScreen(env, ui, actions, drawer, distance, onClose = { closeDrawer() })
                }

                // Drawer: rises like a sheet under your thumb. Kept built once made, so later opens are instant.
                if (!driving && (drawerBuilt || p > 0.001f)) {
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
                AnimatedContent(
                    targetState = ui.pause,
                    transitionSpec = { fadeIn(Motion.effects()).togetherWith(fadeOut(Motion.effects())) },
                    label = "pause",
                ) { entry -> if (entry != null) PauseScreen(entry, mode, data, ui, actions) }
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
    val minimal by rememberUpdatedState(mode.minimal)
    // Arranging ends when the home screen morphs between the full and minimal looks.
    var lastMinimal by remember { mutableStateOf(mode.minimal) }
    LaunchedEffect(mode.minimal) {
        if (mode.minimal != lastMinimal) { ui.editing = false; ui.selectedBlock = null }
        lastMinimal = mode.minimal
    }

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
        // The whole home screen morphs between the full look and the minimal one.
        AnimatedContent(
            targetState = mode.minimal,
            transitionSpec = {
                if (targetState) {
                    fadeIn(tween(650, delayMillis = 260)).togetherWith(fadeOut(tween(360)) + scaleOut(tween(420), targetScale = 0.96f))
                } else {
                    (fadeIn(tween(520, delayMillis = 160)) + scaleIn(tween(560, delayMillis = 160), initialScale = 1.03f))
                        .togetherWith(fadeOut(tween(300)))
                }
            },
            label = "morph",
            modifier = Modifier.fillMaxSize(),
        ) { isMinimal ->
            if (isMinimal) {
                MinimalHome(env, ui, actions, connection) { ui.searchWithKeyboard = true; ui.drawerRequested++ }
            } else Column(Modifier.fillMaxSize()) {
                Box(dragOpen) { Header(env, ui) }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onGloballyPositioned { viewport = it.boundsInRoot() }
                        // When blocks run past the space, they fade out above your apps instead of being cut.
                        .graphicsLayer {
                            compositingStrategy = if (scroll.canScrollForward) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                        }
                        .drawWithContent {
                            drawContent()
                            if (scroll.canScrollForward) {
                                val fade = 40.dp.toPx()
                                drawRect(
                                    Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - fade, endY = size.height),
                                    topLeft = Offset(0f, size.height - fade),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .nestedScroll(connection)
                            .verticalScroll(scroll)
                            .padding(horizontal = 16.dp)
                            .padding(top = 6.dp, bottom = 24.dp)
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
                MissedCard(env, actions)
                AppRows(env, ui, actions, dragOpen)
                AnimatedContent(
                    targetState = ui.editing,
                    transitionSpec = { (fadeIn(Motion.effects()) + slideInVertically(Motion.spatial()) { it / 2 }).togetherWith(fadeOut(Motion.effects())) },
                    label = "bottom",
                ) { arranging ->
                    if (arranging) EditBar(ui)
                    else SearchBar(Modifier.then(dragOpen), onAllApps = { ui.drawerRequested++ }) {
                        ui.searchWithKeyboard = true
                        ui.drawerRequested++
                    }
                }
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
                        Text("Arranging", style = Type.label.copy(color = Ink.Text2).onPhoto(env.glass))
                        Text(env.mode.name, style = Type.title.copy(fontSize = 22.sp).onPhoto(env.glass))
                    }
                    PrimaryButton("Done", Modifier.height(40.dp)) { ui.selectedBlock = null; ui.editing = false }
                }
            } else if (enabledModes > 1 || env.data.manualMode.isNotEmpty()) {
                // The mode is just its name: quiet until you need it. A dot means you picked it by hand.
                Row(
                    Modifier
                        .height(36.dp)
                        .semantics { contentDescription = "Mode: ${env.mode.name}" }
                        .tap(label = "Modes") { ui.sheet = Sheet.ModeMenu }
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(env.mode.name, style = Type.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ink.Text2).onPhoto(env.glass))
                    LineIcon(Glyph.chevronDown, size = 13.dp, color = Ink.Text2, stroke = 2f)
                    if (env.data.manualMode.isNotEmpty()) Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
                }
            } else Spacer(Modifier.height(36.dp))
        }
    }
}

/** The selected block's tools: width, settings, remove. */
@Composable
private fun BlockTools(block: Block, mode: Mode, ui: UiState, actions: Actions) {
    val configurable = block.type in setOf(BlockType.APPS, BlockType.NOTE, BlockType.WIDGET, BlockType.CLOCK, BlockType.FREQUENT)
    val canHalf = block.type !in setOf(BlockType.CLOCK, BlockType.MEDIA, BlockType.CALENDAR, BlockType.SIGNALS)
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
private fun EditBar(ui: UiState, minimal: Boolean = false) {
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
            if (minimal) Triple(Glyph.plus, "Add apps") { ui.sheet = Sheet.PickApps(PickPurpose.Dock) }
            else Triple(Glyph.plus, "Add block") { ui.sheet = Sheet.AddBlock },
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

/** The glass search bar under your apps: tap to search with the keyboard, the grid opens every app. */
@Composable
private fun SearchBar(modifier: Modifier, onAllApps: () -> Unit, onSearch: () -> Unit) {
    Row(
        modifier
            .padding(horizontal = 14.dp)
            .padding(top = 12.dp, bottom = 12.dp)
            .fillMaxWidth()
            .height(56.dp)
            .glass(RoundedCornerShape(28.dp), weight = 1f)
            .semantics { contentDescription = "Search" }
            .tap(label = "Search", onClick = onSearch)
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Frosted like the strip above, so it carries the same bright text.
        val ink = if (LocalBackdrop.current != null) Ink.Text else Ink.Text2
        LineIcon(Glyph.search, size = 20.dp, color = ink, stroke = 1.9f)
        Spacer(Modifier.width(12.dp))
        Text("Search", style = Type.body.copy(fontSize = 16.sp, color = ink), modifier = Modifier.weight(1f))
        Box(
            Modifier.size(40.dp).clip(CircleShape).semantics { contentDescription = "All apps" }.tap(label = "All apps", onClick = onAllApps),
            contentAlignment = Alignment.Center,
        ) { LineIcon(Glyph.grid, size = 20.dp, color = ink, stroke = 2.4f) }
    }
}

/**
 * Your apps at the bottom of the home screen: the rows you pin, then a row of the apps you use
 * most. In edit mode, pinned apps drag to a new place, the minus unpins, empty slots add one.
 */
@Composable
private fun AppRows(env: HomeEnv, ui: UiState, actions: Actions, dragOpen: Modifier) {
    val view = LocalView.current
    val accent = LocalAccent.current
    val owner = env.data.pinnedOwner(env.mode)
    val cols = env.settings.columns
    val limit = env.data.pinnedLimit()
    val pinned = owner.dock.mapNotNull { env.apps[it] }.take(limit)
    // The most-used row, then up to two more pages of the next apps, for a sideways swipe on the row.
    val frequentPages = if (!env.settings.frequentRow) emptyList() else remember(env.data, owner.dock, env.apps, env.mode.id) {
        val skip = owner.dock.toSet()
        val installed = env.apps.keys
        val ranking = FrequentRow.ranking(env.data, skip, installed, env.mode.id)
        val first = FrequentRow.shown(env.data.frequent, ranking, skip, installed, cols, env.data.hidden + env.data.notFrequent)
        if (first.isEmpty()) emptyList()
        else (listOf(first) + FrequentRow.morePages(first, ranking, cols, 2)).map { page -> page.mapNotNull { env.apps[it] } }
    }
    val frequent = frequentPages.firstOrNull().orEmpty()
    val editing = env.editing
    val rows = if (editing) env.settings.pinnedRows else (pinned.size + cols - 1) / cols
    if (rows == 0 && frequent.isEmpty()) return
    val iconSize = if (cols >= 5) 48.dp else 54.dp
    val labels = env.settings.homeLabels
    val slots = remember { mutableStateMapOf<Int, Rect>() }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var hover by remember { mutableStateOf(-1) }

    fun drop(key: String, target: Int) {
        actions.store.updateMode(owner.id) { m ->
            val list = m.dock.filter { it in env.apps }.toMutableList()
            if (!list.remove(key)) m else {
                list.add(target.coerceIn(0, list.size), key)
                m.copy(dock = list)
            }
        }
    }

    // Sideways across the rows runs their own gestures (by default: the next or previous mode).
    // The rows follow your finger a little and spring back, with a tick when the swipe will count.
    val leftKind = env.settings.gestures[Gesture.ROWS_LEFT]?.kind ?: ActionKind.NONE
    val rightKind = env.settings.gestures[Gesture.ROWS_RIGHT]?.kind ?: ActionKind.NONE
    val shift = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val threshold = with(density) { 72.dp.toPx() }
    val maxShift = with(density) { 56.dp.toPx() }
    val latestData by rememberUpdatedState(env.data)
    val sideways = Modifier.pointerInput(leftKind, rightKind, editing) {
        if (editing || (leftKind == ActionKind.NONE && rightKind == ActionKind.NONE)) return@pointerInput
        var total = 0f
        var armed = false
        detectHorizontalDragGestures(
            onDragStart = { total = 0f; armed = false },
            onDragEnd = {
                val gesture = if (total < 0) Gesture.ROWS_LEFT else Gesture.ROWS_RIGHT
                if (armed) actions.gesture(gesture, latestData)
                scope.launch { shift.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 500f)) }
            },
            onDragCancel = { scope.launch { shift.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 500f)) } },
        ) { change, amount ->
            val kind = if (total + amount < 0) leftKind else rightKind
            if (kind == ActionKind.NONE) return@detectHorizontalDragGestures
            change.consume()
            total += amount
            val nowArmed = kotlin.math.abs(total) > threshold
            if (nowArmed != armed) { armed = nowArmed; if (armed) Haptics.threshold(view) }
            // Rubber band: easy at first, then stiffer.
            val pull = maxShift * kotlin.math.tanh(total / (maxShift * 2.2f))
            scope.launch { shift.snapTo(pull) }
        }
    }

    val gap = if (labels) 10.dp else 18.dp
    Column(dragOpen.fillMaxWidth().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
      if (rows > 0) Column(
        sideways.graphicsLayer { translationX = shift.value }.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
      ) {
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until cols) {
                    val i = r * cols + c
                    val app = pinned.getOrNull(i)
                    val dragging = app != null && dragKey == app.key
                    Box(
                        Modifier
                            .weight(1f)
                            .onGloballyPositioned { slots[i] = it.boundsInRoot() }
                            .zIndex(if (dragging) 2f else 0f),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        if (editing && hover == i && dragKey != null && !dragging) {
                            Box(Modifier.size(iconSize + 8.dp).clip(RoundedCornerShape(20.dp)).background(accent.copy(alpha = 0.18f)))
                        }
                        when {
                            app != null -> Box(
                                Modifier
                                    .pointerInput(app.key, editing) {
                                        if (!editing) return@pointerInput
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                                ?: return@awaitEachGesture
                                            Haptics.tick(view)
                                            dragKey = app.key
                                            dragOffset = start.position - down.position
                                            val origin = slots[i]?.topLeft ?: Offset.Zero
                                            drag(start.id) { change ->
                                                change.consume()
                                                dragOffset = change.position - down.position
                                                val at = origin + change.position
                                                val over = slots.entries.firstOrNull { (idx, rect) -> idx < rows * cols && rect.contains(at) }?.key ?: -1
                                                if (over != hover) { hover = over; if (over >= 0) Haptics.tick(view) }
                                            }
                                            val target = hover
                                            dragKey = null
                                            dragOffset = Offset.Zero
                                            hover = -1
                                            if (target >= 0 && target != i) { Haptics.confirm(view); drop(app.key, target) }
                                        }
                                    }
                                    .graphicsLayer {
                                        if (dragging) {
                                            translationX = dragOffset.x
                                            translationY = dragOffset.y
                                            scaleX = 1.12f; scaleY = 1.12f
                                        }
                                    },
                            ) {
                                AppIcon(
                                    app, env.label(app), iconSize, env.settings.iconStyle,
                                    showLabel = labels,
                                    dot = !editing && env.settings.notificationDots && app.pkg in env.dots,
                                    labelColor = if (env.glass) Ink.Text else Ink.Text2,
                                    onLongClick = if (editing) null else ({ ui.sheet = Sheet.AppMenu(app.key, inDock = true) }),
                                ) { bounds -> if (!editing) actions.launch(app, bounds) }
                                if (editing && !dragging) {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopCenter)
                                            .offset(x = iconSize / 2 - 2.dp, y = (-6).dp)
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF2A2A2E))
                                            .border(1.dp, Ink.Line3, CircleShape)
                                            .semantics { contentDescription = "Unpin ${env.label(app)}" }
                                            .tap(label = "Unpin") {
                                                actions.store.updateMode(owner.id) { m -> m.copy(dock = m.dock - app.key) }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) { LineIcon(Glyph.minus, size = 13.dp, color = Ink.Text, stroke = 2.4f) }
                                }
                            }
                            editing -> Box(
                                Modifier
                                    .size(iconSize)
                                    .clip(CircleShape)
                                    .dashed(Ink.Line3, corner = iconSize / 2)
                                    .semantics { contentDescription = "Pin an app" }
                                    .tap(label = "Pin an app") { ui.sheet = Sheet.PickApps(PickPurpose.Dock) },
                                contentAlignment = Alignment.Center,
                            ) { LineIcon(Glyph.plus, size = 18.dp, color = Ink.Text2, stroke = 2f) }
                        }
                    }
                }
            }
        }
      }
        if (frequent.isNotEmpty()) {
            if (editing) Text(
                "Most used, fills in on its own. Swipe it sideways for more.",
                style = Type.label.copy(color = Ink.Text2).onPhoto(env.glass),
                modifier = Modifier.padding(start = 10.dp, top = 4.dp),
            )
            AppPages(frequentPages, ui, enabled = !editing) { app ->
                AppIcon(
                    app, env.label(app), iconSize, env.settings.iconStyle,
                    showLabel = labels,
                    dot = !editing && env.settings.notificationDots && app.pkg in env.dots,
                    labelColor = if (env.glass) Ink.Text else Ink.Text2,
                    onLongClick = if (editing) null else ({ ui.sheet = Sheet.AppMenu(app.key) }),
                ) { bounds -> if (!editing) actions.launch(app, bounds) }
            }
        }
    }
}

/**
 * Pages of apps that a sideways swipe flips through: left for the next page, right for the one
 * before, wrapping around. The page follows your finger a little and goes back to the first page
 * each time you come home. [content] draws one app of a row; with [rows] false, each page is a
 * column of names instead.
 */
@Composable
private fun AppPages(
    pages: List<List<dev.bags156.launcher.data.AppEntry>>,
    ui: UiState,
    enabled: Boolean,
    label: String = "Most used",
    rows: Boolean = true,
    dotsStart: Boolean = false,
    pageTitle: (Int) -> String? = { null },
    content: @Composable (dev.bags156.launcher.data.AppEntry) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val threshold = with(density) { 64.dp.toPx() }
    val maxShift = with(density) { 48.dp.toPx() }
    var page by remember { mutableStateOf(0) }
    var direction by remember { mutableStateOf(1) }
    val shift = remember { Animatable(0f) }
    LaunchedEffect(ui.homeEntered) { page = 0 }
    val count = pages.size
    val current = page.coerceIn(0, (count - 1).coerceAtLeast(0))
    val canFlip = enabled && count > 1
    val countNow by rememberUpdatedState(count)
    val currentNow by rememberUpdatedState(current)
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "$label, page ${current + 1} of $count" }
            .pointerInput(canFlip) {
                if (!canFlip) return@pointerInput
                var total = 0f
                var armed = false
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f; armed = false },
                    onDragEnd = {
                        if (armed && countNow > 1) {
                            direction = if (total < 0) 1 else -1
                            page = (currentNow + direction).mod(countNow)
                            Haptics.confirm(view)
                        }
                        scope.launch { shift.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 500f)) }
                    },
                    onDragCancel = { scope.launch { shift.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 500f)) } },
                ) { change, amount ->
                    change.consume()
                    total += amount
                    val nowArmed = abs(total) > threshold
                    if (nowArmed != armed) { armed = nowArmed; if (armed) Haptics.threshold(view) }
                    val pull = maxShift * kotlin.math.tanh(total / (maxShift * 2.2f))
                    scope.launch { shift.snapTo(pull) }
                }
            },
    ) {
        AnimatedContent(
            targetState = current,
            transitionSpec = {
                val d = direction
                (slideInHorizontally(Motion.spatial()) { d * it / 4 } + fadeIn(Motion.effects()))
                    .togetherWith(slideOutHorizontally(Motion.spatial()) { -d * it / 4 } + fadeOut(Motion.effects()))
            },
            modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = shift.value; alpha = if (enabled) 1f else 0.45f },
            label = "app-pages",
        ) { index ->
            val apps = pages.getOrNull(index).orEmpty()
            if (rows) {
                Row(Modifier.fillMaxWidth()) {
                    val size = pages.firstOrNull()?.size ?: apps.size
                    apps.forEach { app -> Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { content(app) } }
                    repeat((size - apps.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    pageTitle(index)?.let { Text(it, style = Type.tiny.copy(color = Ink.Faint), modifier = Modifier.padding(bottom = 4.dp)) }
                    apps.forEach { app -> content(app) }
                }
            }
        }
        if (count > 1 && enabled) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = if (dotsStart) Arrangement.spacedBy(6.dp)
                else Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                repeat(count) { i ->
                    val on by animateFloatAsState(if (i == current) 1f else 0f, Motion.effects(), label = "dot")
                    Box(
                        Modifier
                            .size(width = 4.dp + 6.dp * on, height = 4.dp)
                            .clip(CircleShape)
                            .background(Ink.Text.copy(alpha = 0.28f + 0.5f * on))
                    )
                }
            }
        }
    }
}

/**
 * The minimal look: a thin clock, the date, and your pinned apps as plain names near your thumb.
 * Nothing else: no widgets, no badges, no most-used row. Long-press to arrange the names.
 */
@Composable
private fun MinimalHome(env: HomeEnv, ui: UiState, actions: Actions, connection: NestedScrollConnection, onSearch: () -> Unit) {
    val context = LocalContext.current
    val h24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val d = LocalDensity.current
    fun fixed(v: Float) = with(d) { v.dp.toSp() }
    val editing = ui.editing
    val owner = env.data.pinnedOwner(env.mode)
    val apps = owner.dock.mapNotNull { env.apps[it] }.take(env.data.pinnedLimit())
    val why = if (env.dnd && env.mode.trigger == TriggerKind.DND) "Do Not Disturb" else env.mode.name
    val editAmount by animateFloatAsState(if (editing) 1f else 0f, Motion.spatial(), label = "minimal-edit")
    val top by animateDpAsState(if (editing) 72.dp else 36.dp, Motion.spatial(), label = "minimal-top")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(Modifier.fillMaxSize().nestedScroll(connection).verticalScroll(rememberScrollState(), enabled = !editing)) {
            Column(Modifier.fillMaxWidth().heightIn(min = height)) {
                Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 30.dp)) {
                    Box(Modifier.fillMaxWidth().height(top), contentAlignment = Alignment.CenterStart) {
                        if (editAmount > 0.01f) {
                            Row(Modifier.fillMaxWidth().graphicsLayer { alpha = editAmount }, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Arranging", style = Type.label.copy(color = Ink.Text2))
                                    Text(env.mode.name, style = Type.title.copy(fontSize = 22.sp))
                                }
                                PrimaryButton("Done", Modifier.height(40.dp)) { ui.editing = false }
                            }
                        }
                    }
                    Column(Modifier.graphicsLayer { alpha = 1f - 0.6f * editAmount }) {
                        Text(
                            env.now.format(java.time.format.DateTimeFormatter.ofPattern(if (h24) "H:mm" else "h:mm")),
                            style = androidx.compose.ui.text.TextStyle(fontFamily = Display, fontWeight = FontWeight.Light, color = Ink.Text,
                                fontSize = fixed(104f), lineHeight = fixed(104f), letterSpacing = fixed(-3f)),
                        )
                        Text(longDate(env.now), style = Type.dateline.copy(fontWeight = FontWeight.Light, color = Ink.Muted))
                    }
                    Spacer(Modifier.height(12.dp))
                    // The reason for the minimal look. Tap it to switch modes.
                    Row(
                        Modifier
                            .graphicsLayer { alpha = 1f - editAmount }
                            .semantics { contentDescription = "Mode: ${env.mode.name}" }
                            .then(if (editing) Modifier else Modifier.tap(label = "Modes") { ui.sheet = Sheet.ModeMenu })
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        LineIcon(Glyph.quiet, size = 14.dp, color = Ink.Faint, stroke = 1.8f)
                        Text(why, style = Type.tiny.copy(color = Ink.Faint))
                    }
                    Spacer(Modifier.weight(1f))
                    if (editing) {
                        MinimalArrange(apps, env, owner, ui, actions)
                    } else {
                        if (apps.isEmpty()) {
                            Text("Long-press to choose the apps that show here.", style = Type.small)
                        }
                        // A sideways swipe on the names shows your most-used apps, and back.
                        val mostUsed = remember(env.data, owner.dock, env.apps, env.mode.id) {
                            if (!env.settings.frequentRow) emptyList() else {
                                val skip = apps.map { it.key }.toSet()
                                FrequentRow.ranking(env.data, skip, env.apps.keys, env.mode.id).take(5).mapNotNull { env.apps[it] }
                            }
                        }
                        if (mostUsed.isEmpty() || apps.isEmpty()) {
                            apps.forEachIndexed { i, app -> MinimalApp(app, env, i, ui, actions) }
                        } else {
                            AppPages(listOf(apps, mostUsed), ui, enabled = true, label = "Apps", rows = false, dotsStart = true,
                                pageTitle = { if (it == 1) "Most used" else null }) { app ->
                                val list = if (app in apps) apps else mostUsed
                                MinimalApp(app, env, list.indexOf(app), ui, actions)
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
                AnimatedContent(
                    targetState = editing,
                    transitionSpec = { (fadeIn(Motion.effects()) + slideInVertically(Motion.spatial()) { it / 2 }).togetherWith(fadeOut(Motion.effects())) },
                    label = "minimal-bottom",
                ) { arranging ->
                    if (arranging) EditBar(ui, minimal = true)
                    else Row(
                        Modifier
                            .padding(start = 30.dp, bottom = 16.dp)
                            .semantics { contentDescription = "Search" }
                            .tap(label = "Search", onClick = onSearch)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LineIcon(Glyph.search, size = 16.dp, color = Ink.Muted, stroke = 1.9f)
                        Text("Search", style = Type.body.copy(color = Ink.Muted))
                    }
                }
            }
        }
    }
}

/**
 * Arranging the minimal home: drag a name up or down to move it, the minus takes it off, and the
 * last row adds more. The names keep their size so nothing jumps when arranging starts or ends.
 */
@Composable
private fun MinimalArrange(apps: List<dev.bags156.launcher.data.AppEntry>, env: HomeEnv, owner: Mode, ui: UiState, actions: Actions) {
    val view = LocalView.current
    val accent = LocalAccent.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val rowHeight = with(density) { 38.sp.toDp() } + 16.dp
    val rowPx = with(density) { rowHeight.toPx() }
    val keys = apps.map { it.key }
    // The drag callbacks outlive a frame, so they read these rather than the values they started with.
    val keysNow by rememberUpdatedState(keys)
    val ownerId by rememberUpdatedState(owner.id)
    val installed by rememberUpdatedState(env.apps.keys)
    val limit by rememberUpdatedState(env.data.pinnedLimit())
    val step by rememberUpdatedState(rowPx)
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragDy by remember { mutableStateOf(0f) }
    var target by remember { mutableStateOf(-1) }
    val from = keys.indexOf(dragKey)
    val shown = if (from < 0 || target < 0) keys
    else keys.toMutableList().apply { add(target.coerceIn(0, keys.lastIndex), removeAt(from)) }
    val positions = remember { mutableMapOf<String, Animatable<Float, androidx.compose.animation.core.AnimationVector1D>>() }

    Box(Modifier.fillMaxWidth().height(rowHeight * keys.size)) {
        for (app in apps) {
            key(app.key) {
                val label = env.label(app)
                val slot = shown.indexOf(app.key)
                val dragging = app.key == dragKey
                val y = positions.getOrPut(app.key) { Animatable(slot * rowPx) }
                LaunchedEffect(slot, dragging, rowPx) {
                    if (!dragging) y.animateTo(slot * rowPx, spring(dampingRatio = 0.86f, stiffness = 420f))
                }
                val lift by animateFloatAsState(if (dragging) 1f else 0f, Motion.spatial(), label = "lift")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = y.value
                            val s = 1f + 0.03f * lift
                            scaleX = s; scaleY = s
                        }
                        .pointerInput(app.key) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    Haptics.tick(view)
                                    dragKey = app.key
                                    dragDy = 0f
                                    target = keysNow.indexOf(app.key)
                                },
                                onDragEnd = {
                                    val start = keysNow.indexOf(app.key)
                                    val to = target
                                    dragKey = null
                                    dragDy = 0f
                                    target = -1
                                    if (start >= 0 && to >= 0 && to != start) {
                                        Haptics.confirm(view)
                                        actions.store.updateMode(ownerId) { m ->
                                            val list = m.dock.filter { it in installed }.take(limit).toMutableList()
                                            if (!list.remove(app.key)) m else {
                                                list.add(to.coerceIn(0, list.size), app.key)
                                                // Apps that aren't installed right now keep their place at the end.
                                                m.copy(dock = list + m.dock.filterNot { it in list })
                                            }
                                        }
                                    }
                                },
                                onDragCancel = { dragKey = null; dragDy = 0f; target = -1 },
                            ) { change, dy ->
                                change.consume()
                                val order = keysNow
                                val start = order.indexOf(app.key)
                                if (start < 0) return@detectVerticalDragGestures
                                dragDy = (dragDy + dy).coerceIn(-start * step - step * 0.4f, (order.size - 1 - start) * step + step * 0.4f)
                                val next = (start + kotlin.math.round(dragDy / step).toInt()).coerceIn(0, order.lastIndex)
                                if (next != target) { target = next; Haptics.tick(view) }
                                scope.launch { y.snapTo(start * step + dragDy) }
                            }
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.10f * lift))
                        .tap(label = label) { ui.sheet = Sheet.AppMenu(app.key, inDock = true) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        label,
                        style = androidx.compose.ui.text.TextStyle(fontFamily = Display, fontWeight = FontWeight.Light, color = Ink.Text,
                            fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.4).sp),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .size(40.dp)
                            .semantics { contentDescription = "Remove $label" }
                            .tap(label = "Remove") {
                                actions.store.updateMode(ownerId) { m -> m.copy(dock = m.dock - app.key) }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(24.dp).clip(CircleShape).background(Color(0xFF2A2A2E)).border(1.dp, Ink.Line3, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { LineIcon(Glyph.minus, size = 13.dp, color = Ink.Text, stroke = 2.4f) }
                    }
                    LineIcon(Glyph.drag, size = 20.dp, color = Ink.Faint, stroke = 2.4f, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
    }
    if (apps.size < env.data.pinnedLimit()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .dashed(Ink.Line3, corner = 16.dp)
                .semantics { contentDescription = "Add apps" }
                .tap(label = "Add apps") { ui.sheet = Sheet.PickApps(PickPurpose.Dock) }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LineIcon(Glyph.plus, size = 18.dp, color = Ink.Text2, stroke = 2f)
            Text("Add apps", style = Type.body.copy(color = Ink.Text2))
        }
    }
    Text(
        if (owner.id == env.mode.id) "Drag to reorder. These apps are just for ${env.mode.name}."
        else "Drag to reorder. ${env.mode.name} shares these with ${owner.name}.",
        style = Type.tiny,
        modifier = Modifier.padding(top = 10.dp, start = 4.dp),
    )
}

@Composable
private fun MinimalApp(app: dev.bags156.launcher.data.AppEntry, env: HomeEnv, index: Int, ui: UiState, actions: Actions) {
    val label = env.label(app)
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(240L + index * 55L)
        appear.animateTo(1f, Motion.spatialSlow())
    }
    Text(
        label,
        style = androidx.compose.ui.text.TextStyle(fontFamily = Display, fontWeight = FontWeight.Light, color = Ink.Text,
            fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.4).sp),
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = appear.value; translationY = (1f - appear.value) * 14.dp.toPx() }
            .semantics { contentDescription = label }
            .tap(onLongClick = { ui.sheet = Sheet.AppMenu(app.key) }, label = label) { actions.launch(app, null) }
            .padding(vertical = 8.dp),
    )
}

/** How long the Now playing card stays after you pause. */
private const val PAUSED_CARD_MS = 5 * 60_000L
