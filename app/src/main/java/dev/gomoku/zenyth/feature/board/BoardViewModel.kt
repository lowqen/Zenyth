package dev.gomoku.zenyth.feature.board

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gomoku.zenyth.core.common.BoardHandoff
import dev.gomoku.zenyth.core.common.IncomingLinks
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.AnalysisSnapshot
import dev.gomoku.zenyth.core.model.AnalyzeParams
import dev.gomoku.zenyth.core.model.BeforeSearch
import dev.gomoku.zenyth.core.model.BoardMode
import dev.gomoku.zenyth.core.model.BoardShift
import dev.gomoku.zenyth.core.model.BoardSymmetry
import dev.gomoku.zenyth.core.model.BoardTransform
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.DbOpResult
import dev.gomoku.zenyth.core.model.DbState
import dev.gomoku.zenyth.core.model.FunctionScripts
import dev.gomoku.zenyth.core.model.GameFile
import dev.gomoku.zenyth.core.model.GameFileFormat
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GameState
import dev.gomoku.zenyth.core.model.LngTable
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PositionLink
import dev.gomoku.zenyth.core.model.PositionRecord
import dev.gomoku.zenyth.core.model.ProveOverlay
import dev.gomoku.zenyth.core.model.ProveProgress
import dev.gomoku.zenyth.core.model.ReviewProgress
import dev.gomoku.zenyth.core.model.ShareCard
import dev.gomoku.zenyth.core.model.TapResult
import dev.gomoku.zenyth.core.model.ToolsState
import dev.gomoku.zenyth.data.board.BoardImageIo
import dev.gomoku.zenyth.data.game.GameFileIo
import dev.gomoku.zenyth.data.prefs.UiPrefs
import dev.gomoku.zenyth.domain.engine.EngineResponse
import dev.gomoku.zenyth.domain.repository.AppearanceRepository
import dev.gomoku.zenyth.domain.repository.DatabaseRepository
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.EngineToolsRepository
import dev.gomoku.zenyth.domain.repository.GameRepository
import dev.gomoku.zenyth.domain.repository.ProveRepository
import dev.gomoku.zenyth.domain.repository.ReviewRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BoardViewModel @Inject constructor(
    private val repository: EngineRepository,
    private val settingsRepository: SettingsRepository,
    private val database: DatabaseRepository,
    private val game: GameRepository,
    private val review: ReviewRepository,
    private val prove: ProveRepository,
    private val tools: EngineToolsRepository,
    private val appearance: AppearanceRepository,
    private val imageIo: BoardImageIo,
    private val fileIo: GameFileIo,
    private val links: IncomingLinks,
    uiPrefs: UiPrefs,
) : ViewModel() {

    private val settings = settingsRepository.settings

    /** The board itself lives in [GameRepository] so a game survives this screen. */
    private val position = game.position

    /** An analysis and the moves of the position it read. */
    internal data class Read(val moves: List<Move>, val snap: AnalysisSnapshot)

    /**
     * The last analysis — kept when the board moves on, so the engine card can
     * go on showing it as «직전 국면의 분석» (Zenyth Web, freeze after stop). The
     * board's overlays only ever use it while it is this position's.
     */
    private val reading = MutableStateFlow<Read?>(null)
    private val analyzing = MutableStateFlow(false)
    private val previewPv = MutableStateFlow<Int?>(null)

    /** The running search is `searchdefend`, not `nbest` (main.c:10883). */
    private val defending = MutableStateFlow(false)

    /** A balance search is running (desktop `balance1` / `balance2`). */
    private val balancing = MutableStateFlow(false)

    private var analyzeJob: Job? = null

    /**
     * The desktop's `isneedomit` (main.c:4557): the move a stopped search reports
     * is swallowed when the stop was made to change the board rather than to take
     * the move — the restart in [startAnalysis].
     */
    private var omitSettles = 0

    /** The user pressed stop; only then may the settled move be played. */
    private var stopRequested = false

    /** A search was started and has not reported its move yet. */
    private var searchLive = false

    /** Gives up waiting for a stop the engine never acknowledged. */
    private var stopFallbackJob: Job? = null

    private val analysisSecPref = uiPrefs.int("analysis.sec", 0)
    private val playBestPref = uiPrefs.bool("analysis.playBestOnStop", true)
    private val dbWaypointsPref = uiPrefs.dbWaypoints

    /** The board a link (or the library) replaced, kept until the user keeps or drops it. */
    private val linkBackupPref = uiPrefs.string("board.linkbackup", "")
    private val linkBackup = MutableStateFlow(LinkBackup.decode(linkBackupPref.value))

    /** Kept in the preferences too, so the offer outlives the app. */
    private fun keepBoard(backup: LinkBackup?) {
        linkBackup.value = backup
        linkBackupPref.set(backup?.encode().orEmpty())
    }

    /**
     * Per-ply evaluation history — the desktop's `wrhistory`/`wrmate`/`wrvalid`
     * triple (main.c:1215). Engine or database values both fill it.
     */
    private val records = MutableStateFlow<List<PositionRecord>>(emptyList())

    /** One-shot user feedback (a refused move or database write, mostly). */
    private val _notice = MutableStateFlow<String?>(null)

    internal data class Panel(
        val connection: ConnectionState,
        val preview: Int?,
        val analyzing: Boolean,
        val forbidden: List<Move>,
        val db: DbState,
        val notice: String?,
        val future: List<Move>,
        val balancing: Boolean,
        val game: GameState,
        val report: GameReport?,
        val prove: ProveOverlay,
        val proveProgress: ProveProgress,
        val reviewProgress: ReviewProgress,
        val blocked: Set<Move>,
        val toolbar: List<FunctionScripts.ToolbarItem>,
        val language: LngTable,
        val defending: Boolean,
        val gameName: String?,
        val analysisSec: Int,
        val playBest: Boolean,
        val linkBackup: Boolean,
        val linkBackupTitle: String?,
        /** «DB 길목 표시» (L5-6 P3). */
        val dbWaypoints: Boolean = true,
    )

    private val panel = combine(
        listOf(
            repository.state, previewPv, analyzing, game.forbidden, database.state, _notice,
            game.future, balancing, game.state, review.report, prove.overlay, prove.progress,
            tools.state, review.progress, appearance.toolbar, appearance.language, defending,
            game.gameName, analysisSecPref.state, playBestPref.state, linkBackup,
            dbWaypointsPref.state,
        ),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        Panel(
            connection = values[0] as ConnectionState,
            preview = values[1] as Int?,
            analyzing = values[2] as Boolean,
            forbidden = values[3] as List<Move>,
            db = values[4] as DbState,
            notice = values[5] as String?,
            future = values[6] as List<Move>,
            balancing = values[7] as Boolean,
            game = values[8] as GameState,
            report = values[9] as GameReport?,
            prove = values[10] as ProveOverlay,
            proveProgress = values[11] as ProveProgress,
            blocked = (values[12] as ToolsState).blocked,
            reviewProgress = values[13] as ReviewProgress,
            toolbar = values[14] as List<FunctionScripts.ToolbarItem>,
            language = values[15] as LngTable,
            defending = values[16] as Boolean,
            gameName = values[17] as String?,
            analysisSec = values[18] as Int,
            playBest = values[19] as Boolean,
            linkBackup = values[20] != null,
            linkBackupTitle = (values[20] as LinkBackup?)?.title,
            dbWaypoints = values[21] as Boolean,
        )
    }

    /** Turns what this holds into [BoardUiState]; see there. */
    private val mapper = BoardUiMapper { records.value }

    val uiState: StateFlow<BoardUiState> =
        combine(position, reading, panel, settings, records) { pos, read, p, config, history ->
            mapper.map(pos, read, p, config, history)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BoardUiState())

    init {
        // First: a link that opens now puts aside the board this leaves.
        viewModelScope.launch { leaveOldGameTab() }

        // The database reply is the desktop's *other* evaluation source
        // (`evalbar_update_from_database`, main.c:1750).
        database.state
            .map { it.value }
            .distinctUntilChanged()
            .onEach { v ->
                if (v != null) {
                    recordValue(position.value.moves.size, v.blackWinRate, v.blackMate ?: 0)
                }
            }
            .launchIn(viewModelScope)

        // main.c:13930 — a bare `y,x` on its own is the end of a search.
        repository.responses
            .filterIsInstance<EngineResponse.BestMove>()
            .onEach { onSearchSettled(it.moves) }
            .launchIn(viewModelScope)

        // The database follows the board: every position change re-queries it.
        viewModelScope.launch {
            position.collect { pos ->
                database.setPosition(pos)
                if (analyzing.value) startAnalysis(defending.value)
            }
        }

        // A Zenyth Web link the app was opened with.
        links.pending.filterNotNull().onEach { onOpenLink(it) }.launchIn(viewModelScope)
        // A line from the library («이 DB 열기»).
        links.position.filterNotNull().onEach { onOpenHandoff(it) }.launchIn(viewModelScope)
    }

    /**
     * The board had a second half, «대국», with a game of its own (until 0.16.0).
     * Whoever was playing there comes back to that game here; a game waiting
     * behind the analysis is offered with «두던 판으로 돌아가기».
     */
    private suspend fun leaveOldGameTab() {
        if (game.mode.value == BoardMode.GAME) game.setMode(BoardMode.ANALYSIS)
        // One board can wait at a time; the game stays where it is until then.
        if (linkBackup.value != null) return
        val old = game.takeParkedGame() ?: return
        val line = old.moves()
        if (position.value.moves.take(line.size) == line) return
        keepBoard(LinkBackup(line, old.size, tr("«대국»에 두던 판이 있습니다", "You had a game on the old Play board", "「对局」棋盘上有一盘未收起的棋", "以前の「対局」に打ちかけの盤があります")))
    }

    /** «새 판»: the board starts over. */
    fun onNewBoard() = inGame {
        if (analyzing.value) stopAnalysis()
        records.value = emptyList()
        reading.value = null
        game.newGame(resetClock = true)
    }

    // ---- board -------------------------------------------------------------

    /**
     * A tap goes to the game, which places a stone or says why it cannot.
     */
    fun onTap(move: Move) {
        researchBusy()?.let {
            _notice.value = it
            return
        }
        previewPv.value = null
        viewModelScope.launch {
            when (val result = game.tap(move)) {
                is TapResult.Rejected -> _notice.value = result.reason
                else -> Unit
            }
        }
    }

    fun onUndo() = inGame { game.undo() }
    fun onRedo() = inGame { game.redo() }
    fun onFirst() = inGame { game.toStart() }
    fun onLast() = inGame { game.toEnd() }

    /** Straight to the position after [ply] stones — the evaluation graph's tap and drag. */
    fun onJumpTo(ply: Int) = inGame { game.jumpTo(ply) }

    /** Discard the board (`clear`), clocks and opening protocol included. */
    fun onReset() = onNewBoard()

    fun onStartAnalyze() {
        if (analyzing.value) return
        researchBusy()?.let {
            _notice.value = it
            return
        }
        if (game.state.value.thinking) {
            _notice.value = tr("대국 착수를 계산하는 중입니다", "The engine is working on its game move", "引擎正在计算对局着法", "対局の手を計算しています")
            return
        }
        startAnalysis()
    }

    /** `searchdefend` (main.c:10883): every move that still defends. */
    fun onSearchDefend() {
        researchBusy()?.let {
            _notice.value = it
            return
        }
        if (!repository.state.value.isLive) return
        if (game.state.value.thinking) {
            _notice.value = tr("대국 착수를 계산하는 중입니다", "The engine is working on its game move", "引擎正在计算对局着法", "対局の手を計算しています")
            return
        }
        startAnalysis(defend = true)
    }

    /**
     * Stop. An analysis stops with `YXSTOP`, which makes the engine report its
     * best move; with «정지하면 최선수 두기» on, that move is played when it
     * lands ([onSearchSettled]). On an empty board the move is the centre and
     * nothing waits for the engine.
     */
    fun onStopAnalyze() {
        if (analyzing.value) {
            val pos = position.value
            if (pos.moves.isEmpty() && playBestPref.value) {
                stopAnalysis()
                viewModelScope.launch { game.replaceLine(listOf(Move(pos.size / 2, pos.size / 2))) }
                return
            }
            stopRequested = true
            viewModelScope.launch { runCatching { repository.stop() } }
            stopFallbackJob?.cancel()
            stopFallbackJob = viewModelScope.launch {
                kotlinx.coroutines.delay(STOP_REPLY_TIMEOUT_MS)
                if (analyzing.value) {
                    stopRequested = false
                    stopAnalysis()
                    runCatching { database.refresh() }
                }
            }
        }
        if (balancing.value) viewModelScope.launch { runCatching { repository.stop() } }
        if (game.state.value.thinking) viewModelScope.launch { game.stopThinking() }
    }

    /**
     * The engine settled on a move. A search the user stopped plays it (when
     * that is switched on); one whose time ran out just ends, and its result
     * stays on the card.
     */
    private fun onSearchSettled(moves: List<Move>) {
        if (!analyzing.value || balancing.value || game.state.value.thinking) return
        searchLive = false
        if (omitSettles > 0) {
            omitSettles--
            return
        }
        val target = position.value
        val legal = moves.filter { it.isInside(target.size) && it !in target.moves }
        // An answer with no line behind it is not the end of a search but a
        // move Rapfi plays without searching: on an empty board it answers 7,7
        // (H8) at once. That move is played and the analysis ends there.
        val read = reading.value?.takeIf { it.moves == target.moves }?.snap
        val instant = read == null || read.pvs.isEmpty()
        if (!stopRequested && instant && legal.isNotEmpty()) {
            stopAnalysis()
            viewModelScope.launch { game.replaceLine(target.moves + legal.first()) }
            return
        }
        val play = stopRequested && playBestPref.value
        stopRequested = false
        stopAnalysis()
        viewModelScope.launch {
            if (!play || legal.isEmpty()) {
                runCatching { database.refresh() }
                return@launch
            }
            game.replaceLine(target.moves + legal.first())
        }
    }

    fun onSymmetry(symmetry: BoardSymmetry) {
        val pos = position.value
        if (pos.moves.isEmpty()) return
        applyLine(BoardTransform.symmetry(pos.moves, pos.size, symmetry))
    }

    fun onShift(direction: BoardShift) {
        val pos = position.value
        if (pos.moves.isEmpty()) return
        val shifted = BoardTransform.shift(pos.moves, pos.size, direction)
        if (shifted == null) {
            _notice.value = tr("판 밖으로 나가는 수가 있어 이동할 수 없습니다", "A stone would leave the board, so nothing was moved", "有棋子会移出棋盘，无法平移", "盤の外に出る石があるため移動できません")
            return
        }
        applyLine(shifted)
    }

    private fun applyLine(moves: List<Move>) = inGame {
        previewPv.value = null
        records.value = emptyList()
        game.replaceLine(moves)
    }

    /** `putpos`: load a line from the desktop's clipboard format or a link. */
    fun onLoadPositionString(text: String) {
        val size = position.value.size
        val moves = PositionLink.fromText(text, size)
            ?: BoardTransform.fromPositionString(text.trim(), size).takeIf { it.isNotEmpty() }
        if (moves == null) {
            _notice.value = tr("국면 문자열을 읽을 수 없습니다", "That position string could not be read", "无法读取局面代码", "局面の文字列を読み取れません")
            return
        }
        applyLine(moves)
        _notice.value = tr("${moves.size}수를 불러왔습니다", "Loaded ${moves.size} moves", "已载入 ${moves.size} 手", "${moves.size}手を読み込みました")
    }

    // ---- links and files ---------------------------------------------------

    /** The Zenyth Web link of this position. */
    fun linkText(): String = position.value.let { PositionLink.url(it.moves, it.size) }

    /**
     * Open a Zenyth Web link. If it would replace a board with stones on it, that
     * board is kept aside with «두던 판으로 돌아가기 · 버리기».
     */
    fun onOpenLink(text: String) {
        links.consume()
        val pos = position.value
        val moves = PositionLink.fromText(text, pos.size)
        if (moves == null) {
            _notice.value = tr("링크의 국면을 읽을 수 없습니다", "The link's position could not be read", "无法读取链接中的局面", "リンクの局面を読み取れません")
            return
        }
        val opened = tr("링크의 국면을 열었습니다", "Opened the linked position", "已打开链接中的局面", "リンクの局面を開きました")
        if (pos.moves.isNotEmpty() && pos.moves != moves) keepBoard(LinkBackup(pos.moves, pos.size, opened))
        applyLine(moves)
        _notice.value = opened
    }

    /**
     * A line handed over by another screen — the library's «이 DB 열기» on the
     * record's start (design §6.3). Like a link: a board with stones on it is
     * kept aside with «두던 판으로 돌아가기 · 버리기».
     */
    fun onOpenHandoff(handoff: BoardHandoff) {
        links.consumePosition()
        val pos = position.value
        if (pos.moves.isNotEmpty() && pos.moves != handoff.moves) keepBoard(LinkBackup(pos.moves, pos.size, handoff.title))
        applyLine(handoff.moves)
        _notice.value = handoff.title
    }

    fun onRestoreLinkBackup() {
        val backup = linkBackup.value ?: return
        if (backup.size != position.value.size) {
            _notice.value = tr(
                "두던 판은 ${backup.size}×${backup.size} 입니다. 판 크기를 맞추면 돌아갈 수 있습니다",
                "That game is on a ${backup.size}×${backup.size} board; set that size to go back to it",
                "该对局是 ${backup.size}×${backup.size} 棋盘，改为该尺寸后即可返回",
                "打ちかけの盤は ${backup.size}×${backup.size} です。盤の大きさを合わせると戻れます",
            )
            return
        }
        keepBoard(null)
        applyLine(backup.moves)
    }

    fun onDropLinkBackup() {
        keepBoard(null)
    }

    fun onOpenFile(uri: Uri) {
        viewModelScope.launch {
            val bytes = fileIo.read(uri.toString())
            val name = fileIo.displayName(uri)
            val size = position.value.size
            val format = GameFileFormat.of(name)
            val moves = bytes?.let { b ->
                if (format != null) GameFile.parse(b, format, size)
                else GameFileFormat.entries.firstNotNullOfOrNull { GameFile.parse(b, it, size)?.takeIf { m -> m.isNotEmpty() } }
            }
            if (moves.isNullOrEmpty()) {
                _notice.value = tr("기보를 읽을 수 없습니다", "That game file could not be read", "无法读取棋谱", "棋譜を読み取れません")
                return@launch
            }
            researchBusy()?.let {
                _notice.value = it
                return@launch
            }
            records.value = emptyList()
            game.loadLine(moves, GameFile.baseName(name))
            _notice.value = tr("${moves.size}수를 열었습니다", "Opened ${moves.size} moves", "已打开 ${moves.size} 手", "${moves.size}手を開きました")
        }
    }

    fun onSaveFile(uri: Uri, format: GameFileFormat) {
        viewModelScope.launch {
            val pos = position.value
            val bytes = when (format) {
                GameFileFormat.PSQ -> GameFile.writePsq(pos.moves, pos.size)
                else -> GameFile.writeSav(pos.moves, pos.size)
            }
            _notice.value = runCatching { fileIo.write(uri, bytes) }.fold(
                onSuccess = { tr("기보를 저장했습니다", "Game saved", "棋谱已保存", "棋譜を保存しました") },
                onFailure = { e -> tr("저장 실패: ${e.message}", "Could not save: ${e.message}", "保存失败: ${e.message}", "保存できませんでした: ${e.message}") },
            )
        }
    }

    fun saveStamp(): String =
        java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())

    /** The board now as a [ShareCard], with the review it follows if there is one. */
    fun shareCard(): ShareCard = ShareCard.of(
        position = position.value,
        name = game.gameName.value,
        ruleName = ruleLabel(settings.value.rule),
        date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()),
        report = review.report.value,
    )

    fun saveName(format: GameFileFormat): String {
        return "rapfi_${position.value.moves.size}_${saveStamp()}.${format.extension}"
    }

    /** Balance search (`balance1` / `balance2`), played onto the board. */
    fun onBalance(two: Boolean, bias: Int) {
        if (balancing.value || !repository.state.value.isLive) return
        researchBusy()?.let {
            _notice.value = it
            return
        }
        if (analyzing.value) stopAnalysis()
        balancing.value = true
        val target = position.value
        viewModelScope.launch {
            val moves = runCatching { repository.balance(target, two, bias) }.getOrDefault(emptyList())
            balancing.value = false
            if (position.value != target) return@launch
            val legal = moves.filter { it.isInside(target.size) && it !in target.moves }
            if (legal.isEmpty()) {
                _notice.value = tr("균형점을 찾지 못했습니다", "No balancing move was found", "未找到平衡点", "均衡点が見つかりませんでした")
                return@launch
            }
            game.replaceLine(target.moves + legal)
            _notice.value = tr("균형점: ", "Balance: ", "平衡点:", "均衡点: ") + legal.joinToString(" ") { it.label(target.size) }
        }
    }

    // ---- game --------------------------------------------------------------

    fun onDismissPrompt() = game.dismissPrompt()

    /**
     * settings.txt line 3. The engine starts over on a new rule, so an analysis
     * stops, and what was read under the old one goes; the stones stay.
     */
    fun onRule(rule: Int) {
        if (rule == settings.value.engineRule) return
        researchBusy()?.let {
            _notice.value = it
            return
        }
        if (analyzing.value) stopAnalysis()
        records.value = emptyList()
        reading.value = null
        previewPv.value = null
        viewModelScope.launch { settingsRepository.set("rule", rule.toString()) }
    }

    fun onToggleForbidden() {
        val next = !settings.value.showForbidden
        viewModelScope.launch { settingsRepository.set("showForbidden", if (next) "1" else "0") }
    }

    fun onNotice(text: String) {
        _notice.value = text
    }

    fun onMultiPvChange(value: Int) {
        viewModelScope.launch {
            settingsRepository.set("multiPv", value.coerceIn(1, MULTI_PV_LIMIT).toString())
            if (analyzing.value) startAnalysis()
        }
    }

    fun onAnalysisSec(sec: Int) {
        analysisSecPref.set(sec.coerceAtLeast(0))
        if (analyzing.value) startAnalysis(defending.value)
    }

    fun onPlayBestOnStop(on: Boolean) = playBestPref.set(on)

    fun onPreviewPv(index: Int?) {
        previewPv.value = index
    }

    fun onSaveImage(uri: Uri, bytes: ByteArray) {
        viewModelScope.launch {
            _notice.value = runCatching { imageIo.write(uri, bytes) }.fold(
                onSuccess = { tr("이미지를 저장했습니다", "Image saved", "图片已保存", "画像を保存しました") },
                onFailure = { e -> tr("이미지 저장 실패: ${e.message}", "Could not save the image: ${e.message}", "图片保存失败: ${e.message}", "画像を保存できませんでした: ${e.message}") },
            )
        }
    }

    private fun startAnalysis(defend: Boolean = false) {
        // Only a search still running answers its cancellation with a move; one
        // that already settled would leave the count to swallow the next real reply.
        // Taking over from a running search: the board's database query was
        // deferred by it (setPosition sees `Thinking`), so it rides in the gap
        // between the two searches instead of waiting for this one to end.
        val handover = analyzing.value && searchLive
        if (handover) omitSettles++
        searchLive = true
        stopFallbackJob?.cancel()
        analyzeJob?.cancel()
        stopRequested = false
        analyzing.value = true
        defending.value = defend
        game.setAnalyzing(true)
        val target = position.value
        val ply = target.moves.size
        val limit = analysisSecPref.value * 1000L
        analyzeJob = viewModelScope.launch {
            val params = AnalyzeParams(
                settings.value.multiPv,
                defend,
                timeLimitMs = limit,
                beforeSearch = if (handover) BeforeSearch { database.refreshBetweenSearches() } else null,
            )
            repository.analyze(target, params)
                .collect { snap ->
                    reading.value = Read(target.moves, snap)
                    snap.blackWinRate()?.let {
                        recordValue(ply, it, snap.blackMate() ?: 0, snap.best?.head, gapOf(snap))
                    }
                }
        }
    }

    private fun recordValue(
        ply: Int,
        blackRate: Double,
        blackMate: Int,
        best: Move? = null,
        gap: Double? = null,
    ) {
        val rate = when {
            blackMate > 0 -> 1.0
            blackMate < 0 -> 0.0
            else -> blackRate.coerceIn(0.0, 1.0)
        }
        records.update { current ->
            val previous = current.getOrNull(ply) ?: PositionRecord()
            val next = PositionRecord(
                blackWinRate = rate,
                blackMate = blackMate,
                best = best ?: previous.best,
                gap = gap ?: previous.gap,
            )
            // Most lines of a search leave this ply's value as it was; copying
            // the whole history to store it again made the same list, slower.
            if (ply < current.size && current[ply] == next) return@update current
            val out = current.toMutableList()
            while (out.size <= ply) out.add(PositionRecord())
            out[ply] = next
            out
        }
    }

    private fun gapOf(snap: AnalysisSnapshot): Double? {
        val sorted = snap.pvs.sortedBy { it.index }
        val first = sorted.getOrNull(0)?.winRate ?: return null
        val second = sorted.getOrNull(1)?.winRate ?: return null
        return (first - second).coerceAtLeast(0.0)
    }

    private fun stopAnalysis() {
        searchLive = false
        stopFallbackJob?.cancel()
        stopFallbackJob = null
        analyzeJob?.cancel()
        analyzeJob = null
        analyzing.value = false
        defending.value = false
        game.setAnalyzing(false)
    }

    fun onRunScript(script: String) {
        viewModelScope.launch { runCatching { tools.run(script) } }
    }

    fun onStopResearch() {
        viewModelScope.launch {
            if (prove.progress.value.running) prove.cancel() else review.cancel()
        }
    }

    // ---- database actions (P7) ---------------------------------------------

    /** Long press on an empty point: the cell label. Everything else of the database is in the library's editor. */
    fun onCellLabel(cell: Move, label: String) = runDb { database.editCellLabel(cell, label) }

    fun onNoticeShown() {
        _notice.value = null
    }

    private fun runDb(block: suspend () -> DbOpResult) {
        viewModelScope.launch {
            when (val result = block()) {
                is DbOpResult.Refused -> _notice.value = result.reason
                DbOpResult.Sent -> Unit
            }
        }
    }

    /**
     * Board actions are locked while a review or a proof runs — main.c returns
     * early from the board click and from every navigation callback while
     * `reviewactive || proveactive` (main.c:2661, 4524).
     */
    private fun researchBusy(): String? = when {
        review.progress.value.running -> tr("게임 리뷰가 진행 중입니다. 먼저 중지하세요", "A game review is running. Stop it first", "正在进行对局复盘，请先停止", "棋譜レビューの実行中です。先に止めてください")
        prove.progress.value.running -> tr("국면 증명이 진행 중입니다. 먼저 중지하세요", "A proof is running. Stop it first", "正在进行局面证明，请先停止", "局面の証明を実行中です。先に止めてください")
        else -> null
    }

    private fun inGame(block: suspend () -> Unit) {
        researchBusy()?.let {
            _notice.value = it
            return
        }
        viewModelScope.launch { block() }
    }

    private companion object {
        const val MULTI_PV_LIMIT = 8
        const val STOP_REPLY_TIMEOUT_MS = 5_000L
    }
}
