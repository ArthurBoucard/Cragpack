package app.cragpack.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.max
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.theme.LocalContentColor
import app.cragpack.designsystem.tokens.IconTokens
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.tokens.SizeTokens

private val semibold @Composable get() = CragpackTheme.type.body.copy(fontWeight = FontWeight.SemiBold)

/**
 * `.chip` — toggle or single choice: caps label, radius sm, outlined; the selected one is ink-filled.
 * Without [text] it's a square icon chip (then [contentDescription] names it). Inert when [onClick] is null.
 */
@Composable
fun CtChip(
    text: String?,
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    icon: LucideIcon? = null,
    contentDescription: String? = null,
) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(RadiusTokens.sm)
    Row(
        modifier
            .height(SizeTokens.tapSm)
            .then(if (text == null) Modifier.size(SizeTokens.tapSm) else Modifier)
            .then(if (onClick != null) Modifier.ctClickable(true, Role.Button, shape, onClick) else Modifier)
            .semantics { this.selected = selected; if (contentDescription != null) this.contentDescription = contentDescription }
            .clip(shape)
            .background(if (selected) c.solid else Color.Transparent)
            .outline(if (selected) c.solid else c.ink, shape)
            .padding(horizontal = if (text == null) 0.dp else 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected) c.onSolid else c.ink) {
            if (icon != null) CtIcon(icon, null, size = 20.dp)
            if (text != null) CtText(text, style = CragpackTheme.type.section, maxLines = 1)
        }
    }
}

/** `.seg` — 2 to 4 options in one outlined box, split by ink rules; the selected one is ink-filled. */
@Composable
fun CtSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(RadiusTokens.md)
    Row(modifier.fillMaxWidth().height(SizeTokens.tapSm).clip(shape).outline(c.ink, shape)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            if (i > 0) Box(Modifier.width(SizeTokens.outline).fillMaxHeight().background(c.ink))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .ctClickable(true, Role.RadioButton, RectangleShape) { onSelect(i) }
                    .semantics { this.selected = on }
                    .background(if (on) c.solid else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                CtText(label, style = CragpackTheme.type.section, color = if (on) c.onSolid else c.ink, maxLines = 1)
            }
        }
    }
}

/** The ★ "I want to try it": an outline star, filled orange when on. The shape changes too, so colour isn't the only signal. */
@Composable
fun StarToggle(on: Boolean, onToggle: () -> Unit, contentDescription: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(RadiusTokens.md)
    Box(
        modifier
            .size(SizeTokens.tap)
            .ctClickable(true, Role.Checkbox, shape, onToggle)
            .semantics { this.contentDescription = contentDescription; selected = on },
        contentAlignment = Alignment.Center,
    ) {
        if (on) CtIcon(LucideIcon.StarFilled, null, tint = CragpackTheme.colors.accent) else CtIcon(LucideIcon.Star, null)
    }
}

/**
 * `.row` + `.radio` — one choice in a sheet: an outlined row with a square radio; the selected row is
 * outlined thicker and its radio filled. With [meta] (a second line) the radio comes first and
 * [trailing] (an avatar) last, as in Sync conflict (19).
 */
@Composable
fun CtRadioRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    meta: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(RadiusTokens.md)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = SizeTokens.rowSlim)
            .ctClickable(true, Role.RadioButton, shape, onClick)
            .semantics { this.selected = selected }
            .clip(shape)
            .border(if (selected) 2.5.dp else SizeTokens.outline, if (selected) c.ink else c.line, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val radio = @Composable {
            val box = RoundedCornerShape(RadiusTokens.sm)
            Box(Modifier.size(24.dp).outline(c.ink, box).padding(6.dp)) {
                if (selected) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(2.dp)).background(c.ink))
            }
        }
        if (meta != null) radio()
        Column(Modifier.weight(1f)) {
            CtText(text, style = CragpackTheme.type.rowName, maxLines = 1)
            meta?.let { CtText(it, Modifier.padding(top = 2.dp), style = CragpackTheme.type.label, color = c.ink2, maxLines = 1) }
        }
        trailing?.invoke()
        if (meta == null) radio()
    }
}

