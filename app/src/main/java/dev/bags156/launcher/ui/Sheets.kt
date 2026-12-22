package dev.bags156.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import dev.bags156.launcher.data.ActionKind
import dev.bags156.launcher.data.TriggerKind
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.AppsDisplay
import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.BlockSize
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.Gesture
import dev.bags156.launcher.data.GestureAction
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.data.newId
import dev.bags156.launcher.launcherApp
import dev.bags156.launcher.search.Fuzzy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun Sheets(data: LauncherData, mode: Mode, apps: List<AppEntry>, ui: UiState, actions: Actions) {
    val sheet = ui.sheet ?: return
    val editMode = data.mode(ui.editModeId.ifEmpty { mode.id }) ?: mode
    val close = { ui.sheet = null }
    LauncherSheet(onDismiss = close) {
        when (sheet) {
            Sheet.AddBlock -> AddBlockSheet(mode, ui, actions)
            is Sheet.BlockSettings -> mode.blocks.firstOrNull { it.id == sheet.blockId }?.let { BlockSettingsSheet(it, mode, data, ui, actions) }
            is Sheet.AppMenu -> apps.firstOrNull { it.key == sheet.appKey }?.let { AppMenuSheet(it, sheet, data, mode, ui, actions) }
            Sheet.WidgetPicker -> WidgetPickerSheet(ui, actions)
            is Sheet.PickApps -> PickAppsSheet(sheet.purpose, data, mode, editMode, apps, ui, actions)
            Sheet.ModeMenu -> ModeMenuSheet(data, mode, ui, actions)
            is Sheet.Folder -> mode.blocks.firstOrNull { it.id == sheet.blockId }?.let { FolderSheet(it, data, apps, ui, actions) }
            is Sheet.GesturePick -> GesturePickSheet(sheet.gesture, data, apps, ui, actions)
            is Sheet.Rename -> apps.firstOrNull { it.key == sheet.appKey }?.let { RenameSheet(it, data, ui, actions) }
            is Sheet.Tags -> apps.firstOrNull { it.key == sheet.appKey }?.let { TagsSheet(it, data, ui, actions) }
        }
    }
}

/* ------------------------------------------------------------- Add block ------------------------------------------------------------- */

private data class BlockChoice(val type: BlockType, val title: String, val description: String, val icon: String)

@Composable
private fun AddBlockSheet(mode: Mode, ui: UiState, actions: Actions) {
    SheetTitle("Add a block", "To ${mode.name}. Drag it into place afterwards.")
    val choices = listOf(
        BlockChoice(BlockType.APPS, "Apps", "A row, a grid, or a folder", Glyph.apps),
        BlockChoice(BlockType.WIDGET, "Android widget", "Any widget from your apps", Glyph.widgets),
        BlockChoice(BlockType.NOTE, "Note", "Checklists and Markdown", Glyph.note),
        BlockChoice(BlockType.MEDIA, "Now playing", "Shows while something plays and briefly after", Glyph.music),
        BlockChoice(BlockType.CALENDAR, "Coming up", "Your next events", Glyph.calendar),
        BlockChoice(BlockType.SIGNALS, "Your apps", "Car, readiness and mug at a glance", Glyph.bolt),
        BlockChoice(BlockType.FREQUENT, "Frequent apps", "Fills itself as you go", Glyph.sparkle),
        BlockChoice(BlockType.CLOCK, "Clock", "With greeting and smart line", Glyph.clock),
    )
    FlowRow(
        maxItemsInEachRow = 2,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        choices.forEach { c ->
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF151515))
                    .border(1.dp, Color(0xFF262626), RoundedCornerShape(20.dp))
                    .tap(label = c.title) {
                        when (c.type) {
                            BlockType.WIDGET -> ui.sheet = Sheet.WidgetPicker
                            BlockType.APPS -> {
                                val b = Block(id = newId(), type = BlockType.APPS)
                                actions.store.updateMode(mode.id) { it.copy(blocks = it.blocks + b) }
                                ui.sheet = Sheet.PickApps(PickPurpose.BlockApps(b.id))
                            }
                            else -> {
                                val b = Block(
                                    id = newId(), type = c.type,
                                    title = when (c.type) {
                                        BlockType.FREQUENT -> "Frequent"
                                        BlockType.NOTE -> "Note"
                                        else -> ""
                                    },
                                )
                                actions.store.updateMode(mode.id) { it.copy(blocks = it.blocks + b) }
                                ui.sheet = null
                            }
                        }
                    }
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFF1E1E1E)).border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center,
                ) { LineIcon(c.icon, size = 17.dp, color = LocalAccent.current) }
                Text(c.title, style = Type.body.copy(fontWeight = FontWeight.Medium))
                Text(c.description, style = Type.tiny.copy(lineHeight = 16.sp))
            }
        }
        if (choices.size % 2 == 1) Spacer(Modifier.weight(1f))
    }
}

