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
import androidx.compose.material.icons.outlined.Timer
import dev.gomoku.zenyth.core.designsystem.component.ChipRow
import dev.gomoku.zenyth.core.designsystem.component.ZenythFilterChip
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.TextButton
import dev.gomoku.zenyth.core.designsystem.component.Button
import androidx.compose.material3.MaterialTheme
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.designsystem.component.WavyProgress
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.CardTitle
import dev.gomoku.zenyth.core.designsystem.component.Disclosure
import dev.gomoku.zenyth.core.designsystem.component.DisclosureCard
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.LocalSnackbarHostState
import dev.gomoku.zenyth.core.designsystem.component.Stepper
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradedMove
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.MoveGrader
import dev.gomoku.zenyth.core.model.MoveQuality
import dev.gomoku.zenyth.core.model.QueueEntry
import dev.gomoku.zenyth.core.model.QueueStatus
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.feature.prove.ProveCard

/**
 * Game review, position prove, the analysis queue and the report — the desktop's
 * Analysis menu (Game Review / Prove Position / Analysis Queue / Game Report) on
 * one screen.
 */
@Composable
fun ReviewScreen(
    modifier: Modifier = Modifier,
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current

    val loadGame = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::onLoadGame)
    }
    val addToQueue = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> if (uris.isNotEmpty()) viewModel.onEnqueue(uris) }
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
            onAddFiles = { addToQueue.launch(arrayOf("*/*")) },
            onAddCurrent = viewModel::onEnqueueCurrent,
            onStartQueue = viewModel::onStartQueue,
            onClearQueue = viewModel::onClearQueue,
            onRemoveQueued = viewModel::onRemoveQueued,
        ),
        modifier = modifier,
        prove = { ProveCard(onNotice = { viewModel.onExternalNotice(it) }) },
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
    val onAddFiles: () -> Unit = {},
    val onAddCurrent: () -> Unit = {},
    val onStartQueue: () -> Unit = {},
    val onClearQueue: () -> Unit = {},
    val onRemoveQueued: (String) -> Unit = {},
)

@Composable
internal fun ReviewPage(
    ui: ReviewUiState,
    actions: ReviewActions,
    modifier: Modifier = Modifier,
    /** The proof drives the same engine as the review, so it has its card here. */
    prove: @Composable () -> Unit,
) {
    // Two columns on anything wider than a phone. This screen is a stack of
    // self-contained cards, so on a tablet a single column left two thirds of
    // the screen empty and pushed the report below the fold. The move table is
    // the one thing that must not be split — it is a table — so it spans.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 336.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = aboveBar(ResearchEdges),
        verticalArrangement = Arrangement.spacedBy(RowGap),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        softItem("run") { Block { RunCard(ui, actions) } }
        softItem("prove") { Block(prove) }
        ui.report?.let { report ->
            softItem("report", span = { GridItemSpan(maxLineSpan) }) { Block { ReportHeader(report, ui.preset, actions) } }
            softItem("moves", span = { GridItemSpan(maxLineSpan) }) {
                Block { JoinedRow(0, report.moves.size + 1, padding = TableRowPadding) { MoveTableHeader() } }
            }
            val rows = report.moves.withIndex().toList()
            softItems(rows, key = { "m${it.value.index}" }, span = { GridItemSpan(maxLineSpan) }) { (i, move) ->
                JoinedRow(i + 1, rows.size + 1, onClick = { actions.onJump(move.index) }, padding = TableRowPadding) { MoveRow(move, report.size) }
            }
        }
        ui.report?.engineLog?.takeIf { it.isNotEmpty() }?.let { lines ->
            softItem("engine-log") { Block { EngineLogCard(lines) } }
        }
        if (ui.reports.isNotEmpty()) {
            softItem("saved") {
                Block { SavedReviewsCard(ui.reports, ui.report?.id, onSelect = actions.onSelectReport, onDelete = actions.onDeleteReport) }
            }
        }
        softItem("queue") { Block { QueueCard(ui, actions) } }
        if (ui.log.isNotEmpty()) {
            softItem("log") { Block { LogCard(ui.log) } }
        }
    }
}