/**
 * `.opt` — a big choice button with an icon over its caps label (Add beta: Video, Photo, Topo, Note; Add gear's kinds).
 * [selected] fills it with ink; [todo] dashes it (Other: you'll name it yourself).
 */
@Composable
fun CtOption(
    label: String,
    icon: LucideIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    todo: Boolean = false,
) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(RadiusTokens.md)
    val fg = if (selected) c.onSolid else c.ink
    Column(
        modifier
            .height(84.dp)
            .ctClickable(true, Role.Button, shape, onClick)
            .semantics { this.selected = selected }
            .then(
                when {
                    selected -> Modifier.clip(shape).background(c.solid)
                    todo -> Modifier.dashedBorder(c.ink, RadiusTokens.md)
                    else -> Modifier.outline(c.ink, shape)
                },
            )
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CtIcon(icon, null, tint = fg)
        CtText(label, Modifier.padding(top = 6.dp), style = CragpackTheme.type.tab.copy(letterSpacing = 0.em), color = fg, maxLines = 1)
    }
}

/** `.switch` in a form row — a label with an on/off switch (square, accent when on), a rule below. The whole row toggles. */
@Composable
fun CtSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = CragpackTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = SizeTokens.rowSlim)
            .ctClickable(true, Role.Switch, RectangleShape) { onChange(!checked) }
            .semantics { selected = checked }
            .ruleBelow(c.line),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CtText(label, Modifier.weight(1f), style = CragpackTheme.type.rowName, maxLines = 1)
        val track = RoundedCornerShape(8.dp)
        Box(
            Modifier
                .size(52.dp, 32.dp)
                .clip(track)
                .background(if (checked) c.accent else Color.Transparent)
                .then(if (checked) Modifier else Modifier.outline(c.ink, track))
                .padding(4.dp),
        ) {
            Box(
                Modifier
                    .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                    .size(24.dp)
                    .clip(RoundedCornerShape(RadiusTokens.sm))
                    .background(if (checked) c.onAccent else c.ink),
            )
        }
    }
}

/**
 * `.stepper` in a form row — a label with an outlined − value + box, a rule below. [onStep] gets −1 or +1,
 * never an absolute value, so quick taps add up even before the new value comes back. The buttons stop
 * at the ends of [range].
 */
@Composable
fun CtStepperRow(label: String, value: Int, onStep: (Int) -> Unit, modifier: Modifier = Modifier, range: IntRange = 0..99) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(RadiusTokens.md)
    Row(
        modifier.fillMaxWidth().heightIn(min = SizeTokens.rowSlim).ruleBelow(c.line),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CtText(label, Modifier.weight(1f), style = CragpackTheme.type.rowName, maxLines = 1)
        Row(Modifier.height(48.dp).clip(shape).outline(c.ink, shape), verticalAlignment = Alignment.CenterVertically) {
            StepButton(LucideIcon.Minus, "Less $label", value > range.first) { onStep(-1) }
            CtText("$value", Modifier.widthIn(min = 32.dp), style = CragpackTheme.type.mono.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
            StepButton(LucideIcon.Plus, "More $label", value < range.last) { onStep(+1) }
        }
    }
}

@Composable
private fun StepButton(icon: LucideIcon, contentDescription: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier
        .size(SizeTokens.tapSm, 48.dp)
        .ctClickable(enabled, Role.Button, RectangleShape, onClick)
        .semantics { this.contentDescription = contentDescription },
    contentAlignment = Alignment.Center,
) { CtIcon(icon, null, size = IconTokens.sizeSm) }

