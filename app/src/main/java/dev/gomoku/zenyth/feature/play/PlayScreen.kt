package dev.gomoku.zenyth.feature.play

import dev.gomoku.zenyth.core.designsystem.component.heldWhile
import dev.gomoku.zenyth.core.designsystem.component.QuietSwitch
import dev.gomoku.zenyth.core.designsystem.component.dialogIn
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.designsystem.component.BoardMark
import dev.gomoku.zenyth.core.designsystem.component.BoardMarkColors
import dev.gomoku.zenyth.core.designsystem.component.BoardRender
import dev.gomoku.zenyth.core.designsystem.component.GomokuBoard
import dev.gomoku.zenyth.core.designsystem.component.LocalSnackbarHostState
import dev.gomoku.zenyth.core.designsystem.component.RoundBackButton
import dev.gomoku.zenyth.core.designsystem.component.ZenythTopBar
import dev.gomoku.zenyth.core.designsystem.component.LocalStoneSound
import dev.gomoku.zenyth.core.designsystem.component.rememberZenythHaptics
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.domain.play.PLAY_SIZE
import dev.gomoku.zenyth.domain.play.PlayMode
import dev.gomoku.zenyth.domain.play.PlaySession
import dev.gomoku.zenyth.domain.play.PlayState
import dev.gomoku.zenyth.domain.play.RecordFile
import dev.gomoku.zenyth.domain.play.botThreats
import dev.gomoku.zenyth.domain.play.forfeits
import dev.gomoku.zenyth.domain.play.humanTurn
import dev.gomoku.zenyth.domain.play.pending
import dev.gomoku.zenyth.domain.play.toMoves
import dev.gomoku.zenyth.domain.play.zone

/**
 * 봇과 대국 (Zenyth Web's `/play`), the «대국» tab: first the choice of bot, then the
 * board with the game under it. Leaving the tab keeps the game.
 */
@Composable
fun PlayScreen(viewModel: PlayViewModel = hiltViewModel()) {
    val session = viewModel.session
    val state by session.state.collectAsStateWithLifecycle()
    val showNumbers by viewModel.showNumbers.collectAsStateWithLifecycle()
    val confirmReview by viewModel.confirmReview.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf<Leaving?>(null) }
    var rating by rememberSaveable { mutableStateOf(false) }

    LifecycleStartEffect(session) {
        session.attach()
        onStopOrDispose { session.detach() }
    }
    BackHandler(enabled = rating) { rating = false }

    val exportTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.onExport(uri)
    }
    val exportReferenceTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.onExportReference(uri)
    }
    val importFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onImport(uri)
    }

    val snackbar = LocalSnackbarHostState.current
    LaunchedEffect(notice) {
        notice?.let {
            snackbar.showSnackbar(it)
            viewModel.onNoticeShown()
        }
    }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(it)
            session.noticeShown()
        }
    }

    val haptics = rememberZenythHaptics()
    // Either side's stone; taking moves back, or a game picked up again, is silent.
    val stoneSound = LocalStoneSound.current
    val onBoard = state.game?.let { it.id to it.cells.size }
    var heard by remember { mutableStateOf(onBoard) }
    LaunchedEffect(onBoard) {
        val before = heard?.takeIf { it.first == onBoard?.first }?.second
        if (onBoard != null && (if (before != null) onBoard.second > before else onBoard.second == 1)) stoneSound.play()
        heard = onBoard
    }

    val over = state.game?.result != null
    var wasOver by remember { mutableStateOf(over) }
    LaunchedEffect(over) {
        if (over && !wasOver) haptics.decided()
        wasOver = over
    }

    PlayContent(
        state = state,
        showNumbers = showNumbers,
        showRating = rating,
        actions = remember(viewModel, haptics) {
            PlayActions(
                session = session,
                onTap = { cell ->
                    val (before, draft) = session.state.value.let { it.game to it.draft }
                    val why = session.tap(cell)
                    if (why != null) {
                        haptics.refused()
                        viewModel.onNotice(why)
                    } else if (session.state.value.let { it.game != before || it.draft != draft }) {
                        haptics.stonePlaced()
                    }
                },
                onReview = viewModel::onReview,
                onResign = { leaving = Leaving.RESIGN },
                onLeave = { if (session.state.value.game?.result != null) session.leave() else leaving = Leaving.LEAVE },
                onRating = { rating = it },
                onExport = { exportTo.launch(RecordFile.NAME) },
                onExportReference = { exportReferenceTo.launch(RecordFile.REFERENCE_NAME) },
                // Some file managers know no JSON and would grey the file out.
                onImport = { importFrom.launch(arrayOf("*/*")) },
            )
        },
        onBack = { rating = false },
    )

    leaving?.let { how ->
        LeaveDialog(
            how = how,
            forfeits = state.game?.forfeits == true,
            onConfirm = {
                leaving = null
                if (how == Leaving.RESIGN) session.resign() else session.leave()
            },
            onDismiss = { leaving = null },
        )
    }
    confirmReview?.let { request ->
        AlertDialog(
            modifier = Modifier.dialogIn(),
            onDismissRequest = viewModel::onCancelReview,
            title = { Text(tr("이 판을 보드에 올려 리뷰할까요?", "Put this game on the board and review it?", "把这局放到棋盘上复盘吗？", "この対局を盤に並べてレビューしますか？")) },
            text = {
                Text(
                    tr("지금 보드의 대국은 이 판으로 바뀝니다.", "The game on the board is replaced by this one.", "棋盘上的对局会被这局替换。", "今の盤の対局は、この対局に置き換わります。") +
                        if (request.changesRule) tr(" 보드의 룰도 자유 렌주로 바뀝니다.", " The board's rule becomes free Renju.", " 棋盘规则也会改为自由连珠。", " 盤のルールも自由連珠に変わります。") else "",
                )
            },
            confirmButton = { TextButton(onClick = viewModel::onConfirmReview) { Text(tr("리뷰하기", "Review", "复盘", "レビューする")) } },
            dismissButton = { TextButton(onClick = viewModel::onCancelReview) { Text(tr("취소", "Cancel", "取消", "キャンセル")) } },
        )
    }
}