/* ----------------------------------------------------------- Block settings ----------------------------------------------------------- */

@Composable
private fun BlockSettingsSheet(block: Block, mode: Mode, data: LauncherData, ui: UiState, actions: Actions) {
    val update: ((Block) -> Block) -> Unit = { t -> actions.store.updateBlock(mode.id, block.id, t) }
    when (block.type) {
        BlockType.APPS -> {
            SheetTitle(block.title.ifBlank { "Apps" })
            var title by remember { mutableStateOf(block.title) }
            TextInput(title, { title = it; update { b -> b.copy(title = it) } }, "Title (optional)")
            Spacer(Modifier.height(16.dp))
            SectionLabel("Show as")
            Segmented(
                listOf(AppsDisplay.ROW to "Row", AppsDisplay.GRID to "Grid", AppsDisplay.FOLDER to "Folder"),
                block.display,
                { d -> update { b -> b.copy(display = d, size = if (d == AppsDisplay.FOLDER) BlockSize.HALF else b.size) } },
            )
            Spacer(Modifier.height(16.dp))
            GhostButton("Choose apps (${block.apps.size})", Modifier.fillMaxWidth(), icon = Glyph.apps) {
                ui.sheet = Sheet.PickApps(PickPurpose.BlockApps(block.id))
            }
        }
        BlockType.NOTE -> {
            SheetTitle("Note")
            var title by remember { mutableStateOf(block.title) }
            TextInput(title, { title = it; update { b -> b.copy(title = it) } }, "Title")
        }
        BlockType.WIDGET -> {
            SheetTitle("Widget")
            SectionLabel("Height")
            var h by remember { mutableStateOf(block.heightDp.toFloat()) }
            LauncherSlider(h, { h = it; update { b -> b.copy(heightDp = it.toInt()) } }, 80f..480f, label = "Widget height")
            Text("${h.toInt()} dp", style = Type.tiny)
        }
        BlockType.CLOCK -> {
            SheetTitle("Clock", "The style is set in Look, for every mode.")
            SettingRow("Greeting", "“${greeting(java.time.LocalDateTime.now(), data.settings.name)}”") {
                Toggle(block.showGreeting, { v -> update { it.copy(showGreeting = v) } }, "Greeting")
            }
            SettingRow("Line under the clock", "Date, plus music, alarms, charging or your next event") {
                Toggle(block.showSmartLine, { v -> update { it.copy(showSmartLine = v) } }, "Line under the clock")
            }
            Spacer(Modifier.height(8.dp))
            GhostButton("Clock style", Modifier.fillMaxWidth(), icon = Glyph.palette) { ui.sheet = null; ui.page = Page.LOOK }
        }
        BlockType.FREQUENT -> {
            SheetTitle("Frequent apps")
            var title by remember { mutableStateOf(block.title) }
            TextInput(title, { title = it; update { b -> b.copy(title = it) } }, "Title (optional)")
        }
        else -> SheetTitle("Nothing to set here")
    }
}

/* ------------------------------------------------------------- App menu ------------------------------------------------------------- */

