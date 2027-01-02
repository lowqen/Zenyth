package dev.gomoku.zenyth.core.designsystem.component

import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.theme.ChromeMotion
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_QUICK
import kotlinx.coroutines.launch

/**
 * How anything new comes onto the screen (user request, 2027-01-02: pages and
 * cards «popped» in).
 *
 * The transitions did run, but on a clock that started with the new page's
 * first and heaviest frame: by the time that frame was drawn the fade was over.
 * Here the movement **waits for the page to be built** ([awaitCalm]) and only
 * then starts, so all of it is seen. Everything moves in the draw phase —
 * opacity and a few dp — and nothing is measured or composed again for it.
 *
 *  - [Arriving]: a whole page.
 *  - [QuietSwitch]: one pane giving way to another in the same place.
 *  - [appear]: a card, or a dialog, that a button brought up.
 *  - [softItem], [softItems]: a list's rows coming, going and moving up.
 */
class Arrival internal constructor() {
    internal var moves = true

    /** The page is on the screen; what comes after this was brought by the user. */
    internal var started = false
    private var scrolledAt = 0L

    /** A card that a scroll brings into view was there all along: it does not fade in. */
    internal val scrolls = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            scrolledAt = SystemClock.uptimeMillis()
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            scrolledAt = SystemClock.uptimeMillis()
            return Offset.Zero
        }
    }

    internal fun plays(): Boolean = moves && started && SystemClock.uptimeMillis() - scrolledAt > 250
}

/** The page around; none (a test, a preview) and nothing below animates. */
val LocalArrival = compositionLocalOf<Arrival?> { null }

/** Even opacity: slow at both ends. */
private val Ease = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)

/** Movement coming to rest, without a rush at the start. */
internal val Settle = CubicBezierEasing(0.22f, 0.7f, 0.25f, 1f)

private const val PAGE_MS = 340
private const val CARD_MS = 280
internal const val LEAVE_MS = 130

/** Until a frame comes on time after the heavy ones, eight frames at most. */
private suspend fun awaitCalm() {
    var last = withFrameNanos { it }
    repeat(8) {
        val now = withFrameNanos { it }
        if (now - last < 26_000_000L) return
        last = now
    }
}

/**
 * A page. [side] is where it comes from: 1 the right, -1 the left, 0 below;
 * null when it is simply there (the first screen, or a transition of its own).
 */
@Composable
internal fun Arriving(side: Int?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val reduced = LocalReducedMotion.current
    val arrival = remember { Arrival() }
    arrival.moves = !ChromeMotion.still
    val from = remember { side.takeIf { !reduced } }
    val progress = remember { Animatable(if (from == null) 1f else 0f) }
    LaunchedEffect(arrival) {
        awaitCalm()
        arrival.started = true
        if (from != null) progress.animateTo(1f, tween(PAGE_MS, easing = LinearEasing))
    }
    Box(
        modifier
            .nestedScroll(arrival.scrolls)
            .then(
                if (from == null) Modifier
                else Modifier.graphicsLayer {
                    val p = progress.value
                    alpha = Ease.transform((p * 1.25f).coerceAtMost(1f))
                    val rest = 1f - Settle.transform(p)
                    translationX = rest * from * 22.dp.toPx()
                    if (from == 0) translationY = rest * 12.dp.toPx()
                },
            ),
    ) {
        CompositionLocalProvider(LocalArrival provides arrival, content = content)
    }
}

/**
 * One pane giving way to another in the same place. The old one is gone before
 * the new one shows, so two boards never lie over each other; the new one comes
 * from the side it is on when [target] has an order, else from just below.
 */
@Composable
fun <T> QuietSwitch(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    if (ChromeMotion.still) {
        Crossfade(target, modifier, tween(MOTION_QUICK), label = "quietSwitch", content = content)
        return
    }
    val last = remember { arrayOf<Any?>(target) }
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = { (EnterTransition.None togetherWith fadeOut(tween(LEAVE_MS, easing = Ease))) using null },
        label = "quietSwitch",
    ) { shown ->
        val side = remember {
            if (transition.currentState == EnterExitState.Visible) null else order(last[0], shown)
        }
        Arriving(side) { content(shown) }
    }
    SideEffect { last[0] = target }
}

