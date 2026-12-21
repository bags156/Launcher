package dev.bags156.launcher.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bags156.launcher.BuildConfig
import dev.bags156.launcher.data.ACCENTS
import dev.bags156.launcher.data.ActionKind
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.Background
import dev.bags156.launcher.data.BackgroundKind
import dev.bags156.launcher.data.ClockStyle
import dev.bags156.launcher.data.DRIVE_MODE_ID
import dev.bags156.launcher.data.DriveTile
import dev.bags156.launcher.data.Gesture
import dev.bags156.launcher.data.GestureAction
import dev.bags156.launcher.data.IconShape
import dev.bags156.launcher.data.IconStyle
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.data.SEARCH_ENGINES
import dev.bags156.launcher.data.TriggerKind
import dev.bags156.launcher.data.newId
import dev.bags156.launcher.search.Providers
import dev.bags156.launcher.system.Backgrounds
import dev.bags156.launcher.system.Bluetooth
import dev.bags156.launcher.system.LockService
import dev.bags156.launcher.system.Media
import dev.bags156.launcher.system.NotificationWatcher
import dev.bags156.launcher.system.SystemActions
import dev.bags156.launcher.system.QuietHours
import dev.bags156.launcher.system.QuietRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import kotlin.math.roundToInt

@Composable
fun Pages(page: Page, data: LauncherData, mode: Mode, apps: List<AppEntry>, ui: UiState, actions: Actions) {
    val back: () -> Unit = {
        ui.page = when (page) {
            Page.MODE_EDIT -> Page.MODES
            Page.HIDDEN, Page.SEARCH_SETTINGS -> Page.SETTINGS
            else -> Page.HOME
        }
    }
    if (page != Page.ONBOARDING) BackHandler(onBack = back)
    when (page) {
        Page.HOME -> Unit
        Page.LOOK -> LookPage(data, mode, apps, actions, back)
        Page.MODES -> ModesPage(data, mode, ui, actions, back)
        Page.MODE_EDIT -> {
            val m = data.mode(ui.editModeId)
            if (m != null) ModeEditPage(m, data, ui, actions, back) else LaunchedEffect(Unit) { ui.page = Page.MODES }
        }
        Page.GESTURES -> GesturesPage(data, apps, ui, back)
        Page.SETTINGS -> SettingsPage(data, ui, actions, back)
        Page.HIDDEN -> HiddenPage(data, apps, actions, back)
        Page.SEARCH_SETTINGS -> SearchSettingsPage(data, actions, back)
        Page.ONBOARDING -> Onboarding(data, ui, actions)
    }
}

/* ---------------------------------------------------------------- Look ---------------------------------------------------------------- */

