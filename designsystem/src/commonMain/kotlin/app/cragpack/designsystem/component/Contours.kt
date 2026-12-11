package app.cragpack.designsystem.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.cragpack.designsystem.tokens.ColorTokens
import app.cragpack.designsystem.tokens.SizeTokens
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Faint topographic contour lines generated from [seed] (a trip or objective id), so each banner has its own,
 * stable pattern (docs/04 Textures). Dark banners only. Full strength from 140 high; smaller surfaces get tighter rings.
 */
fun Modifier.contourLines(seed: String) = drawWithCache {
    val scale = min(1f, size.height / 140.dp.toPx())
    val thin = Path()
    val index = Path()
    contourRings(seed, size.width, size.height, scale * density).forEachIndexed { k, ring ->
        val path = if ((k + 1) % 4 == 0) index else thin
        ring.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        path.close()
    }
    val line = ColorTokens.bannerLine
    val thinStroke = Stroke(1.dp.toPx())
    val indexStroke = Stroke(SizeTokens.outline.toPx())
    onDrawBehind {
        drawPath(thin, line.copy(alpha = 0.13f), style = thinStroke)
        drawPath(index, line.copy(alpha = 0.26f), style = indexStroke)
    }
}

/**
 * 16 closed rings of 91 points around one centre, wobbled by 5 shared harmonics and stretched 1.4 wide.
 * [unit] is the size of one mock px (scale × density). Same numbers as the canvas mocks' JS.
 */
internal fun contourRings(seed: String, w: Float, h: Float, unit: Float): List<List<Offset>> {
    val r = mulberry32(fnv1a(seed))
    val cx = w * (0.2 + r() * 0.6)
    val cy = h * (0.15 + r() * 0.7)
    val harmonics = (1..5).map { i -> Triple(i, (0.08 + r() * 0.2) / i, r() * 6.2832) }
    return (1..16).map { k ->
        val base = (6 + k * 15) * unit
        (0..90).map { s ->
            val th = s / 90.0 * 6.2832
            var f = 1.0
            for ((i, a, p) in harmonics) f += a * sin(i * th + p + k * 0.05)
            Offset((cx + cos(th) * base * f * 1.4).toFloat(), (cy + sin(th) * base * f).toFloat())
        }
    }
}

/** FNV-1a over UTF-16 code units, like the JS `charCodeAt` loop. */
internal fun fnv1a(s: String): Int {
    var h = 2166136261L.toInt()
    for (c in s) {
        h = h xor c.code
        h *= 16777619
    }
    return h
}

/** mulberry32: a seeded random in [0, 1), bit for bit the JS one (Int overflow = `|0`, `ushr` = `>>>`). */
internal fun mulberry32(seed: Int): () -> Double {
    var a = seed
    return {
        a += 0x6D2B79F5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        (t xor (t ushr 14)).toUInt().toDouble() / 4294967296.0
    }
}
