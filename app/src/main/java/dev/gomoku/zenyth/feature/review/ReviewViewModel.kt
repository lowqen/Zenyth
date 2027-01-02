package dev.gomoku.zenyth.feature.review

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.core.model.ReviewCheckpoint
import dev.gomoku.zenyth.data.game.GameFileIo
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.GameRepository
import dev.gomoku.zenyth.domain.repository.ReviewRepository
import dev.gomoku.zenyth.domain.repository.ReviewStart
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import dev.gomoku.zenyth.domain.review.ReportFormats
import dev.gomoku.zenyth.domain.review.ReportShell
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val review: ReviewRepository,
    private val game: GameRepository,
    private val engine: EngineRepository,
    private val settingsRepository: SettingsRepository,
    private val fileIo: GameFileIo,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val budget = MutableStateFlow(ReviewBudget())
    private val notice = MutableStateFlow<String?>(null)
    private val confirmJump = MutableStateFlow<Int?>(null)

    private data class Panel(
        val log: List<String>,
        val budget: ReviewBudget,
        val notice: String?,
    )

    private data class Saved(val reports: List<GameReport>, val checkpoint: ReviewCheckpoint?, val confirmJump: Int?)

    private data class Board(val line: List<Move>, val size: Int, val live: Boolean)

    private val panel = combine(review.log, budget, notice) { log, budget, notice -> Panel(log, budget, notice) }

    private val board = combine(game.position, game.future, engine.state) { position, future, state ->
        Board(position.moves + future, position.size, state.isLive)
    }

    private val saved = combine(review.reports, review.checkpoint, confirmJump) { reports, checkpoint, jump ->
        Saved(reports, checkpoint, jump)
    }

    val uiState: StateFlow<ReviewUiState> = combine(
        review.progress, review.report, panel, settingsRepository.settings,
        combine(board, saved) { board, saved -> board to saved },
    ) { progress, report, panel, settings, (board, saved) ->
        ReviewUiState(
            progress = progress,
            budget = panel.budget,
            report = report,
            log = panel.log,
            preset = GradingPreset.of(settings.mqPreset),
            skipOpening = settings.skipOpening,
            showBadges = settings.showMoveBadge,
            lineLength = board.line.size,
            connected = board.live,
            reports = saved.reports,
            resume = saved.checkpoint?.takeIf {
                it.continues(board.line, board.size, panel.budget, settings.skipOpening, settings.engineRule)
            },
            confirmJump = saved.confirmJump,
            notice = panel.notice,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUiState())

    init {
        // The review budget is session state in the desktop too (`reviewseconds`
        // lives in memory), but the unit and the depth
        // are settings_dev lines 14/15, so they seed it.
        viewModelScope.launch {
            val settings = settingsRepository.settings.value
            budget.value = budget.value.copy(
                byDepth = settings.reviewByDepth,
                depth = settings.reviewDepth,
            )
        }
    }

    // ---- run ---------------------------------------------------------------

    fun onBudgetChange(next: ReviewBudget) {
        budget.value = next.sanitized()
        viewModelScope.launch {
            settingsRepository.set("reviewByDepth", if (next.byDepth) "1" else "0")
            settingsRepository.set("reviewDepth", next.depth.toString())
        }
    }

    fun onStartReview() = launchStart { review.start(budget.value) }

    /** Leave the stopped review behind and begin at the first move. */
    fun onStartOver() = launchStart {
        review.discardCheckpoint()
        review.start(budget.value)
    }

    fun onCancel() {
        viewModelScope.launch { review.cancel() }
    }

    private fun launchStart(block: suspend () -> ReviewStart) {
        viewModelScope.launch {
            when (val result = block()) {
                is ReviewStart.Refused -> notice.value = result.reason
                ReviewStart.Started -> Unit
            }
        }
    }

    fun onPreset(preset: GradingPreset) {
        review.setPreset(preset)
        viewModelScope.launch {
            settingsRepository.set("mqPreset", preset.ordinal.toString())
        }
    }

    fun onToggleSkipOpening() {
        val next = !settingsRepository.settings.value.skipOpening
        viewModelScope.launch { settingsRepository.set("skipOpening", if (next) "1" else "0") }
    }

    fun onToggleBadges() {
        val next = !settingsRepository.settings.value.showMoveBadge
        viewModelScope.launch { settingsRepository.set("showMoveBadge", if (next) "1" else "0") }
    }

    fun onSelectReport(id: String) = review.selectReport(id)

    fun onDeleteReport(id: String) {
        viewModelScope.launch { review.deleteReport(id) }
    }

    /**
     * A row of the report jumps the board there (`game_report_row`). A saved
     * report may be about another game than the one on the board: an empty board
     * takes it, a board with stones on it is asked about first.
     */
    fun onJumpTo(index: Int) {
        val report = review.report.value ?: return
        val position = game.position.value
        val line = position.moves + game.future.value
        when {
            line == report.data.moves -> viewModelScope.launch { game.jumpTo(index) }
            position.size != report.size -> notice.value = tr(
                "${report.size}×${report.size} 판의 리뷰입니다 — 판 크기를 먼저 바꾸세요",
                "This review is of a ${report.size}×${report.size} board — change the board size first",
                "这是 ${report.size}×${report.size} 棋盘的复盘，请先更改棋盘大小",
                "${report.size}×${report.size} の盤のレビューです — 先に盤の大きさを変えてください",
            )
            line.isEmpty() -> openReport(report, index)
            else -> confirmJump.value = index
        }
    }

    fun onConfirmJump() {
        val index = confirmJump.value ?: return
        confirmJump.value = null
        review.report.value?.let { openReport(it, index) }
    }

    fun onCancelJump() {
        confirmJump.value = null
    }

    private fun openReport(report: GameReport, index: Int) {
        viewModelScope.launch {
            game.loadLine(report.data.moves, report.title)
            game.jumpTo(index)
            notice.value = tr("리뷰한 기보를 보드에 올렸습니다 (${index}수)", "The reviewed game is on the board (move ${index})", "已将复盘的棋谱放到棋盘上 (第 ${index} 手)", "レビューした棋譜を盤に並べました (${index}手)")
        }
    }

    // ---- exports -----------------------------------------------------------

    fun onExport(uri: Uri, format: ExportFormat) {
        val report = uiState.value.report ?: return
        viewModelScope.launch {
            val text = render(report, format)
            notice.value = runCatching { fileIo.write(uri, text.toByteArray()) }.fold(
                onSuccess = { tr("리포트를 저장했습니다", "Report saved", "报告已保存", "レポートを保存しました") },
                onFailure = { tr("저장 실패: ${it.message}", "Save failed: ${it.message}", "保存失败: ${it.message}", "保存できませんでした: ${it.message}") },
            )
        }
    }

    /** `review_finish`'s automatic write into `reports/`, minus the file dialog. */
    fun onExportAll() {
        val report = uiState.value.report ?: return
        viewModelScope.launch {
            val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date(report.createdAt))
            val base = "${report.title}_${stamp}_${report.moveCount}moves"
            val paths = ExportFormat.entries.map { format ->
                fileIo.writeLocal(REPORTS, "$base.${format.extension}", render(report, format))
            }
            notice.value = tr("리포트 저장: ${paths.first().substringBeforeLast('/')}", "Reports written to ${paths.first().substringBeforeLast('/')}", "报告已保存到: ${paths.first().substringBeforeLast('/')}", "レポートを保存: ${paths.first().substringBeforeLast('/')}")
        }
    }

    private suspend fun render(report: GameReport, format: ExportFormat): String = when (format) {
        ExportFormat.CSV -> ReportFormats.csv(report)
        ExportFormat.MD -> ReportFormats.markdown(report)
        ExportFormat.HTML -> ReportFormats.html(
            report,
            shell(),
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(report.createdAt)),
        )
    }

    /** The desktop's report page, split at the two injection points. */
    private suspend fun shell(): ReportShell {
        cachedShell?.let { return it }
        val read = { name: String ->
            context.assets.open(name).use { it.readBytes().toString(Charsets.UTF_8) }
        }
        val loaded = ReportShell(
            head = read("report_head.html"),
            body = read("report_body.html"),
            tail = read("report_tail.html"),
        )
        cachedShell = loaded
        return loaded
    }

    fun onNoticeShown() {
        notice.value = null
    }

    private var cachedShell: ReportShell? = null

    private companion object {
        const val REPORTS = "reports"
    }
}

enum class ExportFormat(val extension: String, val mime: String, val label: String) {
    HTML("html", "text/html", tr("HTML 리포트", "HTML report", "HTML 报告", "HTML レポート")),
    MD("md", "text/markdown", tr("마크다운", "Markdown", "Markdown", "マークダウン")),
    CSV("csv", "text/csv", "CSV"),
}
