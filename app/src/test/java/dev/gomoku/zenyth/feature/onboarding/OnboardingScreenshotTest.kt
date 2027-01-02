package dev.gomoku.zenyth.feature.onboarding

import android.app.Application
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The first-run setup, photographed (docs/engineering-notes.md §6, O2): each screen at a
 * Galaxy A16's size, light and dark, at the default font scale and at 1.3 —
 * the same variants and the same rules as `DesignSystemScreenshotTest`.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ko-rKR-w420dp-h900dp-xhdpi")
class OnboardingScreenshotTest(private val variant: Variant) {

    data class Variant(val dark: Boolean, val fontScale: Float) {
        val tag: String get() = (if (dark) "dark" else "light") + "_" + (fontScale * 100).toInt()
        override fun toString(): String = tag
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> = listOf(
            Variant(dark = false, fontScale = 1f),
            Variant(dark = true, fontScale = 1f),
            Variant(dark = false, fontScale = 1.3f),
            Variant(dark = true, fontScale = 1.3f),
        ).map { arrayOf(it) }
    }

    private val steps = SetupStep.entries

    /** On a shorter phone, the size of the board's own shots: the README stands them side by side. */
    @Test
    fun welcome() = screen("setup_welcome", height = 771) { setup(SetupStep.Welcome) }

    @Test
    fun language() = screen("setup_language") { setup(SetupStep.Language) }

    /** Waiting for an answer: «알림 켜기» and «건너뛰기». */
    @Test
    fun notificationsAsk() = screen("setup_notifications") { setup(SetupStep.Notifications) }

    /** Granted outside the setup: one button, «시작하기». */
    @Test
    fun notificationsOn() = once("setup_notifications_on") { setup(SetupStep.Notifications, on = true) }

    /** Refused twice: the button goes to the system settings. */
    @Test
    fun notificationsBlocked() = once("setup_notifications_blocked") { setup(SetupStep.Notifications, blocked = true) }

    /** Android 12 and below: the welcome alone, without dots. */
    @Test
    fun welcomeAlone() = once("setup_welcome_alone") { setup(SetupStep.Welcome, steps = listOf(SetupStep.Welcome)) }

    /** A phone turned over, and a tablet: the words beside the board, or below it. */
    @Test
    @Config(qualifiers = "+w900dp-h420dp-land")
    fun languageSideways() = once("setup_language_sideways", width = 860, height = 400) { setup(SetupStep.Language) }

    @Test
    @Config(qualifiers = "+w900dp-h420dp-land")
    fun notificationsSideways() =
        once("setup_notifications_sideways", width = 860, height = 400) { setup(SetupStep.Notifications) }

    @Test
    @Config(qualifiers = "+w840dp-h1280dp")
    fun welcomeTablet() = once("setup_welcome_tablet", width = 800, height = 1220) { setup(SetupStep.Welcome) }

    /** The tour's pages (O3): rows, the two pictured parts, dots, the pill. */
    @Test
    fun tourBoard() = screen("tour_board") { tour(TourPage.Board) }

    @Test
    fun tourResearch() = screen("tour_research") { tour(TourPage.Research) }

    @Test
    fun tourJoseki() = screen("tour_joseki") { tour(TourPage.Joseki) }

    @Test
    fun tourLibrary() = screen("tour_library") { tour(TourPage.Library) }

    /** The last page: no «건너뛰기», «완료» in the pill. */
    @Test
    fun tourEngine() = screen("tour_engine") { tour(TourPage.Engine) }

    /*
     * O4: the other two languages and the largest font, once each (the light
     * 1.0 run). English runs longest, Chinese shortest; 2.0 is where a page
     * must scroll rather than clip.
     */

    @Test
    @Config(qualifiers = "+en-rUS")
    fun welcomeEnglish() = once("setup_welcome_en") { setup(SetupStep.Welcome) }

    @Test
    @Config(qualifiers = "+zh-rCN")
    fun welcomeChinese() = once("setup_welcome_zh") { setup(SetupStep.Welcome) }

    @Test
    @Config(qualifiers = "+en-rUS")
    fun notificationsEnglish() = once("setup_notifications_en") { setup(SetupStep.Notifications) }

    @Test
    @Config(qualifiers = "+en-rUS")
    fun tourBoardEnglish() = once("tour_board_en") { tour(TourPage.Board) }

    @Test
    @Config(qualifiers = "+zh-rCN")
    fun tourResearchChinese() = once("tour_research_zh") { tour(TourPage.Research) }

    @Test
    @Config(qualifiers = "+zh-rCN")
    fun languageChinese() = once("setup_language_zh") { setup(SetupStep.Language) }

    @Test
    @Config(qualifiers = "+ja-rJP")
    fun welcomeJapanese() = once("setup_welcome_ja") { setup(SetupStep.Welcome) }

    @Test
    @Config(qualifiers = "+ja-rJP")
    fun languageJapanese() = once("setup_language_ja") { setup(SetupStep.Language) }

    @Test
    fun welcomeLargestFont() = once("setup_welcome_200", fontScale = 2f) { setup(SetupStep.Welcome) }

    @Test
    fun languageLargestFont() = once("setup_language_200", fontScale = 2f) { setup(SetupStep.Language) }

    @Test
    fun notificationsLargestFont() =
        once("setup_notifications_200", fontScale = 2f) { setup(SetupStep.Notifications) }

    @Test
    fun tourEngineLargestFont() = once("tour_engine_200", fontScale = 2f) { tour(TourPage.Engine) }

    private fun once(
        name: String,
        fontScale: Float = 1f,
        width: Int = 411,
        height: Int = 860,
        content: @Composable () -> Unit,
    ) {
        assumeTrue(!variant.dark && variant.fontScale == 1f)
        screen(name, width = width, height = height, fontScale = fontScale, fileTag = null, content = content)
    }

    @Composable
    private fun tour(page: TourPage) {
        val pages = TourPage.entries
        TourContent(
            pages = pages,
            pager = rememberPagerState(initialPage = page.ordinal) { pages.size },
            onBack = {},
            onNext = {},
            onSelect = {},
            onSkip = {},
        )
    }

    @Composable
    private fun setup(
        step: SetupStep,
        on: Boolean = false,
        blocked: Boolean = false,
        steps: List<SetupStep> = this.steps,
    ) = SetupContent(
        steps = steps,
        index = steps.indexOf(step),
        notificationsOn = on,
        notificationsBlocked = blocked,
        onLanguage = {},
        onBack = {},
        onNext = {},
        onAskNotifications = {},
        onSkipNotifications = {},
    )

    /** A phone screen under the status bar: 411 × 860dp unless it says otherwise. */
    private fun screen(
        name: String,
        width: Int = 411,
        height: Int = 860,
        fontScale: Float = variant.fontScale,
        fileTag: String? = variant.tag,
        content: @Composable () -> Unit,
    ) {
        val file = if (fileTag == null) name else "${name}_$fileTag"
        captureRoboImage("src/test/screenshots/$file.png") {
            ZenythTheme(darkTheme = variant.dark) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale),
                    LocalWaveFrames provides false,
                ) {
                    Surface(Modifier.size(width.dp, height.dp), color = MaterialTheme.colorScheme.surface) { content() }
                }
            }
        }
    }
}
