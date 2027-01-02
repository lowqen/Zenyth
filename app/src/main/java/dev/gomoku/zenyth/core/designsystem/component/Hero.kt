@file:OptIn(ExperimentalSharedTransitionApi::class)

package dev.gomoku.zenyth.core.designsystem.component

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

/** The two scopes a picture needs to fly from one screen to the next; the shell provides them. */
class HeroStage(val shared: SharedTransitionScope, val screen: AnimatedVisibilityScope)

/** Null where nothing flies: the switch is off, or both ends are on one screen. */
val LocalHeroStage = compositionLocalOf<HeroStage?> { null }

/** One thing on two screens: with the same [key] on both, it moves and grows from one place to the other. */
@Composable
fun Modifier.hero(key: String): Modifier {
    val stage = LocalHeroStage.current ?: return this
    return with(stage.shared) {
        this@hero.sharedElement(rememberSharedContentState(key), stage.screen)
    }
}
