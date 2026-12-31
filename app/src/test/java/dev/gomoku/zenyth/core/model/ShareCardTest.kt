package dev.gomoku.zenyth.core.model

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.designsystem.component.wrapChars
import org.junit.Test

class ShareCardTest {

    private val moves = listOf("H8", "I9", "J10").map { Move.fromLabel(it)!! }
    private val report = GameReport.of(
        title = "g",
        data = ReviewData(moves, 15, listOf(0.5, 0.55, 0.6, 0.2).map { PositionRecord(it) }),
        budget = ReviewBudget(), preset = GradingPreset.DEFAULT, skipOpening = false, createdAt = 0,
    )

    private fun card(line: List<Move>, report: GameReport?) =
        ShareCard.of(Position(moves = line), "game", "Renju", "2026-12-31", report)

    @Test
    fun `a reviewed game carries its accuracy, curve and grades`() {
        val c = card(moves, report)
        assertThat(c.accuracy).isNotNull()
        assertThat(c.winRates).containsExactly(0.5, 0.55, 0.6, 0.2).inOrder()
        assertThat(c.grades).isNotEmpty()
        assertThat(c.hint).isNull()
        assertThat(c.moves).isEqualTo("h8i9j10")
    }

    @Test
    fun `a review of another game is not this one's`() {
        val c = card(listOf(moves[1]), report)
        assertThat(c.accuracy).isNull()
        assertThat(c.winRates).isNull()
        assertThat(c.grades).isEmpty()
        assertThat(c.hint).isNotNull()
    }

    @Test
    fun `the move string wraps by width and stops at the last line`() {
        val width = { s: String -> s.length.toFloat() }
        assertThat(wrapChars("abcdefg", 3f, 5, width)).containsExactly("abc", "def", "g").inOrder()
        assertThat(wrapChars("abcdefg", 3f, 2, width)).containsExactly("abc", "def").inOrder()
    }
}
