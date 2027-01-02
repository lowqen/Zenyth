package dev.gomoku.zenyth.navigation

import dev.gomoku.zenyth.core.designsystem.component.Arriving
import dev.gomoku.zenyth.core.designsystem.component.LEAVE_MS
import dev.gomoku.zenyth.core.designsystem.component.Settle
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hierarchy
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_QUICK

/**
 * How one screen gives way to another (user request, 2027-01-02: the 150 ms
 * crossfade read as a cut).
 *
 *  - **Tab to tab**: only the leaving is here. The new page brings itself in
 *    from the side its tab is on ([Arriving]), once it has been built.
 *  - **A page over another**: it comes from the right, and going back is the
 *    same the other way. «Cupertino» pushes the whole width, as iOS does.
 *
 * With that movement off, the old crossfade.
 */
internal class ScreenMotion(private val tabs: Boolean, private val pages: Boolean, private val cupertino: Boolean) {

    fun enter(change: AnimatedContentTransitionScope<NavBackStackEntry>, back: Boolean): EnterTransition {
        val way = way(change, back)
        return when {
            !way.moves -> fadeIn(tween(MOTION_QUICK))
            way.tabs -> EnterTransition.None
            else -> pageIn(way.side, cupertino)
        }
    }

    fun exit(change: AnimatedContentTransitionScope<NavBackStackEntry>, back: Boolean): ExitTransition {
        val way = way(change, back)
        return when {
            !way.moves -> fadeOut(tween(MOTION_QUICK))
            way.tabs -> fadeOut(tween(LEAVE_MS))
            else -> pageOut(way.side, cupertino)
        }
    }

    private class Way(val moves: Boolean, val tabs: Boolean, val side: Int)

    private fun way(change: AnimatedContentTransitionScope<NavBackStackEntry>, back: Boolean): Way {
        val from = tabOf(change.initialState)
        val to = tabOf(change.targetState)
        return if (from >= 0 && to >= 0 && from != to) Way(tabs, true, if (to > from) 1 else -1)
        else Way(pages, false, if (back) -1 else 1)
    }

    private fun tabOf(entry: NavBackStackEntry): Int =
        Destination.entries.indexOfFirst { tab -> entry.destination.hierarchy.any { it.route == tab.route } }
}

/** A page coming in from [side]: 1 the right, -1 the left. */
internal fun pageIn(side: Int, whole: Boolean): EnterTransition =
    if (whole) {
        slideInHorizontally(tween(420, easing = Settle)) { if (side > 0) it else -it / 4 }
    } else {
        fadeIn(tween(260, delayMillis = 60)) + slideInHorizontally(tween(400, easing = Settle)) { it / 12 * side }
    }

internal fun pageOut(side: Int, whole: Boolean): ExitTransition =
    if (whole) {
        slideOutHorizontally(tween(420, easing = Settle)) { if (side > 0) -it / 4 else it } + fadeOut(tween(260))
    } else {
        fadeOut(tween(160)) + slideOutHorizontally(tween(400, easing = Settle)) { -it / 16 * side }
    }
