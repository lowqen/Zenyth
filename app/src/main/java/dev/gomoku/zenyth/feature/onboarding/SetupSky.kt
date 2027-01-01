package dev.gomoku.zenyth.feature.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.gomoku.zenyth.R
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * The setup's sky (docs/engineering-notes.md §6, chosen 2027-01-01): a pastel
 * sky with a board's lines faintly in it, a few stones on the crossings, and
 * clay clouds in front.
 *
 * In layers, so it can move: the gradient and its glow fill the whole screen
 * and change colour from step to step; the lines are drawn; the stones and the
 * clouds are pictures (Blender, rendered at three pixels to the unit).
 *
 * Every number here is in *units* of a 390-wide page; a unit is [SkyBox.unit]
 * pixels on the phone at hand.
 */

/** The scene's height on the page; the words begin under it. */
internal const val SCENE_HEIGHT = 492f
internal const val SCENE_WIDTH = 390f

/** What the cloud pictures show: wider than the page, so a tablet sees whole clouds. */
private const val PICTURE_WIDTH = 480f
private const val PICTURE_HEIGHT = 500f

/** The board's lines are this far apart. */
private const val CELL = 58f

/** A stone: where it lies, and its picture ([STONE_BOX] units square). */
private class SkyStone(val x: Float, val y: Float, @param:DrawableRes val picture: Int)

private const val STONE_BOX = 32f

private class Sky(
    /** At 0, 42, 75 and 100 % of the height. */
    val colors: List<Color>,
    val glow: Offset,
    val glowRadius: Float,
    /** A crossing with a star point on it. */
    val origin: Offset,
    /** Where the lines are clearest; they fade out around it. */
    val focus: Offset,
    val stones: List<SkyStone>,
    @param:DrawableRes val picture: Int,
)

private val SKIES = mapOf(
    SetupStep.Welcome to Sky(
        colors = listOf(Color(0xFF8A8FE0), Color(0xFFC0AEE6), Color(0xFFF0C3DA), Color(0xFFF4CBD6)),
        glow = Offset(207f, 222f),
        glowRadius = 250f,
        origin = Offset(219f, 217f),
        focus = Offset(195f, 215f),
        stones = listOf(
            SkyStone(335f, 101f, R.drawable.setup_stone_violet),
            SkyStone(103f, 101f, R.drawable.setup_stone_white),
            SkyStone(45f, 159f, R.drawable.setup_stone_violet),
            SkyStone(335f, 275f, R.drawable.setup_stone_white),
        ),
        picture = R.drawable.setup_sky_welcome,
    ),
    SetupStep.Language to Sky(
        colors = listOf(Color(0xFF7FAEEA), Color(0xFFA2C8F2), Color(0xFFB9D6F5), Color(0xFFC9DFF7)),
        glow = Offset(320f, 112f),
        glowRadius = 170f,
        origin = Offset(320f, 112f),
        focus = Offset(205f, 235f),
        stones = listOf(
            SkyStone(320f, 402f, R.drawable.setup_stone_blue),
            SkyStone(262f, 402f, R.drawable.setup_stone_white),
        ),
        picture = R.drawable.setup_sky_language,
    ),
    SetupStep.Notifications to Sky(
        colors = listOf(Color(0xFF7CC7B6), Color(0xFF9ED8C9), Color(0xFFB5E2D6), Color(0xFFC5E9DE)),
        glow = Offset(195f, 232f),
        glowRadius = 250f,
        origin = Offset(195f, 232f),
        focus = Offset(195f, 232f),
        stones = listOf(
            SkyStone(311f, 116f, R.drawable.setup_stone_teal),
            SkyStone(369f, 174f, R.drawable.setup_stone_white),
            SkyStone(79f, 174f, R.drawable.setup_stone_white),
        ),
        picture = R.drawable.setup_sky_notifications,
    ),
)

/** Where the 390 × 492 scene lies on the screen, in pixels. */
internal data class SkyBox(val left: Float, val top: Float, val unit: Float)

/** Movement is off where the system asks for that, and in the screenshot tests. */
@Composable
private fun still(): Boolean = LocalReducedMotion.current || !LocalWaveFrames.current

/** The gradient over the whole screen with the light behind the scene. */
@Composable
internal fun SkyBackground(step: SetupStep, box: SkyBox, modifier: Modifier = Modifier) {
    val sky = SKIES.getValue(step)
    val still = still()
    val colors = sky.colors.mapIndexed { i, color ->
        animateColorAsState(color, if (still) snap() else tween(SKY_MILLIS), label = "sky$i")
    }
    val glow by animateOffsetAsState(sky.glow, if (still) snap() else tween(SKY_MILLIS), label = "skyGlow")
    Canvas(modifier.fillMaxSize()) {
        drawRect(
            Brush.verticalGradient(
                0f to colors[0].value,
                0.42f to colors[1].value,
                0.75f to colors[2].value,
                1f to colors[3].value,
            ),
        )
        drawRect(
            Brush.radialGradient(
                colorStops = GLOW_STOPS,
                center = Offset(box.left + glow.x * box.unit, box.top + glow.y * box.unit),
                radius = sky.glowRadius * GLOW_REACH * box.unit,
            ),
        )
    }
}

private const val SKY_MILLIS = 600
private const val GLOW_REACH = 1.6f
private val GLOW_STOPS = Array(17) { i ->
    val at = i / 16f
    val d = at * GLOW_REACH * 1.5f
    // The last stop is clear: the brush repeats it outside the circle.
    at to Color.White.copy(alpha = if (i == 16) 0f else 0.62f * exp(-d * d))
}

/**
 * One step's scene. The first time it is seen the lines come up and the stones
 * are put down one by one; then only the clouds drift a little.
 */
