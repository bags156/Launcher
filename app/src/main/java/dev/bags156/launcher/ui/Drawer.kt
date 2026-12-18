package dev.bags156.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.layout.boundsInWindow
import dev.bags156.launcher.data.FrequentRow
import dev.bags156.launcher.data.DrawerFavorites
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.Profile
import dev.bags156.launcher.data.ShortcutEntry
import dev.bags156.launcher.search.Calculator
import dev.bags156.launcher.search.Providers
import dev.bags156.launcher.search.QuickAction
import dev.bags156.launcher.search.QuickActions
import dev.bags156.launcher.search.SearchEngine
import dev.bags156.launcher.search.SearchFilter
import dev.bags156.launcher.search.SearchResults
import dev.bags156.launcher.search.UnitConverter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * The app drawer: search first, then everything installed. Pull down at the top of the list to
 * put it away; it follows your finger the whole way.
 */
@Composable
fun Drawer(
    progress: DrawerProgress,
    distance: Float,
    data: LauncherData,
    mode: Mode,
    apps: List<AppEntry>,
    shortcuts: List<ShortcutEntry>,
    dots: Set<String>,
    ui: UiState,
    actions: Actions,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val settings = data.settings
    val accent = LocalAccent.current

    // The keyboard comes up only when you asked for search: the search bar on the home screen (or
    // "Keyboard opens with the drawer" in Settings). A swipe opens the drawer without it.
    // Only state reads here, so this recomposes the moment the spring lands.
    val settled = progress.value >= 0.999f && progress.target >= 1f
    LaunchedEffect(settled) {
        if (settled) {
            if (settings.keyboardOnOpen || ui.searchWithKeyboard) {
                runCatching { focus.requestFocus() }
                keyboard?.show()
            } else {
                // Nothing left focused from an earlier search can pull the keyboard back up.
                focusManager.clearFocus()
                keyboard?.hide()
            }
            ui.searchWithKeyboard = false
        }
        if (!settled && progress.target < 0.5f) {
            focusManager.clearFocus()
            keyboard?.hide()
            ui.searchWithKeyboard = false
        }
    }
    // Leaving for an app drops focus too, so coming back doesn't bring the keyboard with it.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) { focusManager.clearFocus(); keyboard?.hide() }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    val focusSet = mode.focusApps.toSet()
    val allowed: Set<String>? = if (focusSet.isNotEmpty() && !ui.showAllApps) focusSet else null
    val visible = remember(apps, data.hidden, allowed, data.renames) {
        apps.filter { it.key !in data.hidden && (allowed == null || it.key in allowed) }
            .sortedWith(compareBy<AppEntry> { it.profile.ordinal }.thenBy(String.CASE_INSENSITIVE_ORDER) { data.labelOf(it.key, it.label) })
    }

    val results by produceState(SearchResults(), ui.query, ui.filter, data, apps, shortcuts, allowed) {
        if (ui.query.isBlank()) {
            value = SearchResults()
            return@produceState
        }
        delay(40)
        value = withContext(Dispatchers.IO) {
            runCatching { SearchEngine.run(context, ui.query, data, apps, shortcuts, ui.filter, allowed) }.getOrDefault(SearchResults(ui.query))
        }
    }

    // Pulling down at the top of the list (or the results) closes the drawer.
    val closeConnection = remember(distance) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && progress.value < 1f && available.y < 0) {
                    val before = progress.value
                    val next = (before - available.y / distance).coerceIn(0f, 1f)
                    progress.snap(next)
                    return Offset(0f, (before - next) * distance)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0) {
                    val before = progress.value
                    val next = (before - available.y / distance).coerceIn(0f, 1f)
                    progress.snap(next)
                    if (before > 0.9f && next <= 0.9f) {
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val p = progress.value
                if (p < 1f && p > 0f) {
                    val open = if (abs(available.y) > 1200f) available.y < 0 else p > 0.7f
                    if (open) progress.animateTo(1f, -available.y / distance)
                    else { onClose(); }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    fun launchTop() {
        val r = results
        val app = r.apps.firstOrNull()
        when {
            app != null -> actions.launch(app)
            r.actions.isNotEmpty() -> actions.open(Providers.quickActionIntent(r.actions.first()))
            r.calc != null -> copy(context, r.calc.display, ui)
            r.web.isNotEmpty() -> actions.open(Providers.webIntent(r.web.first().template, r.web.first().query))
        }
    }

    val searchTop = data.settings.drawerSearchTop
    var filtersOpen by remember { mutableStateOf(false) }
    val filters: @Composable () -> Unit = {
        if (ui.query.isNotEmpty() || filtersOpen) {
            Row(
                Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SearchFilter.entries.forEach { f ->
                    Chip(f.label, ui.filter == f) { Haptics.tick(view); ui.filter = f }
                }
            }
        }
    }
    val searchBar: @Composable () -> Unit = {
        Row(
            Modifier
                .padding(horizontal = 12.dp)
                .padding(top = if (searchTop) 8.dp else 10.dp, bottom = if (searchTop) 4.dp else 12.dp)
                .fillMaxWidth()
                .height(58.dp)
                .glass(RoundedCornerShape(29.dp), weight = 1.6f)
                .padding(start = 20.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LineIcon(Glyph.search, size = 22.dp, color = Ink.Text, stroke = 1.9f)
            Box(Modifier.weight(1f)) {
                BasicTextField(
                    value = ui.query,
                    onValueChange = { ui.query = it; if (it.isEmpty()) ui.filter = SearchFilter.ALL },
                    singleLine = true,
                    textStyle = Type.body.copy(fontSize = 18.sp),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = { launchTop() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                if (ui.query.isEmpty()) Text(
                    if (allowed != null) "Search ${mode.name.lowercase()} apps" else "Search",
                    style = Type.body.copy(fontSize = 18.sp, color = if (LocalOnPhoto.current) Ink.Text2 else Ink.Muted),
                )
            }
            if (ui.query.isNotEmpty()) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).semantics { contentDescription = "Clear" }.tap(label = "Clear") { ui.query = ""; ui.filter = SearchFilter.ALL },
                    contentAlignment = Alignment.Center,
                ) { LineIcon(Glyph.close, size = 16.dp, color = Ink.Muted, stroke = 2f) }
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .background(if (filtersOpen || ui.filter != SearchFilter.ALL) accent.copy(alpha = 0.18f) else Color.Transparent)
                    .semantics { contentDescription = "Filter search" }
                    .tap(label = "Filter search") { Haptics.tick(view); filtersOpen = !filtersOpen },
                contentAlignment = Alignment.Center,
            ) { LineIcon(Glyph.filter, size = 20.dp, color = if (ui.filter != SearchFilter.ALL) accent else Ink.Text, stroke = 1.9f) }
            Box(
                Modifier.size(44.dp).clip(CircleShape).semantics { contentDescription = "Launcher settings" }.tap(label = "Launcher settings") {
                    onClose(); ui.page = Page.SETTINGS
                },
                contentAlignment = Alignment.Center,
            ) { LineIcon(Glyph.more, size = 20.dp, color = Ink.Text, stroke = 2.4f) }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        if (searchTop) { searchBar(); filters() }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (ui.query.isNotEmpty()) SearchResultsList(results, data, apps, dots, ui, actions, closeConnection)
            else AllApps(visible, data, mode, dots, allowed != null, ui, actions, closeConnection) { progress.value }
        }
        if (!searchTop) { filters(); searchBar() }
    }
}

private fun copy(context: Context, text: String, ui: UiState) {
    val cm = context.getSystemService(ClipboardManager::class.java)
    cm?.setPrimaryClip(ClipData.newPlainText("Result", text.replace(",", "")))
    ui.toast("Copied $text")
}

@Composable
private fun AllApps(
    apps: List<AppEntry>,
    data: LauncherData,
    mode: Mode,
    dots: Set<String>,
    focusOn: Boolean,
    ui: UiState,
    actions: Actions,
    connection: NestedScrollConnection,
    progress: () -> Float,
) {
    val settings = data.settings
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val columns = settings.columns
    // The drawer stays built between opens, so its place would stick. Every time it closes, it goes
    // back to the top, so the next swipe always opens on your favorites.
    LaunchedEffect(grid) {
        snapshotFlow { progress() <= 0.001f }
            .distinctUntilChanged()
            .collect { closed -> if (closed && (grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 0)) grid.scrollToItem(0) }
    }

    // Section starts: letters for personal apps, then Work and Private.
    data class Section(val key: String, val label: String, val apps: List<AppEntry>)
    val sections = remember(apps, data.renames) {
        val out = ArrayList<Section>()
        Profile.entries.forEach { profile ->
            val list = apps.filter { it.profile == profile }
            if (list.isEmpty()) return@forEach
            if (profile == Profile.PERSONAL) {
                list.groupBy { letterOf(data.labelOf(it.key, it.label)) }.toSortedMap(compareBy<String> { if (it == "#") "{" else it })
                    .forEach { (letter, group) -> out += Section(letter, letter, group) }
            } else {
                out += Section(profile.name, if (profile == Profile.WORK) "Work" else "Private", list)
            }
        }
        out
    }
    // A to Z as an index (one app per line, the letter in the margin) or as a grid with letter rows.
    val asList = data.settings.drawerList && !mode.minimal
    // Index of each section's first item in the grid, for the letter scrubber.
    val headerIndex = remember(sections, asList) {
        var i = 0
        val map = LinkedHashMap<String, Int>()
        sections.forEach { s -> map[s.key] = i; i += (if (asList) 0 else 1) + s.apps.size }
        map
    }
    // The minimal look lists names only, one per line.
    val textOnly = mode.minimal
    val byKey = remember(apps) { apps.associateBy { it.key } }
    // Favorites: yours first, then (optionally) apps you use often that aren't already on the home screen.
    val favorites = remember(data, mode.id, apps, textOnly, focusOn) {
        if (textOnly || focusOn) emptyList() else {
            val installed = byKey.keys
            val pinned = data.pinnedOf(mode).toSet()
            val homeRow = if (data.settings.frequentRow)
                FrequentRow.shown(data.frequent, FrequentRow.ranking(data, pinned, installed, mode.id), pinned, installed, columns, data.hidden + data.notFrequent) else emptyList()
            DrawerFavorites.shown(data, pinned + homeRow, installed, data.favoritesLimit())
        }
    }
    val favoriteKeys = favorites
    val tags = remember(data.tags, textOnly, focusOn) { if (textOnly || focusOn) emptyList() else data.allTags() }
    val tag = ui.drawerTag?.takeIf { it in tags }
    val tagged = remember(tag, apps, data.tags, data.renames) {
        if (tag == null) emptyList()
        else apps.filter { tag in data.tags[it.key].orEmpty() }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { data.labelOf(it.key, it.label) })
    }
    val drag = remember { FavoriteDrag() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val accent = LocalAccent.current
    val onPhoto = LocalOnPhoto.current

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (textOnly) 1 else columns),
            state = grid,
            contentPadding = PaddingValues(start = if (textOnly) 20.dp else 12.dp, end = if (textOnly) 34.dp else 12.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (textOnly || asList) 0.dp else 18.dp),
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(connection)
                .pointerInput(Unit) {
                    detectTapGestures(onPress = { focusManager.clearFocus(); keyboard?.hide() })
                },
        ) {
            if (focusOn) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "focus") {
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineIcon(Glyph.mode(mode.icon), size = 18.dp, color = LocalAccent.current)
                        Text("  ${mode.name} shows only its apps", style = Type.small.copy(color = Ink.Text2), modifier = Modifier.weight(1f))
                        Text("Show all", style = Type.small.copy(color = LocalAccent.current, fontWeight = FontWeight.Medium),
                            modifier = Modifier.tap { ui.showAllApps = true })
                    }
                }
            }
            // The card: your favorites (or a tag's apps) five across, with the tags and the edit button
            // along its bottom edge, as in Kvaesitso.
            if (!textOnly && !focusOn) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "card") {
                    val shown = if (tag != null) tagged else favorites.mapNotNull { byKey[it] }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .glass(RoundedCornerShape(30.dp), weight = 1.6f)
                            .padding(start = 6.dp, end = 6.dp, top = 20.dp, bottom = 12.dp),
                    ) {
                        if (shown.isEmpty()) {
                            Text(
                                if (tag != null) "No apps with this tag yet. Long-press an app, then Tags." else "Long-press an app and choose Add to drawer favorites, or tap the pencil.",
                                style = Type.small.copy(color = Ink.Text2),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                        shown.chunked(columns).forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                                row.forEach { app ->
                                    if (tag == null) {
                                        FavoriteCell(app, data, dots, ui, actions, progress, drag, favoriteKeys, Modifier.weight(1f)) { moved, target ->
                                            Haptics.confirm(view)
                                            actions.store.update { d -> d.copy(drawerFavorites = DrawerFavorites.move(favoriteKeys, d.drawerFavorites, moved, target)) }
                                        }
                                    } else {
                                        DrawerIcon(app, data, dots, ui, actions, progress, Modifier.weight(1f))
                                    }
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Chip("Favorites", selected = tag == null, icon = Glyph.star) {
                                    Haptics.tick(view); ui.drawerTag = null
                                }
                                tags.forEach { t ->
                                    Chip(t, selected = t == tag, icon = Glyph.tag) {
                                        Haptics.tick(view); ui.drawerTag = if (t == tag) null else t
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .semantics { contentDescription = "Edit favorites" }
                                    .tap(label = "Edit favorites") { ui.sheet = Sheet.PickApps(PickPurpose.DrawerFavorites) },
                                contentAlignment = Alignment.Center,
                            ) { LineIcon(Glyph.pencil, size = 20.dp, color = Ink.Text, stroke = 1.9f) }
                        }
                    }
                }
            }
            if (!textOnly && !focusOn) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "allLabel") {
                    Text("All apps", style = Type.label.copy(color = if (onPhoto) Ink.Text2 else Ink.Faint),
                        modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 4.dp))
                }
            }
            run {
                if (asList) sections.forEach { section ->
                    section.apps.forEachIndexed { i, app ->
                        item(span = { GridItemSpan(maxLineSpan) }, key = app.key) {
                            IndexRow(app, if (i == 0) section.label else null, data, dots, ui, actions, progress, Modifier.animateItem())
                        }
                    }
                } else sections.forEach { section ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "h_" + section.key) {
                        Text(section.label, style = Type.label.copy(color = if (onPhoto) Ink.Muted else Ink.Ghost),
                            modifier = Modifier.padding(start = 10.dp, top = 6.dp))
                    }
                    section.apps.forEach { app ->
                        item(key = app.key) {
                            if (textOnly) DrawerName(app, data, ui, actions, progress, Modifier.animateItem())
                            else DrawerIcon(app, data, dots, ui, actions, progress, Modifier.animateItem())
                        }
                    }
                }
            }
        }

        // Letter scrubber on the right edge, with a tick under your thumb at each letter.
        val letters = sections.map { it.key }.filter { it.length == 1 }
        // Items above A to Z: the focus note, or the favorites card and the "All apps" label.
        val offset = (if (focusOn) 1 else 0) + (if (!textOnly && !focusOn) 2 else 0)
        // The letters show once A to Z is on screen, so they never sit on top of the favorites card.
        val inAtoZ by remember(offset) { derivedStateOf { grid.firstVisibleItemIndex >= offset - 1 && grid.firstVisibleItemIndex > 0 || offset == 0 } }
        if (letters.size > 4 && inAtoZ) {
            var current by remember { mutableStateOf("") }
            var height by remember { mutableIntStateOf(1) }
            fun jump(y: Float) {
                val i = ((y / height) * letters.size).toInt().coerceIn(0, letters.size - 1)
                val letter = letters[i]
                if (letter != current) {
                    current = letter
                    Haptics.tick(view)
                    headerIndex[letter]?.let { idx -> scope.launch { grid.scrollToItem(idx + offset) } }
                }
            }
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
                    .width(24.dp)
                    .onSizeChanged { height = it.height.coerceAtLeast(1) }
                    .pointerInput(letters) {
                        detectVerticalDragGestures(
                            onDragStart = { jump(it.y) },
                            onDragEnd = { current = "" },
                            onDragCancel = { current = "" },
                        ) { change, _ -> change.consume(); jump(change.position.y) }
                    }
                    .pointerInput(letters) { detectTapGestures { jump(it.y); current = "" } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                letters.forEach { l ->
                    Text(
                        l,
                        style = Type.tiny.copy(
                            fontSize = 10.sp, lineHeight = 15.sp,
                            color = if (l == current) LocalAccent.current else Ink.Faint,
                            fontWeight = if (l == current) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                    )
                }
            }
            // The big letter bubble while scrubbing.
            AnimatedVisibility(
                visible = current.isNotEmpty(),
                enter = fadeIn(Motion.effects()),
                exit = fadeOut(Motion.effects()),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Box(
                    Modifier.size(96.dp).clip(RoundedCornerShape(30.dp)).background(Color(0xE6141414)).border(1.dp, Ink.Line2, RoundedCornerShape(30.dp)),
                    contentAlignment = Alignment.Center,
                ) { Text(current, style = Type.big.copy(fontSize = 44.sp, color = LocalAccent.current)) }
            }
        }
    }
}