@Composable
private fun LookPage(data: LauncherData, mode: Mode, apps: List<AppEntry>, actions: Actions, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = data.settings
    val accent = LocalAccent.current
    val target = if (mode.background != null && mode.id != data.modes.first().id) mode else data.modes.first()
    val bg = data.backgroundOf(target)
    val setBg: (Background) -> Unit = { b -> actions.store.updateMode(target.id) { it.copy(background = b) } }
    val photo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, bg.photo, bg.kind) {
        value = if (bg.kind == BackgroundKind.PHOTO) withContext(Dispatchers.IO) { Backgrounds.load(context, bg.photo)?.asImageBitmap() } else null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val name = withContext(Dispatchers.IO) { Backgrounds.import(context, uri) }
            if (name == null) actions.ui.toast("Couldn't read that photo") else {
                setBg(bg.copy(kind = BackgroundKind.PHOTO, photo = name))
                if (s.accentFromPhoto) withContext(Dispatchers.IO) { Backgrounds.load(context, name)?.let { Backgrounds.accentFrom(it) } }
                    ?.let { c -> actions.store.updateSettings { it.copy(accent = c.toLong() and 0xFFFFFFFFL) } }
            }
        }
    }
    PageScaffold("Look", back, "Changes show up right away, everywhere.") {
        // Live preview
        Box(
            Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(26.dp)).background(Ink.Black).border(1.dp, Ink.Line2, RoundedCornerShape(26.dp))
        ) {
            val p = photo
            if (p != null) {
                Image(p, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = bg.dim / 100f)))
            }
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Text(greeting(LocalDateTime.now(), s.name), style = Type.small.copy(color = Ink.Text2))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    ClockFace(s.clockStyle, LocalDateTime.now(), scale = if (s.clockStyle == ClockStyle.STACKED) 0.42f else 0.62f)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    apps.take(5).forEachIndexed { i, a ->
                        AppIcon(a, data.labelOf(a.key, a.label), 38.dp, s.iconStyle, showLabel = false, dot = i == 1) { _ -> }
                    }
                }
            }
        }

        Spacer(Modifier.height(26.dp))
        SectionLabel("Accent")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ACCENTS.forEach { (name, value) ->
                val selected = s.accent == value && !s.accentFromPhoto
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .border(2.dp, if (selected) Ink.Text else Color.Transparent, CircleShape)
                        .padding(5.dp).clip(CircleShape).background(Color(value.toInt()))
                        .tap(label = "$name accent") { actions.store.updateSettings { it.copy(accent = value, accentFromPhoto = false) } }
                )
            }
        }
        if (bg.kind == BackgroundKind.PHOTO) {
            SettingRow("Pick accent from photo", "A color from your background, lifted to read on black") {
                Toggle(s.accentFromPhoto, { on ->
                    actions.store.updateSettings { it.copy(accentFromPhoto = on) }
                    if (on) scope.launch {
                        val c = withContext(Dispatchers.IO) { Backgrounds.load(context, bg.photo)?.let { Backgrounds.accentFrom(it) } }
                        if (c != null) actions.store.updateSettings { it.copy(accent = c.toLong() and 0xFFFFFFFFL) }
                        else actions.ui.toast("That photo is too grey to pick a color from")
                    }
                }, "Pick accent from photo")
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("Clock")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(ClockStyle.GLASS to "Glass", ClockStyle.THIN to "Thin", ClockStyle.MONO to "Mono", ClockStyle.WORDS to "Words", ClockStyle.STACKED to "Stacked").forEach { (style, label) ->
                val selected = s.clockStyle == style
                val border by animateColorAsState(if (selected) accent else Ink.Line, Motion.effects(), label = "clockBorder")
                Column(
                    Modifier.weight(1f).height(84.dp).glass(RoundedCornerShape(18.dp), edgeColor = border)
                        .tap(label = "$label clock") { actions.store.updateSettings { it.copy(clockStyle = style) } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                ) {
                    val sample = when (style) {
                        ClockStyle.GLASS -> Type.body.copy(fontFamily = ClockFont, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                        ClockStyle.THIN -> Type.body.copy(fontWeight = FontWeight.ExtraLight, fontSize = 24.sp)
                        ClockStyle.MONO -> Type.body.copy(fontFamily = Mono, fontWeight = FontWeight.Light, fontSize = 19.sp)
                        ClockStyle.WORDS -> Type.body.copy(fontWeight = FontWeight.Light, fontSize = 17.sp)
                        ClockStyle.STACKED -> Type.body.copy(fontWeight = FontWeight.ExtraLight, fontSize = 15.sp, lineHeight = 15.sp)
                    }
                    Text(
                        when (style) {
                            ClockStyle.GLASS -> "8:24"
                            ClockStyle.THIN -> "8:24"
                            ClockStyle.MONO -> "08:24"
                            ClockStyle.WORDS -> "eight"
                            ClockStyle.STACKED -> "08\n24"
                        },
                        style = sample,
                    )
                    Text(label, style = Type.tiny)
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("Icons")
        Segmented(
            listOf(IconStyle.ORIGINAL to "Original", IconStyle.THEMED to "Themed", IconStyle.LETTERS to "Letters"),
            s.iconStyle,
            { v -> actions.store.updateSettings { it.copy(iconStyle = v) } },
        )
        Text(
            when (s.iconStyle) {
                IconStyle.ORIGINAL -> "Each app's own icon."
                IconStyle.THEMED -> "Single-color icons in your accent, from apps that support themed icons."
                IconStyle.LETTERS -> "Two-letter tiles. Calm, uniform, very black."
            },
            style = Type.tiny, modifier = Modifier.padding(top = 8.dp, start = 4.dp),
        )
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Icon size", style = Type.body, modifier = Modifier.weight(1f))
            Text("${s.iconSizePercent}%", style = Type.small)
        }
        LauncherSlider(
            s.iconSizePercent.toFloat(),
            { v -> actions.store.updateSettings { it.copy(iconSizePercent = v.roundToInt().coerceIn(60, 100)) } },
            60f..100f, steps = 7, label = "Icon size",
            valueDescription = "${s.iconSizePercent} percent",
        )
        Text("Smaller icons on home, in the drawer and in folders. 100% is the default size.", style = Type.tiny)

        Spacer(Modifier.height(18.dp))
        Text("Icon shape", style = Type.body, modifier = Modifier.padding(bottom = 10.dp))
        Segmented(
            listOf(IconShape.CIRCLE to "Round", IconShape.ROUNDED_SQUARE to "Rounded square", IconShape.DEFAULT to "App's own"),
            s.iconShape,
            { shape -> actions.store.updateSettings { it.copy(iconShape = shape) } },
        )
        Text(
            if (s.iconShape == IconShape.DEFAULT) "Each app keeps the shape it ships with."
            else "Every icon gets this shape. Icons that can't be reshaped sit on a white tile of the same shape.",
            style = Type.tiny,
            modifier = Modifier.padding(top = 8.dp, start = 4.dp))


        Spacer(Modifier.height(22.dp))
        SectionLabel(if (target.id == data.modes.first().id) "Background" else "Background · ${target.name} only")
        Segmented(
            listOf(BackgroundKind.BLACK to "Pure black", BackgroundKind.PHOTO to "Your photo", BackgroundKind.WALLPAPER to "Wallpaper"),
            bg.kind,
            { kind ->
                if (kind == BackgroundKind.PHOTO && bg.photo.isBlank()) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                else setBg(bg.copy(kind = kind))
            },
        )
        if (bg.kind == BackgroundKind.PHOTO) {
            Spacer(Modifier.height(12.dp))
            GhostButton(if (bg.photo.isBlank()) "Choose a photo" else "Change photo", Modifier.fillMaxWidth(), icon = Glyph.image) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            Spacer(Modifier.height(14.dp))
            Row { Text("Dim", style = Type.body, modifier = Modifier.weight(1f)); Text("${bg.dim}%", style = Type.small) }
            LauncherSlider(bg.dim.toFloat(), { v -> setBg(bg.copy(dim = v.toInt())) }, 0f..90f, label = "Dim")
            Row { Text("Blur behind the app drawer", style = Type.body, modifier = Modifier.weight(1f)); Text(listOf("Off", "Low", "Medium", "High")[(bg.blur / 8).coerceIn(0, 3)], style = Type.small) }
            LauncherSlider(bg.blur.toFloat(), { v -> setBg(bg.copy(blur = v.toInt())) }, 0f..25f, label = "Blur behind the app drawer")
        }
        if (bg.kind == BackgroundKind.WALLPAPER) {
            Text("Shows your phone's wallpaper. Set it in your phone's settings.", style = Type.tiny, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
        }
        Text("Modes can have their own background: Modes › pick one › Background.", style = Type.tiny, modifier = Modifier.padding(top = 10.dp, start = 4.dp))

        Spacer(Modifier.height(22.dp))
        SectionLabel("Home apps")
        SettingRow("Pinned rows", "Up to ${s.pinnedRows * s.columns} apps you choose") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StepButton(Glyph.minus, "Fewer rows") { actions.store.updateSettings { it.copy(pinnedRows = (it.pinnedRows - 1).coerceAtLeast(1)) } }
                Text("${s.pinnedRows}", style = Type.body)
                StepButton(Glyph.plus, "More rows") { actions.store.updateSettings { it.copy(pinnedRows = (it.pinnedRows + 1).coerceAtMost(3)) } }
            }
        }
        SettingRow("Names under home apps", null) {
            Toggle(s.homeLabels, { v -> actions.store.updateSettings { it.copy(homeLabels = v) } }, "Names under home apps")
        }
        SettingRow("Most-used row", "What you usually open at this time and in this mode. Swipe it sideways for more. Changes only while the screen is off.") {
            Toggle(s.frequentRow, { v -> actions.store.updateSettings { it.copy(frequentRow = v) } }, "Most-used row")
        }
        SettingRow("Choose pinned apps", null, Glyph.apps, onClick = { actions.ui.sheet = Sheet.PickApps(PickPurpose.Dock) })

        Spacer(Modifier.height(22.dp))
        SectionLabel("Drawer favorites")
        SettingRow("Rows", "Up to ${s.favoriteRows * s.columns} favorites above A to Z") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StepButton(Glyph.minus, "Fewer favorite rows") { actions.store.updateSettings { it.copy(favoriteRows = (it.favoriteRows - 1).coerceAtLeast(1)) } }
                Text("${s.favoriteRows}", style = Type.body)
                StepButton(Glyph.plus, "More favorite rows") {
                    actions.store.updateSettings { it.copy(favoriteRows = (it.favoriteRows + 1).coerceAtMost(LauncherData.MAX_FAVORITE_ROWS)) }
                }
            }
        }
        SettingRow("Fill with apps you use often", "Empty spots show your most used apps that aren't on the home screen") {
            Toggle(s.favoritesAutoFill, { v -> actions.store.updateSettings { it.copy(favoritesAutoFill = v) } }, "Fill with apps you use often")
        }
        SettingRow("Choose drawer favorites", null, Glyph.star, onClick = { actions.ui.sheet = Sheet.PickApps(PickPurpose.DrawerFavorites) })

        Spacer(Modifier.height(22.dp))
        SectionLabel("Apps")
        SettingRow("Search bar at the top", "Off: at the bottom of the drawer, under your thumb") {
            Toggle(s.drawerSearchTop, { v -> actions.store.updateSettings { it.copy(drawerSearchTop = v) } }, "Search bar at the top")
        }
        SettingRow("A to Z as a list", "One app per line with letters in the margin. Off: a grid.") {
            Toggle(s.drawerList, { v -> actions.store.updateSettings { it.copy(drawerList = v) } }, "A to Z as a list")
        }
        SettingRow("Columns", "${s.columns} across, on home and in the drawer") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StepButton(Glyph.minus, "Fewer columns") { actions.store.updateSettings { it.copy(columns = (it.columns - 1).coerceAtLeast(3)) } }
                Text("${s.columns}", style = Type.body)
                StepButton(Glyph.plus, "More columns") { actions.store.updateSettings { it.copy(columns = (it.columns + 1).coerceAtMost(6)) } }
            }
        }
        SettingRow("App names") { Toggle(s.showLabels, { v -> actions.store.updateSettings { it.copy(showLabels = v) } }, "App names") }
        SettingRow("Notification dots", if (NotificationWatcher.isAllowed(context)) "On apps with something new" else "Needs notification access") {
            Toggle(s.notificationDots && NotificationWatcher.isAllowed(context), { v ->
                if (v && !NotificationWatcher.isAllowed(context)) SystemActions.openNotificationAccess(context)
                actions.store.updateSettings { it.copy(notificationDots = v) }
            }, "Notification dots")
        }
        SettingRow("What you missed", if (NotificationWatcher.isAllowed(context)) "After Do Not Disturb, a card with what came in" else "Needs notification access") {
            Toggle(s.missedCard && NotificationWatcher.isAllowed(context), { v ->
                if (v && !NotificationWatcher.isAllowed(context)) SystemActions.openNotificationAccess(context)
                actions.store.updateSettings { it.copy(missedCard = v) }
            }, "What you missed")
        }
        SettingRow("Status bar", "Time and battery at the top of the home screen") {
            Toggle(s.showStatusBar, { v -> actions.store.updateSettings { it.copy(showStatusBar = v) } }, "Status bar")
        }
    }
}