/** `.qty` — "2/3": how many are covered out of how many are needed. */
@Composable
fun QuantityBox(text: String, modifier: Modifier = Modifier) = Box(
    modifier.size(48.dp, 40.dp).clip(RoundedCornerShape(RadiusTokens.sm)).background(CragpackTheme.colors.surface2),
    contentAlignment = Alignment.Center,
) {
    CtText(text, style = CragpackTheme.type.mono.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
}

/** One day in [DayTabs]: "Fri", "20", and where once it's planned (a sector, or Rest). */
@Immutable
data class DayTab(val weekday: String, val day: String, val place: String?, val today: Boolean = false)

/**
 * `.days` / `.day` — the trip as calendar day tiles: caps weekday, the day number in mono, the sector underneath.
 * The selected day is ink-filled; once other days have a place, a day without one is dashed (not planned yet).
 * Today reads "Today" with an orange dot. Days share the row's width when they fit and scroll sideways when they don't.
 */
@Composable
fun DayTabs(days: List<DayTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = CragpackTheme.colors
    val t = CragpackTheme.type
    val shape = RoundedCornerShape(RadiusTokens.sm)
    val gap = 6.dp
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val tile = max(64.dp, (maxWidth - SizeTokens.edge * 2 - gap * (days.size - 1)) / days.size.coerceAtLeast(1))
        // Opens with the selected day second from the left, so the day before it still shows.
        val start = with(LocalDensity.current) { ((tile + gap) * (selected - 1).coerceAtLeast(0)).roundToPx() }
        val anyPlace = days.any { it.place != null }
        Row(
            Modifier.horizontalScroll(rememberScrollState(start)).padding(horizontal = SizeTokens.edge),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            days.forEachIndexed { i, d ->
                val on = i == selected
                val fg = if (on) c.onSolid else c.ink
                val todo = !on && anyPlace && d.place == null
                Column(
                    Modifier
                        .size(tile, 76.dp)
                        .ctClickable(true, Role.Tab, shape) { onSelect(i) }
                        .semantics { this.selected = on }
                        .then(
                            when {
                                on -> Modifier.clip(shape).background(c.solid)
                                todo -> Modifier.dashedBorder(c.ink, RadiusTokens.sm)
                                else -> Modifier.outline(c.ink, shape)
                            },
                        )
                        .padding(horizontal = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (d.today) Box(Modifier.size(6.dp).clip(CircleShape).background(c.accent))
                        CtText(if (d.today) "Today" else d.weekday, style = t.tab, color = fg, maxLines = 1)
                    }
                    CtText(d.day, style = t.mono.copy(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold), color = fg, maxLines = 1)
                    // Once any day has a place, every tile keeps the line so the numbers line up.
                    if (anyPlace) CtText(d.place.orEmpty(), style = t.label, color = if (on) c.onSolid else c.ink2, maxLines = 1)
                }
            }
        }
    }
}

/** `.pick` — an unplanned objective in the floating tray: grade tag, name and a +. Tapping it adds it to the day. */
@Composable
fun TrayPick(name: String, grade: String, band: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(RadiusTokens.sm)
    Row(
        modifier
            .height(SizeTokens.tap)
            .ctClickable(true, Role.Button, shape, onClick)
            .semantics { contentDescription = "Add $name" }
            .clip(shape)
            .border(1.dp, c.line, shape)
            .padding(start = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GradeChip(grade, band, size = GradeChipSize.Xs)
        CtText(name, style = semibold, maxLines = 1)
        Box(Modifier.size(SizeTokens.tapSm), contentAlignment = Alignment.Center) {
            CtIcon(LucideIcon.Plus, null, size = 20.dp)
        }
    }
}

/** The floating tray: a raised panel with a caps [title] and mono [count] over a sideways row of [TrayPick]s. */
@Composable
fun TrayPanel(title: String, count: Int, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(RadiusTokens.md)
    Column(modifier.fillMaxWidth().shadow(8.dp, shape).clip(shape).background(c.raised).outline(c.ink, shape).padding(vertical = 10.dp)) {
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            CtText(title, style = CragpackTheme.type.tab, maxLines = 1)
            CtText("$count", style = CragpackTheme.type.mono, color = c.ink2, maxLines = 1)
        }
        LazyRow(
            Modifier.padding(top = 8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** A row of options that wraps; used for chips that can outgrow one line (sectors). */
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    androidx.compose.foundation.layout.FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