private fun letterOf(label: String): String {
    val c = label.trim().firstOrNull()?.uppercaseChar() ?: return "#"
    val n = dev.bags156.launcher.search.Fuzzy.normalize(c.toString()).uppercase().firstOrNull() ?: c
    return if (n in 'A'..'Z') n.toString() else "#"
}

/**
 * One app in the drawer grid. As the drawer opens, icons lower on the screen travel a little
 * further, so the grid settles in a soft cascade that tracks your thumb.
 */
@Composable
private fun DrawerIcon(
    app: AppEntry,
    data: LauncherData,
    dots: Set<String>,
    ui: UiState,
    actions: Actions,
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    var y by remember { mutableFloatStateOf(0f) }
    Box(
        modifier
            .fillMaxWidth()
            .onPlaced { y = it.positionInRoot().y }
            .graphicsLayer {
                val p = progress()
                translationY = (1f - p) * y * 0.14f
                alpha = (p * 1.6f - 0.4f).coerceIn(0f, 1f)
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        AppIcon(
            app, data.labelOf(app.key, app.label), 52.dp, data.settings.iconStyle,
            showLabel = data.settings.showLabels,
            dot = data.settings.notificationDots && app.pkg in dots,
            onLongClick = { ui.sheet = Sheet.AppMenu(app.key) },
        ) { bounds -> actions.launch(app, bounds) }
    }
}

/** Which favorite is being dragged, how far, and the favorite it's over. */
private class FavoriteDrag {
    var key by mutableStateOf<String?>(null)
    var offset by mutableStateOf(Offset.Zero)
    var over by mutableStateOf<String?>(null)
    val bounds = androidx.compose.runtime.mutableStateMapOf<String, Rect>()
}

/**
 * A favorite in the drawer. Tap opens it. Hold: let go for its menu, or keep moving to drag it to
 * another spot among your favorites.
 */
@Composable
private fun FavoriteCell(
    app: AppEntry,
    data: LauncherData,
    dots: Set<String>,
    ui: UiState,
    actions: Actions,
    progress: () -> Float,
    drag: FavoriteDrag,
    order: List<String>,
    modifier: Modifier = Modifier,
    onMove: (key: String, target: Int) -> Unit,
) {
    val view = LocalView.current
    val accent = LocalAccent.current
    val currentOrder by rememberUpdatedState(order)
    val dragging = drag.key == app.key
    val over = drag.key != null && drag.over == app.key
    Box(
        modifier
            .fillMaxWidth()
            .zIndex(if (dragging) 2f else 0f)
            .onGloballyPositioned { drag.bounds[app.key] = it.boundsInRoot() }
            .pointerInput(app.key) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (!awaitStill(down)) return@awaitEachGesture
                    Haptics.press(view)
                    // From here the gesture is the favorite's: nothing below it taps or scrolls.
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            moved = true
                            drag.key = app.key
                        }
                        if (moved) {
                            drag.offset = change.position - down.position
                            val at = (drag.bounds[app.key]?.topLeft ?: Offset.Zero) + change.position
                            val target = currentOrder.firstOrNull { k -> k != app.key && drag.bounds[k]?.contains(at) == true }
                            if (target != drag.over) { drag.over = target; if (target != null) Haptics.tick(view) }
                        }
                    }
                    if (moved) {
                        val target = drag.over
                        drag.key = null
                        drag.offset = Offset.Zero
                        drag.over = null
                        if (target != null) onMove(app.key, currentOrder.indexOf(target))
                    } else {
                        ui.sheet = Sheet.AppMenu(app.key)
                    }
                }
            }
            .graphicsLayer {
                val p = progress()
                alpha = (p * 1.6f - 0.4f).coerceIn(0f, 1f)
                if (dragging) {
                    translationX = drag.offset.x
                    translationY = drag.offset.y
                    scaleX = 1.12f; scaleY = 1.12f
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        if (over) Box(Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(accent.copy(alpha = 0.18f)))
        AppIcon(
            app, data.labelOf(app.key, app.label), 52.dp, data.settings.iconStyle,
            showLabel = data.settings.showLabels,
            dot = data.settings.notificationDots && app.pkg in dots,
        ) { bounds -> actions.launch(app, bounds) }
    }
}

