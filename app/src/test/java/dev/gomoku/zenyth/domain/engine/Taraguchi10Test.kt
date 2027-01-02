package dev.gomoku.zenyth.domain.engine

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.T10State
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.core.model.Taraguchi10
import org.junit.Test

/** The rules of Taraguchi-10. */
class Taraguchi10Test {
    private fun m(text: String) = Move.fromLabel(text)!!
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
    fun `mirrored offers are one offer`() {
        // Two stones on the centre column: left and right are the same.
        val line = listOf(m("H8"), m("H9"), m("H10"), m("H7"))
        assertThat(Taraguchi10.offerAllowed(line, listOf(m("G8")), m("I8"), 15)).isFalse()
        assertThat(Taraguchi10.offerAllowed(line, listOf(m("G8")), m("I9"), 15)).isTrue()
        assertThat(Taraguchi10.offerAllowed(line, emptyList(), m("H8"), 15)).isFalse()
    }
}
