package dev.gomoku.zenyth.core.designsystem.cover

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.R
import dev.gomoku.zenyth.core.designsystem.theme.ZenythSans
import dev.gomoku.zenyth.core.model.Opening26
import dev.gomoku.zenyth.domain.library.CoverKey
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** The 28 characters the opening names are written in — Noto Serif KR, cut down and renamed. */
private val CoverSerif = FontFamily(Font(R.font.cover_serif, FontWeight.SemiBold))

/**
 * A library cover (2027-01-02, «두 갈래») — drawn, never stored: the opening
 * number and the entry's seed are all it needs. Colours are [CoverPalette]'s.
 *
 * - An opening: the board's middle 5 × 5 as it lies, H8 in the centre, the three
 *   stones on their points. The first stone always covers 天元, so the dot is
 *   drawn on it. Code top left; the name in a bottom corner, the one farther
 *   from the stones.
 * - «일식»: two stones' outlines, one passing the other. The seed turns the
 *   direction (8) and the gap (3).
 * - Nothing saved yet: a thin ring lit from one side, and a small «+».
 *
 * Laid out in a 100 × 100 space scaled to the size. Under [MARKS_FROM], or with
 * [marks] off, the code and the name are left out; a very small one is also
 * drawn a little larger, to fill its square.
 */
@Composable
fun DbCover(
    key: CoverKey,
    modifier: Modifier = Modifier,
    seed: Int = 0,
    corner: Dp = 12.dp,
    marks: Boolean = true,
    /** Set: read as a picture with this name. Unset: decoration. */
    label: String? = null,
) {
    val dark = coverDark
    val art = CoverPalette.coverArt(key, dark)
    val stones = CoverPalette.stones(dark)
    val shape = remember(corner) { RoundedCornerShape(corner) }
    val measurer = rememberTextMeasurer(cacheSize = 4)
    Spacer(
        modifier
            .clip(shape)
            .then(
                if (label != null) {
                    Modifier.semantics {
                        contentDescription = label
                        role = Role.Image
                    }
                } else {
                    Modifier
                },
            )
            .drawWithCache {
                val side = min(size.width, size.height)
                val zoom = if (side < ZOOM_UNDER.toPx()) 1.2f else 1f
                val unit = side / 100f * zoom
                val origin = Offset((size.width - 100f * unit) / 2f, (size.height - 100f * unit) / 2f)
                val opening = key.opening
                val rim = min(1.dp.toPx() / unit, 1.1f)
                val words = if (marks && opening != null && side >= MARKS_FROM.toPx()) coverWords(measurer, opening, art, unit) else null
                onDrawBehind {
                    drawRect(art.face)
                    withTransform({
                        translate(origin.x, origin.y)
                        scale(unit, unit, pivot = Offset.Zero)
                    }) {
                        when {
                            opening != null -> {
                                drawBoard(art.grid, if (words != null) 0.75f else 1.1f)
                                drawOpening(opening, stones, if (dark) rim * 1.25f else rim, rim)
                            }
                            key == CoverKey.EMPTY -> {
                                drawWhisper(art.grid)
                                drawRing(art)
                            }
                            else -> {
                                drawWhisper(art.grid)
                                drawEclipse(seed, art, filledFront = key == CoverKey.E1)
                            }
                        }
                    }
                    words?.let { w ->
                        drawRoundRect(
                            art.badge, origin + Offset(CODE_AT * unit, CODE_AT * unit),
                            Size(codeWidth(opening!!) * unit, CODE_HEIGHT * unit), CornerRadius(CODE_HEIGHT / 2f * unit),
                        )
                        w.forEach { (text, at) -> drawText(text, topLeft = origin + at) }
                    }
                }
            },
    )
}

/**
 * Inside a tinted page the art keeps the theme's own brightness — a cover on
 * the detail page must not read the tinted surface (the same brightness, but
 * said once).
 */
internal val LocalCoverDark = staticCompositionLocalOf<Boolean?> { null }

