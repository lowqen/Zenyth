package dev.gomoku.zenyth.core.model

import dev.gomoku.zenyth.core.i18n.tr

/**
 * What the share card says (Zenyth's desktop app Z4; Yixin `share_card_pixbuf`,
 * main.c:9448): the game in one 16:9 picture. Text and numbers only, so it is
 * tested without drawing; `renderShareCardPng` paints it.
 */
data class ShareCard(
    val title: String,
    val meta: String,
    /** Black's and White's accuracy, or null with no review of this game. */
    val accuracy: Pair<String, String>?,
    /** Black's win rate 0..1 for each position. */
    val winRates: List<Double>?,
    val grades: List<Grade>,
    /** Said in place of the review when there is none. */
    val hint: String?,
    /** `h8i9j10`. */
    val moves: String,
) {
    data class Grade(val colorHex: String, val label: String)

    companion object {
        /** Forced moves are left out, as on the desktop's card. */
        private val ORDER = MoveQuality.GRADED - MoveQuality.FORCED

        /** [report] counts only while the board still follows the reviewed game. */
        fun of(position: Position, name: String?, ruleName: String, date: String, report: GameReport?): ShareCard {
            val moves = position.moves
            val review = report?.takeIf {
                moves.isNotEmpty() && it.size == position.size && it.data.matchesPrefix(moves)
            }
            val percent = { v: Double? -> if (v == null) "-" else "%.1f%%".format(java.util.Locale.US, v) }
            return ShareCard(
                title = name?.takeIf { it.isNotBlank() } ?: tr("Zenyth 대국", "Zenyth game", "Zenyth 对局", "Zenyth の対局"),
                meta = tr(
                    "$ruleName · ${position.size}×${position.size} · ${moves.size}수 · $date",
                    "$ruleName · ${position.size}×${position.size} · ${moves.size} moves · $date",
                    "$ruleName · ${position.size}×${position.size} · ${moves.size} 手 · $date",
                    "${ruleName} · ${position.size}×${position.size} · ${moves.size}手 · ${date}",
                ),
                accuracy = review?.let { percent(it.tally.blackAccuracy) to percent(it.tally.whiteAccuracy) },
                winRates = review?.let { r ->
                    val n = r.data.maxIndex()
                    (0..n).map { r.data.winRateAt(it, n) }.takeIf { it.size >= 2 }
                },
                grades = review?.let { r ->
                    ORDER.mapNotNull { q ->
                        val (b, w) = r.tally.counts[q] ?: (0 to 0)
                        if (b + w == 0) null else Grade(q.colorHex, "${q.display}  $b / $w")
                    }
                }.orEmpty(),
                hint = if (review == null) tr("대국 리뷰를 하면 정확도와 등급이 나옵니다.", "Review the game to see accuracy and grades here.", "复盘后会在此显示准确度和评级。", "対局をレビューすると、正確度と評価が表示されます。") else null,
                moves = PositionLink.encode(moves, position.size),
            )
        }
    }
}
