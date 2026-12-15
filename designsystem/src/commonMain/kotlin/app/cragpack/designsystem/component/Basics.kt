package app.cragpack.designsystem.component

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.theme.LocalContentColor
import app.cragpack.designsystem.tokens.IconTokens
import app.cragpack.designsystem.tokens.SizeTokens
import org.jetbrains.compose.resources.vectorResource

/** Text. Condensed styles (h1, h3, title, section, tab) are set upper case unless [caps] says otherwise. */
@Composable
fun CtText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = CragpackTheme.type.body,
    color: Color = LocalContentColor.current,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Unspecified,
    caps: Boolean = style.fontFamily == CragpackTheme.type.condensed,
    maxScale: Float = Float.MAX_VALUE,
    shrinkToFit: Boolean = false,
) = TextScaleAtMost(maxScale) {
    BasicText(
        if (caps) text.uppercase() else text,
        modifier,
        style.copy(color = color, textAlign = textAlign),
        overflow = TextOverflow.Ellipsis,
        maxLines = maxLines,
        // Shrinks a label that doesn't fit its box, down to 9, before cutting it off.
        autoSize = if (shrinkToFit) TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp) else null,
    )
}

/**
 * Running text with links that open in the browser ("By continuing you accept the Terms and Privacy policy").
 * Each of [links] is (words in [text], URL); those words are underlined in ink.
 */
@Composable
fun CtLinkText(
    text: String,
    links: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    style: TextStyle = CragpackTheme.type.label,
    color: Color = CragpackTheme.colors.ink2,
    textAlign: TextAlign = TextAlign.Unspecified,
) {
    val linkStyle = TextLinkStyles(SpanStyle(color = CragpackTheme.colors.ink, textDecoration = TextDecoration.Underline))
    val annotated = buildAnnotatedString {
        append(text)
        links.forEach { (words, url) ->
            val at = text.indexOf(words)
            if (at >= 0) addLink(LinkAnnotation.Url(url, linkStyle), at, at + words.length)
        }
    }
    BasicText(annotated, modifier, style.copy(color = color, textAlign = textAlign))
}

/**
 * How far the label of a fixed-size control (dock tabs, day tabs, chips, grade tags, buttons) grows with the
 * phone's text size: past this it would be cut off. Text everywhere else grows freely and wraps.
 */
const val ControlTextScale = 1.3f

/** Caps the phone's text size for [content] at [max]× (1 = ignore it). */
@Composable
internal fun TextScaleAtMost(max: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    if (d.fontScale <= max) content()
    else CompositionLocalProvider(LocalDensity provides Density(d.density, max), content = content)
}

/** The 1.5-wide outline of anything tappable (rule 2). */
internal fun Modifier.outline(color: Color, shape: Shape) = border(SizeTokens.outline, color, shape)

/** The same outline, dashed while something is missing or not done yet (rule 3). */
internal fun Modifier.outline(color: Color, radius: Dp, dashed: Boolean) =
    if (dashed) dashedBorder(color, radius) else outline(color, RoundedCornerShape(radius))

/** Lucide icon, 24 by default (18 small). Pass a [contentDescription] unless a label sits next to it. */
@Composable
fun CtIcon(
    icon: LucideIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = IconTokens.size,
    tint: Color = LocalContentColor.current,
) = Image(vectorResource(icon.res), contentDescription, modifier.size(size), colorFilter = ColorFilter.tint(tint))

/**
 * Shared touch behaviour from the design system "States": pressed = scale 0.97, disabled = 40% opacity,
 * focus = 3-wide ink outline. No ripple. Tapping any control leaves the text field being edited,
 * so the keyboard doesn't hide the choices below it.
 */
@Composable
internal fun Modifier.ctClickable(enabled: Boolean, role: Role, shape: Shape, onClick: () -> Unit): Modifier =
    ctClickable(enabled, role, shape, null, onClick)

/**
 * Catches taps without being a button to screen readers: scrims and the panels on them. Those close
 * with their ✕ or system back, so there's nothing to announce.
 */
internal fun Modifier.tapsOnly(onTap: () -> Unit) = pointerInput(onTap) { detectTapGestures { onTap() } }

/** [ctClickable] that also reacts to a long press (planner rows: move to another day). */
@Composable
internal fun Modifier.ctClickable(enabled: Boolean, role: Role, shape: Shape, onLongClick: (() -> Unit)?, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val focus = LocalFocusManager.current
    val ink = CragpackTheme.colors.ink
    return this
        .graphicsLayer { if (pressed) { scaleX = 0.97f; scaleY = 0.97f } }
        .alpha(if (enabled) 1f else 0.4f)
        .then(if (focused) Modifier.border(3.dp, ink, shape) else Modifier)
        .combinedClickable(
            interaction, indication = null, enabled = enabled, role = role,
            onLongClick = onLongClick?.let { { focus.clearFocus(); it() } },
        ) { focus.clearFocus(); onClick() }
}
