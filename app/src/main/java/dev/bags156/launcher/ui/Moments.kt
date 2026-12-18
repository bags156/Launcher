package dev.bags156.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.Profile
import dev.bags156.launcher.system.Missed
import dev.bags156.launcher.system.SystemActions
import kotlinx.coroutines.delay

private const val PAUSE_SECONDS = 5

/**
 * The pause before an app you marked distracting: a slow breathing circle around its icon, with
 * "Not now" ready straight away and "Open" only after a few seconds.
 */
@Composable
fun PauseScreen(entry: AppEntry, mode: Mode, data: LauncherData, ui: UiState, actions: Actions) {
    val accent = LocalAccent.current
    val view = LocalView.current
    val label = data.labelOf(entry.key, entry.label)
    var left by remember(entry.key) { mutableIntStateOf(PAUSE_SECONDS) }
    LaunchedEffect(entry.key) {
        while (left > 0) {
            delay(1_000L)
            left--
        }
        Haptics.tick(view)
    }
    val breath = rememberInfiniteTransition(label = "breath")
    val scale by breath.animateFloat(
        0.7f, 1f,
        infiniteRepeatable(tween(4_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath-scale",
    )
    BackHandler { ui.pause = null }
    Box(
        Modifier
            .fillMaxSize()
            .background(Ink.Black)
            // Taps on empty space stay here.
            .pointerInput(Unit) { detectTapGestures { } }
            .statusBarsPadding()
            .navigationBarsPadding()
            .semantics { contentDescription = "Pause before $label" },
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.08f), Color.Transparent))),
                )
                Box(
                    Modifier
                        .size(168.dp)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .border(1.dp, accent.copy(alpha = 0.5f), CircleShape),
                )
                AppIcon(entry, label, 64.dp, data.settings.iconStyle, showLabel = false) { }
            }
            Spacer(Modifier.height(36.dp))
            Text("Open $label?", style = Type.heading, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Text(
                "You're in ${mode.name}. Breathe in as the circle grows, out as it shrinks.",
                style = Type.body.copy(color = Ink.Muted, lineHeight = 21.sp),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.weight(1f))
            PrimaryButton("Not now", Modifier.fillMaxWidth()) { ui.pause = null }
            Spacer(Modifier.height(8.dp))
            val ready = left == 0
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .then(
                        if (ready) Modifier.tap(label = "Open $label") {
                            ui.pause = null
                            actions.launch(entry, afterPause = true)
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (ready) "Open $label" else "Open $label in $left",
                    style = Type.body.copy(color = if (ready) Ink.Text2 else Ink.Ghost, fontWeight = FontWeight.Medium),
                )
            }
        }
    }
}

/**
 * After Do Not Disturb: what came in, by app, still waiting in your notifications. Tap an app to
 * open it; the card goes when you dismiss it, clear the notifications, or after a few hours.
 */
@Composable
fun MissedCard(env: HomeEnv, actions: Actions) {
    val missed by Missed.apps.collectAsState()
    val context = LocalContext.current
    val show = env.settings.missedCard && !env.dnd && !env.editing && missed.isNotEmpty()
    AnimatedVisibility(
        visible = show,
        enter = fadeIn(Motion.effects()) + expandVertically(Motion.spatial()),
        exit = fadeOut(Motion.effects()) + shrinkVertically(Motion.spatial()),
    ) {
        val entries = remember(missed, env.apps) {
            missed.map { m ->
                val app = env.apps.values.firstOrNull { it.pkg == m.pkg && it.profile == Profile.PERSONAL }
                    ?: env.apps.values.firstOrNull { it.pkg == m.pkg }
                val name = app?.let { env.label(it) } ?: runCatching {
                    context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(m.pkg, 0)).toString()
                }.getOrDefault(m.pkg)
                Triple(app, name, m.count)
            }
        }
        Column(
            Modifier
                .padding(horizontal = 14.dp)
                .padding(bottom = 14.dp)
                .fillMaxWidth()
                .glass(RoundedCornerShape(24.dp), weight = 1.4f)
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)
                .semantics { contentDescription = "What you missed" },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("While Do Not Disturb was on", style = Type.label.copy(color = Ink.Text2).onPhoto(env.glass), modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(36.dp).clip(CircleShape).semantics { contentDescription = "Dismiss" }.tap(label = "Dismiss") { Missed.dismiss() },
                    contentAlignment = Alignment.Center,
                ) { LineIcon(Glyph.close, size = 15.dp, color = Ink.Text2, stroke = 2f) }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp, end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((app, name, count) in entries) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                            .semantics { contentDescription = "$name, $count" }
                            .tap(label = name) {
                                if (app != null) actions.launch(app)
                                else if (!SystemActions.notifications(context)) actions.ui.toast("Open your notifications to see them")
                            }
                            .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (app != null) AppIcon(app, name, 24.dp, env.settings.iconStyle, showLabel = false) { _ ->
                            actions.launch(app)
                        } else Box(Modifier.size(24.dp).clip(CircleShape).background(Ink.Line2))
                        Text(name, style = Type.small.copy(color = Ink.Text), maxLines = 1)
                        Text("$count", style = Type.small.copy(color = LocalAccent.current, fontWeight = FontWeight.Medium))
                    }
                }
            }
        }
    }
}
