package dev.gomoku.zenyth.navigation

import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import dev.gomoku.zenyth.core.designsystem.component.Frost
import dev.gomoku.zenyth.core.designsystem.component.frosted
import dev.gomoku.zenyth.core.designsystem.theme.LocalLook
import dev.gomoku.zenyth.core.designsystem.theme.LocalMotionPlan
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_QUICK
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The five tabs along the bottom — a phone held upright.
 *
 * Stateless: the shell owns the back stack and hands in what is selected, so
 * the bar can be drawn (and photographed) without one.
 *
 * A pill floating on the page (user request, 2027-01-02, after Mornye's): the
 * chosen tab is its filled icon and its name on a tinted pill, the rest are
 * icons alone, named for TalkBack. There is one tinted pill, and it travels:
 * choosing a tab slides it over while the old name folds and the new one opens,
 * all on one spring ([TabRow]).
 *
 * [frost] is the content behind the bar when «블러 효과» is on.
 */
@Composable
fun ZenythBottomBar(
    selected: Destination?,
    onSelect: (Destination) -> Unit,
    modifier: Modifier = Modifier,
    destinations: List<Destination> = Destination.entries,
    frost: Frost? = null,
) {
    if (LocalLook.current.cupertino) {
        CupertinoBar(selected, onSelect, modifier, destinations, frost)
        return
    }
    val face = if (barDark) Color(0xFF2C2C2F) else Color(0xFFECEBEF)
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier
                .widthIn(max = 480.dp)
                .then(if (frost != null) Modifier.frosted(frost, CircleShape, MaterialTheme.colorScheme.surface, face) else Modifier.clip(CircleShape).background(face))
                .padding(5.dp),
        ) {
            // What the longest name leaves, shared by the five: narrow phones get closer icons.
            val side = ((maxWidth - LabelRoom) / destinations.size - IconSize).div(2).coerceIn(6.dp, 18.dp)
            // The name is a caption in a bar of fixed height: it stops growing where Material's does.
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_LABEL_SCALE)),
            ) { TabRow(destinations, selected, side, onSelect) }
        }
    }
}

/** The bar is a neutral grey, so the chosen tab is never taken for one of the lavender covers above it. */
private val barDark: Boolean
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

private val IconSize = 24.dp
private val TabHeight = 46.dp
private val LabelRoom = 104.dp
private const val MAX_LABEL_SCALE = 1.3f

/** Barely past its mark and back: lively, never wobbling. */
private val TabSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 420f, visibilityThreshold = 0.001f)

/**
 * The tabs and the pill behind them. Each tab has a share, 1 chosen and 0 not,
 * that moves on [TabSpring]; its width, its name and its icon follow the share,
 * and the pill lies at the average of the tabs weighted by it. The shares are
 * read while measuring and drawing only, so a change recomposes nothing.
 */
@Composable
private fun TabRow(destinations: List<Destination>, selected: Destination?, side: Dp, onSelect: (Destination) -> Unit) {
    val still = LocalReducedMotion.current || !LocalMotionPlan.current.tabs
    val shares = destinations.map { dest ->
        animateFloatAsState(if (dest == selected) 1f else 0f, if (still) snap() else TabSpring, label = "tabShare")
    }
    val pill = if (barDark) Color(0xFF4B4B50) else Color(0xFFD2D1D6)
    Layout(
        content = {
            Box(
                Modifier
                    .graphicsLayer { alpha = shares.sumOf { it.value.toDouble() }.toFloat().coerceIn(0f, 1f) }
                    .background(pill, CircleShape),
            )
            destinations.forEachIndexed { i, dest -> BarTab(dest, dest == selected, side, shares[i]) { onSelect(dest) } }
        },
        modifier = Modifier.fillMaxWidth().selectableGroup(),
    ) { measurables, constraints ->
        val height = TabHeight.roundToPx()
        val width = constraints.maxWidth
        val closed = (IconSize + side * 2).roundToPx()
        val share = shares.map { it.value.coerceIn(0f, 1.05f) }
        val widths = share.mapIndexed { i, s ->
            val open = measurables[i + 1].maxIntrinsicWidth(height)
            (closed + (open - closed) * s).roundToInt().coerceAtLeast(closed)
        }
        val gap = ((width - widths.sum()).toFloat() / (widths.size - 1).coerceAtLeast(1)).coerceAtLeast(0f)
        val lefts = widths.runningFold(0f) { at, w -> at + w + gap }
        val sum = share.sum()
        val pillAt = if (sum > 0.001f) share.indices.sumOf { (share[it] * lefts[it]).toDouble() }.toFloat() / sum else 0f
        val pillWidth = if (sum > 0.001f) share.indices.sumOf { (share[it] * widths[it]).toDouble() }.toFloat() / sum else 0f
        val back = measurables[0].measure(Constraints.fixed(pillWidth.roundToInt().coerceAtLeast(0), height))
        val tabs = widths.mapIndexed { i, w -> measurables[i + 1].measure(Constraints.fixed(w, height)) }
        layout(width, height) {
            back.place(pillAt.roundToInt(), 0)
            tabs.forEachIndexed { i, tab -> tab.place(lefts[i].roundToInt(), 0) }
        }
    }
}

