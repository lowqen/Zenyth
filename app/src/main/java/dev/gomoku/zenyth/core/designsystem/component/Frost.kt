package dev.gomoku.zenyth.core.designsystem.component

import android.os.Build
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * «블러 효과»: what lies behind a frosted bar, kept as a layer the bar can draw
 * again, blurred. Blurring needs Android 12; before it the bar is only
 * translucent.
 */
class Frost internal constructor(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)

    /** Moves with every scroll: the list draws in layers of its own, so the bar would not hear of it. */
    internal var tick by mutableIntStateOf(0)

    internal val scrolls = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed != Offset.Zero) tick++
            return Offset.Zero
        }
    }
}

@Composable
fun rememberFrost(): Frost {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Frost(layer) }
}

/** The content behind the bar. */
fun Modifier.frostSource(frost: Frost): Modifier = this
    .nestedScroll(frost.scrolls)
    .onGloballyPositioned { frost.origin = it.positionInWindow() }
    .drawWithContent {
        frost.layer.record { this@drawWithContent.drawContent() }
        drawLayer(frost.layer)
    }

/** The bar's own face: the content behind it blurred, under [tint], on the [page]'s colour. */
@Composable
fun Modifier.frosted(frost: Frost, shape: Shape, page: Color, tint: Color): Modifier {
    val own = rememberGraphicsLayer()
    val at = remember { mutableStateOf(Offset.Zero) }
    val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return this
        .onGloballyPositioned { at.value = it.positionInWindow() }
        .clip(shape)
        .drawBehind {
            frost.tick
            if (blurs) {
                drawRect(page)
                val by = frost.origin - at.value
                val radius = 22.dp.toPx()
                own.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                own.record { translate(by.x, by.y) { drawLayer(frost.layer) } }
                drawLayer(own)
            }
            drawRect(tint.copy(alpha = if (blurs) 0.68f else 0.90f))
        }
}

/** How much of the screen's foot the frosted bar covers; 0 while the content ends above it. */
val LocalBarInset = compositionLocalOf { 0.dp }

/** A list's own padding, and room to scroll its end out from under a frosted bar. */
@Composable
fun aboveBar(padding: PaddingValues): PaddingValues {
    val inset: Dp = LocalBarInset.current
    if (inset == 0.dp) return padding
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = padding.calculateStartPadding(direction),
        top = padding.calculateTopPadding(),
        end = padding.calculateEndPadding(direction),
        bottom = padding.calculateBottomPadding() + inset,
    )
}
