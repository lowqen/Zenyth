package dev.gomoku.zenyth.domain.engine

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.ComputerSide
import dev.gomoku.zenyth.core.model.GameState
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.OpeningProtocol
import dev.gomoku.zenyth.core.model.PvSnapshot
import dev.gomoku.zenyth.core.model.T10State
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.core.model.Taraguchi10
import dev.gomoku.zenyth.core.model.t10Ask
import dev.gomoku.zenyth.core.model.t10EngineDue
import dev.gomoku.zenyth.core.model.t10Zone
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.random.Random

/** The rules of Taraguchi-10 and the engine's side of it, without an engine. */
class Taraguchi10Test {
    private fun m(text: String) = Move.fromLabel(text)!!
    private val four = listOf(m("H8"), m("H9"), m("I9"), m("G7"))

    private fun pv(move: Move, rate: Double, index: Int = 0) =
        PvSnapshot(index = index, depth = 10, winRate = rate, mate = null, eval = null, line = listOf(move))

    private fun player(
        table: FifthMoveTable = FifthMoveTable(emptyList()),
        seed: Int = 1,
        read: suspend (List<Move>, Int, Long) -> List<PvSnapshot>? = { _, _, _ -> null },
    ) = Taraguchi10Player(table, 15, Random(seed), read)

    @Test
    fun `the squares grow one ring a move`() {
        for (n in 1..5) assertThat(Taraguchi10.zoneCells(emptyList(), n, 15)).hasSize((2 * n - 1) * (2 * n - 1))
        assertThat(Taraguchi10.inZone(m("A1"), 6, 15)).isTrue()
        assertThat(Taraguchi10.inZone(m("L12"), 5, 15)).isTrue()
        assertThat(Taraguchi10.inZone(m("M8"), 5, 15)).isFalse()
    }

    @Test
    fun `the decisions come in order`() {
        for (n in 1..3) {
            assertThat(T10State(decided = n - 1).pending(n)).isEqualTo(T10Step.Swap(n))
            assertThat(T10State(decided = n).pending(n)).isNull()
        }
        assertThat(T10State(decided = 3).pending(4)).isEqualTo(T10Step.Choice)
        assertThat(T10State(4, option = 1).pending(4)).isNull()
        assertThat(T10State(4, option = 1).pending(5)).isEqualTo(T10Step.Swap(5))
        assertThat(T10State(4, option = 2).pending(4)).isEqualTo(T10Step.Offer)
        val offered = T10State(4, option = 2, offers = listOf(m("A1")))
        assertThat(offered.pending(4)).isEqualTo(T10Step.Pick)
        // Ten offers end without a swap.
        assertThat(offered.pending(5)).isNull()
    }

    @Test
    fun `each step belongs to the right side`() {
        val s = GameState(opening = OpeningProtocol.TARAGUCHI10, computerSide = ComputerSide.WHITE)
        assertThat(s.t10Zone(0)).isEqualTo(0)
        assertThat(s.t10EngineDue(1)).isTrue()
        assertThat(s.t10Ask(2)).isEqualTo(T10Step.Swap(2))
        assertThat(s.t10Ask(4)).isEqualTo(T10Step.Choice)
        // White keeps one of Black's offers, although Black is to move.
        val offered = s.copy(t10 = T10State(4, option = 2, offers = listOf(m("A1"))))
        assertThat(offered.t10EngineDue(4)).isTrue()
        assertThat(offered.copy(computerSide = ComputerSide.BLACK).t10Ask(4)).isEqualTo(T10Step.Pick)
        assertThat(s.copy(opening = OpeningProtocol.NONE).t10Ask(4)).isNull()
    }

    @Test
    fun `mirrored offers are one offer`() {
        // Two stones on the centre column: left and right are the same.
        val line = listOf(m("H8"), m("H9"), m("H10"), m("H7"))
        assertThat(Taraguchi10.offerAllowed(line, listOf(m("G8")), m("I8"), 15)).isFalse()
        assertThat(Taraguchi10.offerAllowed(line, listOf(m("G8")), m("I9"), 15)).isTrue()
        assertThat(Taraguchi10.offerAllowed(line, emptyList(), m("H8"), 15)).isFalse()
    }

    @Test
    fun `the engine offers ten different legal moves even without an answer`() = runTest {
        val offers = player().offers(four)
        assertThat(offers).hasSize(10)
        offers.forEachIndexed { i, cell ->
            assertThat(Taraguchi10.offerAllowed(four, offers.take(i), cell, 15)).isTrue()
        }
    }

    @Test
    fun `it keeps the offer that is worst for Black`() = runTest {
        val offers = listOf(m("A1"), m("B2"), m("C3"))
        // White is to move after the fifth stone, so the rate is White's.
        val kept = player(read = { moves, _, _ -> listOf(pv(m("O15"), if (moves.last() == m("B2")) 0.8 else 0.4)) })
            .pick(four, offers)
        assertThat(kept).isEqualTo(m("B2"))
    }

    @Test
    fun `it follows a clear advantage when asked to swap`() = runTest {
        var good = 0
        var bad = 0
        repeat(200) { seed ->
            // The side to move loses: take the colour that just moved.
            if (player(seed = seed, read = { _, _, _ -> listOf(pv(m("A1"), 0.05)) }).wantsSwap(four)) good++
            if (player(seed = seed, read = { _, _, _ -> listOf(pv(m("A1"), 0.95)) }).wantsSwap(four)) bad++
        }
        assertThat(good).isGreaterThan(180)
        assertThat(bad).isLessThan(20)
    }

    @Test
    fun `opening moves stay in their square and look for balance`() = runTest {
        val two = four.take(2)
        val lines = listOf(pv(m("A1"), 0.5, 0), pv(m("I9"), 0.7, 1), pv(m("J10"), 0.55, 2))
        assertThat(player(read = { _, _, _ -> lines }).zoneMove(two)).isEqualTo(m("J10"))
        // No answer at all still gives a legal move.
        assertThat(Taraguchi10.inZone(player().zoneMove(two), 3, 15)).isTrue()
    }

    @Test
    fun `the fifth-move table leads the early moves`() = runTest {
        val table = FifthMoveTable(listOf((four + m("J8")) to 0, (four + m("J7")) to 4))
        assertThat(table.grade(four + m("J7"))).isEqualTo(4)
        // The first two stones are symmetric, so the mirror image is the same line.
        assertThat(player(table).zoneMove(four.take(2))).isIn(listOf(m("I9"), m("G9")))
        assertThat(player(table).zoneMove(four)).isEqualTo(m("J8"))
    }
}
