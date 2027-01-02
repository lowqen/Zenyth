package dev.gomoku.zenyth.data.review

import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.AnalysisSnapshot
import dev.gomoku.zenyth.core.model.AppSettings
import dev.gomoku.zenyth.core.model.GameFile
import dev.gomoku.zenyth.core.model.EngineBusy
import dev.gomoku.zenyth.core.model.GameFileContent
import dev.gomoku.zenyth.core.model.GameFileFormat
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.MoveGrader
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.PositionRecord
import dev.gomoku.zenyth.core.model.PvSnapshot
import dev.gomoku.zenyth.core.model.QueueEntry
import dev.gomoku.zenyth.core.model.QueueProgress
import dev.gomoku.zenyth.core.model.QueueStatus
import dev.gomoku.zenyth.core.model.Referee
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.core.model.ReviewCheckpoint
import dev.gomoku.zenyth.core.model.ReviewData
import dev.gomoku.zenyth.core.model.ReviewProgress
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.domain.review.EngineLogLine
import dev.gomoku.zenyth.domain.engine.EngineCommand
import dev.gomoku.zenyth.domain.engine.EngineResponse
import dev.gomoku.zenyth.domain.engine.SearchAggregator
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.GameFileReader
import dev.gomoku.zenyth.domain.repository.GameRepository
import dev.gomoku.zenyth.domain.repository.ProveRepository
import dev.gomoku.zenyth.domain.repository.ReviewRepository
import dev.gomoku.zenyth.domain.repository.ReviewStart
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * The review pipeline, ported from main.c:6964-7260 (`game_review`,
 * `review_analyze_current`, `review_on_bestmove`, `review_finish`) and the
 * queue that drives it over many files (main.c:7263-7560).
 *
 * Each position is searched with `yxnbest 2`: PV0 gives the position value and
 * the engine's best move, and the spread to PV1 is the "only move" signal the
 * grader needs. The desktop's four arrays (`wrhistory`/`wrmate`/`wrvalid`,
 * `reviewbestmove`, `reviewgap`) become one [PositionRecord] per ply.
 *
 * Unlike the desktop this never walks the visible board: the review has its own
 * copy of the line and only pushes positions to the engine, so a review can run
 * while the user looks at something else. Tapping a row of the report is what
 * moves the board (`game_report_row`).
 */
