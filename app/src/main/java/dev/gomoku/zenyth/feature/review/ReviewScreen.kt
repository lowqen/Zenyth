package dev.gomoku.zenyth.feature.review

import dev.gomoku.zenyth.feature.research.Block
import dev.gomoku.zenyth.feature.research.ResearchLead
import dev.gomoku.zenyth.feature.research.ResearchEdges
import dev.gomoku.zenyth.feature.research.RowGap
import dev.gomoku.zenyth.feature.research.JoinedRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.outlined.RateReview
import dev.gomoku.zenyth.core.designsystem.component.softItems
import dev.gomoku.zenyth.core.designsystem.component.softItem
import dev.gomoku.zenyth.core.designsystem.component.dialogIn
import dev.gomoku.zenyth.core.designsystem.component.aboveBar
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.IconButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.Timer
import dev.gomoku.zenyth.core.designsystem.component.ChipRow
import dev.gomoku.zenyth.core.designsystem.component.ZenythFilterChip
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import dev.gomoku.zenyth.core.designsystem.component.Button
import androidx.compose.material3.MaterialTheme
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.designsystem.component.WavyProgress
import dev.gomoku.zenyth.core.designsystem.component.Disclosure
import dev.gomoku.zenyth.core.designsystem.component.DisclosureCard
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.LocalSnackbarHostState
import dev.gomoku.zenyth.core.designsystem.component.Stepper
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.ReviewBudget

/**
 * Game review and its report — the desktop's Game Review and Game Report on one
 * screen.
 */
@Composable
fun ReviewScreen(
    modifier: Modifier = Modifier,
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current

    var exportFormat by remember { mutableStateOf(ExportFormat.HTML) }
    val exportReport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html"),
    ) { uri -> uri?.let { viewModel.onExport(it, exportFormat) } }

    LaunchedEffect(ui.notice) {
        ui.notice?.let {
            snackbar.showSnackbar(it)
            viewModel.onNoticeShown()
        }
    }

    var confirmDelete by remember { mutableStateOf<GameReport?>(null) }
    confirmDelete?.let { report ->
        AlertDialog(
            modifier = Modifier.dialogIn(),
            onDismissRequest = { confirmDelete = null },
            title = { Text(tr("이 리뷰를 지울까요?", "Delete this review?", "要删除此复盘吗?", "このレビューを削除しますか？")) },
            text = { Text("${report.title} · ${reviewDate(report.createdAt)}") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.onDeleteReport(report.id)
                    confirmDelete = null
                }) { Text(tr("삭제", "Delete", "删除", "削除")) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(tr("취소", "Cancel", "取消", "キャンセル")) } },
        )
    }
    if (ui.confirmJump != null) {
        AlertDialog(
            modifier = Modifier.dialogIn(),
            onDismissRequest = viewModel::onCancelJump,
            title = { Text(tr("리뷰한 기보를 보드에 올릴까요?", "Put the reviewed game on the board?", "要把复盘的棋谱放到棋盘上吗?", "レビューした棋譜を盤に並べますか？")) },
            text = { Text(tr("지금 보드의 대국은 이 기보로 바뀝니다.", "The game on the board is replaced by this one.", "棋盘上的对局会被此棋谱替换。", "今の盤の対局は、この棋譜に置き換わります。")) },
            confirmButton = { TextButton(onClick = viewModel::onConfirmJump) { Text(tr("올리기", "Put it on", "放上", "並べる")) } },
            dismissButton = { TextButton(onClick = viewModel::onCancelJump) { Text(tr("취소", "Cancel", "取消", "キャンセル")) } },
        )
    }

    ReviewPage(
        ui = ui,
        actions = ReviewActions(
            onBudget = viewModel::onBudgetChange,
            onStart = viewModel::onStartReview,
            onStartOver = viewModel::onStartOver,
            onCancel = viewModel::onCancel,
            onSkipOpening = viewModel::onToggleSkipOpening,
            onBadges = viewModel::onToggleBadges,
            onPreset = viewModel::onPreset,
            onExport = { format ->
                exportFormat = format
                ui.report?.let { exportReport.launch("${it.title}.${format.extension}") }
            },
            onExportAll = viewModel::onExportAll,
            onJump = viewModel::onJumpTo,
            onSelectReport = viewModel::onSelectReport,
            onDeleteReport = { confirmDelete = it },
        ),
        modifier = modifier,
    )
}

internal class ReviewActions(
    val onBudget: (ReviewBudget) -> Unit = {},
    val onStart: () -> Unit = {},
    val onStartOver: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onSkipOpening: () -> Unit = {},
    val onBadges: () -> Unit = {},
    val onPreset: (GradingPreset) -> Unit = {},
    val onExport: (ExportFormat) -> Unit = {},
    val onExportAll: () -> Unit = {},
    val onJump: (Int) -> Unit = {},
    val onSelectReport: (String) -> Unit = {},
    val onDeleteReport: (GameReport) -> Unit = {},
)