@Composable
internal fun SkyScene(step: SetupStep, box: SkyBox, modifier: Modifier = Modifier) {
    val sky = SKIES.getValue(step)
    val still = still()
    // Saved, so choosing a language — which recreates the activity — does not play it again.
    var seen by rememberSaveable { mutableStateOf(false) }
    val entrance = remember { Animatable(if (still || seen) 1f else 0f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(1f, tween(ENTRANCE_MILLIS, easing = LinearEasing))
        seen = true
    }
    val drift: State<Float> = if (still) remember { mutableFloatStateOf(0f) } else {
        rememberInfiniteTransition(label = "skyDrift").animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(DRIFT_MILLIS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "skyDrift",
        )
    }
    val picture = ImageBitmap.imageResource(sky.picture)
    val stones = sky.stones.map { it to ImageBitmap.imageResource(it.picture) }

    Box(modifier.fillMaxSize()) {
        BoardLines(
            sky,
            box,
            Modifier.graphicsLayer {
                alpha = part(entrance.value, 0f, 0.45f)
                // The fade is cut out of the lines, not of the sky behind them.
                compositingStrategy = CompositingStrategy.Offscreen
            },
        )
        Canvas(Modifier.fillMaxSize()) {
            stones.forEachIndexed { i, (stone, image) ->
                val put = part(entrance.value, 0.3f + i * 0.13f, 0.3f)
                if (put > 0f) {
                    // Down onto the board: a little large and faint, then in its place.
                    val side = STONE_BOX * (1.5f - 0.5f * put)
                    drawUnits(image, box, stone.x - side / 2, stone.y - side / 2, side, side, alpha = put)
                }
            }
        }
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                translationY = (drift.value * DRIFT_UNITS + (1f - part(entrance.value, 0f, 0.6f)) * 16f) * box.unit
            },
        ) {
            val left = (SCENE_WIDTH - PICTURE_WIDTH) / 2
            drawUnits(picture, box, left, 0f, PICTURE_WIDTH, PICTURE_HEIGHT)
        }
    }
}

private const val ENTRANCE_MILLIS = 1200
private const val DRIFT_MILLIS = 3600
private const val DRIFT_UNITS = 3f

/** How far a part of the entrance has come that starts at [from] and takes [length]. */
private fun part(t: Float, from: Float, length: Float): Float =
    FastOutSlowInEasing.transform(((t - from) / length).coerceIn(0f, 1f))

private fun DrawScope.drawUnits(
    image: ImageBitmap,
    box: SkyBox,
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    alpha: Float = 1f,
) {
    drawImage(
        image,
        dstOffset = IntOffset((box.left + x * box.unit).roundToInt(), (box.top + y * box.unit).roundToInt()),
        dstSize = IntSize((width * box.unit).roundToInt(), (height * box.unit).roundToInt()),
        alpha = alpha,
    )
}

/** The board in the sky: lines, a star point on every other crossing, clear to nothing outwards. */
@Composable
private fun BoardLines(sky: Sky, box: SkyBox, modifier: Modifier) {
    Box(
        modifier.fillMaxSize().drawWithCache {
            val lines = Path()
            val stars = Path()
            val xs = crossings(sky.origin.x, sky.focus.x, FADE_X)
            val ys = crossings(sky.origin.y, sky.focus.y, FADE_Y)
            for ((_, x) in xs) {
                lines.moveTo(x, sky.focus.y - FADE_Y * FADE_END)
                lines.lineTo(x, sky.focus.y + FADE_Y * FADE_END)
            }
            for ((_, y) in ys) {
                lines.moveTo(sky.focus.x - FADE_X * FADE_END, y)
                lines.lineTo(sky.focus.x + FADE_X * FADE_END, y)
            }
            for ((i, x) in xs) for ((j, y) in ys) {
                if (i % 2 == 0 && j % 2 == 0) {
                    stars.addOval(Rect(Offset(x, y), STAR_RADIUS))
                }
            }
            // A circle of radius 1, stretched over the lines: the fade is an ellipse.
            val fade = Brush.radialGradient(colorStops = FADE_STOPS, center = Offset.Zero, radius = FADE_END)
            onDrawBehind {
                withTransform({
                    translate(box.left, box.top)
                    scale(box.unit, box.unit, Offset.Zero)
                }) {
                    drawPath(lines, Color.White, alpha = 0.42f, style = Stroke(LINE_WIDTH))
                    drawPath(stars, Color.White, alpha = 0.66f)
                    withTransform({
                        translate(sky.focus.x, sky.focus.y)
                        scale(FADE_X, FADE_Y, Offset.Zero)
                    }) {
                        drawRect(fade, Offset(-4f, -4f), Size(8f, 8f), blendMode = BlendMode.DstIn)
                    }
                }
            }
        },
    )
}

private const val LINE_WIDTH = 1.5f
private const val STAR_RADIUS = 3.7f

/** The ellipse the lines fade over, and how many of its radii they reach. */
private const val FADE_X = 235f
private const val FADE_Y = 255f
private const val FADE_END = 1.0724f
private val FADE_STOPS = Array(17) { i ->
    val at = i / 16f
    val d = at * FADE_END
    at to Color.Black.copy(alpha = if (i == 16) 0f else (1.15f - d * d).coerceIn(0f, 1f).pow(1.2f))
}

/** The lines within reach of the fade: each one's count from the origin, and its place. */
private fun crossings(origin: Float, focus: Float, fade: Float): List<Pair<Int, Float>> =
    (-12..12).map { it to origin + it * CELL }.filter { (_, at) -> abs(at - focus) < fade * FADE_END }
