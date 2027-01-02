package dev.gomoku.zenyth.core.model

import dev.gomoku.zenyth.core.i18n.tr

/**
 * The desktop's `specialrule`: an opening negotiation layered on a base rule.
 * Decoded from settings.txt line 3 exactly like `load_setting` (main.c:14070) —
 * note the menu callback `change_rule` maps 3 and 4 the other way round, a
 * desktop inconsistency; the file is what both sides persist, so the file wins.
 */
enum class OpeningProtocol(private val ko: String, private val en: String, private val zh: String, private val ja: String) {
    NONE("없음", "None", "无", "なし"),
    /** rule 4: the first three moves are entered by hand, near the centre. */
    RIF("RIF 오프닝", "RIF opening", "RIF 开局", "RIF 開局"),
    /** rule 3: opponent may take over after move 1. */
    SWAP_FIRST("첫 수 이후 교환", "Swap after the first move", "一手交换", "初手の後にスワップ"),
    /** rule 5: the full Soosorv-8 negotiation, including N fifth moves. */
    SOOSORV("Soosorv-8", "Soosorv-8", "索索夫-8", "Soosorv-8"),
    /** rule 6: three stones, swap or add two more. */
    SWAP2("스왑2", "Swap2", "两次交换", "Swap2"),
    /** rule 7, this app and Zenyth Web: see [Taraguchi10]. */
    TARAGUCHI10("타라구치-10", "Taraguchi-10", "塔拉山口-10", "タラグチ-10"),
    ;

    /** Read when shown, so a language change reaches it (an enum is built once). */
    val label: String get() = tr(ko, en, zh, ja)
}

/** How a game ended. The winner is null for a draw. */
enum class GameEnd(private val ko: String, private val en: String, private val zh: String, private val ja: String) {
    FIVE("5목 완성", "five in a row", "五连", "五連"),
    BOARD_FULL("판이 다 찼습니다", "the board is full", "棋盘已满", "盤が埋まりました"),
    RESIGNED("기권", "resignation", "认输", "投了"),
    DRAW_AGREED("무승부 합의", "draw agreed", "协议和棋", "合意の引き分け"),
    TIMEOUT("시간 초과", "time out", "超时", "時間切れ"),
    ;

    /** Read when shown, so a language change reaches it (an enum is built once). */
    val label: String get() = tr(ko, en, zh, ja)
}

data class GameResult(val end: GameEnd, val winner: StoneColor?) {
    fun describe(): String = when {
        winner == null -> end.label
        winner == StoneColor.BLACK -> tr("흑 승 · ${end.label}", "Black wins · ${end.label}", "黑胜 · ${end.label}", "黒の勝ち · ${end.label}")
        else -> tr("백 승 · ${end.label}", "White wins · ${end.label}", "白胜 · ${end.label}", "白の勝ち · ${end.label}")
    }
}

/** What happened to a tap on the board. */
sealed interface TapResult {
    data object Placed : TapResult
    data object Ignored : TapResult
    data class Rejected(val reason: String) : TapResult
}

/** Everything about the board that is not the stones themselves. */
data class GameState(
    val result: GameResult? = null,
    /** Black's forbidden point that was tapped, until the explanation is closed. */
    val forbiddenTap: Move? = null,
) {
    val over: Boolean get() = result != null
}
