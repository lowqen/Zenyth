package dev.gomoku.zenyth.data.prefs

import android.app.Application
import android.content.Context
import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.BuildConfig
import dev.gomoku.zenyth.core.designsystem.theme.themeFollowsSystem
import dev.gomoku.zenyth.feature.onboarding.Onboarding
import dev.gomoku.zenyth.feature.settings.WhatsNew
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Who meets the setup and the phone's own theme, and that the answer is kept. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FirstRunTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val ui get() = context.getSharedPreferences(UiPrefs.FILE, Context.MODE_PRIVATE)

    private fun needsSetup() = Onboarding.needsSetup(UiPrefs(context).int(Onboarding.DONE_PREF, Onboarding.VERSION).value)
    private fun followsPhone() = UiPrefs(context).themeFollowsSystem.value

    @Test
    fun aFirstLaunchSetsUpAndFollowsThePhone() {
        FirstRun.settle(context)
        assertThat(needsSetup()).isTrue()
        assertThat(followsPhone()).isTrue()
        assertThat(ui.getInt(WhatsNew.SEEN_PREF, 0)).isEqualTo(BuildConfig.VERSION_CODE)
    }

    /** Installed over an older APK, then its data cleared: Android still says «updated». */
    @Test
    fun clearedDataIsAFirstLaunchWhateverTheInstallTimesSay() {
        val info = shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName)
        info.firstInstallTime = 1_000
        info.lastUpdateTime = 2_000
        FirstRun.settle(context)
        assertThat(needsSetup()).isTrue()
        assertThat(followsPhone()).isTrue()
    }

    /** 0.16.0 and before: a settings file, and nothing about a setup. */
    @Test
    fun anUpdateKeepsWhatItHad() {
        File(context.filesDir, "datastore").mkdirs()
        FirstRun.settle(context)
        assertThat(needsSetup()).isFalse()
        assertThat(followsPhone()).isFalse()
        // «새로워진 점» is for them.
        assertThat(ui.contains(WhatsNew.SEEN_PREF)).isFalse()
    }

    @Test
    fun aChosenThemeSurvivesTheUpdate() {
        ui.edit().putBoolean("theme.followSystem", true).commit()
        FirstRun.settle(context)
        assertThat(needsSetup()).isFalse()
        assertThat(followsPhone()).isTrue()
    }

    /** Closed halfway through: the files are there by now, the setup still to do. */
    @Test
    fun theAnswerIsKept() {
        FirstRun.settle(context)
        File(context.filesDir, "datastore").mkdirs()
        File(context.filesDir, "engine").mkdirs()
        FirstRun.settle(context)
        assertThat(needsSetup()).isTrue()
        assertThat(followsPhone()).isTrue()
    }
}