@Composable
private fun AppMenuSheet(app: AppEntry, sheet: Sheet.AppMenu, data: LauncherData, mode: Mode, ui: UiState, actions: Actions) {
    val context = LocalContext.current
    val label = data.labelOf(app.key, app.label)
    val shortcuts by produceState<List<ShortcutInfo>>(emptyList(), app.key) {
        value = withContext(Dispatchers.IO) { actions.apps.shortcutsFor(app) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)) {
        AppIcon(app, label, 52.dp, data.settings.iconStyle, showLabel = false) { b -> ui.sheet = null; actions.launch(app, b) }
        Column(Modifier.weight(1f)) {
            Text(label, style = Type.title.copy(fontSize = 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val tags = data.tags[app.key].orEmpty()
            Text(if (tags.isEmpty()) app.pkg else tags.joinToString(" · ") { "#$it" }, style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (shortcuts.isNotEmpty()) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF151515)).border(1.dp, Color(0xFF262626), RoundedCornerShape(20.dp))
        ) {
            shortcuts.forEachIndexed { i, s ->
                if (i > 0) Hairline()
                ShortcutRow(s, actions) { ui.sheet = null; actions.launchShortcut(s) }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
    val owner = data.pinnedOwner(mode)
    val inDock = app.key in owner.dock
    val limit = data.pinnedLimit()
    val rows = buildList<Triple<String, String, () -> Unit>> {
        if (sheet.blockId != null) add(Triple(Glyph.minus, "Remove from this block") {
            actions.store.updateBlock(mode.id, sheet.blockId) { b -> b.copy(apps = b.apps - app.key) }
            ui.sheet = null
        })
        add(Triple(if (inDock) Glyph.minus else Glyph.plus, if (inDock) "Unpin from home" else "Pin to home") {
            // Only apps still installed take a place; a pin left by an uninstalled app doesn't block a new one.
            val installed = actions.apps.apps.value.mapTo(HashSet()) { it.key }
            if (!inDock && owner.dock.count { it in installed } >= limit) {
                ui.toast("Your pinned rows are full. Unpin an app or add a row in Settings.")
            } else {
                actions.store.updateMode(owner.id) { m -> m.copy(dock = if (inDock) m.dock - app.key else (m.dock + app.key).distinct()) }
            }
            ui.sheet = null
        })
        val favorite = app.key in data.drawerFavorites
        add(Triple(Glyph.star, if (favorite) "Remove from drawer favorites" else "Add to drawer favorites") {
            if (!favorite && data.drawerFavorites.size >= data.favoritesLimit()) {
                ui.toast("Drawer favorites are full. Remove one or add a row in Look.")
            } else {
                actions.store.update { d ->
                    d.copy(drawerFavorites = if (favorite) d.drawerFavorites - app.key else (d.drawerFavorites + app.key).distinct())
                }
            }
            ui.sheet = null
        })
        add(Triple(Glyph.pencil, "Rename") { ui.sheet = Sheet.Rename(app.key) })
        add(Triple(Glyph.tag, "Tags") { ui.sheet = Sheet.Tags(app.key) })
        val pausing = app.key in data.settings.pauseApps
        add(Triple(Glyph.quiet, if (pausing) "Don't pause before opening" else "Pause before opening") {
            actions.store.updateSettings { s -> s.copy(pauseApps = if (pausing) s.pauseApps - app.key else s.pauseApps + app.key) }
            val on = data.modes.filter { it.pauseDistracting }.map { it.name }
            ui.toast(when {
                pausing -> "$label opens straight away again"
                on.isEmpty() -> "$label will pause in modes with Pause turned on. Turn it on in a mode's settings."
                else -> "$label pauses first in ${on.joinToString(", ")}"
            })
            ui.sheet = null
        })
        val offRow = app.key in data.notFrequent
        if (data.settings.frequentRow && app.key !in data.hidden && (offRow || !inDock)) add(Triple(if (offRow) Glyph.plus else Glyph.close,
            if (offRow) "Show in most used" else "Don't show in most used") {
            actions.store.update { d -> d.copy(notFrequent = if (offRow) d.notFrequent - app.key else d.notFrequent + app.key) }
            ui.toast(if (offRow) "$label can show in most used again" else "$label won't show in most used. It's still in your drawer.")
            ui.sheet = null
        })
        val hidden = app.key in data.hidden
        add(Triple(if (hidden) Glyph.eye else Glyph.eyeOff, if (hidden) "Show in the drawer" else "Hide from the drawer") {
            actions.store.update { d -> d.copy(hidden = if (hidden) d.hidden - app.key else d.hidden + app.key) }
            ui.toast(if (hidden) "$label is back in the drawer" else "$label is hidden. Search still finds it.")
            ui.sheet = null
        })
        add(Triple(Glyph.info, "App info") { ui.sheet = null; actions.apps.openAppInfo(app) })
        add(Triple(Glyph.trash, "Uninstall") {
            ui.sheet = null
            actions.open(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg)), "Couldn't start uninstalling")
        })
    }
    rows.forEach { (icon, text, onClick) ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).tap(onClick = onClick).padding(horizontal = 6.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LineIcon(icon, size = 19.dp, color = if (icon == Glyph.trash) Color(0xFFFF8A80) else Ink.Text2)
            Text(text, style = Type.body.copy(color = if (icon == Glyph.trash) Color(0xFFFF8A80) else Ink.Text))
        }
    }
}

@Composable
private fun ShortcutRow(info: ShortcutInfo, actions: Actions, onClick: () -> Unit) {
    val icon by produceState<ImageBitmap?>(null, info.id) { value = actions.apps.shortcutIcon(info) }
    Row(
        Modifier.fillMaxWidth().tap(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val i = icon
        if (i != null) Image(i, null, modifier = Modifier.size(26.dp)) else LineIcon(Glyph.bolt, size = 20.dp, color = Ink.Muted)
        Text(info.shortLabel?.toString().orEmpty(), style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RenameSheet(app: AppEntry, data: LauncherData, ui: UiState, actions: Actions) {
    var name by remember { mutableStateOf(data.renames[app.key] ?: app.label) }
    SheetTitle("Rename", "Search still finds “${app.label}”.")
    TextInput(name, { name = it }, app.label, onDone = {
        actions.store.update { d -> d.copy(renames = if (name.isBlank() || name == app.label) d.renames - app.key else d.renames + (app.key to name.trim())) }
        ui.sheet = null
    })
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GhostButton("Reset", Modifier.weight(1f)) {
            actions.store.update { d -> d.copy(renames = d.renames - app.key) }
            ui.sheet = null
        }
        PrimaryButton("Save", Modifier.weight(1f)) {
            actions.store.update { d -> d.copy(renames = if (name.isBlank() || name == app.label) d.renames - app.key else d.renames + (app.key to name.trim())) }
            ui.sheet = null
        }
    }
}

@Composable
private fun TagsSheet(app: AppEntry, data: LauncherData, ui: UiState, actions: Actions) {
    val label = data.labelOf(app.key, app.label)
    val current = data.tags[app.key].orEmpty()
    var input by remember { mutableStateOf("") }
    SheetTitle("Tags for $label", "Type a tag in search to see every app that has it.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (data.allTags() + current).distinct().forEach { tag ->
            Chip("#$tag", tag in current) {
                actions.store.update { d ->
                    val set = d.tags[app.key].orEmpty()
                    val next = if (tag in set) set - tag else set + tag
                    d.copy(tags = if (next.isEmpty()) d.tags - app.key else d.tags + (app.key to next))
                }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    TextInput(input, { input = it.replace(" ", "-").lowercase() }, "New tag", capitalize = false, onDone = {
        val tag = input.trim().trim('#')
        if (tag.isNotEmpty()) actions.store.update { d -> d.copy(tags = d.tags + (app.key to (d.tags[app.key].orEmpty() + tag))) }
        input = ""
    })
}

/* ----------------------------------------------------------- Widget picker ----------------------------------------------------------- */

@Composable
private fun WidgetPickerSheet(ui: UiState, actions: Actions) {
    val context = LocalContext.current
    val providers by produceState<List<Pair<String, List<AppWidgetProviderInfo>>>>(emptyList()) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            context.launcherApp.widgetManager.installedProviders
                .groupBy { it.provider.packageName }
                .map { (pkg, list) ->
                    val appLabel = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                    appLabel to list.sortedBy { it.loadLabel(pm) }
                }
                .sortedBy { it.first.lowercase() }
        }
    }
    var query by remember { mutableStateOf("") }
    SheetTitle("Widgets", "Pick one to place on your home screen.")
    TextInput(query, { query = it }, "Search widgets", capitalize = false)
    Spacer(Modifier.height(12.dp))
    // Typing an app's name shows all its widgets; typing a widget's name shows just the matching ones.
    val shown = if (query.isBlank()) providers else providers.mapNotNull { (appLabel, list) ->
        if (Fuzzy.score(query, appLabel) >= 500) appLabel to list
        else list.filter { w -> Fuzzy.score(query, w.loadLabel(context.packageManager)) >= 300 }
            .takeIf { it.isNotEmpty() }?.let { appLabel to it }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { (appLabel, list) ->
            item(key = "h_$appLabel") { Text(appLabel, style = Type.label.copy(color = Ink.Faint), modifier = Modifier.padding(top = 10.dp, start = 4.dp)) }
            items(list, key = { it.provider.flattenToString() + it.profile.hashCode() }) { info -> WidgetRow(info) { ui.sheet = null; actions.requestWidget(info) } }
        }
        if (providers.isEmpty()) item { Text("Looking for widgets…", style = Type.small) }
        else if (shown.isEmpty()) item { Text("No widgets match “$query”.", style = Type.small, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
    }
}

@Composable
private fun WidgetRow(info: AppWidgetProviderInfo, onClick: () -> Unit) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.densityDpi
    val preview by produceState<ImageBitmap?>(null, info.provider) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                (info.loadPreviewImage(context, density) ?: info.loadIcon(context, density))?.let { d ->
                    val w = d.intrinsicWidth.takeIf { it > 0 } ?: 256
                    val h = d.intrinsicHeight.takeIf { it > 0 } ?: 256
                    val scale = minOf(1f, 480f / maxOf(w, h))
                    d.toBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1)).asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val pm = context.packageManager
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF151515)).border(1.dp, Color(0xFF262626), RoundedCornerShape(20.dp))
            .tap(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(width = 96.dp, height = 64.dp).clip(RoundedCornerShape(12.dp)).background(Ink.Black), contentAlignment = Alignment.Center) {
            val p = preview
            if (p != null) Image(p, null, contentScale = ContentScale.Fit, modifier = Modifier.padding(4.dp))
            else LineIcon(Glyph.widgets, size = 22.dp, color = Ink.Ghost)
        }
        Column(Modifier.weight(1f)) {
            Text(info.loadLabel(pm), style = Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // minWidth and minHeight are in pixels; a home screen cell is about 70 dp wide less a 30 dp gap.
            val d = context.resources.displayMetrics.density
            fun cells(px: Int) = kotlin.math.ceil((px / d + 30f) / 70f).toInt().coerceIn(1, 8)
            val cells = "${cells(info.minWidth)} × ${cells(info.minHeight)}"
            Text(cells, style = Type.tiny)
        }
    }
}

/* ------------------------------------------------------------- App picker ------------------------------------------------------------ */

@Composable
private fun PickAppsSheet(purpose: PickPurpose, data: LauncherData, mode: Mode, editMode: Mode, apps: List<AppEntry>, ui: UiState, actions: Actions) {
    val single = purpose is PickPurpose.GestureApp || purpose is PickPurpose.DriveApp
    // Keep editing the same pin list if a schedule switches modes while the picker is open.
    val pinnedOwner = remember(purpose) { data.pinnedOwner(mode) }
    val initial: List<String> = when (purpose) {
        is PickPurpose.BlockApps -> mode.blocks.firstOrNull { it.id == purpose.blockId }?.apps.orEmpty()
        PickPurpose.Dock -> pinnedOwner.dock
        PickPurpose.DrawerFavorites -> data.drawerFavorites
        is PickPurpose.FocusApps -> data.mode(purpose.modeId)?.focusApps.orEmpty()
        is PickPurpose.GestureApp -> emptyList()
        is PickPurpose.DriveApp -> listOfNotNull(data.settings.driveApps[purpose.tile])
        PickPurpose.PauseApps -> data.settings.pauseApps.toList()
    }
    val chosen = remember { mutableStateListOf<String>().apply { addAll(initial) } }
    var query by remember { mutableStateOf("") }
    val title = when (purpose) {
        is PickPurpose.BlockApps -> "Choose apps"
        PickPurpose.Dock -> "Pinned apps for ${pinnedOwner.name}"
        PickPurpose.DrawerFavorites -> "Drawer favorites"
        is PickPurpose.FocusApps -> "Apps for ${data.mode(purpose.modeId)?.name ?: "this mode"}"
        is PickPurpose.GestureApp -> "Open which app?"
        is PickPurpose.DriveApp -> "Choose ${purpose.tile.label} app"
        PickPurpose.PauseApps -> "Apps to pause"
    }
    SheetTitle(title, when {
        single -> null
        purpose == PickPurpose.Dock -> "Tap in the order you want them. Up to ${data.pinnedLimit()}."
        purpose == PickPurpose.DrawerFavorites -> "Tap in the order you want them. Up to ${data.favoritesLimit()}."
        purpose == PickPurpose.PauseApps -> "Each one waits a few seconds before opening, in modes with Pause on."
        else -> "Tap in the order you want them."
    })
    TextInput(query, { query = it }, "Search", capitalize = false)
    if (purpose is PickPurpose.DriveApp) {
        SettingRow("Use automatic app", null, Glyph.car, onClick = {
            actions.store.updateSettings { it.copy(driveApps = it.driveApps - purpose.tile) }
            ui.sheet = null
        })
    }
    Spacer(Modifier.height(12.dp))
    val list = apps.filter { query.isBlank() || Fuzzy.score(query, data.labelOf(it.key, it.label)) > 0 }
        .sortedByDescending { if (query.isBlank()) 0 else Fuzzy.score(query, data.labelOf(it.key, it.label)) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
        items(list, key = { it.key }) { app ->
            val idx = chosen.indexOf(app.key)
            val accent = LocalAccent.current
            val bg by animateColorAsState(if (idx >= 0) accent.copy(alpha = 0.12f) else Color.Transparent, Motion.effects(), label = "pick")
            val select: () -> Unit = {
                when (purpose) {
                    is PickPurpose.GestureApp -> {
                        actions.store.updateSettings { s -> s.copy(gestures = s.gestures + (purpose.gesture to GestureAction(ActionKind.APP, app.key))) }
                        ui.sheet = null
                    }
                    is PickPurpose.DriveApp -> {
                        actions.store.updateSettings { it.copy(driveApps = it.driveApps + (purpose.tile to app.key)) }
                        ui.sheet = null
                    }
                    else -> if (idx >= 0) chosen.remove(app.key) else chosen.add(app.key)
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg)
                    .tap(onClick = select)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AppIcon(app, data.labelOf(app.key, app.label), 38.dp, data.settings.iconStyle, showLabel = false) { select() }
                Text(data.labelOf(app.key, app.label), style = Type.body, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!single) Box(
                    Modifier.size(24.dp).clip(CircleShape).background(if (idx >= 0) accent else Color.Transparent)
                        .border(1.5.dp, if (idx >= 0) accent else Ink.Line3, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (idx >= 0) Text("${idx + 1}", style = Type.tiny.copy(color = Ink.Black, fontWeight = FontWeight.SemiBold)) }
            }
        }
    }
    if (!single) {
        Spacer(Modifier.height(14.dp))
        PrimaryButton("Save", Modifier.fillMaxWidth()) {
            val picked = chosen.toList()
            when (purpose) {
                is PickPurpose.BlockApps -> actions.store.updateBlock(mode.id, purpose.blockId) { it.copy(apps = picked) }
                PickPurpose.Dock -> actions.store.updateMode(pinnedOwner.id) { it.copy(dock = picked.take(data.pinnedLimit())) }
                PickPurpose.DrawerFavorites -> actions.store.update { it.copy(drawerFavorites = picked.take(data.favoritesLimit())) }
                is PickPurpose.FocusApps -> actions.store.updateMode(purpose.modeId) { it.copy(focusApps = picked) }
                PickPurpose.PauseApps -> actions.store.updateSettings { it.copy(pauseApps = picked.toSet()) }
                is PickPurpose.GestureApp, is PickPurpose.DriveApp -> Unit
            }
            ui.sheet = null
        }
    }
}

/* -------------------------------------------------------------- Modes -------------------------------------------------------------- */

@Composable
private fun ModeMenuSheet(data: LauncherData, mode: Mode, ui: UiState, actions: Actions) {
    val accent = LocalAccent.current
    SheetTitle("Modes", if (data.manualMode.isEmpty()) "Switching on its own. Pick one to stay in it." else "Picked by hand. Go back to automatic any time.")
    // While Do Not Disturb is on: leave the quiet look without turning Do Not Disturb off (which a
    // schedule may not allow), or go back to it.
    val dndOn = dev.bags156.launcher.system.Dnd.since.collectAsState().value > 0L
    val quietMode = data.modes.drop(1).firstOrNull { it.enabled && it.trigger == TriggerKind.DND }
    if (dndOn && quietMode != null) {
        if (!data.quietDismissed) {
            ModeRow(Glyph.mode(data.modes.first().icon), "Leave ${quietMode.name} for now", "Full home screen until Do Not Disturb ends",
                selected = false, accent = accent) { actions.leaveQuiet(); ui.sheet = null }
        } else {
            ModeRow(Glyph.mode(quietMode.icon), "Back to ${quietMode.name}", "The quiet look, while Do Not Disturb is on",
                selected = false, accent = accent) { actions.backToQuiet(); ui.sheet = null }
        }
        Spacer(Modifier.height(6.dp))
    }
    if (data.manualMode.isNotEmpty()) {
        ModeRow(Glyph.sparkle, "Automatic", "Follow the schedules", selected = false, accent = accent) {
            actions.switchMode(null); ui.sheet = null
        }
        Spacer(Modifier.height(6.dp))
    }
    data.modes.filter { it.enabled || it.id == mode.id }.forEach { m ->
        ModeRow(Glyph.mode(m.icon), m.name, ModeResolver.describe(m, data.settings.driveAndroidAuto), selected = m.id == mode.id, accent = accent) {
            actions.switchMode(m); ui.sheet = null
        }
    }
    Spacer(Modifier.height(10.dp))
    GhostButton("Edit modes", Modifier.fillMaxWidth(), icon = Glyph.pencil) { ui.sheet = null; ui.page = Page.MODES }
}

@Composable
private fun ModeRow(icon: String, title: String, subtitle: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(18.dp))
            .background(if (selected) Color(0xFF151A24) else Color.Transparent)
            .border(1.dp, if (selected) accent.dim() else Color.Transparent, RoundedCornerShape(18.dp))
            .tap(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Ink.Raised), contentAlignment = Alignment.Center) {
            LineIcon(icon, size = 19.dp, color = if (selected) accent else Ink.Text2)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.body.copy(fontWeight = FontWeight.Medium))
            Text(subtitle, style = Type.tiny)
        }
        if (selected) LineIcon(Glyph.check, size = 18.dp, color = accent, stroke = 2.2f)
    }
}