@Suppress("UNCHECKED_CAST")
private fun order(from: Any?, to: Any?): Int =
    if (from is Comparable<*> && to != null && from::class == to::class) {
        (to as Comparable<Any>).compareTo(from).coerceIn(-1, 1)
    } else {
        0
    }

/**
 * [value] while [current], and after that the last one there was: a page on its
 * way out goes on showing what it showed.
 */
@Composable
internal fun <S> heldWhile(current: Boolean, value: S): S {
    val kept = remember { arrayOf<Any?>(value) }
    if (current) kept[0] = value
    @Suppress("UNCHECKED_CAST")
    return kept[0] as S
}

/** Fades in and rises a little if it comes onto a page already there. */
fun Modifier.appear(): Modifier = this then AppearElement(dialog = false)

/** A dialog's face: fades in and grows the last few percent. */
fun Modifier.dialogIn(): Modifier = this then AppearElement(dialog = true)

private data class AppearElement(val dialog: Boolean) : ModifierNodeElement<AppearNode>() {
    override fun create() = AppearNode(dialog)
    override fun update(node: AppearNode) {
        node.dialog = dialog
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "appear"
    }
}

private class AppearNode(var dialog: Boolean) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
    private var progress: Animatable<Float, AnimationVector1D>? = null

    override fun onAttach() {
        val arrival = currentValueOf(LocalArrival) ?: return
        if (if (dialog) !arrival.moves else !arrival.plays()) return
        val p = Animatable(0f)
        progress = p
        coroutineScope.launch {
            p.animateTo(1f, tween(CARD_MS, easing = LinearEasing))
            // At rest it costs no layer.
            progress = null
            invalidatePlacement()
        }
    }

    override fun onDetach() {
        progress = null
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val p = progress
            if (p == null) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    alpha = Ease.transform((p.value * 1.2f).coerceAtMost(1f))
                    val rest = 1f - Settle.transform(p.value)
                    if (dialog) {
                        scaleX = 1f - 0.05f * rest
                        scaleY = scaleX
                    } else {
                        translationY = rest * 10.dp.toPx()
                    }
                }
            }
        }
    }
}

// ---- lists -----------------------------------------------------------------

@Composable
private fun LazyItemScope.soft(): Modifier =
    if (ChromeMotion.still) Modifier
    else Modifier.animateItem(fadeInSpec = tween(CARD_MS, easing = Ease), placementSpec = tween(CARD_MS, easing = Settle), fadeOutSpec = tween(LEAVE_MS))

@Composable
private fun LazyGridItemScope.soft(): Modifier =
    if (ChromeMotion.still) Modifier
    else Modifier.animateItem(fadeInSpec = tween(CARD_MS, easing = Ease), placementSpec = tween(CARD_MS, easing = Settle), fadeOutSpec = tween(LEAVE_MS))

/** `item`, fading as it comes and goes, and sliding when the ones above it do. */
internal fun LazyListScope.softItem(key: Any, content: @Composable LazyItemScope.() -> Unit) =
    item(key = key) {
        val item = this
        Column(soft()) { item.content() }
    }

internal fun <T> LazyListScope.softItems(list: List<T>, key: (T) -> Any, content: @Composable LazyItemScope.(T) -> Unit) =
    items(count = list.size, key = { key(list[it]) }) { i ->
        val item = this
        Column(soft()) { item.content(list[i]) }
    }

internal fun LazyGridScope.softItem(
    key: Any,
    span: (LazyGridItemSpanScope.() -> GridItemSpan)? = null,
    content: @Composable LazyGridItemScope.() -> Unit,
) = item(key = key, span = span) {
    val item = this
    Box(soft(), propagateMinConstraints = true) { item.content() }
}

internal fun <T> LazyGridScope.softItems(
    list: List<T>,
    key: (T) -> Any,
    span: (LazyGridItemSpanScope.(T) -> GridItemSpan)? = null,
    content: @Composable LazyGridItemScope.(T) -> Unit,
) {
    val spans: (LazyGridItemSpanScope.(Int) -> GridItemSpan)? = if (span == null) null else { i: Int -> span(list[i]) }
    items(count = list.size, key = { key(list[it]) }, span = spans) { i ->
        val item = this
        Box(soft(), propagateMinConstraints = true) { item.content(list[i]) }
    }
}
