package dev.gomoku.zenyth.feature.play

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gomoku.zenyth.core.common.IncomingLinks
import dev.gomoku.zenyth.core.common.ResearchPage
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.data.game.GameFileIo
import dev.gomoku.zenyth.data.play.di.PlayDataSource
import dev.gomoku.zenyth.data.play.di.PlayEngines
import dev.gomoku.zenyth.domain.play.PLAY_SIZE
import dev.gomoku.zenyth.domain.play.PlaySession
import dev.gomoku.zenyth.domain.play.PlayStore
import dev.gomoku.zenyth.domain.repository.GameRepository
import dev.gomoku.zenyth.domain.repository.ReviewRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A finished bot game on its way to the review. */
data class ReviewRequest(val moves: List<Move>, val title: String, val changesRule: Boolean)

/** The session itself is [PlaySession]; this adds the way from a finished game to the review. */
@HiltViewModel
class PlayViewModel @Inject constructor(
    store: PlayStore,
    engines: PlayEngines,
    data: PlayDataSource,
    private val game: GameRepository,
    private val review: ReviewRepository,
    private val settings: SettingsRepository,
    private val links: IncomingLinks,
    private val files: GameFileIo,
) : ViewModel() {

    val session = PlaySession(viewModelScope, store, newEngine = engines::open, loadData = data::load)

    val showNumbers: StateFlow<Boolean> = settings.settings.map { it.showNumber }
        .stateIn(viewModelScope, SharingStarted.Eagerly, settings.settings.value.showNumber)

    private val _confirmReview = MutableStateFlow<ReviewRequest?>(null)

    /** A review that would replace the board's game or change its rule waits for a yes. */
    val confirmReview: StateFlow<ReviewRequest?> = _confirmReview.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /** Reviews run on the board tab's game, so the moves go there first. */
    fun onReview(moves: List<Move>, title: String) {
        val board = game.position.value
        if (board.size != PLAY_SIZE) {
            _notice.value = tr(
                "봇 대국은 15×15 판입니다 — 보드의 판 크기를 먼저 바꾸세요",
                "Bot games are 15×15 — change the board size first",
                "机器人对局使用 15×15 棋盘，请先更改棋盘大小",
                "ボットとの対局は 15×15 です — 先に盤の大きさを変えてください",
            )
            return
        }
        val line = board.moves + game.future.value
        val request = ReviewRequest(moves, title, changesRule = !settings.settings.value.isRenju)
        if (request.changesRule || (line.isNotEmpty() && line != moves)) _confirmReview.value = request else startReview(request)
    }

    fun onConfirmReview() {
        val request = _confirmReview.value ?: return
        _confirmReview.value = null
        startReview(request)
    }

    fun onCancelReview() {
        _confirmReview.value = null
    }

    private fun startReview(request: ReviewRequest) {
        viewModelScope.launch {
            if (request.changesRule) {
                settings.set("rule", FREE_RENJU)
                game.newGame(resetClock = true)
            }
            game.loadLine(request.moves, request.title)
            val s = settings.settings.value
            // Refused (the engine is off, another review runs), the research tab still has the
            // game and its start button, which says why.
            review.start(ReviewBudget(byDepth = s.reviewByDepth, depth = s.reviewDepth))
            links.offerResearch(ResearchPage.REVIEW)
        }
    }

    fun onExport(uri: Uri) = export(uri) { session.exportRecords() }

    fun onExportReference(uri: Uri) = export(uri) { session.exportReference() }

    private fun export(uri: Uri, text: () -> String?) {
        viewModelScope.launch {
            val body = text() ?: return@launch
            _notice.value = if (runCatching { files.write(uri, body.encodeToByteArray()) }.isSuccess) {
                tr("파일로 저장했습니다", "Saved to the file", "已保存到文件", "ファイルに保存しました")
            } else {
                tr("파일로 저장하지 못했습니다", "Could not save the file", "未能保存文件", "ファイルに保存できませんでした")
            }
        }
    }

    fun onImport(uri: Uri) {
        viewModelScope.launch {
            val text = files.read(uri.toString())?.decodeToString()
            val result = text?.let { session.importRecords(it) }
            _notice.value = when {
                text == null -> tr("파일을 읽지 못했습니다", "Could not read the file", "未能读取文件", "ファイルを読み込めませんでした")
                result == null -> tr("봇 대국 기록 파일이 아닙니다", "That is no file of bot games", "这不是机器人对局记录文件", "ボット対局の記録ファイルではありません")
                result.failed -> tr("기록을 가져오지 못했습니다", "The games could not be added", "未能导入记录", "記録を読み込めませんでした")
                else -> tr(
                    "${result.added}판을 가져왔습니다 · 건너뛴 판 ${result.skipped}",
                    "${result.added} games added · ${result.skipped} skipped",
                    "已导入 ${result.added} 局 · 跳过 ${result.skipped} 局",
                    "${result.added}局を読み込みました · 飛ばした対局 ${result.skipped}",
                )
            }
        }
    }

    fun onNotice(text: String) {
        _notice.value = text
    }

    fun onNoticeShown() {
        _notice.value = null
    }

    override fun onCleared() = session.detach()

    private companion object {
        const val FREE_RENJU = "2"
    }
}