@Composable
private fun StepButton(icon: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).glass(CircleShape, weight = 1.3f).tap(label = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { LineIcon(icon, size = 15.dp, color = Ink.Text, stroke = 2f) }
}

/* ---------------------------------------------------------------- Modes ---------------------------------------------------------------- */

@Composable
private fun ModesPage(data: LauncherData, current: Mode, ui: UiState, actions: Actions, back: () -> Unit) {
    val accent = LocalAccent.current
    PageScaffold("Modes", back, "Each mode has its own home screen, and switches on by itself.") {
        data.modes.forEachIndexed { i, m ->
            val now = m.id == current.id
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp)
                    .glass(RoundedCornerShape(22.dp), edgeColor = if (now) accent.dim() else null)
                    .tap { ui.editModeId = m.id; ui.page = Page.MODE_EDIT }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(Ink.Raised).border(1.dp, Ink.Line2, RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center) { LineIcon(Glyph.mode(m.icon), size = 20.dp, color = Ink.Text) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(m.name, style = Type.body.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium))
                        if (now) Text("On now", style = Type.tiny.copy(color = Ink.Black, fontWeight = FontWeight.Medium),
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(accent).padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                    Text(
                        if (i == 0) "When no other mode is on" else ModeResolver.describe(m, data.settings.driveAndroidAuto),
                        style = Type.tiny.copy(color = Ink.Text2),
                    )
                    Text(
                        (if (m.minimal) "Minimal" else if (m.blocks.size == 1) "1 block" else "${m.blocks.size} blocks") +
                            if (m.focusApps.isNotEmpty()) " · ${m.focusApps.size} apps only" else "",
                        style = Type.tiny,
                    )
                }
                if (i > 0) Toggle(m.enabled, { v -> actions.store.updateMode(m.id) { it.copy(enabled = v) } }, "${m.name} mode")
            }
        }
        Spacer(Modifier.height(10.dp))
        GhostButton("New mode", Modifier.fillMaxWidth(), icon = Glyph.plus) {
            val m = Mode(id = newId("m"), name = "New mode", icon = "star", blocks = current.blocks.map { it.copy(id = newId()) }, dock = data.pinnedOf(current))
            actions.store.update { it.copy(modes = it.modes + m) }
            ui.editModeId = m.id
            ui.page = Page.MODE_EDIT
        }
    }
}

