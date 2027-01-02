package dev.gomoku.zenyth.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hierarchy
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_QUICK

/** Fast away, slow to rest: Material 3's emphasized decelerate. */
internal val Settle = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/**
 * How one screen gives way to another (user request, 2027-01-02: the 150 ms
 * crossfade read as a cut).
 *
 *  - **Tab to tab**: the old page is gone before the new one shows, so two
 *    boards never lie over each other, and the new one settles in from the side
 *    its tab is on.
 *  - **A page over another**: it comes from the right, and going back is the
 *    same the other way. «쿠퍼티노» pushes the whole width, as iOS does.
 *
 * With that movement off, the old crossfade.
 */
internal class ScreenMotion(private val tabs: Boolean, private val pages: Boolean, private val cupertino: Boolean) {

    fun enter(change: AnimatedContentTransitionScope<NavBackStackEntry>, back: Boolean): EnterTransition {
        val way = way(change, back)
        return when {
            !way.moves -> fadeIn(tween(MOTION_QUICK))
            way.tabs -> fadeIn(tween(200, delayMillis = 60, easing = LinearEasing)) +
                slideInHorizontally(tween(360, delayMillis = 30, easing = Settle)) { it / 14 * way.side }
            else -> pageIn(way.side, cupertino)
        }
    }

    fun exit(change: AnimatedContentTransitionScope<NavBackStackEntry>, back: Boolean): ExitTransition {
        val way = way(change, back)
        return when {
            !way.moves -> fadeOut(tween(MOTION_QUICK))
            way.tabs -> fadeOut(tween(90, easing = LinearEasing))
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
        fadeIn(tween(200, delayMillis = 50, easing = LinearEasing)) + slideInHorizontally(tween(380, easing = Settle)) { it / 8 * side }
    }

internal fun pageOut(side: Int, whole: Boolean): ExitTransition =
    if (whole) {
        slideOutHorizontally(tween(420, easing = Settle)) { if (side > 0) -it / 4 else it } + fadeOut(tween(260))
    } else {
        fadeOut(tween(110, easing = LinearEasing)) + slideOutHorizontally(tween(380, easing = Settle)) { -it / 12 * side }
    }
