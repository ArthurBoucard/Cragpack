package app.cragpack.designsystem.component

import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import app.cragpack.designsystem.generated.resources.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.designsystem.tokens.IconTokens
import app.cragpack.designsystem.tokens.RadiusTokens

/** Design rule 5: what the top-bar pill says. The last three are a trip saved offline. */
sealed interface SyncStatus {
    /** No account: data lives on this phone only. */
    data object OnThisPhone : SyncStatus
    data object Synced : SyncStatus
    data class Pending(val edits: Int) : SyncStatus
    /** [saved] of [total] objectives have every beta file on this phone. */
    data class Saved(val saved: Int, val total: Int) : SyncStatus
    data class Saving(val percent: Int) : SyncStatus
    data object Paused : SyncStatus
}

/**
 * Design rule 4, the offline dot: full = saved, half = partly saved, empty = not saved; while [saving], a ring
 * filling up to [fraction] in accent.
 */
@Composable
fun OfflineDot(fraction: Float, modifier: Modifier = Modifier, saving: Boolean = false) {
    val c = CragpackTheme.colors
    Canvas(modifier.size(14.dp)) {
        val stroke = SizeTokens.outline.toPx()
        val inset = Offset(stroke / 2, stroke / 2)
        val box = Size(size.width - stroke, size.height - stroke)
        if (saving) {
            drawArc(c.surface2, 0f, 360f, false, inset, box, style = Stroke(stroke * 1.5f))
            drawArc(c.accent, -90f, 360f * fraction.coerceIn(0f, 1f), false, inset, box, style = Stroke(stroke * 1.5f))
            return@Canvas
        }
        drawArc(c.ink, 0f, 360f, false, inset, box, style = Stroke(stroke))
        when {
            fraction >= 1f -> drawCircle(c.ink)
            fraction > 0f -> drawArc(c.ink, 90f, 180f, true, inset, box)
        }
    }
}

/** `.status` — the sync pill in the middle of the top bar: the only pill in the app. Dashed while edits wait. */
@Composable
fun SyncStatusPill(status: SyncStatus, modifier: Modifier = Modifier) {
    val c = CragpackTheme.colors
    val todo = status is SyncStatus.Pending || status is SyncStatus.Paused
    Row(
        modifier
            .height(36.dp)
            .outline(c.ink, RadiusTokens.pill, todo)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (status) {
            SyncStatus.OnThisPhone -> CtIcon(LucideIcon.CloudOff, null, size = IconTokens.sizeSm)
            SyncStatus.Synced -> CtIcon(LucideIcon.Check, null, size = IconTokens.sizeSm, tint = c.accentInk)
            is SyncStatus.Pending -> CtText("${status.edits}", style = CragpackTheme.type.mono, maxLines = 1, maxScale = ControlTextScale)
            is SyncStatus.Saved -> {
                OfflineDot(if (status.total == 0) 1f else status.saved.toFloat() / status.total)
                CtText("${status.saved}/${status.total}", style = CragpackTheme.type.mono, maxLines = 1, maxScale = ControlTextScale)
            }
            is SyncStatus.Saving -> OfflineDot(status.percent / 100f, saving = true)
            SyncStatus.Paused -> CtIcon(LucideIcon.Pause, null, size = IconTokens.sizeSm)
        }
        val text = when (status) {
            SyncStatus.OnThisPhone -> stringResource(Res.string.sync_on_this_phone)
            SyncStatus.Synced -> stringResource(Res.string.sync_synced)
            is SyncStatus.Pending -> pluralStringResource(Res.plurals.sync_edits, status.edits)
            is SyncStatus.Saved -> stringResource(Res.string.sync_saved)
            is SyncStatus.Saving -> stringResource(Res.string.sync_saving, status.percent)
            SyncStatus.Paused -> stringResource(Res.string.sync_paused)
        }
        CtText(text, style = CragpackTheme.type.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, maxScale = ControlTextScale)
    }
}

/**
 * `.tag` — small tag, radius sm: how you signed in, or an offline state with its [dot] (OfflineDot's fraction;
 * [saving] = the filling ring). [todo] dashes it instead of filling it (not saved).
 */
@Composable
fun StatusTag(text: String, modifier: Modifier = Modifier, dot: Float? = null, saving: Boolean = false, todo: Boolean = false) {
    val shape = RoundedCornerShape(RadiusTokens.sm)
    Row(
        modifier
            .then(if (todo) Modifier.outline(CragpackTheme.colors.ink, RadiusTokens.sm, true) else Modifier.clip(shape).background(CragpackTheme.colors.surface2))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dot != null) OfflineDot(dot, saving = saving)
        CtText(text, style = CragpackTheme.type.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, maxScale = ControlTextScale)
    }
}

/** `.now` — accent tag, radius sm, caps: "Now · day 2/5". */
@Composable
fun NowBadge(text: String, modifier: Modifier = Modifier) {
    val c = CragpackTheme.colors
    Box(modifier.height(30.dp).clip(RoundedCornerShape(RadiusTokens.sm)).background(c.accent).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        CtText(text, style = CragpackTheme.type.section, color = c.onAccent, maxLines = 1, maxScale = ControlTextScale)
    }
}

/** `.ticks` — segmented progress: 12-wide ticks, the first [fraction] of the width in accent. */
@Composable
fun SegmentedProgress(fraction: Float, modifier: Modifier = Modifier) {
    val c = CragpackTheme.colors
    Canvas(modifier.fillMaxWidth().height(16.dp)) {
        val tick = 12.dp.toPx()
        val step = 17.5f.dp.toPx()
        fun ticks(color: androidx.compose.ui.graphics.Color) {
            var x = 0f
            while (x < size.width) {
                drawRect(color, Offset(x, 0f), Size(minOf(tick, size.width - x), size.height))
                x += step
            }
        }
        ticks(c.surface2)
        clipRect(right = size.width * fraction.coerceIn(0f, 1f)) { ticks(c.accent) }
    }
}

/**
 * A dashed notice row (screen 18's "storage full" row): [icon], a line of text, and an optional action
 * ("Retry", "Free up", "OK") on the right. For what needs the climber's eye but isn't a dialog.
 */
@Composable
fun NoticeRow(
    text: String,
    modifier: Modifier = Modifier,
    icon: LucideIcon = LucideIcon.TriangleAlert,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) = CtCard(modifier.fillMaxWidth(), todo = true) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = SizeTokens.input).padding(start = SizeTokens.edge, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CtIcon(icon, null, size = IconTokens.sizeSm)
        CtText(text, Modifier.weight(1f), style = CragpackTheme.type.body.copy(fontWeight = FontWeight.SemiBold))
        if (actionLabel != null) CtButton(actionLabel, onAction, style = CtButtonStyle.Ghost, size = CtButtonSize.Sm)
    }
}
