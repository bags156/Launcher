package dev.bags156.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bags156.launcher.data.AppEntry
import dev.bags156.launcher.data.AppRepository
import dev.bags156.launcher.data.IconStyle
import kotlinx.coroutines.delay

val LocalApps = staticCompositionLocalOf<AppRepository?> { null }
val LocalActions = staticCompositionLocalOf<Actions?> { null }

/** Presses shrink a little on a spring and come back with a small overshoot. */
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.92f): Modifier = this.then(
    Modifier.composedPress(source, pressed)
)

@Composable
private fun pressFactor(source: MutableInteractionSource, pressed: Float): Float {
    val isPressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (isPressed) pressed else 1f, if (isPressed) Motion.snappy() else Motion.bouncy(), label = "press")
    return s
}

private fun Modifier.composedPress(source: MutableInteractionSource, pressed: Float): Modifier =
    composed {
        val s = pressFactor(source, pressed)
        graphicsLayer { scaleX = s; scaleY = s }
    }

/** A tap target with the press spring and no ripple. */
fun Modifier.tap(onLongClick: (() -> Unit)? = null, label: String? = null, onClick: () -> Unit): Modifier =
    composed {
        val source = remember { MutableInteractionSource() }
        val view = LocalView.current
        this
            .pressScale(source)
            .combinedClickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClickLabel = label,
                onLongClick = onLongClick?.let { { Haptics.press(view); it() } },
                onClick = onClick,
            )
    }

/** A card: frosted glass over your photo, translucent over the wallpaper, solid on pure black. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") glass: Boolean = false,
    corner: Dp = 24.dp,
    border: Color? = null,
    padding: Dp = 16.dp,
    /** How frosted: more keeps small text readable over a bright photo. */
    weight: Float = 1f,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .glass(RoundedCornerShape(corner), weight = weight, edgeColor = border)
            .padding(padding),
        content = content,
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val onPhoto = LocalOnPhoto.current
    Text(text, style = Type.label.copy(color = if (onPhoto) Ink.Text2 else Ink.Faint).onPhoto(onPhoto),
        modifier = modifier.padding(start = 4.dp, bottom = 10.dp))
}

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, icon: String? = null, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val bg by animateColorAsState(if (selected) accent else Color.Transparent, Motion.effects(), label = "chip")
    val fg by animateColorAsState(if (selected) Ink.Black else Ink.Text2, Motion.effects(), label = "chipText")
    Row(
        modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(bg)
            .border(1.dp, if (selected) Color.Transparent else Ink.Line2, RoundedCornerShape(17.dp))
            .tap(onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) LineIcon(icon, size = 15.dp, color = fg)
        Text(text, style = Type.small.copy(color = fg, fontWeight = FontWeight.Medium))
    }
}

@Composable
fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit, label: String) {
    val accent = LocalAccent.current
    val track by animateColorAsState(if (checked) accent else Ink.Line2, Motion.effects(), label = "track")
    val knob by animateColorAsState(if (checked) Ink.Black else Ink.Faint, Motion.effects(), label = "knob")
    val x by animateDpAsState(if (checked) 18.dp else 0.dp, Motion.bouncy(), label = "knobX")
    val view = LocalView.current
    Box(
        Modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(track)
            .semantics { contentDescription = label }
            .clickable(role = Role.Switch) { Haptics.tick(view); onChange(!checked) }
            .padding(3.dp)
    ) {
        Box(Modifier.offset(x = x).size(20.dp).clip(CircleShape).background(knob))
    }
}

@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .glass(RoundedCornerShape(22.dp))
            .padding(3.dp)
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val bg by animateColorAsState(if (on) Color(0xFF262626) else Color.Transparent, Motion.effects(), label = "seg")
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(19.dp))
                    .background(bg)
                    .clickable(role = Role.Tab) { Haptics.tick(view); onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Type.small.copy(color = if (on) Ink.Text else Ink.Muted), maxLines = 1)
            }
        }
    }
}

@Composable
fun SettingRow(
    title: String,
    subtitle: String? = null,
    icon: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Ink.Raised).border(1.dp, Ink.Line2, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { LineIcon(icon, size = 19.dp, color = Ink.Text2) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Type.body)
            if (subtitle != null) Text(subtitle, style = Type.tiny)
        }
        if (trailing != null) trailing()
        else if (onClick != null) LineIcon(Glyph.chevronRight, size = 16.dp, color = Ink.Ghost)
    }
}

@Composable
fun PageScaffold(title: String, onBack: () -> Unit, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).tap(label = "Back", onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { LineIcon(Glyph.back, size = 22.dp, color = Ink.Text) }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 32.dp)
        ) {
            Text(title, style = Type.heading, modifier = Modifier.padding(top = 4.dp))
            if (subtitle != null) Text(subtitle, style = Type.small.copy(lineHeight = 19.sp), modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(22.dp))
            content()
        }
    }
}

@Composable
fun LauncherSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, steps: Int = 0, label: String, valueDescription: String? = null) {
    val accent = LocalAccent.current
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = range,
        steps = steps,
        modifier = Modifier.semantics {
            contentDescription = label
            if (valueDescription != null) stateDescription = valueDescription
        },
        colors = SliderDefaults.colors(
            thumbColor = accent,
            activeTrackColor = accent,
            inactiveTrackColor = Ink.Line2,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
        ),
    )
}