@Singleton
class ReviewRepositoryImpl @Inject constructor(
    private val engine: EngineRepository,
    private val game: GameRepository,
    private val settingsRepository: SettingsRepository,
    private val files: GameFileReader,
    /**
     * A prove run owns the engine just as exclusively as a review does, and each
     * refuses to start while the other runs (main.c's `reviewactive` /
     * `proveactive` pair). Injected lazily because the prove repository takes
     * *this* one — the guard is the only thing that needs it.
     */
    private val prove: Provider<ProveRepository>,
    private val busy: EngineBusy,
    @IoDispatcher io: CoroutineDispatcher,
    private val store: ReviewStore = ReviewStore.NONE,
) : ReviewRepository {

    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _progress = MutableStateFlow(ReviewProgress())
    override val progress: StateFlow<ReviewProgress> = _progress.asStateFlow()

    private val _report = MutableStateFlow<GameReport?>(null)
    override val report: StateFlow<GameReport?> = _report.asStateFlow()

    private val _reports = MutableStateFlow<List<GameReport>>(emptyList())
    override val reports: StateFlow<List<GameReport>> = _reports.asStateFlow()

    private val _checkpoint = MutableStateFlow<ReviewCheckpoint?>(null)
    override val checkpoint: StateFlow<ReviewCheckpoint?> = _checkpoint.asStateFlow()

    private val _queueReports = MutableStateFlow<List<GameReport>>(emptyList())
    override val queueReports: StateFlow<List<GameReport>> = _queueReports.asStateFlow()

    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    override val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    override val log: StateFlow<List<String>> = _log.asStateFlow()

    private val settings: AppSettings get() = settingsRepository.settings.value

    // ---- run state (touched only under [lock]) ------------------------------

    private val lock = Mutex()
    private var line: List<Move> = emptyList()
    private var size: Int = Move.DEFAULT_SIZE
    private var records: MutableList<PositionRecord> = mutableListOf()
    private val engineLog = mutableListOf<String>()
    private var index = 0
    private var total = 0
    private var budget = ReviewBudget()
    private var title = ""
    private var searching = false

    /** `isneedomit`: best moves a `yxstop` will produce that must be ignored. */
    private var omit = 0

    private var aggregator: SearchAggregator? = null

    /** Last snapshot the aggregator produced for the position being searched. */
    private var latest: AnalysisSnapshot? = null
    private var watchdog: Job? = null

    // queue
    private var queueRunning = false
    private var queueIndex = 0
    private var queueOk = 0
    private var queueFailed = 0

    init {
        scope.launch { engine.responses.collect { onResponse(it) } }
        if (store !== ReviewStore.NONE) scope.launch { restore() }
    }

    /** Tests only; the app keeps the singleton for the process's lifetime. */
    fun shutdown() {
        scope.cancel()
    }

    /** What earlier runs of the app left; a review finished meanwhile stays on top. */
    private suspend fun restore() {
        settingsRepository.loaded.first { it }
        val saved = store.loadAll(preset())
        val unfinished = store.loadCheckpoint()
        lock.withLock {
            val known = _reports.value.map { it.id }.toHashSet()
            _reports.update { it + saved.filter { r -> r.id !in known } }
            _report.update { it ?: _reports.value.firstOrNull() }
            if (!_progress.value.running) _checkpoint.update { it ?: unfinished }
        }
    }

    // ---- starting -----------------------------------------------------------

    override suspend fun start(budget: ReviewBudget): ReviewStart = lock.withLock {
        val refusal = guard()
        if (refusal != null) return@withLock ReviewStart.Refused(refusal)
        val whole = game.position.value.moves + game.future.value
        if (whole.isEmpty()) return@withLock ReviewStart.Refused(tr("분석할 수가 없습니다", "Nothing to analyse", "没有可分析的着法", "解析する手がありません"))
        queueRunning = false
        beginRun(whole, game.position.value.size, budget.sanitized(), title = boardTitle(whole))
        ReviewStart.Started
    }

    override suspend fun startQueue(budget: ReviewBudget): ReviewStart = lock.withLock {
        val refusal = guard()
        if (refusal != null) return@withLock ReviewStart.Refused(refusal)
        if (_queue.value.isEmpty()) return@withLock ReviewStart.Refused(tr("큐가 비어 있습니다", "The queue is empty", "队列为空", "キューが空です"))
        queueRunning = true
        queueIndex = 0
        queueOk = 0
        queueFailed = 0
        _queueReports.value = emptyList()
        _queue.update { list -> list.map { it.copy(status = QueueStatus.PENDING, result = "") } }
        this.budget = budget.sanitized()
        if (!queueNext()) return@withLock ReviewStart.Refused(tr("읽을 수 있는 기보가 없습니다", "No readable game file", "没有可读取的棋谱", "読み取れる棋譜がありません"))
        ReviewStart.Started
    }

    /** The desktop's refusals (main.c:7189, 7195, 7440). */
    private fun guard(): String? = when {
        _progress.value.running -> tr("이미 리뷰가 진행 중입니다", "A review is already running", "已在进行复盘", "すでにレビューを実行中です")
        prove.get().progress.value.running -> tr("국면 증명이 진행 중입니다 — 먼저 중지하세요", "A proof is running — stop it first", "正在进行局面证明，请先停止", "局面の証明を実行中です — 先に止めてください")
        !engine.state.value.isLive -> tr("엔진에 연결되어 있지 않습니다", "Not connected to the engine", "未连接引擎", "エンジンに接続していません")
        game.state.value.thinking -> tr("엔진이 대국 수를 계산 중입니다 — 먼저 중지하세요", "The engine is working on a game move — stop it first", "引擎正在计算对局着法，请先停止", "エンジンが対局の手を計算中です — 先に止めてください")
        else -> null
    }

    private suspend fun beginRun(whole: List<Move>, boardSize: Int, budget: ReviewBudget, title: String) {
        line = whole
        size = boardSize
        total = whole.size
        val resumed = _checkpoint.value?.takeIf {
            it.continues(whole, boardSize, budget, settings.skipOpening, settings.engineRule)
        }
        index = resumed?.index ?: 0
        records = resumed?.records?.toMutableList() ?: MutableList(total + 1) { PositionRecord() }
        engineLog.clear()
        engineLog += resumed?.engineLog.orEmpty()
        this.budget = budget
        this.title = title
        omit = 0
        _progress.value = ReviewProgress(
            running = true, index = index, total = total, budget = budget,
            queue = queueProgress(), line = whole, size = boardSize,
        )
        // The engine is ours until finish(): a database save now would rewrite
        // the file out from under a search that is still adding to it.
        busy.acquire(EngineBusy.REVIEW)
        if (resumed != null) {
            note(tr("이어서 리뷰: ${index}/${total + 1} 국면부터", "Review resumed at position ${index}/${total + 1}", "继续复盘: 从第 ${index}/${total + 1} 个局面开始", "レビューの続き: ${index}/${total + 1} の局面から"))
        } else note(tr("게임 리뷰 시작: ${total + 1}개 국면, 수당 ${budget.label}", "Game review started: ${total + 1} positions, ${budget.label} per move", "对局复盘开始: ${total + 1} 个局面，每手 ${budget.label}", "棋譜レビュー開始: 局面 ${total + 1}個、一手あたり ${budget.label}"))
        sendBudget()
        analyzeCurrent()
    }

    private fun queueProgress(): QueueProgress? {
        if (!queueRunning) return null
        val entry = _queue.value.getOrNull(queueIndex) ?: return null
        return QueueProgress(queueIndex + 1, _queue.value.size, entry.name)
    }

    private fun boardTitle(whole: List<Move>): String {
        val head = whole.take(3).joinToString("-") { MoveGrader.coord(it, size) }
        return if (head.isEmpty()) "game" else head
    }

    /** `review_send_budget` (main.c:7073). */
    private suspend fun sendBudget() {
        val info = mutableListOf<Pair<String, String>>()
        if (budget.byDepth) {
            info += "timeout_turn" to UNLIMITED_TURN_MS.toString()
        } else {
            info += "timeout_turn" to (budget.seconds * 1000).toString()
        }
        info += "timeout_match" to UNLIMITED_MATCH_MS.toString()
        info += "max_node" to "-1"
        info += "max_depth" to (if (budget.byDepth) budget.depth else size * size).toString()
        info.forEach { (key, value) -> engine.send(EngineCommand.Info(key, value)) }
    }

    /** `set_level(levelchoice)` — put the user's limits back (main.c:7027). */
    private suspend fun restoreLevel() {
        val params = settings.toEngineParams()
        params.levelPairs().forEach { (key, value) ->
            runCatching { engine.send(EngineCommand.Info(key, value)) }
        }
    }

    // ---- the loop -----------------------------------------------------------

    /** `review_analyze_current` (main.c:7098). */
    private suspend fun analyzeCurrent() {
        val skipOpening = settings.skipOpening
        while (index <= total) {
            if (skipOpening && index < MoveGrader.SKIP_OPENING_N) {
                index++          // opening positions are not searched at all
                continue
            }
            val prefix = line.take(index)
            val decided = Referee.result(prefix, size, settings.allowsOverlineWin) != null
            if (!decided) break
            // The game is over here: the last mover won, no search needed.
            records[index] = PositionRecord(
                blackWinRate = if (index % 2 == 1) 1.0 else 0.0,
                blackMate = 0,
            )
            engineLog += EngineLogLine.decided(index)
            index++
        }
        if (index > total) {
            finish(cancelled = false)
            return
        }
        // A new position: last position's reading no longer applies.
        _progress.update { it.copy(index = index, best = null, winRatePct = null, mate = 0, depth = 0) }
        val position = Position(size = size, moves = line.take(index))
        aggregator = SearchAggregator(position.sideToMove)
        latest = null
        searching = true
        engine.send(EngineCommand.InfoTimeLeft(UNLIMITED_MATCH_MS))
        engine.send(EngineCommand.Start(size))
        engine.send(EngineCommand.YxBoard(position.placements()))
        engine.send(EngineCommand.YxNbest(REVIEW_PV))
        armWatchdog()
    }

    /** `review_watchdog_fire`: a stalled engine gets the position again. */
    private fun armWatchdog() {
        watchdog?.cancel()
        val seconds = budget.watchdogSeconds
        watchdog = scope.launch {
            delay(seconds * 1000L)
            lock.withLock {
                if (!_progress.value.running || !searching) return@withLock
                note(tr("리뷰: 엔진 응답이 없어 ${index}번 국면을 다시 보냅니다", "Review: no reply from the engine, resending position ${index}", "复盘: 引擎无响应，重新发送第 ${index} 个局面", "レビュー: エンジンの応答がないため ${index}番目の局面を送り直します"))
                omit++
                runCatching { engine.send(EngineCommand.YxStop) }
                searching = false
                analyzeCurrent()
            }
        }
    }

    private suspend fun onResponse(response: EngineResponse) {
        if (!_progress.value.running) return
        lock.withLock {
            if (!searching) return@withLock
            aggregator?.consume(response)?.let { snap ->
                latest = snap
                publishReading(snap)
            }
            if (response is EngineResponse.BestMove) onBestMove(response.moves.firstOrNull())
        }
    }

    /**
     * The live reading of the position being searched, for the board and the
     * bar. Equal readings are dropped by the flow, so a stream of lines that
     * change nothing shown costs nothing downstream.
     */
    private fun publishReading(snap: AnalysisSnapshot) {
        val best = snap.best?.head ?: snap.realtimeBest
        _progress.update {
            it.copy(
                best = best,
                winRatePct = snap.stats.winRatePct,
                mate = snap.stats.mate ?: 0,
                depth = snap.stats.depth,
            )
        }
    }

    /** `review_on_bestmove` (main.c:7167). */
    private suspend fun onBestMove(move: Move?) {
        if (omit > 0) {
            omit--
            return
        }
        watchdog?.cancel()
        watchdog = null
        searching = false
        val pvs = latest?.pvs.orEmpty()
        val stm = if (index % 2 == 0) StoneColor.BLACK else StoneColor.WHITE
        // The desktop's eval bar clamps a mate to 1.0 / 0.0 before it lands in
        // `wrhistory` (`evalbar_update_from_engine`, main.c:1766).
        val best = pvs.firstOrNull { it.index == 0 } ?: pvs.firstOrNull()
        val mate = best?.mate ?: 0
        val blackMate = if (stm == StoneColor.BLACK) mate else -mate
        val rate = best?.winRate
        val blackRate = when {
            blackMate > 0 -> 1.0
            blackMate < 0 -> 0.0
            rate == null -> null
            stm == StoneColor.BLACK -> rate
            else -> 1.0 - rate
        }
        // Both PVs seen: keep the best-vs-second spread, mover's view, mates
        // clamped exactly as `review_on_pvdone` does.
        val gap = if (pvs.size >= 2) {
            val a = pvWinRate(pvs[0])
            val b = pvWinRate(pvs[1])
            if (a == null || b == null) null else (a - b).coerceAtLeast(0.0)
        } else {
            null
        }
        records[index] = records[index].copy(
            blackWinRate = blackRate,
            blackMate = blackMate,
            best = move,
            gap = gap,
        )
        engineLog += EngineLogLine.of(index, latest, records[index], size)
        index++
        _progress.update { it.copy(index = index) }
        if (index <= total) saveCheckpoint()
        if (index <= total) analyzeCurrent() else finish(cancelled = false)
    }

    private suspend fun saveCheckpoint() {
        val at = ReviewCheckpoint(
            title = title, size = size, moves = line, records = records.toList(), index = index,
            budget = budget, skipOpening = settings.skipOpening, rule = settings.engineRule,
            engineLog = engineLog.toList(),
        )
        _checkpoint.value = at
        // A full disk costs the resume after a restart, not the review.
        runCatching { store.saveCheckpoint(at) }
    }

    override suspend fun discardCheckpoint() = lock.withLock {
        if (_progress.value.running) return@withLock
        forgetCheckpoint()
    }

    private suspend fun forgetCheckpoint() {
        _checkpoint.value = null
        runCatching { store.saveCheckpoint(null) }
    }

    private fun pvWinRate(pv: PvSnapshot): Double? = when {
        (pv.mate ?: 0) > 0 -> 1.0
        (pv.mate ?: 0) < 0 -> 0.0
        else -> pv.winRate
    }

    /** `review_finish` (main.c:7019). */
    private suspend fun finish(cancelled: Boolean) {
        watchdog?.cancel()
        watchdog = null
        if (cancelled && searching) {
            omit++
            runCatching { engine.send(EngineCommand.YxStop) }
        }
        searching = false
        aggregator = null
        _progress.value = ReviewProgress(budget = budget)
        busy.release(EngineBusy.REVIEW)
        runCatching { restoreLevel() }

        if (cancelled) {
            note(tr("게임 리뷰 취소 (${index}/${total + 1})", "Game review cancelled (${index}/${total + 1})", "对局复盘已取消 (${index}/${total + 1})", "棋譜レビューをキャンセル (${index}/${total + 1})"))
        } else {
            val report = buildReport()
            _report.value = report
            _reports.update { listOf(report) + it }
            runCatching { store.save(report) }.onFailure {
                note(tr("리뷰를 저장하지 못했습니다 — 앱을 닫으면 사라집니다", "The review could not be saved — it goes when the app closes", "无法保存复盘，关闭应用后会消失", "レビューを保存できませんでした — アプリを閉じると消えます"))
            }
            forgetCheckpoint()
            note(tr("게임 리뷰 완료: ${total + 1}개 국면", "Game review done: ${total + 1} positions", "对局复盘完成: ${total + 1} 个局面", "棋譜レビュー完了: 局面 ${total + 1}個"))
            if (queueRunning) {
                _queueReports.update { it + report }
                markQueue(
                    QueueStatus.DONE,
                    tr("완료 — 정확도 흑 ${percent(report.tally.blackAccuracy)} / ", "Done — accuracy Black ${percent(report.tally.blackAccuracy)} / ", "完成，准确度 黑 ${percent(report.tally.blackAccuracy)} /", "完了 — 正確度 黒 ${percent(report.tally.blackAccuracy)} / ") +
                        tr("백 ${percent(report.tally.whiteAccuracy)}, ${report.moveCount}수", "White ${percent(report.tally.whiteAccuracy)}, ${report.moveCount} moves", "白 ${percent(report.tally.whiteAccuracy)}，${report.moveCount} 手", "白 ${percent(report.tally.whiteAccuracy)}、${report.moveCount}手"),
                )
                queueOk++
            }
        }
        if (queueRunning) {
            if (cancelled) {
                finishQueue(cancelled = true)
            } else {
                queueIndex++
                if (!queueNext()) finishQueue(cancelled = false)
            }
        }
    }

    private fun buildReport(): GameReport = GameReport.of(
        title = title,
        data = ReviewData(moves = line, size = size, records = records.toList()),
        budget = budget,
        preset = preset(),
        skipOpening = settings.skipOpening,
        createdAt = System.currentTimeMillis(),
        ruleName = GameReport.ruleNameOf(settings),
        id = UUID.randomUUID().toString(),
        engineLog = engineLog.toList(),
    )

    private fun preset() = GradingPreset.of(settings.mqPreset)

    override suspend fun cancel() = lock.withLock {
        if (!_progress.value.running) return@withLock
        finish(cancelled = true)
    }

    // ---- queue --------------------------------------------------------------

    override fun enqueue(entries: List<QueueEntry>) {
        if (_progress.value.running) return
        _queue.update { current ->
            val known = current.map { it.uri }.toHashSet()
            current + entries.filter { it.uri !in known }
        }
    }

    override fun removeQueued(uri: String) {
        if (_progress.value.running) return
        _queue.update { list -> list.filterNot { it.uri == uri } }
    }

    override fun clearQueue() {
        if (_progress.value.running) return
        _queue.value = emptyList()
        _queueReports.value = emptyList()
    }

    /** `queue_next` (main.c:7482): skip what cannot be read or has no moves. */
    private suspend fun queueNext(): Boolean {
        while (queueIndex < _queue.value.size) {
            val entry = _queue.value[queueIndex]
            val format = GameFileFormat.of(entry.name)
            val bytes = if (format == null) null else runCatching { files.read(entry.uri) }.getOrNull()
            val moves = if (bytes == null || format == null) {
                null
            } else {
                GameFile.parse(bytes, format, settings.boardSize)
            }
            if (moves.isNullOrEmpty()) {
                note(tr("큐: ${entry.name} 을(를) 읽을 수 없어 건너뜁니다", "Queue: ${entry.name} cannot be read, skipping", "队列: 无法读取 ${entry.name}，已跳过", "キュー: ${entry.name} を読み取れないため飛ばします"))
                markQueue(QueueStatus.FAILED, if (moves == null) tr("실패: 파일을 읽을 수 없음", "Failed: the file could not be read", "失败: 无法读取文件", "失敗: ファイルを読み取れません") else tr("실패: 수가 없음", "Failed: no moves", "失败: 没有着法", "失敗: 手がありません"))
                queueFailed++
                queueIndex++
                continue
            }
            markQueue(QueueStatus.RUNNING, "")
            game.replaceLine(moves)
            note(tr("큐 ${queueIndex + 1}/${_queue.value.size}: ${entry.name}", "Queue ${queueIndex + 1}/${_queue.value.size}: ${entry.name}", "队列 ${queueIndex + 1}/${_queue.value.size}: ${entry.name}", "キュー ${queueIndex + 1}/${_queue.value.size}: ${entry.name}"))
            beginRun(moves, settings.boardSize, budget, GameFile.baseName(entry.name))
            return true
        }
        return false
    }

    private fun markQueue(status: QueueStatus, result: String) {
        _queue.update { list ->
            list.mapIndexed { i, entry ->
                if (i == queueIndex) entry.copy(status = status, result = result) else entry
            }
        }
    }

    private fun finishQueue(cancelled: Boolean) {
        queueRunning = false
        note(
            tr("분석 큐 ${if (cancelled) "취소" else "완료"}: ", "Analysis queue ${if (cancelled) "cancelled" else "done"}: ", "分析队列${if (cancelled) "已取消" else "完成"}:", "解析キュー${if (cancelled) "をキャンセル" else "が完了"}: ") +
                tr("리뷰 $queueOk, 실패 $queueFailed / 총 ${_queue.value.size}", "$queueOk reviewed, $queueFailed failed / ${_queue.value.size} in all", "复盘 $queueOk，失败 $queueFailed / 共 ${_queue.value.size}", "レビュー ${queueOk}、失敗 ${queueFailed} / 全 ${_queue.value.size}"),
        )
    }

    // ---- misc ---------------------------------------------------------------

    override suspend fun loadGame(content: GameFileContent) {
        game.newGame(resetClock = true)
        game.replaceLine(content.moves)
        title = content.name
        note(tr("기보 불러오기: ${content.name} (${content.moves.size}수)", "Game loaded: ${content.name} (${content.moves.size} moves)", "已载入棋谱: ${content.name} (${content.moves.size} 手)", "棋譜を読み込みました: ${content.name} (${content.moves.size}手)"))
    }

    override fun setPreset(preset: GradingPreset) {
        _report.update { it?.regraded(preset) }
        _queueReports.update { list -> list.map { it.regraded(preset) } }
    }

    // The list keeps the grades it was built with and only shows accuracies,
    // which no preset changes; a review is graded afresh when it is opened.
    override fun selectReport(id: String) {
        _reports.value.firstOrNull { it.id == id }?.let { _report.value = it.regraded(preset()) }
    }

    override suspend fun deleteReport(id: String) {
        _reports.update { list -> list.filterNot { it.id == id } }
        _report.update { it?.takeIf { r -> r.id != id } }
        runCatching { store.delete(id) }
    }

    override fun clearReport() {
        _report.value = null
    }

    private fun percent(value: Double?) = if (value == null) "0.0%" else "%.1f%%".format(value)

    private fun note(text: String) {
        _log.update { (it + text).takeLast(LOG_LIMIT) }
    }

    private companion object {
        /** `yxnbest 2` — the second PV is what the "only move" grades need. */
        const val REVIEW_PV = 2
        const val UNLIMITED_TURN_MS = 1_000_000_000L
        const val UNLIMITED_MATCH_MS = 2_000_000_000L
        const val LOG_LIMIT = 60
    }
}
