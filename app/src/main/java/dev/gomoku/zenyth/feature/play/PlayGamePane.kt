package dev.gomoku.zenyth.feature.play

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.Button
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.FilledTonalButton
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.LabeledProgress
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.T10Choice
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.core.model.Taraguchi10
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.play.PlayBlind
import dev.gomoku.zenyth.domain.play.PlayEnd
import dev.gomoku.zenyth.domain.play.PlayGame
import dev.gomoku.zenyth.domain.play.PlayResult
import dev.gomoku.zenyth.domain.play.PlayState
import dev.gomoku.zenyth.domain.play.botOf
import dev.gomoku.zenyth.domain.play.canHint
import dev.gomoku.zenyth.domain.play.canUndo
import dev.gomoku.zenyth.domain.play.colorOf
import dev.gomoku.zenyth.domain.play.humanColor
import dev.gomoku.zenyth.domain.play.next
import kotlin.math.roundToInt

/** Under the board: who plays whom, what is asked of the player, and how it ended. */
@Composable
internal fun PlayGamePane(state: PlayState, game: PlayGame, catalog: BotCatalog, actions: PlayActions) {
    val bot = catalog.botOf(game) ?: return
    val session = actions.session
    val result = game.result
    CalmCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BotFace(bot, catalog)
            Column(Modifier.weight(1f)) {
                Text(
                    headline(state, game),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Hint(
                    listOf(
                        "${catalog.nameOf(bot)} ${catalog.ratingOf(bot)}",
                        tr("나는 ${game.humanColor.label}", "You are ${game.humanColor.label}", "我执${game.humanColor.label}", "あなたは${game.humanColor.label}"),
                        tr("${game.cells.size}수", "move ${game.cells.size}", "第${game.cells.size}手", "${game.cells.size}手"),
                    ).joinToString(" · "),
                )
            }
        }
        state.bubble?.let { SpeechBubble(it) }
        state.blackWinRate?.let { p ->
            LabeledProgress(p.toFloat(), label = tr("흑 ${(p * 100).roundToInt()}%", "Black ${(p * 100).roundToInt()}%", "黑 ${(p * 100).roundToInt()}%", "黒 ${(p * 100).roundToInt()}%"))
        }
        if (state.stalled) {
            Hint(tr("봇의 엔진이 답하지 않았습니다.", "The bot's engine did not answer.", "机器人的引擎没有回应。", "ボットのエンジンが応答しませんでした。"), color = MaterialTheme.colorScheme.error)
            FilledTonalButton(onClick = { session?.retry() }) { Text(tr("다시 시도", "Try again", "重试", "もう一度")) }
        }
        if (!state.stalled) state.ask?.let { ask -> AskActions(ask, state) { session?.answer(it) } }
        if (result != null) ResultActions(state, game, catalog, actions)
        HelpActions(state, game, actions)
    }
}

