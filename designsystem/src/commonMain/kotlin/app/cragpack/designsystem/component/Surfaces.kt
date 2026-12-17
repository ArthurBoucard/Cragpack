package app.cragpack.designsystem.component

import androidx.compose.ui.semantics.clearAndSetSemantics
import org.jetbrains.compose.resources.stringResource
import app.cragpack.designsystem.generated.resources.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.cragpack.designsystem.icon.LucideIcon
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.theme.DarkContent
import app.cragpack.designsystem.tokens.ColorTokens
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.tokens.SizeTokens

/** Rule 3: a dashed outline means missing or not done yet. */
fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = SizeTokens.outline) = drawBehind { dashedRect(color, radius, width) }

/**
 * Where a dragged row will land: an accent dashed box the row's size, [offsetY] px from the row's own place.
 * Put it on the row outside its drag offset, so it stays put while the row moves.
 */
@Composable
fun Modifier.dropSlot(offsetY: () -> Float): Modifier {
    val accent = CragpackTheme.colors.accent
    return drawBehind { translate(top = offsetY()) { dashedRect(accent, RadiusTokens.md, SizeTokens.outline) } }
}

private fun DrawScope.dashedRect(color: Color, radius: Dp, width: Dp) {
    val w = width.toPx()
    val r = radius.toPx().coerceAtMost((size.minDimension - w) / 2)
    drawRoundRect(
        color = color,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(r),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * w, 2.5f * w))),
    )
}

/** A hairline rule along the bottom: list and form rows have no box, only this between them. */
internal fun Modifier.ruleBelow(color: Color) = drawBehind {
    val w = 1.dp.toPx()
    drawLine(color, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
}

/**
 * `.sec` — a section title in caps over a 2 ink rule, with an optional [count] (mono) and [note] on the right:
 * "BAS CUVIER  4 planned". Lists under it keep their hairline rules.
 */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, count: Int? = null, note: String? = null) {
    val c = CragpackTheme.colors
    Row(
        modifier.fillMaxWidth().drawBehind {
            val w = SizeTokens.rule.toPx()
            drawLine(c.ink, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
        }.padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CtText(title, Modifier.weight(1f).alignByBaseline(), style = CragpackTheme.type.section, maxLines = 1)
        if (count != null) CtText("$count", Modifier.alignByBaseline(), style = CragpackTheme.type.mono, color = c.ink2, maxLines = 1)
        if (note != null) CtText(note, Modifier.alignByBaseline(), style = CragpackTheme.type.label, color = c.ink2, maxLines = 1)
    }
}

/** A boxless row with a caps [label] on the left (Want, Sent) and anything after it; a hairline rule below. */
@Composable
fun LabelRow(label: String, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val c = CragpackTheme.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).ruleBelow(c.line),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CtText(label, Modifier.width(56.dp), style = CragpackTheme.type.tab, color = c.ink2, maxLines = 1, maxScale = ControlTextScale)
        content()
    }
}

/** A climber's note: avatar and text, no box. [onClick] (your own notes) opens it to edit. */
@Composable
fun NoteRow(author: String, colorIndex: Int, text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(RadiusTokens.md)
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.ctClickable(true, Role.Button, shape, onClick) else Modifier)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(author, colorIndex, size = AvatarSize.Sm)
        CtText(text, Modifier.weight(1f).padding(top = 2.dp))
        if (onClick != null) CtIcon(LucideIcon.EllipsisVertical, stringResource(Res.string.edit_note), size = 20.dp, tint = CragpackTheme.colors.ink2)
    }
}

/** `.card` — a 1.5 ink outline, radius md, no fill; dashed when [todo]. */
@Composable
fun CtCard(
    modifier: Modifier = Modifier,
    todo: Boolean = false,
    radius: Dp = RadiusTokens.md,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .then(if (onClick != null) Modifier.ctClickable(true, Role.Button, shape, onLongClick, onClick) else Modifier)
            .then(
                if (todo) Modifier.dashedBorder(c.ink, radius)
                else Modifier.clip(shape).outline(c.ink, shape),
            ),
        content = content,
    )
}

/**
 * `.photo` — a dark photo surface: the image at [imagePath] (an absolute file path or a URL) under a scrim so
 * text stays readable, or without one the flat banner colour, with contour lines from [seed] when given
 * (a trip or objective id: banners and trip cards). Dark colours inside in both themes.
 * [onImageDone] fires once the image has loaded or failed to (the share card waits for it before capturing).
 */
@Composable
fun PhotoSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(RadiusTokens.lg),
    onClick: (() -> Unit)? = null,
    imagePath: String? = null,
    seed: String? = null,
    onImageDone: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier
            .then(if (onClick != null) Modifier.ctClickable(true, Role.Button, shape, onClick) else Modifier)
            .clip(shape)
            .background(CragpackTheme.colors.banner)
            .then(if (imagePath == null && seed != null) Modifier.contourLines(seed) else Modifier),
    ) {
        if (imagePath != null) {
            val scrim = ColorTokens.photoScrim
            AsyncImage(
                imagePath, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                onSuccess = { onImageDone() }, onError = { onImageDone() },
            )
            // Dark behind the top bar, clear through the middle, dark again under the title, whatever the photo.
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to scrim.copy(alpha = 0.55f),
                        0.2f to scrim.copy(alpha = 0.55f), // a banner's top bar reaches down to ~30%
                        0.35f to scrim.copy(alpha = 0f),
                        0.45f to scrim.copy(alpha = 0f),
                        0.6f to scrim.copy(alpha = 0.7f),
                        1f to scrim,
                    ),
                ),
            )
        }
        DarkContent { content() }
    }
}