@Composable
internal fun ReviewPage(
    ui: ReviewUiState,
    actions: ReviewActions,
    modifier: Modifier = Modifier,
) {
    // A report opens on the moves worth a second look; every move is one tap away.
    var everyMove by rememberSaveable { mutableStateOf(false) }

    // Two columns on anything wider than a phone. This screen is a stack of
    // self-contained cards, so on a tablet a single column left two thirds of
    // the screen empty and pushed the report below the fold. The list of moves
    // is read downwards, so it spans.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 336.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = aboveBar(ResearchEdges),
        verticalArrangement = Arrangement.spacedBy(RowGap),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        softItem("run") { Block { RunCard(ui, actions) } }
        ui.report?.let { report ->
            softItem("report") { Block { ReportCard(report, ui.preset, actions) } }
            val telling = report.moves.filter { it.quality in Telling }
            softItem("moves", span = { GridItemSpan(maxLineSpan) }) {
                Block { MovesSwitch(telling.size, report.moves.size, everyMove) { everyMove = it } }
            }
            val rows = if (everyMove) report.moves else telling
            if (rows.isEmpty()) {
                softItem("calm", span = { GridItemSpan(maxLineSpan) }) {
                    JoinedRow(0, 1) { Hint(tr("크게 갈린 수가 없습니다", "No move swung the game", "没有造成明显起伏的着法", "大きく分かれた手はありません")) }
                }
            }
            softItems(rows.indices.toList(), key = { "m${rows[it].index}" }, span = { GridItemSpan(maxLineSpan) }) { i ->
                val move = rows[i]
                JoinedRow(i, rows.size, onClick = { actions.onJump(move.index) }, padding = MovePadding) {
                    MoveRow(move, report.size, told = !everyMove)
                }
            }
        }
        if (ui.reports.isNotEmpty()) {
            softItem("saved") {
                Block { SavedReviewsCard(ui.reports, ui.report?.id, onSelect = actions.onSelectReport, onDelete = actions.onDeleteReport) }
            }
        }
        val engineLog = ui.report?.engineLog.orEmpty()
        if (ui.log.isNotEmpty() || engineLog.isNotEmpty()) {
            softItem("log") { Block { LogCard(ui.log, engineLog) } }
        }
    }
}

private val MovePadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)

