package dev.gomoku.zenyth.domain.review

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.AnalysisSnapshot
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PositionRecord
import dev.gomoku.zenyth.core.model.PvSnapshot
import dev.gomoku.zenyth.core.model.SearchStats
import org.junit.Test

/** The same lines Zenyth Web's `runner.test.ts` pins (coordinates in the app's capitals). */
class EngineLogLineTest {

    private val read = AnalysisSnapshot(
        pvs = listOf(PvSnapshot(index = 0, depth = 14, winRate = 0.7, mate = null, eval = null, line = emptyList())),
        stats = SearchStats(depth = 14, selDepth = 22, nodes = 1_250_000, timeMs = 1002, speed = 1_247_000),
    )

    @Test
    fun `depth, nodes, time, speed, best, value and gap`() {
        assertThat(EngineLogLine.of(7, read, PositionRecord(0.3, 0, Move(8, 6), 0.2), 15))
            .isEqualTo("#7 백 차례 · 깊이 14-22 · 1.25M 노드 · 1002ms · 1.25M/s · 최선 I9 · 흑 30.0% · 차 20%p")
    }

    @Test
    fun `an instant answer, a mate and a finished game say so`() {
        assertThat(EngineLogLine.of(0, null, PositionRecord(best = Move(7, 7)), 15)).isEqualTo("#0 흑 차례 · 즉답 · 최선 H8")
        assertThat(EngineLogLine.of(2, read, PositionRecord(1.0, 5, null, null), 15)).endsWith("최선 - · 흑 M5")
        assertThat(EngineLogLine.decided(9)).isEqualTo("#9 종국: 흑 승(탐색 없음)")
    }
}