/** True once the finger has stayed put for a long-press; false if it lifted or moved first. */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.awaitStill(
    down: androidx.compose.ui.input.pointer.PointerInputChange,
): Boolean {
    val result = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var still = true
        while (still) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val c = event.changes.firstOrNull { it.id == down.id }
            still = c != null && c.pressed && (c.position - down.position).getDistance() <= viewConfiguration.touchSlop
        }
        false
    }
    return result == null
}

/**
 * One line of the A to Z index: the letter in the margin on the first app of each letter, then the
 * icon and the name. Tap opens, long-press for the menu.
 */
@Composable
private fun IndexRow(
    app: AppEntry,
    letter: String?,
    data: LauncherData,
    dots: Set<String>,
    ui: UiState,
    actions: Actions,
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val label = data.labelOf(app.key, app.label)
    val onPhoto = LocalOnPhoto.current
    val accent = LocalAccent.current
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = (progress() * 1.6f - 0.4f).coerceIn(0f, 1f) }
            .padding(top = if (letter != null) 10.dp else 0.dp)
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .clip(RoundedCornerShape(16.dp))
            .semantics { contentDescription = label }
            .tap(onLongClick = { ui.sheet = Sheet.AppMenu(app.key) }, label = label) { actions.launch(app, bounds) }
            .padding(top = 7.dp, bottom = 7.dp, end = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.CenterStart) {
            if (letter != null) Text(
                letter,
                style = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = if (onPhoto) Ink.Text2 else Ink.Muted)
                    .onPhoto(onPhoto),
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Box {
            AppIcon(app, label, 42.dp, data.settings.iconStyle, showLabel = false, dot = false, onLongClick = { ui.sheet = Sheet.AppMenu(app.key) }) { b ->
                actions.launch(app, b)
            }
        }
        Spacer(Modifier.width(16.dp))
        Text(label, style = Type.body.copy(fontSize = 16.sp, color = Ink.Text).onPhoto(onPhoto), maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (data.settings.notificationDots && app.pkg in dots) {
            Box(Modifier.padding(end = 8.dp).size(8.dp).clip(CircleShape).background(accent))
        }
    }
}

