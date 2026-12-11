package app.cragpack.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.RadiusTokens
import app.cragpack.designsystem.tokens.SizeTokens

/** Pegboard dots on the `peg` ground: only behind the Gear board (docs/04 Textures). An ink rule along the top. */
@Composable
fun Modifier.pegboard(): Modifier {
    val c = CragpackTheme.colors
    return background(c.peg).drawBehind {
        val step = 18.dp.toPx()
        val r = 1.7.dp.toPx()
        var y = 7.dp.toPx() + step / 2
        while (y < size.height) {
            var x = 7.dp.toPx() + step / 2
            while (x < size.width) {
                drawCircle(c.pegDot, r, Offset(x, y))
                x += step
            }
            y += step
        }
        drawLine(c.ink, Offset.Zero, Offset(size.width, 0f), SizeTokens.outline.toPx())
    }
}

/**
 * A gear tag hanging on the pegboard: hook hole, the kind's [icon], "claimed/needed" in mono, the [name], and a
 * [footer] (who brings it, or Bring 1). Dashed and empty while some is missing (rule 3).
 */
@Composable
fun GearTag(
    name: String,
    icon: LucideIcon,
    claimed: Int,
    needed: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit,
) {
    val c = CragpackTheme.colors
    val shape = RoundedCornerShape(RadiusTokens.md)
    val missing = claimed < needed
    Box(
        modifier
            .height(140.dp)
            .ctClickable(true, Role.Button, shape, onClick)
            .clip(shape).background(if (missing) c.peg else c.raised)
            .then(if (missing) Modifier.dashedBorder(c.ink, RadiusTokens.md) else Modifier.outline(c.ink, shape)),
    ) {
        // The hook hole: shows the pegboard through the tag.
        Box(Modifier.align(Alignment.TopCenter).offset(y = 6.dp).size(9.dp).clip(CircleShape).background(c.peg).outline(c.ink, CircleShape))
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CtIcon(icon, null, size = 30.dp)
                Row {
                    val mono = CragpackTheme.type.mono.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    CtText("$claimed", style = mono, maxLines = 1)
                    CtText("/$needed", style = mono, color = if (missing) c.ink2 else c.ink, maxLines = 1)
                }
            }
            Spacer(Modifier.weight(1f))
            CtText(name, style = CragpackTheme.type.rowName.copy(fontSize = 16.sp), maxLines = 1)
            Box(Modifier.padding(top = 6.dp)) { footer() }
        }
    }
}
