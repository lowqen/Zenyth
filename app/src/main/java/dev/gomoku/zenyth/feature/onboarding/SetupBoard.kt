package dev.gomoku.zenyth.feature.onboarding

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.BoardType
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.component.drawStone
import dev.gomoku.zenyth.core.designsystem.theme.BoardSkin
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.designsystem.theme.oklch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

/*
 * The setup's picture (docs/engineering-notes.md §6): one board, the app's own
 * stones on it, over a soft wash of colour that ends in the page the app opens
 * on. The steps do not change the picture, they move the eye over the board:
 *
 *  - welcome: an opening is played out and the engine's answer appears on it;
 *  - language: the same board from further away;
 *  - notifications: the line the engine reads goes on, stone by stone.
 *
 * All of it is drawn here; there is no image.
 */

/** A crossing, in cells from the board's middle; down is positive. */
private class Point(val x: Int, val y: Int)

/** H8 H9 J10 I9 G9 I7 — an even opening, black to move. */
private val Opening = listOf(Point(0, 0), Point(0, -1), Point(2, -2), Point(1, -1), Point(-1, -1), Point(1, 1))

/** What the app's engine says of it (Rapfi 0.45.3, depth 27, black's win rate)… */
private val Values = listOf(Point(1, -2) to "58%", Point(3, -1) to "47%", Point(1, 0) to "45%")

/** …and how it goes on after its best move. */
private val Line = listOf(Point(1, -2), Point(0, -2), Point(2, 0), Point(2, -1), Point(1, 2))

/** Where a step looks: the crossing in the middle, and the cell at most, for a 390dp page. */
private class View(val x: Float, val y: Float, val cell: Float, val hue: Float, val hue2: Float)

private val Views = mapOf(
    SetupStep.Welcome to View(x = 0.75f, y = -0.5f, cell = 62f, hue = 298f, hue2 = 265f),
    SetupStep.Language to View(x = 0.5f, y = -0.5f, cell = 46f, hue = 272f, hue2 = 308f),
    SetupStep.Notifications to View(x = 0.5f, y = 0f, cell = 54f, hue = 312f, hue2 = 284f),
)

/** Movement is off where the system asks for that, and in the screenshot tests. */
@Composable
internal fun setupStill(): Boolean = LocalReducedMotion.current || !LocalWaveFrames.current

/**
 * The board behind the setup, from edge to edge. [scene] gives the part of the
 * screen a step leaves free of words, in pixels; it is read while drawing, so
 * the board follows the words as they move.
 */
