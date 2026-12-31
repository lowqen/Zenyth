package dev.gomoku.zenyth.data.explorer

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.BoardSessions
import dev.gomoku.zenyth.core.model.GameEnd
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GameResult
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.RankingFilter
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.core.model.ReviewData
import dev.gomoku.zenyth.core.model.SavedBoard
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.domain.rankings.FreqAnalyzer
import org.junit.Test

class MyGamesTest {

    private fun line(text: String) = text.split(' ').map { Move.fromLabel(it)!! }

    private val short = line("H8 I9 J10")
    private val won = line("H8 A1 I8 A3 J8 A5 K8 A7 L8")

    private fun report(moves: List<Move>, size: Int = 15) = GameReport.of(
        title = "reviewed", data = ReviewData(moves, size), budget = ReviewBudget(),
        preset = GradingPreset.DEFAULT, skipOpening = true, createdAt = 0, ruleName = "Renju", id = "r",
    )

    private fun board(moves: List<Move>, future: List<Move> = emptyList(), result: GameResult? = null) =
        SavedBoard.of(15, moves, future, result, null)

    @Test
    fun `boards and reviews count once each, the redo tail included`() {
        val games = MyGames.collect(
            BoardSessions(game = board(short), analysis = board(short.take(1), short.drop(1))),
            listOf(report(won), report(short), report(won, size = 19)),
        )
        assertThat(games.map { it.moves }).containsExactly(short, won).inOrder()
    }

    @Test
    fun `an empty phone has nothing to show`() {
        assertThat(MyGames.build(MyGames.collect(BoardSessions(), emptyList()))).isNull()
    }

    @Test
    fun `a resignation counts as the win it was`() {
        val end = GameResult(GameEnd.entries.first(), StoneColor.WHITE)
        val game = MyGames.collect(BoardSessions(game = board(short, result = end)), emptyList()).single()
        assertThat(game.result).isEqualTo(end)
    }

    @Test
    fun `the explorer and the rankings read them, unfinished games without a result`() {
        val data = MyGames.build(MyGames.collect(BoardSessions(game = board(short)), listOf(report(won))))!!
        val start = ExplorerLookup.lookup(data.packs.pack, Position(moves = short.take(1)))!!
        assertThat(start.games).isEqualTo(2)
        assertThat(start.blackWins).isEqualTo(1)
        assertThat(start.whiteWins + start.draws).isEqualTo(0)

        val rows = ExplorerLookup.gameList(data.packs.pack, Position(moves = short), "").rows
        assertThat(rows.single().result).isEqualTo("–")

        val ranking = FreqAnalyzer.openingRanking(data.freq, RankingFilter())
        assertThat(ranking.totalGames).isEqualTo(2)
        assertThat(ranking.rows.sumOf { it.split.unknown }).isEqualTo(1)
        assertThat(data.freq.own).isTrue()
        assertThat(data.packs.info.own).isTrue()
    }
}
