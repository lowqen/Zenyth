package dev.gomoku.zenyth.feature.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.designsystem.component.LocalUiPrefs

/**
 * The first-run setup (plan: `docs/engineering-notes.md §6`): the few things worth asking
 * before the board, on three screens at most. The tour of the tabs is not part of
 * it — it opens from Settings ▸ 정보 when someone wants it.
 *
 * Only a first launch gets them, and an update keeps the setup its user already
 * made: [dev.gomoku.zenyth.data.prefs.FirstRun] decides that once, as the app
 * starts, and stores the answer here.
 */
object Onboarding {
    /** The setup's current form. Raise it only for a step every user must see. */
    const val VERSION = 1

    /** 0 (to do), or the [VERSION] last finished. */
    const val DONE_PREF = "onboarding.done"

    /**
     * The setup step reached. Choosing a language recreates the activity, and
     * the app can be closed halfway; either way the setup resumes here.
     */
    const val STEP_PREF = "onboarding.step"

    fun needsSetup(done: Int): Boolean = done in 0 until VERSION
}

/**
 * Puts the setup in front of the app, then [afterwards]; and holds the tour,
 * which Settings opens through [LocalOpenTour] and which lies over the whole
 * app — the bars included — until it is closed.
 *
 * The setup stands *in place of* [app], so the shell — and with it the engine's
 * auto start — does not exist until it is done: no engine notification before
 * the step that explains notifications, no network load fighting the setup's
 * motion. [afterwards] («새로워진 점») waits until it is gone (user request,
 * 2026-10-31).
 */
@Composable
fun OnboardingGate(
    app: @Composable () -> Unit,
    afterwards: @Composable () -> Unit,
) {
    val prefs = LocalUiPrefs.current
    if (prefs == null) {
        app()
        afterwards()
        return
    }
    // Stored before the first frame, so neither the app nor the setup flashes
    // before the other.
    val done = remember(prefs) { prefs.int(Onboarding.DONE_PREF, Onboarding.VERSION) }
    val doneValue by done.state.collectAsStateWithLifecycle()

    if (Onboarding.needsSetup(doneValue)) {
        val step = remember(prefs) { prefs.int(Onboarding.STEP_PREF, 0) }
        SetupScreen(
            stepPref = step,
            onFinish = {
                step.set(0)
                done.set(Onboarding.VERSION)
            },
        )
        return
    }
    // Saveable: a rotation must not close the tour.
    var touring by rememberSaveable { mutableStateOf(false) }
    CompositionLocalProvider(LocalOpenTour provides { touring = true }) {
        Box(Modifier.fillMaxSize()) {
            app()
            if (touring) TourScreen(onFinish = { touring = false })
        }
    }
    afterwards()
}
