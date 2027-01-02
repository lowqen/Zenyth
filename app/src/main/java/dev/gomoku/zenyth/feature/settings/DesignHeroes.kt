package dev.gomoku.zenyth.feature.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.theme.BoardSkin
import dev.gomoku.zenyth.core.designsystem.theme.ChromeMotion
import dev.gomoku.zenyth.core.designsystem.theme.LocalLook
import dev.gomoku.zenyth.core.designsystem.theme.ZenythSans
import dev.gomoku.zenyth.core.designsystem.theme.colorSchemeFor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val HeroShape = RoundedCornerShape(30.dp)

/**
 * A disc edged with [lobes] round bumps: a scalloped seal, or with four of them
 * a clover. [bump] is their share of the radius; at 1 it is the plain disc.
 */
internal fun lobed(center: Offset, radius: Float, lobes: Int, bump: Float, turn: Float = 0f): Path = Path().apply {
    val r = radius * bump
    val out = radius - r
    addOval(Rect(center, out))
    for (i in 0 until lobes) {
        val angle = (2 * PI * i / lobes).toFloat() + turn
        addOval(Rect(center + Offset(out * cos(angle), out * sin(angle)), r))
    }
}

/** The board's screen in the colours just picked, light on the left and dark on the right. */
@Composable
internal fun ThemeHero() {
    val now = MaterialTheme.colorScheme
    val look = LocalLook.current
    val dark = now.surface.luminance() < 0.5f
    val other = remember(dark, look) { colorSchemeFor(!dark, amoled = false, look.chromeHue, look.accent, look.soft) }
    val light = if (dark) other else now
    val night = if (dark) now else other
    Canvas(Modifier.fillMaxSize().clip(HeroShape).background(now.primaryContainer).clearAndSetSemantics {}) {
        val shrink = (size.height / 198.dp.toPx()).coerceIn(0.72f, 1f)
        val soft = lerp(now.primaryContainer, now.primary, 0.16f)
        drawPath(lobed(Offset(size.width * 0.17f, size.height * 0.62f), 74.dp.toPx() * shrink, 10, 0.27f), soft)
        drawCircle(lerp(now.primaryContainer, now.surface, 0.45f), 44.dp.toPx() * shrink, Offset(size.width * 0.87f, size.height * 0.30f))
        val width = 152.dp.toPx()
        val top = 20.dp.toPx()
        val tall = 270.dp.toPx()
        scale(shrink, pivot = Offset(size.width / 2, 0f)) {
            val side = (size.width - width) / 2
            inset(side, top, side, size.height - top - tall) {
                drawBothThemes(light, BoardSkin.Light, night, BoardSkin.Dark)
                // The one key that stands for the accent.
                val at = Offset(size.width - 25.dp.toPx(), 158.dp.toPx())
                drawPath(lobed(at, 19.dp.toPx(), 9, 0.29f), night.primary)
                drawPath(playSign(at, 6.5.dp.toPx()), night.onPrimary)
            }
        }
    }
}

private fun playSign(at: Offset, r: Float) = Path().apply {
    moveTo(at.x - r * 0.7f, at.y - r)
    lineTo(at.x + r, at.y)
    lineTo(at.x - r * 0.7f, at.y + r)
    close()
}

/** The face in use, and a shape that crosses a track at the speed in use. */
@Composable
internal fun MotionHero() {
    val scheme = MaterialTheme.colorScheme
    val run = heroRun()
    Row(
        Modifier.fillMaxSize().clip(HeroShape).background(scheme.primaryContainer).padding(horizontal = 30.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Aa", color = scheme.onPrimaryContainer, fontFamily = ZenythSans, fontWeight = FontWeight.Bold, fontSize = 62.sp, maxLines = 1)
        Box(Modifier.width(150.dp).height(58.dp)) {
            Canvas(Modifier.fillMaxSize()) { drawTrack(lerp(scheme.primaryContainer, scheme.surface, 0.55f), scheme.primary, run.value) }
        }
    }
}

private fun DrawScope.drawTrack(track: androidx.compose.ui.graphics.Color, ink: androidx.compose.ui.graphics.Color, at: Float) {
    drawRoundRect(track, Offset.Zero, Size(size.width, size.height), CornerRadius(size.height / 2))
    val r = size.height * 0.38f
    val x = size.height / 2 + (size.width - size.height) * at
    // Round at the ends, a clover on the way, turning as it goes.
    val bump = 0.94f - 0.40f * sin(at * PI.toFloat())
    drawPath(lobed(Offset(x, size.height / 2), r, 4, bump, turn = at * PI.toFloat()), ink)
}

/** Still in a screenshot, with animations removed, and with the springs switched off. */
@Composable
private fun heroRun(): State<Float> {
    if (ChromeMotion.still || !LocalWaveFrames.current) return remember { mutableFloatStateOf(0.42f) }
    return rememberInfiniteTransition(label = "hero").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, delayMillis = 260, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "heroRun",
    )
}
