package dev.gomoku.zenyth.feature.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.designsystem.component.HeroStage
import dev.gomoku.zenyth.core.designsystem.component.LocalHeroStage
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.component.frostSource
import dev.gomoku.zenyth.core.designsystem.component.hero
import dev.gomoku.zenyth.core.designsystem.component.rememberFrost
import dev.gomoku.zenyth.core.designsystem.theme.AppMotionScale
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.designsystem.theme.accentStyle
import dev.gomoku.zenyth.core.designsystem.theme.motionMode
import dev.gomoku.zenyth.core.designsystem.theme.styleCupertino
import dev.gomoku.zenyth.data.prefs.UiPrefs
import dev.gomoku.zenyth.navigation.Destination
import dev.gomoku.zenyth.navigation.ZenythBottomBar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.coroutines.CoroutineContext

/** The design page and the moving parts it governs, driven rather than photographed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ko-rKR-w360dp-h780dp-xhdpi")
class DesignPageTest {

    @get:Rule
    val compose = createComposeRule()

    private val prefs get() = UiPrefs(ApplicationProvider.getApplicationContext())

    @Test
    fun `each choice is kept, and the second tab opens`() {
        val prefs = prefs
        var tab by mutableIntStateOf(0)
        compose.setContent {
            ZenythTheme {
                CompositionLocalProvider(LocalWaveFrames provides false) {
                    DesignPage(SettingsUiState(), SettingsActions(), prefs, tab, { tab = it }, onBack = {}, onSearch = {})
                }
            }
        }
        compose.onNodeWithText("Cupertino").performClick()
        assertThat(prefs.styleCupertino.value).isTrue()
        // Down the list: the hero folds on the way and the rows go under the tabs.
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("선명함"))
        compose.onNodeWithText("선명함").performClick()
        assertThat(prefs.accentStyle.value).isEqualTo("vivid")

        compose.onNodeWithText("글자와 움직임").performClick()
        compose.onNodeWithText("시스템 글꼴 사용").assertIsDisplayed()
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("직접 선택"))
        compose.onNodeWithText("직접 선택").performClick()
        assertThat(prefs.motionMode.value).isEqualTo("chosen")
        compose.onAllNodesWithText("탭 바꾸기").onFirst().assertExists()
    }

    @Test
    fun `the bar follows the chosen tab, frosted over a list`() {
        var at by mutableStateOf<Destination?>(Destination.Board)
        compose.setContent {
            ZenythTheme {
                val frost = rememberFrost()
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.frostSource(frost)) { items(60) { Text("줄 $it") } }
                    ZenythBottomBar(at, { at = it }, Modifier.align(Alignment.BottomCenter), frost = frost)
                }
            }
        }
        // The order the user asked for: play beside the board.
        assertThat(Destination.entries.take(2)).containsExactly(Destination.Board, Destination.Play).inOrder()
        compose.onNodeWithContentDescription("대국").performClick()
        compose.onNodeWithContentDescription("대국").assertIsSelected()
        compose.onNodeWithContentDescription("라이브러리").performClick()
        compose.onNodeWithContentDescription("라이브러리").assertIsSelected()
        at = null
        compose.waitForIdle()
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun `a cover flies between two screens and back`() {
        var open by mutableStateOf(false)
        compose.setContent {
            ZenythTheme {
                SharedTransitionLayout {
                    AnimatedContent(open, label = "screens") { big ->
                        CompositionLocalProvider(LocalHeroStage provides HeroStage(this@SharedTransitionLayout, this)) {
                            Column {
                                Box(Modifier.hero("cover-1").size(if (big) 176.dp else 90.dp))
                                Text(if (big) "상세" else "목록")
                            }
                        }
                    }
                }
            }
        }
        open = true
        compose.onNodeWithText("상세").assertIsDisplayed()
        open = false
        compose.onNodeWithText("목록").assertIsDisplayed()
    }

    @Test
    fun `the window's animations run on the app's clock`() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        val activity = controller.create().get()
        AppMotionScale.install(activity, percent = 200)
        var context: CoroutineContext? = null
        activity.setContent { context = rememberCoroutineScope().coroutineContext }
        controller.start().resume().visible()
        try {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertThat(context?.get(MotionDurationScale)).isSameInstanceAs(AppMotionScale)
            assertThat(AppMotionScale.scaleFactor).isWithin(0.001f).of(0.5f)
        } finally {
            controller.pause().stop().destroy()
            AppMotionScale.speed = 1f
        }
    }
}