/** One app in the minimal drawer: its name, nothing else. */
@Composable
private fun DrawerName(app: AppEntry, data: LauncherData, ui: UiState, actions: Actions, progress: () -> Float, modifier: Modifier = Modifier) {
    val label = data.labelOf(app.key, app.label)
    Text(
        label,
        style = Type.body.copy(fontSize = 22.sp, fontWeight = FontWeight.Light, color = Ink.Text),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = (progress() * 1.6f - 0.4f).coerceIn(0f, 1f) }
            .semantics { contentDescription = label }
            .tap(onLongClick = { ui.sheet = Sheet.AppMenu(app.key) }, label = label) { actions.launch(app, null) }
            .padding(vertical = 9.dp),
    )
}

/* -------------------------------------------------------------- Results -------------------------------------------------------------- */

@Composable
private fun SearchResultsList(
    r: SearchResults,
    data: LauncherData,
    allApps: List<AppEntry>,
    dots: Set<String>,
    ui: UiState,
    actions: Actions,
    connection: NestedScrollConnection,
) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    val list = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    var topUsed = false
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, if (data.settings.drawerSearchTop) Alignment.Top else Alignment.Bottom),
        modifier = Modifier.fillMaxSize().nestedScroll(connection),
    ) {
        r.calc?.let { c ->
            animated(key = "calc") {
                ResultLabel("Calculator")
                Card(border = accent.dim(), modifier = Modifier.fillMaxWidth().tap { copy(context, c.display, ui) }) {
                    Text(c.expression, style = Type.small)
                    Text("= " + c.display, style = Type.big.copy(fontSize = 38.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Tap to copy", style = Type.tiny, modifier = Modifier.padding(top = 4.dp))
                }
            }
            topUsed = true
        }
        r.conversion?.let { conv ->
            val highlightConv = !topUsed
            animated(key = "conv") {
                ResultLabel("Unit converter")
                val (unit, value) = conv.headline
                Card(border = if (highlightConv) accent.dim() else null, modifier = Modifier.fillMaxWidth().tap {
                    copy(context, UnitConverter.format(value) + " " + unit.symbol, ui)
                }) {
                    Text("${UnitConverter.format(conv.value)} ${conv.from.symbol} equals", style = Type.small)
                    Text("${UnitConverter.format(value)} ${unit.symbol}", style = Type.big.copy(fontSize = 38.sp))
                    val others = conv.results.drop(1).joinToString(" · ") { "${UnitConverter.format(it.second)} ${it.first.symbol}" }
                    Text(if (others.isNotEmpty()) "$others · tap to copy" else "Tap to copy", style = Type.tiny, modifier = Modifier.padding(top = 4.dp))
                }
            }
            topUsed = true
        }
        if (r.actions.isNotEmpty()) {
            val highlightAction = !topUsed
            animated(key = "actionsLabel") { ResultLabel("Quick actions") }
            r.actions.forEachIndexed { i, a ->
                animated(key = "qa$i") {
                    val (icon, text) = actionText(a)
                    ResultRow(icon, text, highlight = i == 0 && highlightAction) { actions.open(Providers.quickActionIntent(a)) }
                }
            }
            topUsed = true
        }
        if (r.apps.isNotEmpty()) {
            val hintEnter = !topUsed
            animated(key = "appsLabel") { ResultLabel("Apps") }
            animated(key = "apps") { Column {
                val cols = data.settings.columns
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    r.apps.chunked(cols).take(3).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { app ->
                                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                    AppIcon(
                                        app, data.labelOf(app.key, app.label), 52.dp, data.settings.iconStyle,
                                        showLabel = true,
                                        dot = data.settings.notificationDots && app.pkg in dots,
                                        onLongClick = { ui.sheet = Sheet.AppMenu(app.key) },
                                    ) { bounds -> keyboard?.hide(); actions.launch(app, bounds) }
                                }
                            }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                if (hintEnter) Text("Press Enter to open ${data.labelOf(r.apps.first().key, r.apps.first().label)}",
                    style = Type.tiny.copy(color = accent), modifier = Modifier.padding(top = 10.dp, start = 4.dp))
            } }
        }
        r.tags.forEach { (tag, tagged) ->
            animated(key = "tag_$tag") {
                ResultRow(Glyph.tag, "Tag: $tag · ${tagged.size} app${if (tagged.size == 1) "" else "s"}") { ui.query = tag }
            }
        }
        if (r.shortcuts.isNotEmpty()) {
            animated(key = "scLabel") { ResultLabel("Shortcuts") }
            r.shortcuts.forEach { s ->
                animated(key = "sc_" + s.id) {
                    val app = allApps.firstOrNull { it.pkg == s.pkg && it.userSerial == s.userSerial }
                    ResultRow(Glyph.bolt, (app?.let { data.labelOf(it.key, it.label) + " › " } ?: "") + s.label) {
                        actions.apps.shortcutInfo(s.id)?.let { actions.launchShortcut(it) }
                    }
                }
            }
        }
        if (r.contacts.isNotEmpty()) {
            animated(key = "pLabel") { ResultLabel("People") }
            r.contacts.forEach { c ->
                animated(key = "p_${c.id}") { ContactRow(c, actions) }
            }
        }
        if (r.events.isNotEmpty()) {
            animated(key = "eLabel") { ResultLabel("Calendar") }
            r.events.forEach { e ->
                animated(key = "e_${e.id}_${e.begin}") {
                    ResultRow(Glyph.calendar, e.title, Providers.whenText(e)) { actions.open(Providers.eventIntent(e)) }
                }
            }
        }
        if (r.settings.isNotEmpty()) {
            animated(key = "sLabel") { ResultLabel("Settings") }
            r.settings.forEach { s ->
                animated(key = "s_" + s.label) {
                    ResultRow(Glyph.gear, s.label) { actions.open(Intent(s.action), "That setting isn't available on this phone") }
                }
            }
        }
        if (r.hiddenMatches.isNotEmpty()) {
            animated(key = "hLabel") { ResultLabel("Hidden apps") }
            r.hiddenMatches.forEach { app ->
                animated(key = "hid_" + app.key) {
                    ResultRow(Glyph.eyeOff, data.labelOf(app.key, app.label), "Hidden from the drawer · tap to open") { actions.launch(app) }
                }
            }
        }
        if (r.isEmpty && r.query.isNotEmpty()) {
            animated(key = "none") {
                Text("Nothing on your phone matches “${r.query}”.", style = Type.small, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp))
            }
        }
        r.web.forEach { w ->
            animated(key = "web_" + w.label) {
                ResultRow(Glyph.globe, "Search ${w.label} for “${w.query}”", subtle = true) { actions.open(Providers.webIntent(w.template, w.query)) }
            }
        }
    }
}

