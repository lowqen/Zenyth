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
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.play.PlayEnd
import dev.gomoku.zenyth.domain.play.PlayGame
import dev.gomoku.zenyth.domain.play.PlayResult
import dev.gomoku.zenyth.domain.play.PlayState
import dev.gomoku.zenyth.domain.play.canHint
import dev.gomoku.zenyth.domain.play.canUndo
import dev.gomoku.zenyth.domain.play.humanColor
import dev.gomoku.zenyth.domain.play.next
import kotlin.math.roundToInt

/** Under the board: who plays whom, what is asked of the player, and how it ended. */
@Composable
internal fun PlayGamePane(state: PlayState, game: PlayGame, catalog: BotCatalog, actions: PlayActions) {
    val bot = catalog[game.botId] ?: return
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
                        "${catalog.nameOf(bot)} ${bot.shownRating}",
                        tr("나는 ${game.humanColor.label}", "You are ${game.humanColor.label}", "我执${game.humanColor.label}"),
                        tr("${game.cells.size}수", "move ${game.cells.size}", "第${game.cells.size}手"),
                    ).joinToString(" · "),
                )
            }
        }
        state.blackWinRate?.let { p ->
            LabeledProgress(p.toFloat(), label = tr("흑 ${(p * 100).roundToInt()}%", "Black ${(p * 100).roundToInt()}%", "黑 ${(p * 100).roundToInt()}%"))
        }
        if (state.stalled) {
            Hint(tr("봇의 엔진이 답하지 않았습니다.", "The bot's engine did not answer.", "机器人的引擎没有回应。"), color = MaterialTheme.colorScheme.error)
            FilledTonalButton(onClick = { session?.retry() }) { Text(tr("다시 시도", "Try again", "重试")) }
        }
        if (state.askSwap) {
            Hint(tr("바꾸면 첫 수를 둔 흑을 가져옵니다.", "Swapping gives you Black and the stone on the board.", "交换后你执黑，并接管棋盘上的第一手。"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { session?.answerSwap(true) }) { Text(tr("바꾸기", "Swap", "交换")) }
                OutlinedButton(onClick = { session?.answerSwap(false) }) { Text(tr("그대로", "Keep", "不换")) }
            }
        }
        if (result != null) ResultActions(state, game, catalog, actions)
        HelpActions(state, game, actions)
    }
}

private fun headline(state: PlayState, game: PlayGame): String = when {
    game.result != null -> outcome(game.result, game)
    state.stalled -> tr("멈췄습니다", "Stopped", "已停止")
    state.askSwap -> tr("색을 바꿀까요?", "Swap colours?", "交换执子？")
    state.thinking -> tr("봇이 생각 중", "The bot is thinking", "机器人思考中")
    state.forbidden?.isNotEmpty() == true -> tr("내 차례 · 금수 ${state.forbidden.size}곳", "Your move · ${state.forbidden.size} forbidden", "轮到我 · 禁手 ${state.forbidden.size} 处")
    else -> tr("내 차례", "Your move", "轮到我")
}

private fun outcome(result: PlayResult, game: PlayGame): String {
    val who = when (result.winner) {
        null -> tr("비겼습니다", "A draw", "和棋")
        game.humanColor -> tr("이겼습니다", "You won", "你赢了")
        else -> tr("졌습니다", "You lost", "你输了")
    }
    val how = when (result.end) {
        PlayEnd.FIVE -> tr("오목 완성", "five in a row", "五连")
        PlayEnd.BOARD_FULL -> tr("판이 다 참", "the board is full", "棋盘已满")
        PlayEnd.RESIGNED -> tr("기권", "resigned", "认输")
        PlayEnd.NO_MOVE -> tr("둘 곳이 없음", "no move left", "无处可下")
        PlayEnd.ABANDONED -> tr("중단", "stopped", "中断")
    }
    return "$who · $how"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultActions(state: PlayState, game: PlayGame, catalog: BotCatalog, actions: PlayActions) {
    val bot = catalog[game.botId] ?: return
    if (state.recordFailed) {
        Hint(tr("이 판을 기록에 남기지 못했습니다.", "This game could not be recorded.", "未能记录这局对局。"), color = MaterialTheme.colorScheme.error)
    }
    Button(
        onClick = { actions.onReview(game.moves, reviewTitle(catalog.nameOf(bot))) },
        enabled = game.cells.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(tr("이 판 리뷰하기", "Review this game", "复盘这局")) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { actions.session?.rematch() }) { Text(tr("다시 두기", "Rematch", "再来一局")) }
        if (catalog.next(game.setup) != null) {
            FilledTonalButton(onClick = { actions.session?.nextBot() }) { Text(tr("다음 봇", "Next bot", "下一个机器人")) }
        }
        OutlinedButton(onClick = actions.onLeave) { Text(tr("봇 고르기", "Choose a bot", "选择机器人")) }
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
            ) { Text(tr("힌트", "Hint", "提示") + left(mode.hints, game.hints)) }
        }
        if (mode.undos > 0) {
            FilledTonalButton(onClick = { actions.session?.undo() }, enabled = game.canUndo) {
                Text(tr("무르기", "Undo", "悔棋") + left(mode.undos, game.undos))
            }
        }
        if (!over) {
            OutlinedButton(onClick = actions.onResign, enabled = game.cells.isNotEmpty()) { Text(tr("기권", "Resign", "认输")) }
            OutlinedButton(onClick = actions.onLeave) { Text(tr("그만두기", "Stop", "结束")) }
        }
    }
}