/** What the player has to settle before the next stone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskActions(ask: T10Step, state: PlayState, answer: (T10Choice) -> Unit) {
    Hint(
        when (ask) {
            is T10Step.Swap -> colorOf(ask.after - 1).label.let { tr("바꾸면 ${ask.after}수를 둔 ${it}을 가져옵니다.", "Swapping gives you $it, the side that played move ${ask.after}.", "交换后你执$it，即下第${ask.after}手的一方。", "交換すると、${ask.after}手目を打った${it}を持ちます。") }
            T10Step.Choice -> tr(
                "한 수를 두면 백이 그 뒤에 색을 바꿀 수 있습니다. 열 개를 내면 백이 하나를 남기고, 교환은 없습니다.",
                "After one move White may swap. With ten, White keeps one and there is no swap.",
                "下一手之后白方可以交换。提供十个时，白方保留一个，且不再交换。",
                "一手を打つと、白はその後に色を交換できます。十手を出すと白が一つを残し、交換はありません。",
            )
            T10Step.Offer -> tr("판 어디든 놓습니다. 다시 누르면 빠지고, 서로 대칭인 자리는 안 됩니다.", "Anywhere on the board. Tap again to remove; mirrored points do not count.", "可放在棋盘任意处，再次点击可取消，不能互相对称。", "盤のどこにでも置けます。もう一度押すと外れ、互いに対称の場所は選べません。")
            T10Step.Pick -> tr("고른 자리가 흑의 5수로 남습니다.", "It stays on the board as Black's move 5.", "所选之处成为黑方第五手。", "選んだ場所が黒の5手目として残ります。")
        },
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (ask) {
            is T10Step.Swap -> {
                Button(onClick = { answer(T10Choice.SWAP) }) { Text(tr("바꾸기", "Swap", "交换", "交換する")) }
                OutlinedButton(onClick = { answer(T10Choice.KEEP) }) { Text(tr("그대로", "Keep", "不换", "そのまま")) }
            }
            T10Step.Choice -> {
                Button(onClick = { answer(T10Choice.ONE) }) { Text(tr("9×9 안에 한 수", "One move inside 9×9", "在 9×9 内下一手", "9×9 の中に一手")) }
                OutlinedButton(onClick = { answer(T10Choice.SWAP) }) { Text(tr("색 바꾸기", "Swap colours", "交换执子", "色を交換")) }
                OutlinedButton(onClick = { answer(T10Choice.TEN) }) { Text(tr("후보 열 개 내기", "Offer ten moves", "提供十个候选点", "候補を十手出す")) }
            }
            T10Step.Offer -> Button(
                onClick = { answer(T10Choice.OFFER) },
                enabled = state.draft.size == Taraguchi10.OFFERS,
            ) { Text(tr("후보 내기", "Offer them", "提出候选点", "候補を出す")) }
            T10Step.Pick -> Unit
        }
    }
}

private fun headline(state: PlayState, game: PlayGame): String = when {
    game.result != null -> outcome(game.result, game)
    state.stalled -> tr("멈췄습니다", "Stopped", "已停止", "止まりました")
    state.ask != null -> when (state.ask!!) {
        is T10Step.Swap -> tr("색을 바꿀까요?", "Swap colours?", "交换执子？", "色を交換しますか？")
        T10Step.Choice -> tr("5수를 어떻게 정할까요?", "How is move 5 decided?", "如何决定第五手？", "5手目をどう決めますか？")
        T10Step.Offer -> tr("5수 후보 ${state.draft.size}/${Taraguchi10.OFFERS}", "Fifth moves ${state.draft.size}/${Taraguchi10.OFFERS}", "第五手候选 ${state.draft.size}/${Taraguchi10.OFFERS}", "5手目の候補 ${state.draft.size}/${Taraguchi10.OFFERS}")
        T10Step.Pick -> tr("후보 하나를 고르세요", "Keep one candidate", "请选择一个候选点", "候補を一つ選んでください")
    }
    state.thinking -> tr("봇이 생각 중", "The bot is thinking", "机器人思考中", "ボットが考え中")
    state.forbidden?.isNotEmpty() == true && game.setup.blind == PlayBlind.OFF -> tr("내 차례 · 금수 ${state.forbidden.size}곳", "Your move · ${state.forbidden.size} forbidden", "轮到我 · 禁手 ${state.forbidden.size} 处", "あなたの番 · 禁手 ${state.forbidden.size}か所")
    else -> tr("내 차례", "Your move", "轮到我", "あなたの番")
}

private fun outcome(result: PlayResult, game: PlayGame): String {
    val who = when (result.winner) {
        null -> tr("비겼습니다", "A draw", "和棋", "引き分けです")
        game.humanColor -> tr("이겼습니다", "You won", "你赢了", "勝ちました")
        else -> tr("졌습니다", "You lost", "你输了", "負けました")
    }
    val how = when (result.end) {
        PlayEnd.FIVE -> tr("오목 완성", "five in a row", "五连", "五連")
        PlayEnd.BOARD_FULL -> tr("판이 다 참", "the board is full", "棋盘已满", "盤が埋まりました")
        PlayEnd.RESIGNED -> tr("기권", "resigned", "认输", "投了")
        PlayEnd.NO_MOVE -> tr("둘 곳이 없음", "no move left", "无处可下", "打つ場所なし")
        PlayEnd.ABANDONED -> tr("중단", "stopped", "中断", "中断")
    }
    return "$who · $how"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultActions(state: PlayState, game: PlayGame, catalog: BotCatalog, actions: PlayActions) {
    val bot = catalog[game.botId] ?: return
    if (state.recordFailed) {
        Hint(tr("이 판을 기록에 남기지 못했습니다.", "This game could not be recorded.", "未能记录这局对局。", "この対局を記録に残せませんでした。"), color = MaterialTheme.colorScheme.error)
    }
    ratingLine(state.rating, game)?.let { Hint(it) }
    Button(
        onClick = { actions.onReview(game.moves, reviewTitle(catalog.nameOf(bot))) },
        enabled = game.cells.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(tr("이 판 리뷰하기", "Review this game", "复盘这局", "この対局をレビュー")) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { actions.session?.rematch() }) { Text(tr("다시 두기", "Rematch", "再来一局", "もう一局")) }
        if (catalog.next(game.setup) != null) {
            FilledTonalButton(onClick = { actions.session?.nextBot() }) { Text(tr("다음 봇", "Next bot", "下一个机器人", "次のボット")) }
        }
        OutlinedButton(onClick = actions.onLeave) { Text(tr("봇 고르기", "Choose a bot", "选择机器人", "ボットを選ぶ")) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HelpActions(state: PlayState, game: PlayGame, actions: PlayActions) {
    val mode = game.setup.mode
    val over = game.result != null
    if (over && mode.undos == 0) return
    fun left(all: Int, used: Int) = if (all == Int.MAX_VALUE) "" else " ${all - used}"
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (mode.hints > 0 && !over) {
            FilledTonalButton(
                onClick = { actions.session?.askHint() },
                enabled = game.canHint && !state.hinting && state.hint == null,
            ) { Text(tr("힌트", "Hint", "提示", "ヒント") + left(mode.hints, game.hints)) }
        }
        if (mode.undos > 0) {
            FilledTonalButton(onClick = { actions.session?.undo() }, enabled = game.canUndo) {
                Text(tr("무르기", "Undo", "悔棋", "待った") + left(mode.undos, game.undos))
            }
        }
        if (!over) {
            OutlinedButton(onClick = actions.onResign, enabled = game.cells.isNotEmpty()) { Text(tr("기권", "Resign", "认输", "投了")) }
            OutlinedButton(onClick = actions.onLeave) { Text(tr("그만두기", "Stop", "结束", "やめる")) }
        }
    }
}