private val TableRowPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)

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
                buildString {
                    progress.queue?.let { append(tr("큐 ${it.index}/${it.total} · ${it.name} · ", "Queue ${it.index}/${it.total} · ${it.name} · ", "队列 ${it.index}/${it.total} · ${it.name} ·", "キュー ${it.index}/${it.total} · ${it.name} · ")) }
                    append(tr("국면 ${progress.index}/${progress.total + 1} · ${progress.budget.label}", "Position ${progress.index}/${progress.total + 1} · ${progress.budget.label}", "局面 ${progress.index}/${progress.total + 1} · ${progress.budget.label}", "局面 ${progress.index}/${progress.total + 1} · ${progress.budget.label}"))
                },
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
        val summary = (if (budget.byDepth) tr("깊이 ${budget.depth}", "depth ${budget.depth}", "深度 ${budget.depth}", "深さ ${budget.depth}") else tr("${budget.seconds}초/수", "${budget.seconds}s per move", "每手 ${budget.seconds} 秒", "${budget.seconds}秒/手")) +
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

// ---- report ---------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportHeader(report: GameReport, preset: GradingPreset, actions: ReviewActions) {
    Card(tr("리포트 · ${report.title}", "Report · ${report.title}", "报告 · ${report.title}", "レポート · ${report.title}")) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Accuracy(tr("흑", "Black", "黑", "黒"), report.tally.blackAccuracy)
            Accuracy(tr("백", "White", "白", "白"), report.tally.whiteAccuracy)
            Column {
                Text(tr("수", "moves", "手", "手"), style = MaterialTheme.typography.labelSmall)
                Text("${report.moveCount}", style = MaterialTheme.typography.titleMedium.tabular())
            }
            Column {
                Text(tr("예산", "Budget", "预算", "予算"), style = MaterialTheme.typography.labelSmall)
                Text(report.budget.label, style = MaterialTheme.typography.titleMedium)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MoveQuality.GRADED.forEach { quality ->
                val (black, white) = report.tally.counts[quality] ?: (0 to 0)
                if (black + white == 0) return@forEach
                Surface(
                    // The grade's own colour, at the weight a container has —
                    // the grades come from the desktop and keep their hues.
                    color = Color(parseHex(quality.colorHex)).copy(alpha = 0.22f),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        "${quality.symbol} ${quality.display} $black·$white",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        if (report.worst.isNotEmpty()) {
            Text(tr("최악의 수", "Worst moves", "最差着法", "最も悪い手"), style = MaterialTheme.typography.titleSmall)
            report.worst.forEach { move ->
                Text(
                    "#${move.index} ${MoveGrader.coord(move.move, report.size)} " +
                        "(${if (move.black) tr("흑", "Black", "黑", "黒") else tr("백", "White", "白", "白")}) — " +
                        "${move.quality.display}, " +
                        "-${"%.1f".format(move.delta * 100)}%p, " +
                        tr("최선은 ", "best was ", "最佳应为", "最善は ") +
                        MoveGrader.coord(move.best, report.size),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        ChipRow {
            GradingPreset.entries.forEach { option ->
                ZenythFilterChip(
                    selected = preset == option,
                    onClick = { actions.onPreset(option) },
                    label = { Text(option.label) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ExportFormat.entries.forEach { format ->
                AssistChip(onClick = { actions.onExport(format) }, label = { Text(format.label) })
            }
            AssistChip(onClick = actions.onExportAll, label = { Text(tr("앱 폴더에 전부", "All to the app folder", "全部存到应用文件夹", "アプリのフォルダにすべて")) })
        }
    }
}

@Composable
private fun Accuracy(side: String, value: Double?) {
    Column {
        Text(tr("$side 정확도", "$side accuracy", "$side 准确度", "${side}の正確度"), style = MaterialTheme.typography.labelSmall)
        Text(
            if (value == null) "-" else "%.1f%%".format(value),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun MoveTableHeader() {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HeaderCell("#", 28.dp)
        HeaderCell(tr("수", "moves", "手", "手"), 44.dp)
        Box(Modifier.weight(1f)) { HeaderCell(tr("등급", "Grade", "评级", "評価"), 92.dp) }
        HeaderCell("dWR", 60.dp)
        HeaderCell(tr("승률", "Win rate", "胜率", "勝率"), 56.dp)
        HeaderCell(tr("최선", "Best", "最佳", "最善"), 44.dp)
    }
}

@Composable
private fun HeaderCell(text: String, width: androidx.compose.ui.unit.Dp) {
    Text(
        text,
        modifier = Modifier.width(width),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MoveRow(move: GradedMove, size: Int) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${move.index}",
                modifier = Modifier.width(28.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                MoveGrader.coord(move.move, size),
                modifier = Modifier.width(44.dp),
                style = MaterialTheme.typography.bodyMedium
                    .copy(fontFamily = FontFamily.Monospace),
                fontWeight = if (move.black) FontWeight.Bold else FontWeight.Normal,
            )
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (move.quality != MoveQuality.NONE) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .background(Color(parseHex(move.quality.colorHex)), CircleShape),
                    )
                    Text(move.quality.display, style = MaterialTheme.typography.labelMedium)
                }
            }
            Text(
                if (move.quality == MoveQuality.NONE || move.quality == MoveQuality.FORCED) "-"
                else "-${"%.1f".format(move.delta * 100)}%p",
                modifier = Modifier.width(60.dp),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
            )
            Text(
                MoveGrader.winRateCell(move),
                modifier = Modifier.width(56.dp),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
            )
            Text(
                MoveGrader.coord(move.best, size),
                modifier = Modifier.width(44.dp),
                style = MaterialTheme.typography.bodySmall
                    .copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (move.comment.isNotEmpty()) {
            Text(
                move.comment,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
                TextButton(onClick = { onDelete(report) }) { Text(tr("삭제", "Delete", "删除", "削除")) }
            }
        }
        if (reports.size > limit) {
            TextButton(onClick = { limit += SAVED_PAGE }) {
                Text(tr("더 보기 (${reports.size - limit})", "Show more (${reports.size - limit})", "显示更多 (${reports.size - limit})", "もっと見る (${reports.size - limit})"))
            }
        }
    }
}

// ---- queue ----------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QueueCard(ui: ReviewUiState, actions: ReviewActions) {
    DisclosureCard(
        id = "review-queue",
        title = tr("분석 큐", "Queue", "分析队列", "解析キュー"),
        summary = tr("${ui.queue.size}판", "${ui.queue.size} games", "${ui.queue.size} 盘", "${ui.queue.size}局"),
    ) {
        Hint(tr("여러 기보를 차례로 리뷰합니다", "Reviews several games in turn", "依次复盘多局棋谱", "複数の棋譜を順番にレビューします"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(onClick = actions.onAddFiles, label = { Text(tr("기보 추가", "Add files", "添加棋谱", "棋譜を追加")) })
            AssistChip(onClick = actions.onAddCurrent, label = { Text(tr("지금 판 추가", "Add this game", "添加当前对局", "今の盤を追加")) })
            AssistChip(onClick = actions.onClearQueue, label = { Text(tr("비우기", "Empty", "清空", "空にする")) })
        }
        ui.queue.forEach { entry -> QueueRow(entry, ui.running) { actions.onRemoveQueued(entry.uri) } }
        Button(onClick = actions.onStartQueue, enabled = ui.canQueue, modifier = Modifier.fillMaxWidth()) { Text(tr("큐 실행", "Run the queue", "运行队列", "キューを実行")) }
    }
}

@Composable
private fun QueueRow(entry: QueueEntry, running: Boolean, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when (entry.status) {
                QueueStatus.PENDING -> "·"
                QueueStatus.RUNNING -> "▶"
                QueueStatus.DONE -> "✓"
                QueueStatus.FAILED -> "✕"
            },
            style = MaterialTheme.typography.labelMedium,
        )
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.bodySmall)
            if (entry.result.isNotEmpty()) {
                Text(
                    entry.result,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!running) {
            Text(
                tr("삭제", "Remove", "移除", "削除"),
                modifier = Modifier.clickable(onClick = onRemove),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** How far the engine read each position of the open report; it is in the HTML export too. */
@Composable
private fun EngineLogCard(lines: List<String>) {
    DisclosureCard(
        id = "review-engine-log",
        title = tr("엔진 로그 (${lines.size}국면)", "Engine log (${lines.size} positions)", "引擎日志 (${lines.size} 个局面)", "エンジンログ (${lines.size}局面)"),
    ) {
        SelectionContainer {
            Text(lines.joinToString("\n"), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun LogCard(log: List<String>) {
    DisclosureCard(id = "review-log", title = tr("기록", "Log", "日志", "ログ")) {
        log.takeLast(8).forEach {
            Text(it, style = MaterialTheme.typography.labelSmall)
        }
    }
}

// ---- small pieces ---------------------------------------------------------

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    CalmCard {
        CardTitle(title)
        content()
    }
}

/** `#rrggbb` from the desktop palette to an ARGB int. */
private fun parseHex(hex: String): Long =
    0xFF000000L or (hex.removePrefix("#").toLongOrNull(16) ?: 0x808080L)