@Composable
private fun BarTab(dest: Destination, selected: Boolean, side: Dp, share: State<Float>, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val chosen = if (barDark) Color(0xFFF1F0F3) else Color(0xFF1F1E24)
    val name = stringResource(dest.labelRes)
    Box(
        Modifier
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.CenterStart,
    ) {
        // As wide as it will be when open; the tab shows what it has room for.
        Row(
            Modifier.wrapContentWidth(Alignment.Start, unbounded = true).padding(horizontal = side),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Icon(dest.icon, null, Modifier.size(IconSize).graphicsLayer { alpha = 1f - share.value.coerceIn(0f, 1f) }, tint = scheme.onSurfaceVariant)
                Icon(dest.selectedIcon, null, Modifier.size(IconSize).graphicsLayer { alpha = share.value.coerceIn(0f, 1f) }, tint = chosen)
            }
            Text(
                name,
                // Said once, by the tab.
                modifier = Modifier
                    .padding(start = 8.dp, end = 2.dp)
                    .graphicsLayer { alpha = ((share.value - 0.35f) / 0.65f).coerceIn(0f, 1f) }
                    .clearAndSetSemantics {},
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = chosen,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** «Cupertino»: the whole width, a hairline on top, every tab named, the chosen one in the accent. */
@Composable
private fun CupertinoBar(
    selected: Destination?,
    onSelect: (Destination) -> Unit,
    modifier: Modifier,
    destinations: List<Destination>,
    frost: Frost?,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val hair = scheme.outlineVariant
    Row(
        modifier
            .fillMaxWidth()
            .then(if (frost != null) Modifier.frosted(frost, RectangleShape, scheme.surface, scheme.surfaceContainerLow) else Modifier.background(scheme.surfaceContainerLow))
            .drawBehind { drawLine(hair, Offset.Zero, Offset(size.width, 0f), 1f) }
            .navigationBarsPadding()
            .height(52.dp)
            .selectableGroup(),
    ) {
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_LABEL_SCALE)),
        ) {
            destinations.forEach { dest ->
                val on = dest == selected
                val ink by animateColorAsState(if (on) scheme.primary else scheme.onSurfaceVariant, tween(MOTION_QUICK), label = "tabInk")
                Column(
                    Modifier.weight(1f).fillMaxHeight().selectable(selected = on, role = Role.Tab) { onSelect(dest) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(if (on) dest.selectedIcon else dest.icon, contentDescription = null, tint = ink)
                    Text(stringResource(dest.labelRes), style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
                }
            }
        }
    }
}

/** The page fading out just above the bar, so a list ends softly instead of at a cut. */
fun Modifier.fadeAbove(page: Color, height: Dp = 16.dp): Modifier = drawBehind {
    val h = height.toPx()
    drawRect(
        Brush.verticalGradient(listOf(page.copy(alpha = 0f), page), startY = -h, endY = 0f),
        topLeft = Offset(0f, -h),
        size = Size(size.width, h),
    )
}

/**
 * The same five tabs down the side — anything at least [RailLayoutMin] wide,
 * which includes every phone on its side. There the height is the scarce side,
 * and the board is sized by it.
 *
 * Five items with labels need about 330dp; a phone on its side has less than
 * that under the status bar, so the column scrolls rather than clip the last
 * tab, and [showLabels] false (short windows) keeps only the selected label.
 * Its tabs follow the bar's rule — filled and bold when chosen, outlined when not.
 */
@Composable
fun ZenythRail(
    selected: Destination?,
    onSelect: (Destination) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    destinations: List<Destination> = Destination.entries,
) {
    NavigationRail(modifier) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState(), flingBehavior = rememberCalmFling())
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            destinations.forEach { dest ->
                NavigationRailItem(
                    selected = dest == selected,
                    onClick = { onSelect(dest) },
                    icon = { DestinationIcon(dest, dest == selected) },
                    label = { DestinationLabel(dest, dest == selected) },
                    alwaysShowLabel = showLabels,
                )
            }
        }
    }
}

/**
 * The tab's icon, and nothing on it: the engine's dot rode the engine tab, and
 * with that tab gone (L5-5) the top bar's engine chip says it on every screen —
 * Zenyth Web took the rail's dot away the same way.
 */
@Composable
private fun DestinationIcon(dest: Destination, selected: Boolean) {
    Icon(if (selected) dest.selectedIcon else dest.icon, contentDescription = null)
}

@Composable
private fun DestinationLabel(dest: Destination, selected: Boolean) {
    Text(
        stringResource(dest.labelRes),
        fontWeight = if (selected) FontWeight.Bold else null,
        maxLines = 1,
        overflow = TextOverflow.Clip,
    )
}