/* ------------------------------------------------------------- Folder ------------------------------------------------------------- */

@Composable
private fun FolderSheet(block: Block, data: LauncherData, apps: List<AppEntry>, ui: UiState, actions: Actions) {
    val byKey = apps.associateBy { it.key }
    val list = block.apps.mapNotNull { byKey[it] }
    SheetTitle(block.title.ifBlank { "Folder" }, "${list.size} apps")
    val cols = 4
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        list.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { app ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        AppIcon(app, data.labelOf(app.key, app.label), 56.dp, data.settings.iconStyle,
                            onLongClick = { ui.sheet = Sheet.AppMenu(app.key, blockId = block.id) }) { b ->
                            ui.sheet = null
                            actions.launch(app, b)
                        }
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    Spacer(Modifier.height(18.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GhostButton("Rename", Modifier.weight(1f), icon = Glyph.pencil) { ui.sheet = Sheet.BlockSettings(block.id) }
        GhostButton("Add apps", Modifier.weight(1f), icon = Glyph.plus) { ui.sheet = Sheet.PickApps(PickPurpose.BlockApps(block.id)) }
    }
}

/* ------------------------------------------------------------ Gestures ------------------------------------------------------------ */

fun gestureName(g: Gesture) = when (g) {
    Gesture.SWIPE_UP -> "Swipe up"
    Gesture.SWIPE_DOWN -> "Swipe down"
    Gesture.DOUBLE_TAP -> "Double tap"
    Gesture.SWIPE_LEFT -> "Swipe left"
    Gesture.SWIPE_RIGHT -> "Swipe right"
    Gesture.ROWS_LEFT -> "Swipe left on your apps"
    Gesture.ROWS_RIGHT -> "Swipe right on your apps"
    Gesture.CLOCK_TAP -> "Tap the clock"
    Gesture.DATE_TAP -> "Tap the date"
}

fun actionName(a: GestureAction, apps: List<AppEntry>, data: LauncherData): String = when (a.kind) {
    ActionKind.NONE -> "Nothing"
    ActionKind.DRAWER -> "Open apps"
    ActionKind.SEARCH -> "Search"
    ActionKind.NOTIFICATIONS -> "Notifications"
    ActionKind.QUICK_SETTINGS -> "Quick settings"
    ActionKind.LOCK -> "Lock the screen"
    ActionKind.APP -> apps.firstOrNull { it.key == a.app }?.let { "Open " + data.labelOf(it.key, it.label) } ?: "Open an app"
    ActionKind.EDIT -> "Edit home screen"
    ActionKind.MODES -> "Switch mode"
    ActionKind.DND -> "Do Not Disturb on or off"
    ActionKind.MODE_NEXT -> "Next mode"
    ActionKind.MODE_PREV -> "Previous mode"
    ActionKind.ALARMS -> "Open alarms"
    ActionKind.CALENDAR -> "Open calendar"
}

@Composable
private fun GesturePickSheet(gesture: Gesture, data: LauncherData, apps: List<AppEntry>, ui: UiState, actions: Actions) {
    val current = data.settings.gestures[gesture]
    val accent = LocalAccent.current
    SheetTitle(gestureName(gesture))
    val choices = buildList {
        // Any gesture can open your apps. Swipe up or down always does one of the two.
        add(ActionKind.DRAWER)
        addAll(listOf(
            ActionKind.NOTIFICATIONS, ActionKind.QUICK_SETTINGS, ActionKind.DND, ActionKind.LOCK,
            ActionKind.MODE_NEXT, ActionKind.MODE_PREV, ActionKind.MODES, ActionKind.ALARMS, ActionKind.CALENDAR,
            ActionKind.EDIT, ActionKind.APP, ActionKind.NONE,
        ))
    }
    choices.forEach { kind ->
        val selected = current?.kind == kind
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).tap {
                if (kind == ActionKind.APP) ui.sheet = Sheet.PickApps(PickPurpose.GestureApp(gesture))
                else {
                    actions.store.updateSettings { s ->
                        var g = s.gestures + (gesture to GestureAction(kind))
                        // Exactly one swipe opens the drawer: picking it for one moves the other to notifications,
                        // and taking it off one hands it to the other.
                        if (gesture == Gesture.SWIPE_UP || gesture == Gesture.SWIPE_DOWN) {
                            val other = if (gesture == Gesture.SWIPE_UP) Gesture.SWIPE_DOWN else Gesture.SWIPE_UP
                            if (kind == ActionKind.DRAWER && g[other]?.kind == ActionKind.DRAWER) {
                                g = g + (other to GestureAction(ActionKind.NOTIFICATIONS))
                            } else if (kind != ActionKind.DRAWER && g[other]?.kind != ActionKind.DRAWER) {
                                g = g + (other to GestureAction(ActionKind.DRAWER))
                            }
                        }
                        s.copy(gestures = g)
                    }
                    ui.sheet = null
                }
            }.padding(horizontal = 6.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(actionName(GestureAction(kind, if (selected) current?.app.orEmpty() else ""), apps, data), style = Type.body, modifier = Modifier.weight(1f))
            if (selected) LineIcon(Glyph.check, size = 18.dp, color = accent, stroke = 2.2f)
        }
    }
    if (gesture == Gesture.SWIPE_UP || gesture == Gesture.SWIPE_DOWN) {
        Text("One swipe always opens your apps, so you can't lock yourself out of them.", style = Type.tiny, modifier = Modifier.padding(top = 8.dp, start = 6.dp))
    }
}
