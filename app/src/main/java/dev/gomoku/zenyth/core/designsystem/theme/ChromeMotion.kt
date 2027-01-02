package dev.gomoku.zenyth.core.designsystem.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Motion for the chrome — sheets, toolbars, navigation, chips — and never for
 * the board.
 *
 * Decision D6 of the UI overhaul (docs/engineering-notes.md §2): the four rules in
 * Motion.kt stay the board's rules — the board, the eval bar and every live
 * number keep to height-and-opacity, 200 ms, no interpolated counts. What sits
 * around the board may move the way Material 3 Expressive moves: springs, which
 * end when the motion physically settles rather than at a fixed time.
 *
 * Two families, as in Material and in Mornye's `AppMotion`:
 *  - **spatial** — position, size, scale. Slightly springy.
 *  - **effects** — opacity and colour. Never overshoots: a colour past its
 *    target is a different colour.
 *
 * Every call names the spec it falls back to. When the system asks for reduced
 * motion (animator duration scale 0, [LocalReducedMotion]) the call site's own
 * fallback is used, so turning animations off never leaves half the app on
 * springs.
 *
 * The springs are Material's expressive scheme. Material 3 1.4.0 keeps
 * `MotionScheme` internal, so its six springs are restated here with the values
 * of its `ExpressiveMotionTokens` (damping ratio, stiffness); when 1.5 makes the
 * scheme public, these become `MotionScheme.expressive()` and nothing else moves.
 */
object ChromeMotion {
    /** The system's «remove animations», or the user's own choice ([MotionPlan.springs]). */
    val still: Boolean
        @Composable @ReadOnlyComposable get() = LocalReducedMotion.current || !LocalMotionPlan.current.springs

    private fun <T> spatialFastSpec(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.6f, stiffness = 800f)
    private fun <T> spatialSpec(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = 380f)
    private fun <T> effectsFastSpec(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 3800f)
    private fun <T> effectsSpec(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 1600f)

    /** Small components: a chip, a check, a button. */
    @Composable
    @ReadOnlyComposable
    fun <T> spatialFast(fallback: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
        if (still) fallback else spatialFastSpec()

    /** List items, panels, content changing size. */
    @Composable
    @ReadOnlyComposable
    fun <T> spatial(fallback: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
        if (still) fallback else spatialSpec()

    @Composable
    @ReadOnlyComposable
    fun <T> effectsFast(fallback: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
        if (still) fallback else effectsFastSpec()

    @Composable
    @ReadOnlyComposable
    fun <T> effects(fallback: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
        if (still) fallback else effectsSpec()
}

/** The system's «remove animations»; provided by `ZenythTheme`. */
val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * Read once per theme composition. Developer options and the accessibility
 * «remove animations» switch both set this scale to 0.
 */
internal fun reducedMotion(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
