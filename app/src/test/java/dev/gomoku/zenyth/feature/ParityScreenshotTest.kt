package dev.gomoku.zenyth.feature

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.gomoku.zenyth.core.designsystem.component.BoardRender
import dev.gomoku.zenyth.core.designsystem.component.BoardType
import dev.gomoku.zenyth.core.designsystem.component.renderShareCardPng
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.joseki.JosekiFilter
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.PositionRecord
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.core.model.ReviewData
import dev.gomoku.zenyth.core.model.ShareCard
import dev.gomoku.zenyth.feature.joseki.JosekiFindTools
import dev.gomoku.zenyth.feature.review.SavedReviewsCard
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What came over from Zenyth Web: the share card, the saved reviews, the joseki search. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ko-rKR-w420dp-h900dp-xhdpi")
class ParityScreenshotTest {

    private val moves = "H8 I9 I7 G9 H9 H10 G8 J11 F7 E6 J8 K8".split(' ').map { Move.fromLabel(it)!! }
    private val rates = listOf(0.52, 0.55, 0.54, 0.6, 0.57, 0.63, 0.61, 0.7, 0.42, 0.45, 0.4, 0.66, 0.3)

    private fun report(id: String, title: String) = GameReport.of(
        title = title, data = ReviewData(moves, 15, rates.map { PositionRecord(it) }), budget = ReviewBudget(),
        preset = GradingPreset.DEFAULT, skipOpening = false, createdAt = 0, ruleName = "Renju", id = id,
    )

    private fun card(name: String, report: GameReport?) {
        BoardType.ensure(RuntimeEnvironment.getApplication())
        val png = renderShareCardPng(
            ShareCard.of(Position(moves = moves), "결승 1국", "렌주", "2026-12-31", report),
            BoardRender(stones = moves, lastMove = moves.last()),
        )
        BitmapFactory.decodeByteArray(png, 0, png.size).captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun shareCard() = card("share_card", report("a", "결승 1국"))

    @Test
    fun shareCardWithoutReview() = card("share_card_plain", null)

    @Test
    fun savedReviewsAndSearch() {
        captureRoboImage("src/test/screenshots/parity_parts.png") {
            ZenythTheme(darkTheme = false) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.width(411.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SavedReviewsCard(listOf(report("a", "결승 1국"), report("b", "h8-i9-i7")), "a", {}, {}, defaultOpen = true)
                        JosekiFindTools(JosekiFilter(tag = "공격"), listOf("포월", "화월"), listOf("공격", "연습")) {}
                    }
                }
            }
        }
    }
}