/** What the panes can do; most of it goes straight to the session. */
internal class PlayActions(
    val session: PlaySession?,
    val onTap: (Move) -> Unit = {},
    val onReview: (List<Move>, String) -> Unit = { _, _ -> },
    val onResign: () -> Unit = {},
    val onLeave: () -> Unit = {},
    /** Opens and closes the rating page. */
    val onRating: (Boolean) -> Unit = {},
    val onExport: () -> Unit = {},
    val onExportReference: () -> Unit = {},
    val onImport: () -> Unit = {},
)

private enum class Leaving { RESIGN, LEAVE }

@Composable
private fun LeaveDialog(how: Leaving, forfeits: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val resign = how == Leaving.RESIGN
    AlertDialog(
        modifier = Modifier.dialogIn(),
        onDismissRequest = onDismiss,
        title = { Text(if (resign) tr("기권할까요?", "Resign?", "要认输吗？", "投了しますか？") else tr("대국을 그만둘까요?", "Stop this game?", "要结束对局吗？", "対局をやめますか？")) },
        text = {
            Text(
                if (resign || forfeits) {
                    tr("이 판은 진 것으로 기록됩니다.", "It is recorded as a loss.", "这局会记录为负。", "この対局は負けとして記録されます。")
                } else {
                    tr("끝내지 않은 판은 기록에 남지 않습니다.", "An unfinished game is not recorded.", "未完成的对局不会被记录。", "終わっていない対局は記録に残りません。")
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(if (resign) tr("기권", "Resign", "认输", "投了") else tr("그만두기", "Stop", "结束", "やめる"), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("계속 두기", "Keep playing", "继续对局", "打ち続ける")) } },
    )
}

@Composable
internal fun PlayContent(
    state: PlayState,
    showNumbers: Boolean,
    actions: PlayActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    showRating: Boolean = false,
    openOptions: Boolean = false,
) {
    val live = state
    val page = when {
        state.game != null -> PlayPage.GAME
        showRating -> PlayPage.RATING
        else -> PlayPage.SETUP
    }
    QuietSwitch(page, modifier.fillMaxSize()) { shown ->
    val state = heldWhile(shown == page, live)
    val showRating = shown == PlayPage.RATING
    Column(Modifier.fillMaxSize()) {
        ZenythTopBar(
            title = null,
            leading = {
                val page = showRating && state.game == null
                if (page) RoundBackButton(onBack)
                Text(
                    if (page) tr("내 렌주 레이팅", "My Renju rating", "我的连珠等级分", "自分の連珠レーティング") else tr("봇과 대국", "Play a bot", "与机器人对局", "ボットと対局"),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = if (page) 8.dp else 0.dp),
                )
            },
            // The engine chip is the analysis engine's; bots have their own.
            engineChip = false,
        )
        val catalog = state.catalog ?: return@Column
        val game = state.game
        if (game == null && showRating) {
            Pane(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 640.dp)) { MyRatingPane(state, catalog, actions) }
            return@Column
        }
        if (game == null) {
            Pane(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 640.dp)) { PlaySetupPane(state, catalog, actions, openOptions) }
            return@Column
        }
        val board: @Composable (Modifier) -> Unit = { mod ->
            GomokuBoard(playRender(state, showNumbers), mod, onTap = actions.onTap)
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val height = maxHeight
            if (maxWidth > maxHeight && maxWidth >= 560.dp) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)) { board(Modifier) }
                    Pane(Modifier.weight(1f)) { PlayGamePane(state, game, catalog, actions) }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    // A short or wide window leaves the panel its third.
                    Box(Modifier.fillMaxWidth().heightIn(max = height * 0.66f), contentAlignment = Alignment.Center) { board(Modifier) }
                    Pane(Modifier.weight(1f)) { PlayGamePane(state, game, catalog, actions) }
                }
            }
        }
    }
    }
}

private enum class PlayPage { SETUP, RATING, GAME }

@Composable
private fun Pane(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier)
        content()
        Spacer(Modifier)
    }
}

internal fun playRender(state: PlayState, showNumbers: Boolean): BoardRender {
    val game = state.game ?: return BoardRender(size = PLAY_SIZE)
    val moves = game.moves
    val shown = game.setup.blind.shown.takeIf { game.result == null }
    val offers = when (game.pending) {
        T10Step.Offer -> state.draft
        T10Step.Pick -> game.t10!!.offers.toMoves()
        else -> emptyList()
    }
    return BoardRender(
        size = PLAY_SIZE,
        stones = moves,
        lastMove = moves.lastOrNull(),
        hiddenBefore = if (shown == null) 0 else (moves.size - shown).coerceAtLeast(0),
        // Marked, they would give hidden stones away; a tap there still says so.
        forbidden = if (shown == null) state.forbidden.orEmpty() else emptyList(),
        bestMark = state.hint,
        loseCells = if (game.setup.mode == PlayMode.CUSTOM && game.result == null) game.botThreats() else emptySet(),
        zone = game.zone.takeIf { game.humanTurn },
        marks = offers.withIndex().associate { (i, m) -> m to BoardMark("${i + 1}", BoardMarkColors.Good) },
        showNumbers = showNumbers,
    )
}
