package dev.gomoku.zenyth.domain.review

import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.AnalysisSnapshot
import dev.gomoku.zenyth.core.model.PositionRecord
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One position of a review's engine log (Zenyth Web's `engineLogLine`): how far
 * the engine read it and what it found, for the report and its HTML file —
 * `#7 백 차례 · 깊이 14-22 · 1.25M 노드 · 1002ms · 1.25M/s · 최선 I9 · 흑 30.0% · 차 20%p`.
 */
object EngineLogLine {

    fun of(index: Int, snap: AnalysisSnapshot?, record: PositionRecord, size: Int): String = buildList {
        add("#$index " + if (index % 2 == 0) tr("흑 차례", "Black to move", "轮到黑", "黒の手番") else tr("백 차례", "White to move", "轮到白", "白の手番"))
        if (snap == null || snap.pvs.isEmpty()) {
            add(tr("즉답", "answered at once", "立即应答", "即答"))
        } else {
            val st = snap.stats
            val depth = if (st.selDepth > 0) "${st.depth}-${st.selDepth}" else "${st.depth}"
            add(tr("깊이 $depth", "depth $depth", "深度 $depth", "深さ ${depth}"))
            st.nodes?.let { add(tr("${compact(it)} 노드", "${compact(it)} nodes", "${compact(it)} 节点", "${compact(it)} ノード")) }
            st.timeMs?.let { add("${it}ms") }
            st.speed?.let { add("${compact(it)}/s") }
        }
        val best = record.best?.label(size) ?: "-"
        add(tr("최선 $best", "best $best", "最佳 $best", "最善 ${best}"))
        val rate = record.blackWinRate
        if (record.blackMate != 0) {
            add((if (record.blackMate > 0) tr("흑", "Black", "黑", "黒") else tr("백", "White", "白", "白")) + " M${abs(record.blackMate)}")
        } else if (rate != null) {
            val pct = String.format(Locale.US, "%.1f", rate * 100)
            add(tr("흑 $pct%", "Black $pct%", "黑 $pct%", "黒 ${pct}%"))
        }
        record.gap?.let { add(tr("차 ${(it * 100).roundToInt()}%p", "gap ${(it * 100).roundToInt()}%p", "差 ${(it * 100).roundToInt()}%p", "差 ${(it * 100).roundToInt()}%p")) }
    }.joinToString(" · ")

    /** The game was over here; nothing was searched. */
    fun decided(index: Int): String = "#$index " +
        if (index % 2 == 1) tr("종국: 흑 승(탐색 없음)", "game over: Black won (no search)", "终局: 黑胜(未搜索)", "終局: 黒の勝ち(探索なし)")
        else tr("종국: 백 승(탐색 없음)", "game over: White won (no search)", "终局: 白胜(未搜索)", "終局: 白の勝ち(探索なし)")

    private fun compact(n: Long): String = when {
        n >= 1_000_000_000 -> String.format(Locale.US, "%.2fG", n / 1e9)
        n >= 1_000_000 -> String.format(Locale.US, "%.2fM", n / 1e6)
        n >= 1_000 -> String.format(Locale.US, "%.1fk", n / 1e3)
        else -> "$n"
    }
}
