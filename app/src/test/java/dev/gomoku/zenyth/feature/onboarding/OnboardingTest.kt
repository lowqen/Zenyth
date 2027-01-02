package dev.gomoku.zenyth.feature.onboarding

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** When the first-run setup is shown, and which steps it has. Who meets it: `FirstRunTest`. */
class OnboardingTest {

    @Test
    fun onlyAnUnfinishedSetupIsShown() {
        assertThat(Onboarding.needsSetup(0)).isTrue()
        assertThat(Onboarding.needsSetup(Onboarding.VERSION - 1)).isTrue()
        assertThat(Onboarding.needsSetup(Onboarding.VERSION)).isFalse()
    }

    /**
     * Android 13 brought both the app's own language and the notification
     * permission; below it there is nothing to ask.
     */
    @Test
    fun threeStepsOrTheWelcomeAlone() {
        val all = listOf(SetupStep.Welcome, SetupStep.Language, SetupStep.Notifications)
        assertThat(setupSteps(sdk = 35)).containsExactlyElementsIn(all).inOrder()
        assertThat(setupSteps(sdk = 33)).containsExactlyElementsIn(all).inOrder()
        assertThat(setupSteps(sdk = 32)).containsExactly(SetupStep.Welcome)
        assertThat(setupSteps(sdk = 26)).containsExactly(SetupStep.Welcome)
    }
}
