package dev.bags156.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.ClockStyle
import dev.bags156.launcher.data.DRIVE_MODE_ID
import dev.bags156.launcher.data.DriveLink
import dev.bags156.launcher.data.DriveSession
import dev.bags156.launcher.data.DriveTile
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.system.MediaInfo
import java.time.LocalDateTime

@Composable
internal fun DriveHome(
    data: LauncherData,
    apps: List<AppEntry>,
    now: LocalDateTime,
    media: MediaInfo?,
    session: DriveSession,
    actions: Actions,
) {
    val accent = LocalAccent.current
    val ui = actions.ui
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink.Black).statusBarsPadding().navigationBarsPadding()) {
        val availableHeight = maxHeight
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = availableHeight).padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LineIcon(Glyph.car, size = 22.dp, color = accent)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(data.mode(DRIVE_MODE_ID)?.name.orEmpty().ifBlank { "Drive" }, style = Type.title)
                    when (session.link) {
                        DriveLink.ANDROID_AUTO -> Text("Android Auto connected", style = Type.small)
                        DriveLink.BLUETOOTH -> Text("Car Bluetooth connected", style = Type.small)
                        null -> Unit
                    }
                }
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .semantics { contentDescription = "Drive settings" }
                        .tap(label = "Drive settings") {
                            ui.editModeId = DRIVE_MODE_ID
                            ui.page = Page.MODE_EDIT
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    LineIcon(Glyph.gear, size = 22.dp)
                }
            }
            Column {
                ClockFace(ClockStyle.THIN, now, scale = 0.82f)
                Text(longDate(now), style = Type.dateline.copy(color = Ink.Muted))
            }
            Spacer(Modifier.weight(1f))
            for (row in DriveTile.entries.chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (tile in row) {
                        val app = data.settings.driveApps[tile]?.let { key -> apps.firstOrNull { it.key == key } }
                        val label = app?.let { data.labelOf(it.key, it.label) } ?: tile.label
                        val subtitle = if (app == null && tile == DriveTile.MUSIC) media?.title else null
                        Column(
                            Modifier.weight(1f).heightIn(min = 106.dp).glass(RoundedCornerShape(24.dp))
                                .tap(label = label) { actions.openDriveTile(tile, data.settings, media) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
                        ) {
                            LineIcon(tile.glyph(), size = 25.dp, color = accent)
                            Text(label, style = Type.title.copy(fontSize = 22.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (subtitle != null) Text(subtitle, style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            GhostButton("Use phone", Modifier.fillMaxWidth(), icon = Glyph.apps) { actions.leaveDrive(skipTrip = false) }
            if (session.link != null) {
                GhostButton("Skip this trip", Modifier.fillMaxWidth()) { actions.leaveDrive(skipTrip = true) }
            }
        }
    }
}

private fun DriveTile.glyph(): String = when (this) {
    DriveTile.MAPS -> "M3 5l6-2 6 2 6-2v16l-6 2-6-2-6 2zM9 3v16M15 5v16"
    DriveTile.MUSIC -> Glyph.music
    DriveTile.PHONE -> Glyph.phone
    DriveTile.VOICE -> "M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0zM5 10v1a7 7 0 0 0 14 0v-1M12 18v4M9 22h6"
}