/** `.media` — a beta thumbnail, 108×128, label at the bottom. [onlineOnly] adds the empty offline dot (YouTube). */
@Composable
fun BetaThumb(
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    imagePath: String? = null,
    icon: LucideIcon? = null,
    onlineOnly: Boolean = false,
) = PhotoSurface(modifier.size(108.dp, 128.dp), RoundedCornerShape(RadiusTokens.md), onClick, imagePath) {
    if (icon != null) CtIcon(icon, null, Modifier.align(Alignment.Center), size = 28.dp)
    Row(
        Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onlineOnly) Box(Modifier.size(10.dp).border(2.dp, CragpackTheme.colors.ink, CircleShape))
        CtText(label, style = CragpackTheme.type.label, maxLines = 1, maxScale = ControlTextScale, shrinkToFit = true)
    }
}

/** `.media.add` — the + at the start of the beta strip, labelled like the thumbs beside it. */
@Composable
fun AddBetaThumb(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val addBeta = stringResource(Res.string.add_beta)
    CtCard(modifier.size(108.dp, 128.dp).semantics { contentDescription = addBeta }, todo = true, onClick = onClick) {
        Column(Modifier.align(Alignment.Center).clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CtIcon(LucideIcon.Plus, null)
            CtText(stringResource(Res.string.add), style = CragpackTheme.type.tab, maxLines = 1, maxScale = ControlTextScale)
        }
    }
}

/** `.tile` — caps label on top, big mono number (and [unit]) at the bottom with an optional [line] under it, optional corner action. Dashed when [todo]. */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    line: String? = null,
    todo: Boolean = false,
    onClick: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) = CtCard(modifier, todo = todo, onClick = onClick) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 116.dp).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        CtText(label, style = CragpackTheme.type.section)
        Column {
            BigNumber(value, unit)
            line?.let { CtText(it, color = CragpackTheme.colors.ink2) }
        }
    }
    if (action != null) Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { action() }
}

/** `.big` with its small trailing unit: "18 · 6 unplanned". Mono is for numbers only, so a value in words ("Not planned") is set as a row name. */
@Composable
fun BigNumber(value: String, unit: String? = null, modifier: Modifier = Modifier, xl: Boolean = false) {
    val t = CragpackTheme.type
    val number = value.firstOrNull()?.isDigit() == true
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CtText(value, Modifier.alignByBaseline(), style = if (!number) t.rowName else if (xl) t.bigXl else t.big, maxLines = if (number) 1 else Int.MAX_VALUE)
        if (unit != null) {
            CtText(
                unit,
                Modifier.alignByBaseline(),
                style = t.body.copy(fontSize = if (xl) t.body.fontSize * 16 / 15 else t.body.fontSize * 14 / 15),
                color = CragpackTheme.colors.ink2,
                maxLines = 1,
            )
        }
    }
}

/** `.empty` — inside a dashed card: an optional icon, a title, an optional line of text and one action. */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: LucideIcon? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Box(modifier.dashedBorder(CragpackTheme.colors.ink, RadiusTokens.md).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            icon?.let { CtIcon(it, null) }
            CtText(title, style = CragpackTheme.type.h3, textAlign = TextAlign.Center)
            text?.let { CtText(it, color = CragpackTheme.colors.ink2, textAlign = TextAlign.Center) }
            action?.invoke()
        }
    }
}

/** Errors (docs/04): never red text, a dashed row saying what's wrong and how to fix it, plus at most one [action]. */
@Composable
fun ErrorRow(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().dashedBorder(CragpackTheme.colors.ink, RadiusTokens.md).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CtText(text, Modifier.weight(1f))
        action?.invoke()
    }
}

/** A sheet's action as a row (Climber 31): icon and label from the left, a rule below. [danger] only for destructive ones (rule 13). */
@Composable
fun ActionRow(text: String, icon: LucideIcon, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false, enabled: Boolean = true) {
    val c = CragpackTheme.colors
    val tint = if (danger) c.dangerInk else c.ink
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = SizeTokens.rowSlim)
            .ctClickable(enabled, Role.Button, RectangleShape, onClick)
            .ruleBelow(c.line),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CtIcon(icon, null, tint = tint)
        CtText(text, style = CragpackTheme.type.rowName, color = tint, maxLines = 1)
    }
}

/** `.row` — leading (grade, avatar, thumb), title and meta, trailing action. Dashed when [todo]. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    meta: String? = null,
    todo: Boolean = false,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val line: (@Composable RowScope.() -> Unit)? = meta?.let { m ->
        { CtText(m, style = CragpackTheme.type.label, color = CragpackTheme.colors.ink2) }
    }
    ListRow(title, modifier, todo, onClick, leading, trailing, meta = line)
}

/**
 * `.row` with a composable meta line (avatars, sent tick). No box: a rule below, or a dashed box when [todo].
 * [lifted] is the drag state: a raised card with an ink outline, tilted −3°.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    todo: Boolean = false,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    lifted: Boolean = false,
    meta: (@Composable RowScope.() -> Unit)?,
) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(RadiusTokens.md)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = SizeTokens.row)
            .then(if (onClick != null) Modifier.ctClickable(true, Role.Button, shape, onLongClick, onClick) else Modifier)
            .then(
                when {
                    lifted -> Modifier
                        .graphicsLayer { rotationZ = -3f }
                        .shadow(16.dp, shape)
                        .background(c.raised, shape)
                        .outline(c.ink, shape)
                        .padding(horizontal = 12.dp)
                    todo -> Modifier.dashedBorder(c.ink, RadiusTokens.md).padding(horizontal = 8.dp)
                    else -> Modifier.ruleBelow(c.line)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            CtText(title, style = CragpackTheme.type.rowName)
            if (meta != null) {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    meta()
                }
            }
        }
        trailing?.invoke(this)
    }
}