@Composable
private fun ModeEditPage(m: Mode, data: LauncherData, ui: UiState, actions: Actions, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mainMode = data.modes.first()
    val isDefault = m.id == mainMode.id
    val update: ((Mode) -> Mode) -> Unit = { t -> actions.store.updateMode(m.id, t) }
    var name by remember(m.id) { mutableStateOf(m.name) }
    var timeDialog by remember { mutableIntStateOf(0) } // 1 = start, 2 = end
    var btTick by remember { mutableIntStateOf(0) }
    // Permissions you grant in Settings show as soon as you come back.
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val btPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { Bluetooth.start(context); btTick++ } else actions.ui.toast("Without Bluetooth access, Drive mode can't tell when you're in the car")
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val file = withContext(Dispatchers.IO) { Backgrounds.import(context, uri) }
            if (file != null) update { it.copy(background = (it.background ?: Background()).copy(kind = BackgroundKind.PHOTO, photo = file)) }
        }
    }

    PageScaffold(m.name.ifBlank { "Mode" }, back) {
        TextInput(name, { name = it; update { mm -> mm.copy(name = it.ifBlank { "Mode" }) } }, "Name")
        if (m.id == DRIVE_MODE_ID) {
            Spacer(Modifier.height(22.dp))
            SectionLabel("Drive shortcuts")
            for (tile in DriveTile.entries) {
                val key = data.settings.driveApps[tile]
                val entry = key?.let(actions.apps::byKey)
                val subtitle = when {
                    entry != null -> data.labelOf(entry.key, entry.label)
                    key != null -> "Choose an installed app"
                    else -> "Automatic"
                }
                SettingRow("${tile.label} app", subtitle, Glyph.apps, onClick = { ui.sheet = Sheet.PickApps(PickPurpose.DriveApp(tile)) })
            }
        }
        Spacer(Modifier.height(16.dp))
        SectionLabel("Icon")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Glyph.modeIcons.forEach { (key, path) ->
                val selected = m.icon == key
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (selected) LocalAccent.current else Ink.Surface)
                        .border(1.dp, if (selected) Color.Transparent else Ink.Line2, RoundedCornerShape(14.dp))
                        .tap(label = key) { update { it.copy(icon = key) } },
                    contentAlignment = Alignment.Center,
                ) { LineIcon(path, size = 21.dp, color = if (selected) Ink.Black else Ink.Text2) }
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("Turns on")
        if (m.id == DRIVE_MODE_ID) {
            SettingRow("Android Auto", "Shows Drive when Android Auto connects") {
                Toggle(data.settings.driveAndroidAuto, { on ->
                    actions.store.updateSettings { it.copy(driveAndroidAuto = on) }
                }, "Android Auto")
            }
        }
        if (isDefault) {
            Text("This is your main mode. It shows whenever no other mode is on.", style = Type.small)
        } else {
            val triggers = buildList {
                add(Triple(TriggerKind.MANUAL, "When I pick it", Glyph.hand))
                add(Triple(TriggerKind.TIME, "On a schedule", Glyph.clock))
                if (m.id != DRIVE_MODE_ID) add(Triple(TriggerKind.LOCATION, "At a place", Glyph.globe))
                if (m.id != DRIVE_MODE_ID) add(Triple(TriggerKind.CALENDAR, "During calendar events", Glyph.calendar))
                add(Triple(TriggerKind.BLUETOOTH, "In the car", Glyph.car))
                add(Triple(TriggerKind.DND, "With Do Not Disturb", Glyph.quiet))
            }
            triggers.forEach { (kind, label, icon) ->
                val selected = m.trigger == kind
                SettingRow(label, null, icon, onClick = { update { it.copy(trigger = kind) } }) {
                    if (selected) LineIcon(Glyph.check, size = 18.dp, color = LocalAccent.current, stroke = 2.2f)
                }
            }
            Spacer(Modifier.height(14.dp))
            when (m.trigger) {
                TriggerKind.MANUAL -> Text("Pick it from the mode button at the top of your home screen.", style = Type.small)
                TriggerKind.DND -> {
                    Text(
                        "Follows Do Not Disturb, including when Bedtime turns it on. Modes set to stay on during " +
                            "Do Not Disturb, and modes you pick while it's on, come first.",
                        style = Type.small.copy(lineHeight = 19.sp),
                    )
                    Spacer(Modifier.height(12.dp))
                    SettingRow("Quiet hours", "Launcher turns Do Not Disturb on and off on a schedule, so the Do Not Disturb gesture can always end it", Glyph.moon) {
                        Toggle(m.quietHours, { on ->
                            update { mm ->
                                // A mode that never had times gets a night instead of 9 to 5.
                                if (on && mm.startMin == 9 * 60 && mm.endMin == 17 * 60) mm.copy(quietHours = true, startMin = 22 * 60 + 30, endMin = 6 * 60 + 30)
                                else mm.copy(quietHours = on)
                            }
                        }, "Quiet hours")
                    }
                    if (m.quietHours) {
                        Spacer(Modifier.height(10.dp))
                        ScheduleRows(m, update) { timeDialog = it }
                        val allowed = remember(resumeTick) { QuietRule.allowed(context) }
                        val exact = remember(resumeTick) { QuietHours.exactAllowed(context) }
                        Spacer(Modifier.height(10.dp))
                        if (!allowed) {
                            Text("Allow Do Not Disturb access so Launcher can start and end quiet hours.", style = Type.small)
                            Spacer(Modifier.height(10.dp))
                            GhostButton("Allow Do Not Disturb access", Modifier.fillMaxWidth(), icon = Glyph.quiet) { SystemActions.openDndAccess(context) }
                        } else if (!exact) {
                            SettingRow("Start on the minute", "Allow alarms for Launcher, or Android can start and end quiet hours a few minutes late", Glyph.clock,
                                onClick = { SystemActions.openExactAlarms(context) })
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Launcher can only turn off Do Not Disturb that it started, so turn off Bedtime and any other Do Not Disturb " +
                                "schedule on your phone. Quiet hours replace them, with the same exceptions.",
                            style = Type.small.copy(lineHeight = 19.sp),
                        )
                        Spacer(Modifier.height(10.dp))
                        GhostButton("Open Do Not Disturb settings", Modifier.fillMaxWidth(), icon = Glyph.gear) { SystemActions.openZenSettings(context) }
                    }
                }
                TriggerKind.TIME -> ScheduleRows(m, update) { timeDialog = it }
                TriggerKind.LOCATION -> PlaceSettings(m, actions, update)
                TriggerKind.CALENDAR -> CalendarSettings(m, actions, update)
                TriggerKind.BLUETOOTH -> {
                    if (!Bluetooth.hasPermission(context)) {
                        Text("Allow Bluetooth so this mode can switch on when your phone connects to the car.", style = Type.small)
                        Spacer(Modifier.height(10.dp))
                        GhostButton("Allow Bluetooth", Modifier.fillMaxWidth(), icon = Glyph.bluetooth) {
                            btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    } else {
                        val devices = remember(btTick) { Bluetooth.bonded(context) }
                        if (devices.isEmpty()) Text("No paired devices yet. Pair your car in Bluetooth settings.", style = Type.small)
                        devices.forEach { d ->
                            val selected = d.address.equals(m.btAddress, true)
                            SettingRow(d.name, if (selected) "Turns this mode on" else null, Glyph.bluetooth, onClick = {
                                update { it.copy(btAddress = d.address, btName = d.name) }
                            }) { if (selected) LineIcon(Glyph.check, size = 18.dp, color = LocalAccent.current, stroke = 2.2f) }
                        }
                    }
                }
            }
            val dndMode = data.modes.drop(1).firstOrNull { it.trigger == TriggerKind.DND && it.id != m.id }
            if (m.trigger != TriggerKind.DND && dndMode != null) {
                Spacer(Modifier.height(10.dp))
                SettingRow("Stay on during Do Not Disturb", "Keeps this layout instead of switching to ${dndMode.name}") {
                    Toggle(m.keepOnDnd, { keep -> update { it.copy(keepOnDnd = keep) } }, "Stay on during Do Not Disturb")
                }
            }
        }

        if (m.id == DRIVE_MODE_ID) return@PageScaffold

        Spacer(Modifier.height(22.dp))
        SectionLabel("Look")
        SettingRow("Minimal", "A thin clock and your pinned apps as names. No widgets, badges or most-used row.") {
            Toggle(m.minimal, { v -> update { it.copy(minimal = v) } }, "Minimal")
        }
        if (!isDefault) {
            Spacer(Modifier.height(22.dp))
            SectionLabel("Home apps")
            val sharing = data.pinnedOwner(m).id == mainMode.id
            val title = "Use ${mainMode.name} pins"
            SettingRow(title, if (sharing) "Pin changes apply to all modes that share them" else "Pin changes here apply only to ${m.name}") {
                Toggle(sharing, { share ->
                    update { mm ->
                        // Opting out with nothing saved starts from the shared pins, not an empty home.
                        if (share) mm.copy(shareMainPins = true)
                        else mm.copy(shareMainPins = false, dock = mm.dock.ifEmpty { data.pinnedOf(mainMode) })
                    }
                }, title)
            }
            val ownNames = data.hiddenOwnPins(m).mapNotNull { key -> actions.apps.byKey(key)?.let { data.labelOf(it.key, it.label) } }
            if (ownNames.isNotEmpty()) {
                val listed = if (ownNames.size <= 3) ownNames.joinToString(", ")
                else ownNames.take(3).joinToString(", ") + " and ${ownNames.size - 3} more"
                Text("${m.name} also has its own saved pins: $listed. Turn this off to use them.",
                    style = Type.tiny, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("Distracting apps")
        SettingRow("Pause before opening them", "A few seconds to breathe first, while ${m.name} is on") {
            Toggle(m.pauseDistracting, { v -> update { it.copy(pauseDistracting = v) } }, "Pause before distracting apps")
        }
        val pauseNames = data.settings.pauseApps.mapNotNull { key -> actions.apps.byKey(key)?.let { data.labelOf(it.key, it.label) } }.sorted()
        SettingRow(
            "Apps to pause",
            when {
                pauseNames.isEmpty() -> "None yet"
                pauseNames.size <= 3 -> pauseNames.joinToString(", ")
                else -> pauseNames.take(3).joinToString(", ") + " and ${pauseNames.size - 3} more"
            },
            Glyph.apps,
            onClick = { ui.sheet = Sheet.PickApps(PickPurpose.PauseApps) },
        )
        Text("The same apps pause in every mode where this is on. You can also long-press an app.",
            style = Type.tiny, modifier = Modifier.padding(start = 4.dp, top = 4.dp))

        Spacer(Modifier.height(22.dp))
        SectionLabel("App drawer")
        SettingRow(
            "Only show certain apps",
            if (m.focusApps.isEmpty()) "Off: every app shows" else "${m.focusApps.size} apps. Search can still show all.",
            Glyph.eyeOff,
            onClick = { ui.sheet = Sheet.PickApps(PickPurpose.FocusApps(m.id)) },
        ) {
            if (m.focusApps.isNotEmpty()) Text("Clear", style = Type.small.copy(color = LocalAccent.current),
                modifier = Modifier.tap { update { it.copy(focusApps = emptyList()) } })
        }

        if (!isDefault) {
            Spacer(Modifier.height(22.dp))
            SectionLabel("Background")
            SettingRow("Same as ${data.modes.first().name}") {
                Toggle(m.background == null, { same ->
                    update { it.copy(background = if (same) null else data.backgroundOf(it)) }
                }, "Same background as ${data.modes.first().name}")
            }
            m.background?.let { b ->
                Segmented(
                    listOf(BackgroundKind.BLACK to "Pure black", BackgroundKind.PHOTO to "Photo", BackgroundKind.WALLPAPER to "Wallpaper"),
                    b.kind,
                    { kind ->
                        if (kind == BackgroundKind.PHOTO && b.photo.isBlank()) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        else update { it.copy(background = b.copy(kind = kind)) }
                    },
                )
                if (b.kind == BackgroundKind.PHOTO) {
                    Spacer(Modifier.height(10.dp))
                    GhostButton("Change photo", Modifier.fillMaxWidth(), icon = Glyph.image) {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row { Text("Dim", style = Type.body, modifier = Modifier.weight(1f)); Text("${b.dim}%", style = Type.small) }
                    LauncherSlider(b.dim.toFloat(), { v -> update { it.copy(background = b.copy(dim = v.toInt())) } }, 0f..90f, label = "Dim")
                }
            }
        }

        Spacer(Modifier.height(26.dp))
        PrimaryButton("Arrange this mode's home screen", Modifier.fillMaxWidth()) {
            actions.switchMode(m)
            ui.page = Page.HOME
            ui.editing = true
            actions.ui.toast("Showing ${m.name}. Tap the mode button and pick Automatic when you're done.")
        }
        if (!isDefault) {
            Spacer(Modifier.height(10.dp))
            GhostButton("Delete this mode", Modifier.fillMaxWidth(), icon = Glyph.trash) {
                actions.store.update { d -> d.copy(modes = d.modes.filterNot { it.id == m.id }, manualMode = if (d.manualMode == m.id) "" else d.manualMode) }
                back()
            }
        }
    }

    if (timeDialog != 0) {
        val start = timeDialog == 1
        val minutes = if (start) m.startMin else m.endMin
        val state = rememberTimePickerState(initialHour = minutes / 60, initialMinute = minutes % 60, is24Hour = android.text.format.DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { timeDialog = 0 },
            containerColor = Color(0xFF141414),
            title = { Text(if (start) "Starts at" else "Ends at", style = Type.title) },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    val v = state.hour * 60 + state.minute
                    update { if (start) it.copy(startMin = v) else it.copy(endMin = v) }
                    timeDialog = 0
                }) { Text("Done", style = Type.body.copy(color = LocalAccent.current)) }
            },
            dismissButton = { TextButton(onClick = { timeDialog = 0 }) { Text("Cancel", style = Type.body.copy(color = Ink.Muted)) } },
        )
    }
}