// ---- run ------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunCard(ui: ReviewUiState, actions: ReviewActions) {
    ResearchLead(
        Icons.Outlined.RateReview,
        tr("게임 리뷰", "Game review", "对局复盘", "棋譜レビュー"),
        note = tr("수마다 등급과 정확도를 매깁니다", "Grades every move and each side's accuracy", "为每一手评级，并给出双方的准确度", "一手ごとの評価と、両者の正確度を出します"),
    ) {
        val budget = ui.budget
        if (ui.running) {
            val progress = ui.progress
            // The review's place as a wave (2026-10-29): with a time budget the
            // head runs on through each position at the budget's pace and waits
            // at the next one's start; by depth it eases from position to position.
            val positions = progress.total + 1
            WavyProgress(
                fraction = progress.fraction,
                modifier = Modifier.fillMaxWidth(),
                perSecond = if (progress.budget.byDepth) 0f else 1f / (progress.budget.seconds * positions),
                ceiling = ((progress.index + 1f) / positions).coerceAtMost(1f),
            )
            Text(
                tr("국면 ${progress.index}/${progress.total + 1} · ${progress.budget.label}", "Position ${progress.index}/${progress.total + 1} · ${progress.budget.label}", "局面 ${progress.index}/${progress.total + 1} · ${progress.budget.label}", "局面 ${progress.index}/${progress.total + 1} · ${progress.budget.label}"),
                style = MaterialTheme.typography.labelMedium,
            )
            OutlinedButton(onClick = actions.onCancel, modifier = Modifier.fillMaxWidth()) { Text(tr("중지", "Stop", "停止", "中止")) }
        } else {
            val resume = ui.resume
            Button(onClick = actions.onStart, enabled = ui.canReview, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (resume != null) {
                        tr("이어서 리뷰 (${resume.index}/${resume.moves.size + 1})", "Go on with the review (${resume.index}/${resume.moves.size + 1})", "继续复盘 (${resume.index}/${resume.moves.size + 1})", "レビューを続ける (${resume.index}/${resume.moves.size + 1})")
                    } else {
                        tr("지금 판 리뷰 (${ui.lineLength}수)", "Review this game (${ui.lineLength} moves)", "复盘当前对局 (${ui.lineLength} 手)", "今の盤をレビュー (${ui.lineLength}手)")
                    },
                )
            }
            if (resume != null) {
                TextButton(onClick = actions.onStartOver, enabled = ui.canReview) { Text(tr("처음부터 다시", "Start over", "从头开始", "最初からやり直す")) }
            }
            if (!ui.connected) Hint(tr("엔진이 켜져야 합니다", "The engine has to be on", "需要开启引擎", "エンジンの起動が必要です"), color = MaterialTheme.colorScheme.error)
        }
        val summary = budgetText(budget) +
            if (ui.skipOpening) tr(" · 오프닝 제외", " · opening skipped", " · 跳过开局", " · 開局を除く") else ""
        Disclosure(id = "review-options", title = tr("리뷰 설정", "Review settings", "复盘设置", "レビューの設定"), summary = summary) {
            ChipRow {
                ZenythFilterChip(
                    selected = !budget.byDepth,
                    leadingIcon = { Icon(Icons.Outlined.Timer, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                    onClick = { actions.onBudget(budget.copy(byDepth = false)) },
                    label = { Text(tr("시간", "Time", "时间", "時間")) },
                    enabled = !ui.running,
                )
                ZenythFilterChip(
                    selected = budget.byDepth,
                    leadingIcon = { Icon(Icons.Outlined.Layers, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                    onClick = { actions.onBudget(budget.copy(byDepth = true)) },
                    label = { Text(tr("깊이", "Depth", "深度", "深さ")) },
                    enabled = !ui.running,
                )
            }
            if (budget.byDepth) {
                Stepper(tr("깊이", "Depth", "深度", "深さ"), budget.depth, 4, 64, !ui.running) { actions.onBudget(budget.copy(depth = it)) }
            } else {
                Stepper(tr("초/수", "s per move", "秒/手", "秒/手"), budget.seconds, 1, 120, !ui.running) { actions.onBudget(budget.copy(seconds = it)) }
            }
            ChipRow {
                ZenythFilterChip(
                    selected = ui.skipOpening,
                    onClick = actions.onSkipOpening,
                    label = { Text(tr("오프닝 1-5수 제외", "Skip moves 1-5", "跳过第1-5手", "開局の1-5手目を除く")) },
                    enabled = !ui.running,
                )
                ZenythFilterChip(
                    selected = ui.showBadges,
                    onClick = actions.onBadges,
                    label = { Text(tr("판에 등급 표시", "Grades on the board", "在棋盘上显示评级", "盤に評価を表示")) },
                )
            }
        }
    }
}

// ---- saved reviews ---------------------------------------------------------

/** How many saved reviews show before «더 보기». */
private const val SAVED_PAGE = 10

private fun reviewDate(at: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(at))

/** Every review kept on the phone; a tap puts its report above. */
@Composable
internal fun SavedReviewsCard(
    reports: List<GameReport>,
    shownId: String?,
    onSelect: (String) -> Unit,
    onDelete: (GameReport) -> Unit,
    defaultOpen: Boolean = false,
) {
    var limit by remember { mutableStateOf(SAVED_PAGE) }
    DisclosureCard(
        id = "review-saved",
        title = tr("지난 리뷰", "Past reviews", "历史复盘", "過去のレビュー"),
        summary = tr("${reports.size}판", "${reports.size} games", "${reports.size} 盘", "${reports.size}局"),
        defaultOpen = defaultOpen,
    ) {
        reports.take(limit).forEach { report ->
            Row(
                Modifier.fillMaxWidth().clickable { onSelect(report.id) }.padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        report.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (report.id == shownId) FontWeight.Bold else FontWeight.Normal,
                    )
                    val accuracy = { v: Double? -> if (v == null) "-" else "%.1f%%".format(v) }
                    val black = accuracy(report.tally.blackAccuracy)
                    val white = accuracy(report.tally.whiteAccuracy)
                    Text(
                        "${reviewDate(report.createdAt)} · " +
                            tr("${report.data.moves.size}수 · 흑 $black · 백 $white", "${report.data.moves.size} moves · Black $black · White $white", "${report.data.moves.size} 手 · 黑 $black · 白 $white", "${report.data.moves.size}手 · 黒 ${black} · 白 ${white}"),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onDelete(report) }) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = tr("삭제", "Delete", "删除", "削除"),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (reports.size > limit) {
            TextButton(onClick = { limit += SAVED_PAGE }) {
                Text(tr("더 보기 (${reports.size - limit})", "Show more (${reports.size - limit})", "显示更多 (${reports.size - limit})", "もっと見る (${reports.size - limit})"))
            }
        }
    }
}

// ---- log -------------------------------------------------------------------

/** What the runs said, then how far the engine read each position of the open report (the HTML export has it too). */
@Composable
private fun LogCard(log: List<String>, engineLog: List<String>) {
    DisclosureCard(
        id = "review-log",
        title = tr("엔진 로그", "Engine log", "引擎日志", "エンジンログ"),
        summary = if (engineLog.isEmpty()) null else tr("${engineLog.size}국면", "${engineLog.size} positions", "${engineLog.size} 个局面", "${engineLog.size}局面"),
    ) {
        SelectionContainer {
            Text((log.takeLast(8) + engineLog).joinToString("\n"), style = MaterialTheme.typography.labelSmall)
        }
    }
}