@Composable
internal fun SetupBoard(steps: List<SetupStep>, index: Int, scene: (SetupStep) -> Rect, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    remember(context) { BoardType.ensure(context) }
    val still = setupStill()
    val scheme = MaterialTheme.colorScheme
    val skin = ZenythTheme.board
    val dark = scheme.surface.luminance() < 0.5f

    // The step as a place on a line, so the eye glides from one to the next.
    val place by animateFloatAsState(
        index.toFloat(),
        if (still) snap() else tween(GLIDE_MILLIS, easing = FastOutSlowInEasing),
        label = "setupPlace",
    )
    // Saved: choosing a language recreates the activity, and the opening should not be replayed.
    var played by rememberSaveable { mutableStateOf(false) }
    val entrance = remember { Animatable(if (still || played) 1f else 0f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(1f, tween(ENTRANCE_MILLIS, easing = LinearEasing))
        played = true
    }
    val reading: State<Float> = if (still) {
        remember { mutableFloatStateOf(STILL_READING) }
    } else {
        rememberInfiniteTransition(label = "setupLine").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(LINE_MILLIS, easing = LinearEasing), RepeatMode.Restart),
            label = "setupLine",
        )
    }
    val wash = steps.map { step ->
        val view = Views.getValue(step)
        if (dark) oklch(0.38f, 0.065f, view.hue) to oklch(0.35f, 0.055f, view.hue2)
        else oklch(0.885f, 0.062f, view.hue) to oklch(0.92f, 0.048f, view.hue2)
    }
    val line = if (dark) oklch(0.80f, 0.040f, 298f) else oklch(0.52f, 0.055f, 298f)
    val number = remember { Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER; BoardType.apply(this, 650) } }

    fun eye(): Eye {
        val from = floor(place).toInt().coerceIn(0, steps.lastIndex)
        val to = (from + 1).coerceAtMost(steps.lastIndex)
        return Eye.between(steps[from], steps[to], (place - from).coerceIn(0f, 1f), scene)
    }

    /** How present a step is: 1 when it is the one on screen. */
    fun presence(step: SetupStep): Float {
        val at = steps.indexOf(step)
        return if (at < 0) 0f else (1f - abs(place - at)).coerceIn(0f, 1f)
    }

    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val from = floor(place).toInt().coerceIn(0, steps.lastIndex)
            val to = (from + 1).coerceAtMost(steps.lastIndex)
            val t = (place - from).coerceIn(0f, 1f)
            drawWash(lerp(wash[from].first, wash[to].first, t), lerp(wash[from].second, wash[to].second, t), scheme.surface)
        }
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = part(entrance.value, 0f, 0.3f)
                // The fade is cut out of the lines, not of the wash behind them.
                compositingStrategy = CompositingStrategy.Offscreen
            },
        ) { drawLines(eye(), line, if (dark) 0.34f else 0.42f) }
        Canvas(Modifier.fillMaxSize()) {
            val eye = eye()
            val welcome = presence(SetupStep.Welcome)
            val numbers = maxOf(welcome, presence(SetupStep.Notifications))
            val lineShown = presence(SetupStep.Notifications)

            Line.forEachIndexed { k, p ->
                val shown = lineShown * readAt(reading.value, k)
                if (shown > 0f) {
                    val c = eye.at(p)
                    val black = (Opening.size + k) % 2 == 0
                    val alpha = (0.62f - 0.07f * k) * shown
                    drawStone(c.x, c.y, eye.radius * (1.12f - 0.12f * shown), black, "", alpha, skin, 1.dp.toPx(), null)
                    drawNumber("${Opening.size + k + 1}", c, eye.radius * 0.8f, skin.ink(black).copy(alpha = shown * 0.8f), number)
                }
            }
            Opening.forEachIndexed { k, p ->
                val put = part(entrance.value, 0.12f + 0.1f * k, 0.18f)
                if (put > 0f) {
                    val c = eye.at(p)
                    val black = k % 2 == 0
                    // Down onto the board: a little large and faint, then in its place.
                    val r = eye.radius * (1.3f - 0.3f * put)
                    drawStoneShadow(c, r, dark, put)
                    drawStone(c.x, c.y, r, black, "", put, skin, 1.dp.toPx(), null)
                    // Black slate on a night page: a thread of light along its edge.
                    if (dark && black) drawCircle(Color.White, r, c, alpha = 0.16f * put, style = Stroke(1.dp.toPx()))
                    if (numbers > 0f) drawNumber("${k + 1}", c, r * 0.86f, skin.ink(black).copy(alpha = put * numbers), number)
                }
            }
            Values.forEachIndexed { k, (p, value) ->
                val shown = welcome * part(entrance.value, 0.8f + 0.04f * k, 0.12f)
                if (shown > 0f) {
                    val c = eye.at(p)
                    val best = k == 0
                    val r = eye.radius * (if (best) 1f else 0.78f) * (0.8f + 0.2f * shown)
                    drawCircle(scheme.surfaceContainerLowest, r, c, alpha = shown * if (best) 0.92f else 0.62f)
                    if (best) drawCircle(scheme.primary, r, c, alpha = shown, style = Stroke(2.dp.toPx()))
                    drawNumber(
                        value, c, eye.radius * if (best) 0.62f else 0.5f,
                        (if (best) scheme.onSurface else scheme.onSurfaceVariant).copy(alpha = shown), number,
                    )
                }
            }
        }
    }
}

private const val GLIDE_MILLIS = 620
private const val ENTRANCE_MILLIS = 2200
private const val LINE_MILLIS = 6400

/** The whole line on the board: what a still picture shows. */
private const val STILL_READING = 0.85f

/** How far a part of a movement has come that starts at [from] and takes [length]. */
private fun part(t: Float, from: Float, length: Float): Float =
    FastOutSlowInEasing.transform(((t - from) / length).coerceIn(0f, 1f))

/** The engine's line in one round of [t]: a stone at a time, a rest, and all gone together. */
private fun readAt(t: Float, k: Int): Float = part(t, 0.05f + 0.12f * k, 0.09f) * (1f - part(t, 0.93f, 0.07f))

private fun BoardSkin.ink(black: Boolean): Color = if (black) whiteHigh else blackLow

/** The board as it is looked at: where its middle is, how large a cell, and where it fades. */
private class Eye(val origin: Offset, val cell: Float, val focus: Offset, val reach: Size) {
    val radius: Float get() = cell * 0.445f

    fun at(p: Point) = Offset(origin.x + p.x * cell, origin.y + p.y * cell)

