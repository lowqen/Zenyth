package dev.gomoku.zenyth.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * The app's mark — the launcher icon's «eclipse» (an ink stone passing in front
 * of a pearl one, parted by a cut of maple) for use inside the app: the About
 * and What's new windows. Same 100-unit geometry as `ic_launcher_foreground`,
 * on a rounded maple tile (or another icon's [ground]); the colours are the artwork's, not the theme's.
 */
@Composable
fun ZenythMark(modifier: Modifier = Modifier, ground: Color = MarkMaple) {
    Canvas(modifier) {
        val u = size.minDimension / 100f
        drawRoundRect(ground, cornerRadius = CornerRadius(28 * u))
        drawMark(Offset(50 * u, 50 * u), u, ground)
    }
}

/** The two stones alone, [center]ed, one [u]nit a hundredth of the tile; [ground] is what is behind them. */
internal fun DrawScope.drawMark(center: Offset, u: Float, ground: Color) {
    drawCircle(MarkPearl, radius = 23 * u, center = center + Offset(10 * u, 0f))
    drawCircle(ground, radius = 25.25f * u, center = center - Offset(9 * u, 0f))
    drawCircle(MarkInk, radius = 20.75f * u, center = center - Offset(9 * u, 0f))
}

private val MarkMaple = Color(0xFFDDB27C)
private val MarkPearl = Color(0xFFF6F1E9)
private val MarkInk = Color(0xFF171513)