@Composable
private fun PlaceSettings(mode: Mode, actions: Actions, update: ((Mode) -> Mode) -> Unit) {
    val scope = rememberCoroutineScope()
    val locations = actions.app.locations
    var locating by remember { mutableStateOf(false) }
    fun saveHere() {
        if (!locations.isLocationEnabled()) {
            actions.open(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        locating = true
        scope.launch {
            val place = locations.capture()
            locating = false
            if (place == null) {
                actions.ui.toast("Couldn't get a precise location. Try again with a clear view of the sky.")
            } else {
                update { it.copy(place = place.copy(radiusMeters = it.place?.radiusMeters ?: place.radiusMeters)) }
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (locations.hasPermission()) saveHere() else actions.ui.toast("Allow precise location to use this trigger.")
    }
    val place = mode.place
    Text(
        if (place == null) "Save your location when you’re at the place for this mode."
        else "Launcher checks this place while it’s visible.",
        style = Type.small,
    )
    Spacer(Modifier.height(8.dp))
    SettingRow(if (locating) "Getting your location…" else if (place == null) "Use current location" else "Replace with current location",
        null, Glyph.globe, onClick = if (locating) null else ({
            if (locations.hasPermission()) saveHere()
            else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }))
    if (place != null) {
        SettingRow("Turn on at this place", null) {
            Toggle(mode.enabled, { enabled -> update { it.copy(enabled = enabled) } }, "Enable location mode")
        }
        Spacer(Modifier.height(10.dp))
        SectionLabel("Distance from saved place")
        Segmented(listOf(100 to "100 m", 200 to "200 m", 500 to "500 m", 1000 to "1 km"), place.radiusMeters, { radius ->
            update { it.copy(place = it.place?.copy(radiusMeters = radius)) }
        })
    }
}

@Composable
private fun CalendarSettings(mode: Mode, actions: Actions, update: ((Mode) -> Mode) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Providers.hasCalendar(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok
        if (ok) actions.app.calendar.refresh() else actions.ui.toast("Allow calendar access to use this trigger.")
    }
    if (!allowed) {
        Text("Allow calendar access so this mode can turn on during your events.", style = Type.small)
        Spacer(Modifier.height(10.dp))
        GhostButton("Allow calendar", Modifier.fillMaxWidth(), icon = Glyph.calendar) {
            permission.launch(Manifest.permission.READ_CALENDAR)
        }
        return
    }
    Text("On while an event is happening, off when it ends. All-day and declined events don't count.", style = Type.small)
    Spacer(Modifier.height(8.dp))
    SettingRow("Only when I'm busy", "Skips events marked free") {
        Toggle(mode.eventBusyOnly, { v -> update { it.copy(eventBusyOnly = v) } }, "Only when I'm busy")
    }
    Spacer(Modifier.height(8.dp))
    var match by remember(mode.id) { mutableStateOf(mode.eventMatch) }
    TextInput(match, { match = it; update { m -> m.copy(eventMatch = it.take(80)) } }, "Only events containing (optional)")
    Text("For example \u201cClient\u201d or \u201cMeeting\u201d. Leave it empty for every event.", style = Type.tiny,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp))
}

/* -------------------------------------------------------------- Gestures -------------------------------------------------------------- */

@Composable
private fun GesturesPage(data: LauncherData, apps: List<AppEntry>, ui: UiState, back: () -> Unit) {
    val context = LocalContext.current
    PageScaffold("Gestures", back, "On an empty part of the home screen.") {
        @Composable
        fun row(g: Gesture) {
            val icon = when (g) {
                Gesture.SWIPE_UP -> Glyph.chevronUp
                Gesture.SWIPE_DOWN -> Glyph.chevronDown
                Gesture.DOUBLE_TAP -> Glyph.hand
                Gesture.SWIPE_LEFT, Gesture.ROWS_LEFT -> Glyph.chevronLeft
                Gesture.SWIPE_RIGHT, Gesture.ROWS_RIGHT -> Glyph.chevronRight
                Gesture.CLOCK_TAP -> Glyph.clock
                Gesture.DATE_TAP -> Glyph.calendar
            }
            val name = when (g) {
                Gesture.ROWS_LEFT -> "Swipe left"
                Gesture.ROWS_RIGHT -> "Swipe right"
                else -> gestureName(g)
            }
            SettingRow(name, actionName(data.settings.gestures[g] ?: GestureAction(ActionKind.NONE), apps, data), icon,
                onClick = { ui.sheet = Sheet.GesturePick(g) })
        }
        listOf(Gesture.SWIPE_UP, Gesture.SWIPE_DOWN, Gesture.DOUBLE_TAP, Gesture.SWIPE_LEFT, Gesture.SWIPE_RIGHT).forEach { row(it) }
        SettingRow("Long press", "Edit home screen", Glyph.pencil)
        Spacer(Modifier.height(22.dp))
        SectionLabel("On your apps")
        Text("Sideways across your pinned rows. On the most-used row, sideways shows more apps.", style = Type.small,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        row(Gesture.ROWS_LEFT)
        row(Gesture.ROWS_RIGHT)
        Spacer(Modifier.height(22.dp))
        SectionLabel("On the clock")
        row(Gesture.CLOCK_TAP)
        row(Gesture.DATE_TAP)
        Spacer(Modifier.height(18.dp))
        val usesDnd = data.settings.gestures.values.any { it.kind == ActionKind.DND }
        if (usesDnd && !SystemActions.canToggleDnd(context)) {
            Card {
                Text("One more step for Do Not Disturb", style = Type.body.copy(fontWeight = FontWeight.Medium))
                Spacer(Modifier.height(6.dp))
                Text("Turning Do Not Disturb on and off needs Launcher allowed under Do Not Disturb access.",
                    style = Type.small.copy(lineHeight = 19.sp))
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Allow access", Modifier.fillMaxWidth()) { SystemActions.openDndAccess(context) }
            }
            Spacer(Modifier.height(14.dp))
        }
        val needsA11y = data.settings.gestures.values.any { it.kind == ActionKind.LOCK }
        if (needsA11y) {
            Card {
                Text(if (LockService.isOn(context)) "Lock is ready" else "One more step for lock", style = Type.body.copy(fontWeight = FontWeight.Medium))
                Spacer(Modifier.height(6.dp))
                Text(
                    if (LockService.isOn(context)) "Accessibility is on. If OnePlus turns it off after killing the launcher, come back here."
                    else "Locking the screen needs Launcher turned on in Accessibility. It reads nothing on screen. If Android says it's a restricted setting, open App info › ⋮ › Allow restricted settings first.",
                    style = Type.small.copy(lineHeight = 19.sp),
                )
                if (!LockService.isOn(context)) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GhostButton("App info", Modifier.weight(1f)) { SystemActions.openAppDetails(context) }
                        PrimaryButton("Accessibility", Modifier.weight(1f)) { SystemActions.openAccessibilitySettings(context) }
                    }
                }
            }
        }
    }
}

/* -------------------------------------------------------------- Settings -------------------------------------------------------------- */

@Composable
private fun SettingsPage(data: LauncherData, ui: UiState, actions: Actions, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(actions.store.exportJson().toByteArray()) } != null }.getOrDefault(false)
            }
            ui.toast(if (ok) "Backup saved" else "Couldn't save the backup")
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull() }
            ui.toast(if (text != null && actions.store.importJson(text)) "Restored. Widgets need adding again." else "That file isn't a Launcher backup")
        }
    }
    var name by remember { mutableStateOf(data.settings.name) }
    val isHome = remember(refresh) { SystemActions.isDefaultHome(context) }

    PageScaffold("Settings", back) {
        SectionLabel("You")
        TextInput(name, { name = it; actions.store.updateSettings { s -> s.copy(name = it.trim()) } }, "Your name, for the greeting")

        Spacer(Modifier.height(22.dp))
        SectionLabel("Home app")
        SettingRow(
            if (isHome) "Launcher is your home app" else "Make Launcher your home app",
            if (isHome) "Change it any time in Settings › Apps › Default apps" else "So the Home gesture brings you here",
            Glyph.home,
            onClick = {
                val rm = context.getSystemService(RoleManager::class.java)
                if (!isHome && rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) role.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                else SystemActions.openHomeSettings(context)
            },
        )

        Spacer(Modifier.height(16.dp))
        SectionLabel("Search")
        SettingRow("Search", "Web search, shortcuts, contacts and calendar", Glyph.search, onClick = { ui.page = Page.SEARCH_SETTINGS })
        SettingRow("Hidden apps", if (data.hidden.isEmpty()) "None" else "${data.hidden.size} hidden", Glyph.eyeOff, onClick = { ui.page = Page.HIDDEN })

        Spacer(Modifier.height(16.dp))
        SectionLabel("Permissions")
        PermissionRow("Notification access", "Dots and the music block. Read on the phone, never sent.", NotificationWatcher.isAllowed(context), Glyph.bell) {
            SystemActions.openNotificationAccess(context)
        }
        PermissionRow("Accessibility", "Double-tap to lock, and opening the shade on some phones", LockService.isOn(context), Glyph.lock) {
            SystemActions.openAccessibilitySettings(context)
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Backup")
        SettingRow("Save a backup", "Every mode, block, rename, tag and setting", Glyph.download, onClick = { exporter.launch("launcher-backup.json") })
        SettingRow("Restore a backup", "Replaces what's here now", Glyph.upload, onClick = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })

        Spacer(Modifier.height(16.dp))
        SectionLabel("About")
        SettingRow("Launcher ${BuildConfig.VERSION_NAME}", "No internet access, no accounts, no tracking", Glyph.shield)
        SettingRow("Source and releases", "github.com/bags156/Launcher · updates through Obtainium", Glyph.link, onClick = {
            actions.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/bags156/Launcher")))
        })
        SettingRow("Show welcome again", null, Glyph.sparkle, onClick = { ui.page = Page.ONBOARDING })
    }
    LaunchedEffect(Unit) { Media.start(context) }
}