    companion object {
        fun between(from: SetupStep, to: SetupStep, t: Float, scene: (SetupStep) -> Rect): Eye {
            val a = of(from, scene(from))
            if (from == to || t == 0f) return a
            val b = of(to, scene(to))
            fun mix(x: Float, y: Float) = x + (y - x) * t
            return Eye(
                Offset(mix(a.origin.x, b.origin.x), mix(a.origin.y, b.origin.y)),
                mix(a.cell, b.cell),
                Offset(mix(a.focus.x, b.focus.x), mix(a.focus.y, b.focus.y)),
                Size(mix(a.reach.width, b.reach.width), mix(a.reach.height, b.reach.height)),
            )
        }

        private fun of(step: SetupStep, room: Rect): Eye {
            val view = Views.getValue(step)
            val width = room.width.coerceAtLeast(1f)
            val height = room.height.coerceAtLeast(1f)
            // Four rows of stones and a little air; five with the engine's line.
            val rows = if (step == SetupStep.Notifications) 5.6f else 5f
            val cell = min(width / 390f * view.cell, height / rows)
            val middle = room.center
            return Eye(
                origin = Offset(middle.x - view.x * cell, middle.y - view.y * cell),
                cell = cell,
                focus = middle,
                reach = Size(maxOf(width * 0.64f, cell * 4f), maxOf(height * 0.68f, cell * 3.4f)),
            )
        }
    }
}

/** Two soft colours at the top, gone into the app's own page where the words are. */
private fun DrawScope.drawWash(first: Color, second: Color, page: Color) {
    drawRect(page)
    drawRect(
        Brush.verticalGradient(
            0f to first,
            0.4f to first.copy(alpha = 0.62f),
            0.82f to first.copy(alpha = 0f),
        ),
    )
    drawRect(
        Brush.radialGradient(
            0f to second.copy(alpha = 0.9f),
            1f to second.copy(alpha = 0f),
            center = Offset(size.width * 0.86f, size.height * 0.14f),
            radius = if (size.width > size.height) size.height else maxOf(size.width * 0.85f, size.height * 0.4f),
        ),
    )
}

private fun DrawScope.drawLines(eye: Eye, color: Color, alpha: Float) {
    val last = 7
    val stroke = 1.dp.toPx()
    fun edge(k: Int) = k * eye.cell
    for (k in -last..last) {
        drawLine(
            color, Offset(eye.origin.x + edge(k), eye.origin.y - edge(last)),
            Offset(eye.origin.x + edge(k), eye.origin.y + edge(last)), stroke, alpha = alpha,
        )
        drawLine(
            color, Offset(eye.origin.x - edge(last), eye.origin.y + edge(k)),
            Offset(eye.origin.x + edge(last), eye.origin.y + edge(k)), stroke, alpha = alpha,
        )
    }
    for (x in listOf(-4, 4)) for (y in listOf(-4, 4)) drawCircle(color, 3.dp.toPx(), eye.at(Point(x, y)), alpha = alpha * 1.6f)
    // A circle of radius 1, stretched: the lines are cut to an ellipse that ends in nothing.
    withTransform({
        translate(eye.focus.x, eye.focus.y)
        scale(eye.reach.width, eye.reach.height, Offset.Zero)
    }) {
        drawRect(FADE, Offset(-20f, -20f), Size(40f, 40f), blendMode = BlendMode.DstIn)
    }
}

private val FADE = Brush.radialGradient(
    0f to Color.Black,
    0.5f to Color.Black.copy(alpha = 0.85f),
    1f to Color.Transparent,
    center = Offset.Zero,
    radius = 1f,
)

/** The soft shadow a stone throws on a page of air; the board's own is for wood. */
private fun DrawScope.drawStoneShadow(c: Offset, r: Float, dark: Boolean, alpha: Float) {
    val at = Offset(c.x, c.y + r * 0.34f)
    val color = if (dark) Color.Black else Color(0xFF32235A)
    val strength = if (dark) 0.5f else 0.30f
    drawCircle(
        Brush.radialGradient(
            0f to color.copy(alpha = strength),
            0.55f to color.copy(alpha = strength * 0.72f),
            1f to color.copy(alpha = 0f),
            center = at,
            radius = r * 1.5f,
        ),
        radius = r * 1.5f,
        center = at,
        alpha = alpha,
    )
}

private fun DrawScope.drawNumber(text: String, c: Offset, size: Float, color: Color, paint: Paint) {
    paint.textSize = size
    paint.color = color.toArgb()
    drawContext.canvas.nativeCanvas.drawText(text, c.x, c.y - (paint.descent() + paint.ascent()) / 2, paint)
}
