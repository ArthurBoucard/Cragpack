package app.cragpack.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.cragpack.designsystem.generated.resources.Res
import app.cragpack.designsystem.generated.resources.archivo
import app.cragpack.designsystem.generated.resources.jetbrains_mono
import app.cragpack.designsystem.tokens.TypeTokens
import org.jetbrains.compose.resources.Font

internal enum class FontRole { Text, Display, Mono }

internal class TypeToken(
    val role: FontRole,
    val sizeSp: Float,
    val weight: Int,
    val lineHeight: Float,
    val letterSpacingEm: Float,
)

/** Type scale from the tokens. Text below 13 (label) is not allowed. */
@Immutable
data class CragTypography(
    val titleXl: TextStyle,
    val h1: TextStyle,
    val h2: TextStyle,
    val h3: TextStyle,
    val big: TextStyle,
    val bigXl: TextStyle,
    val title: TextStyle,
    val section: TextStyle,
    val tab: TextStyle,
    val rowName: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    val mono: TextStyle,
    /** The condensed family. Display styles (textCase uppercase in the tokens) use it, and [CtText] sets text in it upper case. */
    internal val condensed: FontFamily,
)

@Composable
internal fun cragTypography(): CragTypography {
    val text = archivo(width = 100f)
    val display = archivo(width = 75f)
    val mono = FontFamily((400..700 step 100).map { Font(Res.font.jetbrains_mono, FontWeight(it)) })
    val t = TypeTokens
    return CragTypography(
        titleXl = t.titleXl.style(text, display, mono),
        h1 = t.h1.style(text, display, mono),
        h2 = t.h2.style(text, display, mono),
        h3 = t.h3.style(text, display, mono),
        big = t.big.style(text, display, mono),
        bigXl = t.bigXl.style(text, display, mono),
        title = t.title.style(text, display, mono),
        section = t.section.style(text, display, mono),
        tab = t.tab.style(text, display, mono),
        rowName = t.rowName.style(text, display, mono),
        body = t.body.style(text, display, mono),
        label = t.label.style(text, display, mono),
        mono = t.mono.style(text, display, mono),
        condensed = display,
    )
}

/** Archivo is one variable file (wdth, wght): text is normal width, display is condensed. All weights, so `copy(fontWeight = …)` works. */
@Composable
private fun archivo(width: Float) = FontFamily(
    (400..900 step 100).map {
        Font(
            Res.font.archivo,
            FontWeight(it),
            variationSettings = FontVariation.Settings(FontVariation.weight(it), FontVariation.width(width)),
        )
    },
)

private fun TypeToken.style(text: FontFamily, display: FontFamily, mono: FontFamily) = TextStyle(
    fontFamily = when (role) {
        FontRole.Text -> text
        FontRole.Display -> display
        FontRole.Mono -> mono
    },
    fontSize = sizeSp.sp,
    fontWeight = FontWeight(weight),
    lineHeight = (sizeSp * lineHeight).sp,
    letterSpacing = letterSpacingEm.em,
)