@Composable
fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    capitalize: Boolean = true,
    style: TextStyle = Type.body.copy(fontSize = 16.sp),
    onDone: (() -> Unit)? = null,
) {
    val accent = LocalAccent.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = singleLine,
        textStyle = style,
        cursorBrush = SolidColor(accent),
        keyboardOptions = KeyboardOptions(
            capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(18.dp), weight = 1.3f)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                if (value.isEmpty()) Text(placeholder, style = style.copy(color = Ink.Ghost))
                inner()
            }
        },
    )
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Box(
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(if (enabled) accent else Ink.Line2)
            .then(if (enabled) Modifier.tap(onClick = onClick) else Modifier)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.body.copy(color = if (enabled) Ink.Black else Ink.Muted, fontWeight = FontWeight.Medium, fontSize = 16.sp))
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, icon: String? = null, onClick: () -> Unit) {
    Row(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, Ink.Line3, RoundedCornerShape(24.dp))
            .tap(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) LineIcon(icon, size = 17.dp, color = Ink.Text2)
        Text(text, style = Type.body.copy(color = Ink.Text2))
    }
}

/** A dashed outline, for edit mode and empty slots. */
fun Modifier.dashed(color: Color, corner: Dp = 24.dp): Modifier = drawBehind {
    val r = corner.toPx()
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(r, r),
        style = Stroke(width = 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)),
    )
}

@Composable
fun LauncherSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = if (LocalOnPhoto.current) Color(0xF0101012) else Color(0xFF0F0F0F),
        scrimColor = Color(0x99000000),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Ink.Line3))
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), content = content)
    }
}

@Composable
fun SheetTitle(text: String, subtitle: String? = null) {
    Column(Modifier.padding(top = 8.dp, bottom = 18.dp)) {
        Text(text, style = Type.title.copy(fontSize = 22.sp))
        if (subtitle != null) Text(subtitle, style = Type.small, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Short messages that slide up from the bottom and leave on their own. */
@Composable
fun BoxScope.Toast(message: String?, onGone: () -> Unit) {
    LaunchedEffect(message) {
        if (message != null) {
            delay(3200)
            onGone()
        }
    }
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(Motion.effects()) + slideInVertically(Motion.spatial()) { it / 2 },
        exit = fadeOut(Motion.effects()) + slideOutVertically(Motion.spatial()) { it / 2 },
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp, start = 24.dp, end = 24.dp),
    ) {
        var last by remember { mutableStateOf("") }
        if (message != null) last = message
        Box(
            Modifier
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1A1A1A))
                .border(1.dp, Ink.Line2, RoundedCornerShape(20.dp))
                .clickable { onGone() }
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Text(last, style = Type.small.copy(color = Ink.Text, lineHeight = 19.sp))
        }
    }
}

fun monogram(label: String): String {
    val words = label.split(' ', '-', '_').filter { it.isNotBlank() }
    return when {
        words.size >= 2 -> (words[0].take(1) + words[1].take(1)).uppercase()
        label.length >= 2 -> label.take(1).uppercase() + label.substring(1, 2).lowercase()
        else -> label.uppercase()
    }
}

/**
 * An app's icon, with an optional label and notification dot. Icons come from memory or disk first,
 * so lists draw without a blank flash.
 */
@Composable
fun AppIcon(
    entry: AppEntry,
    label: String,
    size: Dp,
    style: IconStyle,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    dot: Boolean = false,
    labelColor: Color = Ink.Text2,
    onLongClick: (() -> Unit)? = null,
    onClick: (Rect?) -> Unit,
) {
    val repo = LocalApps.current
    val accent = LocalAccent.current
    val accentInt = accent.toArgb()
    val iconSize = size * LocalAppIconScale.current
    val shape = LocalAppIconShape.current
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val version = repo?.iconVersion?.collectAsState()?.value ?: 0
    val bitmap by produceState(
        initialValue = if (style == IconStyle.LETTERS) null else repo?.cachedIcon(entry, style, accentInt, shape),
        entry.key, style, accentInt, shape, version,
    ) {
        if (style == IconStyle.LETTERS || repo == null) {
            value = null
        } else {
            value = repo.cachedIcon(entry, style, accentInt, shape) ?: repo.cachedIcon(entry, style, accentInt)
            value = repo.icon(entry, style, accentInt, shape) ?: value
        }
    }
    Column(
        modifier
            .semantics { contentDescription = label }
            .tap(onLongClick = onLongClick, label = label) { onClick(bounds) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // Keep the slot (and its tap target) stable while only the artwork changes size.
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Box(Modifier.size(iconSize).onGloballyPositioned { bounds = it.boundsInWindow() }) {
                val b = bitmap
                when {
                    style == IconStyle.LETTERS -> Box(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(iconSize * 0.3f)).background(Ink.Tile).border(1.dp, Ink.Line2, RoundedCornerShape(iconSize * 0.3f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(monogram(label), style = Type.body.copy(fontSize = (iconSize.value * 0.3f).sp, fontWeight = FontWeight.Medium, color = Ink.Text))
                    }
                    b != null -> Image(b, contentDescription = null, modifier = Modifier.fillMaxSize())
                    else -> Box(Modifier.fillMaxSize().clip(CircleShape).background(Ink.Tile))
                }
                if (dot) {
                    Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 1.dp, y = (-1).dp).size(iconSize * 0.2f)
                            .clip(CircleShape).background(Ink.Black).padding(2.dp).clip(CircleShape).background(accent)
                    )
                }
            }
        }
        if (showLabel) {
            Text(
                label,
                style = Type.tiny.copy(color = if (LocalOnPhoto.current) Ink.Text else labelColor, fontSize = 12.sp).onPhoto(LocalOnPhoto.current),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(size + 22.dp),
            )
        }
    }
}

/** Lays children out at even widths with a gap, like a one-row grid. */
@Composable
fun EvenRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top, content = content)
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Ink.Line))
}
