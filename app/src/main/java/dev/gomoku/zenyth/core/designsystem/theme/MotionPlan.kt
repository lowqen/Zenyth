package dev.gomoku.zenyth.core.designsystem.theme

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.activity.ComponentActivity
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer

/** «애니메이션»: what the phone moves well, everything, or the user's own pick. */
enum class MotionMode(val key: String) {
    AUTO("auto"),
    ALL("all"),
    CHOSEN("chosen");

    companion object {
        fun of(key: String): MotionMode = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/**
 * Which of the chrome's movements are on. The system's «remove animations»
 * ([LocalReducedMotion]) is above this: with it on, nothing here moves.
 */
@Immutable
data class MotionPlan(
    /** The bar's pill, and a tab's page coming in. */
    val tabs: Boolean = true,
    /** A page over another: settings, a database's page. */
    val pages: Boolean = true,
    /** A list's first entrance. */
    val lists: Boolean = true,
    /** Springs of buttons, folds and panels; off, they take the short tweens. */
    val springs: Boolean = true,
    /** A cover flying from the library to its page. */
    val hero: Boolean = true,
) {
    companion object {
        /** AUTO on a phone short of memory: what costs several layers at once stays still. */
        val Light = MotionPlan(lists = false, hero = false)
    }
}

val LocalMotionPlan = staticCompositionLocalOf { MotionPlan() }

/** Whether AUTO may use all of it: enough memory, and no battery saver. */
internal fun movesWell(context: Context): Boolean {
    val activity = context.getSystemService(ActivityManager::class.java)
    val power = context.getSystemService(PowerManager::class.java)
    return activity?.isLowRamDevice != true && (activity?.memoryClass ?: 256) >= 128 && power?.isPowerSaveMode != true
}

/**
 * The speed of every Compose animation in the activity's window, dialogs and
 * sheets included: the system's animator scale over the user's «속도». Handed to
 * the recomposer once; Compose reads it again for each animation.
 *
 * Time that is not an animation is not touched: a scroll's fling, a clock, the
 * analysis bar that runs at the search's own speed.
 */
object AppMotionScale : MotionDurationScale {
    @Volatile
    private var system = 1f

    @Volatile
    var speed = 1f

    override val scaleFactor: Float get() = system / speed.coerceIn(0.25f, 4f)

    /** Before `setContent`: the window's compositions run on this clock, at [percent]. */
    @OptIn(ExperimentalComposeUiApi::class)
    fun install(activity: ComponentActivity, percent: Int) {
        readSystem(activity)
        speed = percent / 100f
        val root = activity.window.decorView
        root.compositionContext = root.createLifecycleAwareWindowRecomposer(this, activity.lifecycle)
    }

    /** The system's own scale, read again whenever the app comes back to the front. */
    fun readSystem(context: Context) {
        system = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    /** The slider's steps, in percent. */
    val Steps = listOf(50, 75, 100, 125, 150, 175, 200)
}
