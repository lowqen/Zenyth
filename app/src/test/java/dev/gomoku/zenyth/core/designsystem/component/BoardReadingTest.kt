package dev.gomoku.zenyth.core.designsystem.component

import android.app.Application
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.model.Move
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Playing without sight (TalkBack's nodes) and without touch (the arrow keys). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "ko-rKR-w411dp-h891dp-xhdpi")
class BoardReadingTest {

    @get:Rule
    val compose = createComposeRule()

    private val h8 = Move(7, 7)
    private val i9 = Move(8, 6)
    private val taps = mutableListOf<Move>()
    private var render by mutableStateOf(BoardRender(stones = listOf(h8, i9), lastMove = i9))

    private fun show(reader: Boolean) {
        val manager = RuntimeEnvironment.getApplication().getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        shadowOf(manager).setTouchExplorationEnabled(reader)
        compose.setContent {
            ZenythTheme { GomokuBoard(render, Modifier.size(360.dp), onTap = { taps += it }) }
        }
    }

    private fun words(r: BoardRender, m: Move) = BoardWords.cells(r)[m.y * r.size + m.x]

    @Test
    fun `a screen reader finds each point and plays on it`() {
        show(reader = true)
        compose.onNodeWithContentDescription("H8 흑 1수").assertExists()
        compose.onNodeWithContentDescription("J10 빈 칸").performSemanticsAction(SemanticsActions.OnClick)
        assertThat(taps).containsExactly(Move(9, 5))
        render = render.copy(stones = render.stones + Move(9, 5))
        compose.waitForIdle()
        compose.onNodeWithContentDescription("J10 빈 칸").assertDoesNotExist()
    }

    @Test
    fun `without one the points are not composed, and the board says what it is`() {
        show(reader = false)
        compose.onNodeWithContentDescription("15×15 오목판, 돌 2개").assertExists()
        compose.onNodeWithContentDescription("J10 빈 칸").assertDoesNotExist()
    }

    @Test
    fun `the arrow keys start from the last move and Enter plays`() {
        show(reader = false)
        val board = compose.onNodeWithContentDescription("15×15 오목판, 돌 2개")
        board.performSemanticsAction(SemanticsActions.RequestFocus)
        board.performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionUp)
            pressKey(Key.Enter)
        }
        assertThat(taps).containsExactly(Move(9, 5))
    }

    @Test
    fun `the cursor stops at the edge`() {
        assertThat(boardCursorStep(Move(0, 0), Key.DirectionLeft, 15)).isNull()
        assertThat(boardCursorStep(Move(14, 14), Key.DirectionDown, 15)).isNull()
        assertThat(boardCursorStep(Move(0, 0), Key.DirectionRight, 15)).isEqualTo(Move(1, 0))
    }

    /** The reader must not tell what a blindfold game hides. */
    @Test
    fun `a hidden stone sounds like any unseen point`() {
        val blind = render.copy(hiddenBefore = 1)
        assertThat(words(blind, h8)).isEqualTo("H8")
        assertThat(words(blind, Move(0, 0))).isEqualTo("A15")
        assertThat(words(blind, i9)).isEqualTo("I9 백 2수")
    }

    @Test
    fun `forbidden points, marks and the opening square are said`() {
        val r = BoardRender(
            forbidden = listOf(Move(6, 6)), zone = 1,
            marks = mapOf(Move(7, 6) to BoardMark("3", BoardMarkColors.Good)),
        )
        assertThat(words(r, Move(6, 6))).isEqualTo("G9 금수")
        assertThat(words(r, Move(7, 6))).isEqualTo("H9 빈 칸, 3")
        assertThat(words(r, Move(7, 4))).isEqualTo("H11 빈 칸, 둘 수 없는 자리")
    }
}