private fun LazyListScope.animated(key: Any, content: @Composable () -> Unit) =
    item(key = key) { Box(Modifier.animateItem()) { content() } }

private fun actionText(a: QuickAction): Pair<String, String> = when (a) {
    is QuickAction.Call -> Glyph.phone to "Call ${a.number}"
    is QuickAction.Message -> Glyph.message to "Text ${a.number}"
    is QuickAction.Email -> Glyph.mail to "Email ${a.address}"
    is QuickAction.AddContact -> Glyph.personPlus to "Add to contacts"
    is QuickAction.OpenUrl -> Glyph.link to "Open ${a.url.removePrefix("https://").removePrefix("http://")}"
    is QuickAction.Alarm -> Glyph.alarm to "Set alarm for ${QuickActions.clock(a.hour, a.minute)}"
    is QuickAction.Timer -> Glyph.timer to "Start a ${QuickActions.span(a.seconds)} timer"
    is QuickAction.Event -> Glyph.calendar to "New event ${if (a.tomorrow) "tomorrow" else "today"} at ${QuickActions.clock(a.hour, a.minute)}"
}

@Composable
private fun ResultLabel(text: String) {
    // Readable over bright photos too: lighter text with the photo shadow.
    val onPhoto = LocalOnPhoto.current
    Text(text, style = Type.label.copy(color = if (onPhoto) Ink.Text2 else Ink.Faint).onPhoto(onPhoto),
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))
}