/** The page re-coloured from [key]'s hue ([CoverPalette.coverScheme]) — for this subtree only. */
@Composable
fun CoverTheme(key: CoverKey, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val dark = base.surface.luminance() < 0.5f
    val scheme = remember(base, key) { CoverPalette.coverScheme(base, key) }
    CompositionLocalProvider(LocalCoverDark provides dark) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Is the theme here a dark one — what a cover reads its art by. */
val coverDark: Boolean
    @Composable @ReadOnlyComposable get() =
        LocalCoverDark.current ?: (MaterialTheme.colorScheme.surface.luminance() < 0.5f)

private val MARKS_FROM = 88.dp
private val ZOOM_UNDER = 72.dp

/** Board geometry in the 100-unit space: lines 15.5 apart about the centre. */
private const val STEP = 15.5f
private const val STONE = 6.7f
private const val CODE_AT = 7f
private const val CODE_HEIGHT = 13f

private fun codeWidth(opening: Int): Float = if (Opening26.abbr[opening].length == 2) 18.5f else 23.5f

/** The three stones' centres, in units. */
internal fun coverStones(opening: Int): List<Offset> =
    Opening26.representative(opening).map { Offset(50f + (it.x - 7) * STEP, 50f + (it.y - 7) * STEP) }

/** The name's box, bottom left or bottom right. */
private val NAME_LEFT = Rect(6f, 70f, 17.5f, 93.5f)
private val NAME_RIGHT = Rect(82.5f, 70f, 94f, 93.5f)

/** From [box] to the nearest stone's edge, in units. */
private fun gap(box: Rect, stones: List<Offset>): Float = stones.minOf { p ->
    hypot(maxOf(box.left - p.x, 0f, p.x - box.right), maxOf(box.top - p.y, 0f, p.y - box.bottom))
} - STONE

/** Where the name goes: the bottom corner farther from the stones, left when they are even. */
internal fun nameBox(opening: Int): Rect {
    val stones = coverStones(opening)
    return if (gap(NAME_LEFT, stones) >= gap(NAME_RIGHT, stones) - 0.01f) NAME_LEFT else NAME_RIGHT
}

/** The clear space the code and the name keep from the stones, in units. */
internal fun markClearance(opening: Int): Float {
    val stones = coverStones(opening)
    return min(gap(nameBox(opening), stones), gap(Rect(CODE_AT, CODE_AT, CODE_AT + codeWidth(opening), CODE_AT + CODE_HEIGHT), stones))
}

/** The code and the two characters, each with its top left in pixels. Sized by the cover, not by the font setting. */
private fun Density.coverWords(measurer: TextMeasurer, opening: Int, art: CoverArt, unit: Float): List<Pair<TextLayoutResult, Offset>> {
    fun place(text: String, style: TextStyle, x: Float, baseline: Float): Pair<TextLayoutResult, Offset> {
        val t = measurer.measure(text, style, softWrap = false, maxLines = 1, density = this)
        return t to Offset(x * unit - t.size.width / 2f, baseline * unit - t.firstBaseline)
    }
    val code = TextStyle(color = art.code, fontSize = (9.6f * unit).toSp(), fontFamily = ZenythSans, fontWeight = FontWeight.Bold)
    val name = TextStyle(color = art.name, fontSize = (11.3f * unit).toSp(), fontFamily = CoverSerif, fontWeight = FontWeight.SemiBold)
    val x = nameBox(opening).center.x
    return listOf(
        place(Opening26.abbr[opening], code, CODE_AT + codeWidth(opening) / 2f, 16.9f),
        place(Opening26.hanja[opening].take(1), name, x, 80f),
        place(Opening26.hanja[opening].drop(1), name, x, 92f),
    )
}

private fun lineAt(j: Int) = 50f + j * STEP

/** Five by five lines: the outer ones lighter, every one fading out toward its ends. */
private fun DrawScope.drawBoard(grid: Color, width: Float) {
    for (j in -2..2) {
        val c = grid.copy(alpha = if (abs(j) == 2) 0.6f else if (j == 0) 1f else 0.9f)
        val clear = c.copy(alpha = 0f)
        val fade = arrayOf(0.09f to clear, 0.33f to c, 0.67f to c, 0.91f to clear)
        val p = lineAt(j)
        drawLine(Brush.horizontalGradient(*fade, startX = 0f, endX = 100f), Offset(4f, p), Offset(96f, p), width)
        drawLine(Brush.verticalGradient(*fade, startY = 0f, endY = 100f), Offset(p, 4f), Offset(p, 96f), width)
    }
}

/** The same lines as a whisper round a symbol: none in the middle, none at the edge. */
private fun DrawScope.drawWhisper(grid: Color) {
    val clear = grid.copy(alpha = 0f)
    val brush = Brush.radialGradient(0.46f to clear, 0.68f to grid.copy(alpha = 0.62f), 0.96f to clear, center = Offset(50f, 50f), radius = 50f)
    for (j in -2..2) {
        val p = lineAt(j)
        drawLine(brush, Offset(4f, p), Offset(96f, p), 0.75f)
        drawLine(brush, Offset(p, 4f), Offset(p, 96f), 0.75f)
    }
}

private fun DrawScope.drawOpening(opening: Int, s: CoverStones, blackRim: Float, whiteRim: Float) {
    coverStones(opening).forEachIndexed { i, c ->
        val black = i % 2 == 0
        val light = Offset(c.x - STONE * 0.24f, c.y - STONE * 0.4f)
        val body = if (black) {
            Brush.radialGradient(0f to s.blackLit, 0.8f to s.black, center = light, radius = STONE * 1.6f)
        } else {
            Brush.radialGradient(0.3f to s.white, 1f to s.whiteShade, center = light, radius = STONE * 1.9f)
        }
        drawCircle(body, STONE, c)
        drawCircle(if (black) s.blackRim else s.whiteRim, STONE, c, style = Stroke(if (black) blackRim else whiteRim))
    }
    drawCircle(Color.White, 1.75f, Offset(50f, 50f))
}

/** A stone's outline as an eclipse's ring: bright at the upper right, where a small stone sits, and nearly gone opposite. */
private fun DrawScope.drawRing(art: CoverArt) {
    val r = 18.5f
    val box = Size(r * 2, r * 2)
    val step = 360f / RING_PARTS
    for (k in 0 until RING_PARTS) {
        val mid = (k + 0.5f) * step
        val lit = (1f + cos(Math.toRadians(mid + 45.0)).toFloat()) / 2f
        drawArc(
            lerp(art.face, art.code, 0.16f + 0.84f * lit.pow(1.6f)), k * step, step * 1.35f, false,
            Offset(50f - r, 50f - r), box, style = Stroke(0.75f + lit.pow(2.2f)),
        )
    }
    val q = r * sqrt(0.5f)
    val bead = Offset(50f + q, 50f - q)
    drawCircle(art.face, 4f, bead)
    drawCircle(art.code, 1.9f, bead)
    drawLine(art.code, Offset(47.2f, 50f), Offset(52.8f, 50f), 1f, StrokeCap.Round)
    drawLine(art.code, Offset(50f, 47.2f), Offset(50f, 52.8f), 1f, StrokeCap.Round)
}

private const val RING_PARTS = 72

/** Eight directions × three gaps — two eclipses side by side on one shelf still differ. */
private fun DrawScope.drawEclipse(seed: Int, art: CoverArt, filledFront: Boolean) {
    val s = Math.floorMod(seed, Int.MAX_VALUE)
    val gap = floatArrayOf(10f, 12f, 14f)[(s / 8) % 3]
    val r = 15.5f
    rotate((s % 8) * 45f, pivot = Offset(50f, 50f)) {
        val back = Offset(50f + gap / 2f, 50f)
        val front = Offset(50f - gap / 2f, 50f)
        drawCircle(art.code.copy(alpha = 0.12f), r, back)
        drawCircle(art.code, r, back, style = Stroke(1f))
        drawCircle(art.face, r, front)
        if (filledFront) drawCircle(art.code.copy(alpha = 0.22f), r, front)
        drawCircle(art.name, r, front, style = Stroke(0.9f))
    }
}
