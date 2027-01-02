package dev.gomoku.zenyth.core.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.gomoku.zenyth.core.designsystem.component.Arriving
import dev.gomoku.zenyth.core.designsystem.component.QuietSwitch
import dev.gomoku.zenyth.core.designsystem.component.appear
import dev.gomoku.zenyth.core.designsystem.component.heldWhile
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ArrivingTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `a pane on its way out keeps what it showed, and then is gone`() {
        var page by mutableStateOf(0)
        var name by mutableStateOf("first")
        compose.setContent {
            QuietSwitch(page) { shown -> Text("$shown " + heldWhile(shown == page, name)) }
        }
        compose.onNodeWithText("0 first").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            page = 1
            name = "second"
        }
        // The change reaches the composition here; the clock is ours and stands still.
        compose.waitForIdle()
        // Inside the 130 ms the old pane takes to leave.
        compose.mainClock.advanceTimeBy(80)
        compose.onNodeWithText("0 first").assertExists()
        compose.onNodeWithText("1 second").assertExists()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("0 first").assertDoesNotExist()
        compose.onNodeWithText("1 second").assertIsDisplayed()
    }

    @Test
    fun `a card brought up later comes to rest in its place`() {
        var more by mutableStateOf(false)
        compose.setContent {
            Arriving(1) {
                Column {
                    Text("here")
                    if (more) Text("new", Modifier.appear())
                }
            }
        }
        compose.onNodeWithText("here").assertIsDisplayed()
        more = true
        compose.onNodeWithText("new").assertIsDisplayed()
    }
}