@Composable
private fun ResultRow(icon: String, title: String, subtitle: String? = null, highlight: Boolean = false, subtle: Boolean = false, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (subtle) Modifier.clip(RoundedCornerShape(20.dp))
                else Modifier.glass(RoundedCornerShape(20.dp), edgeColor = if (highlight) accent.dim(0.7f) else null)
            )
            .tap(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (subtitle != null) 11.dp else 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LineIcon(icon, size = 20.dp, color = if (highlight) accent else Ink.Text2)
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.body.copy(color = if (subtle) Ink.Text2 else Ink.Text), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ContactRow(c: dev.bags156.launcher.search.ContactHit, actions: Actions) {
    val context = LocalContext.current
    val photo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, c.photo) {
        value = c.photo?.let { uri ->
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
                }.getOrNull()?.asImageBitmap()
            }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(20.dp))
            .tap { actions.open(Intent(Intent.ACTION_VIEW, c.lookupUri)) }
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Ink.Raised), contentAlignment = Alignment.Center) {
            val p = photo
            if (p != null) Image(p, null, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Text(monogram(c.name), style = Type.small.copy(color = Ink.Text, fontWeight = FontWeight.Medium))
        }
        Column(Modifier.weight(1f)) {
            Text(c.name, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.phone != null) Text(c.phone, style = Type.tiny, maxLines = 1)
        }
        if (c.phone != null) {
            Box(Modifier.size(42.dp).clip(CircleShape).tap(label = "Text") {
                actions.open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(c.phone))))
            }, contentAlignment = Alignment.Center) { LineIcon(Glyph.message, size = 19.dp, color = Ink.Text2) }
            Box(Modifier.size(42.dp).clip(CircleShape).tap(label = "Call") {
                actions.open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(c.phone))))
            }, contentAlignment = Alignment.Center) { LineIcon(Glyph.phone, size = 19.dp, color = Ink.Text2) }
        }
    }
}