@Composable
private fun PermissionRow(title: String, subtitle: String, granted: Boolean, icon: String, onClick: () -> Unit) {
    SettingRow(title, subtitle, icon, onClick = onClick) {
        Text(if (granted) "On" else "Off", style = Type.small.copy(color = if (granted) LocalAccent.current else Ink.Muted, fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun SearchSettingsPage(data: LauncherData, actions: Actions, back: () -> Unit) {
    val context = LocalContext.current
    val s = data.settings
    var tick by remember { mutableIntStateOf(0) }
    val contacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val calendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    var newName by remember { mutableStateOf("") }
    var newKeyword by remember { mutableStateOf("") }
    var newUrl by remember { mutableStateOf("") }
    val hasContacts = remember(tick) { Providers.hasContacts(context) }
    val hasCalendar = remember(tick) { Providers.hasCalendar(context) }

    PageScaffold("Search", back, "Search runs on your phone. Web searches open in your browser; Launcher itself has no internet access.") {
        SettingRow("Keyboard opens with the drawer", "Type the first letters and press Enter") {
            Toggle(s.keyboardOnOpen, { v -> actions.store.updateSettings { it.copy(keyboardOnOpen = v) } }, "Keyboard opens with the drawer")
        }
        SettingRow("Contacts", if (hasContacts) "Call or text from search" else "Allow access to search people") {
            Toggle(s.searchContacts && hasContacts, { v ->
                if (v && !hasContacts) contacts.launch(Manifest.permission.READ_CONTACTS)
                actions.store.updateSettings { it.copy(searchContacts = v) }
            }, "Search contacts")
        }
        SettingRow("Calendar", if (hasCalendar) "Events in search and the Coming up block" else "Allow access to search events") {
            Toggle(s.searchCalendar && hasCalendar, { v ->
                if (v && !hasCalendar) calendar.launch(Manifest.permission.READ_CALENDAR)
                actions.store.updateSettings { it.copy(searchCalendar = v) }
            }, "Search calendar")
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("Web search")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SEARCH_ENGINES.forEach { (key, value) ->
                Chip(value.first, s.searchEngine == key) { actions.store.updateSettings { it.copy(searchEngine = key) } }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("Keyword shortcuts")
        Text("Type a keyword and a space first, like “yt lofi”.", style = Type.tiny, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        s.webShortcuts.forEach { w ->
            SettingRow(w.name, "“${w.keyword} …”", Glyph.globe) {
                Box(Modifier.size(36.dp).clip(CircleShape).tap(label = "Remove ${w.name}") {
                    actions.store.updateSettings { it.copy(webShortcuts = it.webShortcuts.filterNot { x -> x.id == w.id }) }
                }, contentAlignment = Alignment.Center) { LineIcon(Glyph.close, size = 15.dp, color = Ink.Muted, stroke = 2f) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Card {
            Text("Add a shortcut", style = Type.body.copy(fontWeight = FontWeight.Medium))
            Spacer(Modifier.height(10.dp))
            TextInput(newName, { newName = it }, "Name, like Reddit")
            Spacer(Modifier.height(8.dp))
            TextInput(newKeyword, { newKeyword = it.trim().lowercase() }, "Keyword, like r", capitalize = false)
            Spacer(Modifier.height(8.dp))
            TextInput(newUrl, { newUrl = it.trim() }, "Address with %s, like https://reddit.com/search?q=%s", capitalize = false)
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Add", Modifier.fillMaxWidth(), enabled = newName.isNotBlank() && newKeyword.isNotBlank() && newUrl.contains("%s")) {
                actions.store.updateSettings {
                    it.copy(webShortcuts = it.webShortcuts + dev.bags156.launcher.data.WebShortcut(newId("w"), newName.trim(), newKeyword, newUrl))
                }
                newName = ""; newKeyword = ""; newUrl = ""
            }
        }
    }
}

@Composable
private fun HiddenPage(data: LauncherData, apps: List<AppEntry>, actions: Actions, back: () -> Unit) {
    val hidden = apps.filter { it.key in data.hidden }
    PageScaffold("Hidden apps", back, "Kept out of the drawer and home screen. Search still finds them.") {
        if (hidden.isEmpty()) Text("Nothing hidden. Long-press an app and choose Hide.", style = Type.small)
        hidden.forEach { app ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AppIcon(app, data.labelOf(app.key, app.label), 40.dp, data.settings.iconStyle, showLabel = false) { b -> actions.launch(app, b) }
                Text(data.labelOf(app.key, app.label), style = Type.body, modifier = Modifier.weight(1f))
                GhostButton("Show") { actions.store.update { d -> d.copy(hidden = d.hidden - app.key) } }
            }
        }
    }
}

/* ------------------------------------------------------------- Onboarding ------------------------------------------------------------- */

@Composable
private fun Onboarding(data: LauncherData, ui: UiState, actions: Actions) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf(data.settings.name) }
    var refresh by remember { mutableIntStateOf(0) }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    val scope = rememberCoroutineScope()
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull() }
            if (text != null && actions.store.importJson(text)) { ui.page = Page.HOME; ui.toast("Welcome back") } else ui.toast("That file isn't a Launcher backup")
        }
    }
    val isHome = remember(refresh) { SystemActions.isDefaultHome(context) }
    val accent = LocalAccent.current
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch { if (!usePhoto(context, uri, actions)) ui.toast("Couldn't read that photo") }
    }
    val now by rememberNow()
    BackHandler(enabled = step > 0) { step-- }

    fun finish() {
        actions.store.updateSettings { it.copy(onboarded = true, name = name.trim()) }
        ui.page = Page.HOME
    }

    Column(
        Modifier.fillMaxSize().background(Ink.Black).padding(horizontal = 28.dp).padding(top = 72.dp, bottom = 40.dp),
    ) {
        // Progress dots
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(5) { i ->
                val c by animateColorAsState(if (i <= step) accent else Ink.Line2, Motion.effects(), label = "dot")
                Box(Modifier.size(width = if (i == step) 22.dp else 8.dp, height = 8.dp).clip(CircleShape).background(c))
            }
        }
        Spacer(Modifier.height(40.dp))
        Box(Modifier.weight(1f)) {
            androidx.compose.animation.AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState > initialState
                    (androidx.compose.animation.slideInHorizontally(Motion.spatial()) { if (forward) it / 4 else -it / 4 } + androidx.compose.animation.fadeIn(Motion.effects()))
                        .togetherWith(androidx.compose.animation.slideOutHorizontally(Motion.spatial()) { if (forward) -it / 4 else it / 4 } + androidx.compose.animation.fadeOut(Motion.effects()))
                },
                label = "onboarding",
            ) { s ->
                Column {
                    when (s) {
                        0 -> {
                            ClockFace(data.settings.clockStyle, now)
                            Spacer(Modifier.height(18.dp))
                            Text("A home screen that's yours.", style = Type.heading)
                            Spacer(Modifier.height(12.dp))
                            Text("Blocks you arrange, modes that switch on by themselves, and search that finds anything on your phone. Nothing leaves it.",
                                style = Type.body.copy(color = Ink.Muted, lineHeight = 22.sp))
                        }
                        1 -> {
                            Text("What should I call you?", style = Type.heading)
                            Spacer(Modifier.height(10.dp))
                            Text("For the greeting above the clock.", style = Type.body.copy(color = Ink.Muted))
                            Spacer(Modifier.height(24.dp))
                            TextInput(name, { name = it }, "Your name", onDone = { step = 2 })
                            Spacer(Modifier.height(16.dp))
                            Text(greeting(now, name), style = Type.title.copy(color = Ink.Text2))
                        }
                        2 -> {
                            Text("How do you open your apps?", style = Type.heading)
                            Spacer(Modifier.height(10.dp))
                            Text("The other swipe opens notifications. You can change both later.", style = Type.body.copy(color = Ink.Muted, lineHeight = 22.sp))
                            Spacer(Modifier.height(24.dp))
                            val upSelected = data.settings.gestures[Gesture.SWIPE_UP]?.kind == ActionKind.DRAWER
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                GestureCard("Swipe up", Glyph.chevronUp, upSelected, Modifier.weight(1f)) {
                                    actions.store.updateSettings { it.copy(gestures = it.gestures + (Gesture.SWIPE_UP to GestureAction(ActionKind.DRAWER)) + (Gesture.SWIPE_DOWN to GestureAction(ActionKind.NOTIFICATIONS))) }
                                }
                                GestureCard("Swipe down", Glyph.chevronDown, !upSelected, Modifier.weight(1f)) {
                                    actions.store.updateSettings { it.copy(gestures = it.gestures + (Gesture.SWIPE_DOWN to GestureAction(ActionKind.DRAWER)) + (Gesture.SWIPE_UP to GestureAction(ActionKind.NOTIFICATIONS))) }
                                }
                            }
                        }
                        3 -> {
                            Text("Glass over a photo.", style = Type.heading)
                            Spacer(Modifier.height(10.dp))
                            Text("Cards and the dock turn to frosted glass over it, and the accent is taken from it. Or stay on pure black.",
                                style = Type.body.copy(color = Ink.Muted, lineHeight = 22.sp))
                            Spacer(Modifier.height(22.dp))
                            val bg = data.backgroundOf(data.modes.first())
                            val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, bg.photo) {
                                value = if (bg.kind == BackgroundKind.PHOTO) withContext(Dispatchers.IO) { Backgrounds.load(context, bg.photo)?.asImageBitmap() } else null
                            }
                            Box(
                                Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(26.dp)).background(Ink.Surface)
                                    .border(1.dp, Ink.Line2, RoundedCornerShape(26.dp))
                                    .tap(label = "Choose a photo") { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                contentAlignment = Alignment.Center,
                            ) {
                                val t = thumb
                                if (t != null) {
                                    androidx.compose.foundation.Image(t, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
                                    Row(
                                        Modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(Modifier.size(10.dp).clip(CircleShape).background(accent))
                                        Text("Change photo", style = Type.small.copy(color = Ink.Text))
                                    }
                                } else {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        LineIcon(Glyph.image, size = 28.dp, color = accent)
                                        Text("Choose a photo", style = Type.body.copy(fontWeight = FontWeight.Medium))
                                    }
                                }
                            }
                            Spacer(Modifier.height(22.dp))
                            Text("Accent", style = Type.label)
                            Spacer(Modifier.height(12.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                ACCENTS.forEach { (label, value) ->
                                    val selected = data.settings.accent == value
                                    Box(
                                        Modifier.size(46.dp).clip(CircleShape).border(2.dp, if (selected) Ink.Text else Color.Transparent, CircleShape)
                                            .padding(5.dp).clip(CircleShape).background(Color(value.toInt()))
                                            .tap(label = label) { actions.store.updateSettings { it.copy(accent = value, accentFromPhoto = false) } }
                                    )
                                }
                            }
                        }
                        else -> {
                            Text(if (isHome) "You're all set." else "Make it your home.", style = Type.heading)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                if (isHome) "Long-press anywhere to arrange. Pin apps to the rows at the bottom; the most-used row fills in as you use your phone."
                                else "Set Launcher as your home app so the Home gesture brings you here. You can switch back any time.",
                                style = Type.body.copy(color = Ink.Muted, lineHeight = 22.sp),
                            )
                            if (!isHome) {
                                Spacer(Modifier.height(24.dp))
                                PrimaryButton("Set as home app", Modifier.fillMaxWidth()) {
                                    val rm = context.getSystemService(RoleManager::class.java)
                                    if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) role.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                                    else SystemActions.openHomeSettings(context)
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (step == 0) {
                Text("Restore a backup", style = Type.body.copy(color = Ink.Muted), modifier = Modifier.weight(1f).tap {
                    importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                })
            } else {
                Text("Back", style = Type.body.copy(color = Ink.Muted), modifier = Modifier.weight(1f).tap { step-- })
            }
            PrimaryButton(if (step == 0) "Get started" else if (step == 4) "Finish" else "Continue") {
                if (step == 1) actions.store.updateSettings { it.copy(name = name.trim()) }
                if (step < 4) step++ else finish()
            }
        }
    }
}

@Composable
private fun GestureCard(label: String, icon: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val border by animateColorAsState(if (selected) accent else Ink.Line2, Motion.effects(), label = "gestureCard")
    Column(
        modifier.height(180.dp).clip(RoundedCornerShape(26.dp)).background(Ink.Surface).border(1.5.dp, border, RoundedCornerShape(26.dp)).tap(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(if (selected) accent else Ink.Raised), contentAlignment = Alignment.Center) {
            LineIcon(icon, size = 28.dp, color = if (selected) Ink.Black else Ink.Text2, stroke = 2f)
        }
        Text(label, style = Type.body.copy(fontWeight = FontWeight.Medium))
    }
}

/** Day chips plus start and end rows for a mode's [Mode.days], [Mode.startMin] and [Mode.endMin]. */
@Composable
private fun ScheduleRows(m: Mode, update: ((Mode) -> Mode) -> Unit, pickTime: (Int) -> Unit) {
    val names = listOf("M", "T", "W", "T", "F", "S", "S")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        names.forEachIndexed { i, n ->
            val on = m.days and (1 shl i) != 0
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (on) LocalAccent.current else Ink.Surface)
                    .border(1.dp, if (on) Color.Transparent else Ink.Line2, RoundedCornerShape(14.dp))
                    .tap { update { it.copy(days = it.days xor (1 shl i)) } },
                contentAlignment = Alignment.Center,
            ) { Text(n, style = Type.small.copy(color = if (on) Ink.Black else Ink.Text2, fontWeight = FontWeight.Medium)) }
        }
    }
    Spacer(Modifier.height(10.dp))
    SettingRow("Starts", ModeResolver.clock(m.startMin), Glyph.clock, onClick = { pickTime(1) })
    SettingRow("Ends", ModeResolver.clock(m.endMin), Glyph.clock, onClick = { pickTime(2) })
}
