package dev.gomoku.zenyth.domain.bots

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.domain.engine.CoordMapper
import dev.gomoku.zenyth.domain.engine.ResponseParser
import org.junit.Test

class BotSearchReaderTest {
    private val reader = BotSearchReader()

    private fun line(index: Int, depth: Int, eval: String, head: String) = listOf(
        "INFO PV $index", "INFO NUMPV 2", "INFO DEPTH $depth", "INFO EVAL $eval", "INFO BESTLINE $head 9,9", "INFO PV DONE",
    ).forEach { reader.consume(ResponseParser.parse(it, CoordMapper())) }

    @Test
    fun `a round the node limit cut short does not count`() {
        line(0, 5, "-338", "7,8")
        line(1, 5, "-143", "6,7")
        line(0, 6, "20", "6,7")
        assertThat(reader.candidates(Move(7, 6))).containsExactly(
            BotCandidate(Move(8, 7), -338.0, null),
            BotCandidate(Move(7, 6), -143.0, null),
        ).inOrder()
    }

    @Test
    fun `an unfinished first round is better than nothing`() {
        line(0, 2, "-M4", "7,8")
        assertThat(reader.candidates(null)).containsExactly(BotCandidate(Move(8, 7), null, -4))
    }

    @Test
    fun `a reply without a search is a move without a value`() {
        assertThat(reader.candidates(Move(7, 7))).containsExactly(BotCandidate(Move(7, 7), null, null))
    }
}
