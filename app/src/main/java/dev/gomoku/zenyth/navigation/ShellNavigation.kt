package dev.gomoku.zenyth.navigation

import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.IntSize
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
 * chosen tab is its filled icon and its name on a tinted pill of its own, the
 * rest are icons alone, named for TalkBack. Choosing another opens its name and
 * folds the old one.
 */
@Composable
fun ZenythBottomBar(
    selected: Destination?,
    onSelect: (Destination) -> Unit,
    modifier: Modifier = Modifier,
    destinations: List<Destination> = Destination.entries,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 480.dp),
            shape = CircleShape,
            color = if (barDark) Color(0xFF2C2C2F) else Color(0xFFECEBEF),
            contentColor = scheme.onSurfaceVariant,
        ) {
            BoxWithConstraints(Modifier.padding(8.dp)) {
                // What the longest name leaves, shared by the five: narrow phones get closer icons.
                val side = ((maxWidth - LabelRoom) / destinations.size - IconSize).div(2).coerceIn(6.dp, 18.dp)
                // The name is a caption in a bar of fixed height: it stops growing where Material's does.
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_LABEL_SCALE)),
                ) {
                    Row(
                        Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        destinations.forEach { dest -> BarTab(dest, dest == selected, side) { onSelect(dest) } }
                    }
                }
            }
        }
    }
}

/** The bar is a neutral grey, so the chosen tab is never taken for one of the lavender covers above it. */
private val barDark: Boolean
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

private val IconSize = 24.dp
private val LabelRoom = 104.dp
private const val MAX_LABEL_SCALE = 1.3f

@Composable
private fun BarTab(dest: Destination, selected: Boolean, side: Dp, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = barDark
    val chosen = if (dark) Color(0xFFF1F0F3) else Color(0xFF1F1E24)
    val reduced = LocalReducedMotion.current
    val name = stringResource(dest.labelRes)
    val fill by animateColorAsState(
        if (selected) (if (dark) Color(0xFF4B4B50) else Color(0xFFD2D1D6)) else Color.Transparent,
        if (reduced) snap() else tween(MOTION_QUICK),
        label = "tabFill",
    )
    Row(
        Modifier
            .height(52.dp)
            .clip(CircleShape)
            .background(fill)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = name }
            .padding(horizontal = side),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (selected) dest.selectedIcon else dest.icon,
            contentDescription = null,
            modifier = Modifier.size(IconSize),
            tint = if (selected) chosen else scheme.onSurfaceVariant,
        )
        AnimatedVisibility(
            selected,
            enter = if (reduced) EnterTransition.None else expandHorizontally(LabelSpring) + fadeIn(tween(MOTION_QUICK)),
            exit = if (reduced) ExitTransition.None else shrinkHorizontally(LabelSpring) + fadeOut(tween(MOTION_QUICK)),
        ) {
            Text(
                name,
                // Said once, by the tab.
                modifier = Modifier.padding(start = 8.dp, end = 2.dp).clearAndSetSemantics {},
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = chosen,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private val LabelSpring = spring<IntSize>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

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
