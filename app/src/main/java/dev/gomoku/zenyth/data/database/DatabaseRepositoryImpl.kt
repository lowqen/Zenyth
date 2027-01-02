package dev.gomoku.zenyth.data.database

import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.DbDeleteScope
import dev.gomoku.zenyth.core.model.DbFileState
import dev.gomoku.zenyth.core.model.DbOpResult
import dev.gomoku.zenyth.core.model.DbState
import dev.gomoku.zenyth.core.model.EngineBusy
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.domain.engine.DatabaseAggregator
import dev.gomoku.zenyth.domain.engine.DbCheck
import dev.gomoku.zenyth.domain.engine.DbClearBestMove
import dev.gomoku.zenyth.domain.engine.DbCompact
import dev.gomoku.zenyth.domain.engine.DbDeleteAll
import dev.gomoku.zenyth.domain.engine.DbDeleteOne
import dev.gomoku.zenyth.domain.engine.DbEditComment
import dev.gomoku.zenyth.domain.engine.DbEditLabel
import dev.gomoku.zenyth.domain.engine.DbEditRecord
import dev.gomoku.zenyth.domain.engine.DbFix
import dev.gomoku.zenyth.domain.engine.DbLibExport
import dev.gomoku.zenyth.domain.engine.DbLibImport
import dev.gomoku.zenyth.domain.engine.DbMerge
import dev.gomoku.zenyth.domain.engine.DbQueryAll
import dev.gomoku.zenyth.domain.engine.DbQueryOne
import dev.gomoku.zenyth.domain.engine.DbQueryPairing
import dev.gomoku.zenyth.domain.engine.DbQueryText
import dev.gomoku.zenyth.domain.engine.DbSave
import dev.gomoku.zenyth.domain.engine.DbSetBestMove
import dev.gomoku.zenyth.domain.engine.DbSetFile
import dev.gomoku.zenyth.domain.engine.DbSplit
import dev.gomoku.zenyth.domain.engine.DbTextExport
import dev.gomoku.zenyth.domain.engine.DbTextExportAll
import dev.gomoku.zenyth.domain.engine.DbTextImport
import dev.gomoku.zenyth.domain.engine.DbToPos
import dev.gomoku.zenyth.domain.engine.EngineCommand
import dev.gomoku.zenyth.domain.engine.EngineResponse
import dev.gomoku.zenyth.domain.repository.DatabaseRepository
import dev.gomoku.zenyth.domain.repository.DbPreferences
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * P7 — the whole yixindb surface of the desktop, over the engine socket.
 *
 * Ported behaviours that are easy to get wrong:
 *  - **query pairing**: over the VPN a reply for an older position can land
 *    after the user moved on. The desktop counts queries and DONEs
 *    (`dbqueryseq`/`dbdoneseq`, main.c:1613 + 13550) and lets only the reply of
 *    the newest query drive the position value; the same clamp is here, because
 *    a stale reply flips the mate parity;
 *  - **auto-save while idle**: the timer fires only with the database on,
 *    writable and the engine not searching (main.c `db_autosave_tick`), so a
 *    save never interrupts a search. The on-device engine is the exception: it
 *    carries DB1 · DB4 and saves beside a search without stopping it;
 *  - **read-only**: every write path is refused client-side too, not just by
 *    the engine, so the UI can explain why nothing happened;
 *  - **destructive ops locked**: bulk deletes and split need «고급 사용자 모드»
 *    (plan §7 decision 1; since L5-5 the mode, not a switch of their own). The
 *    engine has no undo and the file is shared with the PC.
 */
@Singleton
class DatabaseRepositoryImpl @Inject constructor(
    private val engine: EngineRepository,
    private val settings: SettingsRepository,
    private val prefs: DbPreferences,
    private val busy: EngineBusy,
    @IoDispatcher private val io: CoroutineDispatcher,
) : DatabaseRepository {

    /** Named to keep `scope` free for the delete-scope parameter below. */
    private val repoScope = CoroutineScope(SupervisorJob() + io)
    private val aggregator = DatabaseAggregator()

    private val _state = MutableStateFlow(DbState())
    override val state: StateFlow<DbState> = _state.asStateFlow()

    private val _position = MutableStateFlow(Position())
    override val position: StateFlow<Position> = _position.asStateFlow()

    /** Desktop `dbqueryseq` / `dbdoneseq`. Guarded by the single collector. */
    private val pairing = DbQueryPairing()

    /**
     * Whether the engine finished reading the database file.
     *
     * NONE is not "we cannot tell" — the server's config has
     * `enable_by_default = false`, so an engine that has not reported a load
     * holds no database at all and reads the file only once
     * `INFO usedatabase 1` arrives. Saving from either NONE or LOADING would
     * write far less than the file already contains.
     */
    private enum class LoadState { NONE, LOADING, LOADED }

    @Volatile
    private var loadState = LoadState.NONE
        set(value) {
            field = value
            publishFileState()
        }

    /**
     * A save the engine has begun and not finished. It rewrites the whole file,
     * so two overlapping saves interleave into one truncated result — which is
     * what a 5-minute timer did to a database that takes longer than that to
     * write. Null when nothing is in flight; otherwise when it started.
     */
    @Volatile
    private var savingSince: Long? = null
        set(value) {
            field = value
            publishFileState()
        }

    private val _fileState = MutableStateFlow(DbFileState())
    override val fileState: StateFlow<DbFileState> = _fileState.asStateFlow()

    private fun publishFileState() {
        // Runs from the two setters above; both fields are read as they now stand.
        _fileState.value = DbFileState(
            loaded = loadState == LoadState.LOADED,
            saving = savingSince != null,
            loading = loadState == LoadState.LOADING,
        )
    }

    init {
        repoScope.launch {
            engine.responses.collect { response -> onResponse(response) }
        }
        // The two database flags live in the desktop settings file; the engine
        // side of them (`info usedatabase` / `database_readonly`) is already
        // pushed by EngineParams, so here we only mirror them into the state.
        repoScope.launch {
            settings.settings
                .map { it.useDatabase to it.databaseReadonly }
                .distinctUntilChanged()
                .collect { (enabled, readOnly) ->
                    val wasEnabled = _state.value.enabled
                    _state.update { it.copy(enabled = enabled, readOnly = readOnly) }
                    if (enabled && !wasEnabled) refresh()
                    if (!enabled) {
                        aggregator.clearCells()
                        _state.update { it.copy(snapshot = aggregator.snapshot(), value = null) }
                    }
                }
        }
        repoScope.launch {
            prefs.destructiveUnlocked.collect { unlocked ->
                _state.update { it.copy(destructiveUnlocked = unlocked) }
            }
        }
        // The desktop queries the database as soon as the engine is up
        // (load_setting -> use_database -> show_database). Without this the first
        // board the user sees after connecting would have no values on it.
        //
        // The same edge covers the end of every search: the engine goes back to
        // Ready when it reports the move it settled on, and the desktop's own
        // handler re-reads the database at that exact point (main.c:13961).
        repoScope.launch {
            engine.state
                .map { it == ConnectionState.Ready }
                .distinctUntilChanged()
                .collect { ready -> if (ready) refresh() }
        }
        // A new engine process holds nothing this one told us about: the proxy
        // spawns one Rapfi per connection, so a `LOADED` remembered across a
        // drop would let a save go out against a database that was never read.
        repoScope.launch {
            engine.state.collect { state ->
                if (state is ConnectionState.Disconnected || state is ConnectionState.Error) {
                    loadState = LoadState.NONE
                    savingSince = null
                }
            }
        }
        repoScope.launch { autoSaveLoop() }
    }

    // ---- incoming ----------------------------------------------------------

    private fun onResponse(response: EngineResponse) {
        val snapshot = aggregator.consume(response)
        if (response is EngineResponse.DbDone) pairing.onDone()
        if (snapshot != null) {
            val paired = pairing.paired
            _state.update { current ->
                current.copy(
                    snapshot = snapshot,
                    // Only the newest query's result may set the position value.
                    value = if (paired) {
                        snapshot.positionValue(
                            blackToMove = _position.value.sideToMove == StoneColor.BLACK,
                            playablePoints = _position.value.emptyPoints,
                        )
                    } else {
                        current.value
                    },
                    progress = aggregator.fileProgress,
                )
            }
        }
        when (response) {
            is EngineResponse.DbOne -> log(
                aggregator.snapshot().entry?.summary() ?: tr("DB 레코드 없음", "No database record", "无数据库记录", "DB の記録なし"),
            )
            is EngineResponse.DbFileEvent -> log(
                when {
                    response.started && response.saving -> tr("저장 중: ${response.file}", "Saving: ${response.file}", "正在保存: ${response.file}", "保存中: ${response.file}")
                    response.started -> tr("불러오는 중: ${response.file}", "Loading: ${response.file}", "正在载入: ${response.file}", "読み込み中: ${response.file}")
                    response.saving -> tr("저장 완료", "Saved", "保存完成", "保存しました")
                    else -> tr("불러오기 완료", "Loaded", "载入完成", "読み込みました")
                },
            ).also {
                // The engine's own account of what it is doing to the file, which
                // is the only thing that makes a save safe to send: it says when
                // the database became complete in memory, and when a write it
                // began has finished.
                if (response.saving) {
                    if (response.started) {
                        savingSince = System.currentTimeMillis()
                    } else {
                        savingSince?.let {
                            log(
                                tr(
                                    "저장 완료 (${(System.currentTimeMillis() - it) / 1000}초)",
                                    "Saved in ${(System.currentTimeMillis() - it) / 1000}s",
                                    "保存完成 (${(System.currentTimeMillis() - it) / 1000} 秒)",
                                    "保存しました (${(System.currentTimeMillis() - it) / 1000}秒)",
                                ),
                            )
                        }
                        savingSince = null
                        _state.update { it.copy(lastSaveAt = System.currentTimeMillis()) }
                    }
                } else {
                    loadState = if (response.started) LoadState.LOADING else LoadState.LOADED
                }
            }
            is EngineResponse.Message -> if (looksLikeDbMessage(response.text)) log(response.text)
            is EngineResponse.Error -> if (looksLikeDbMessage(response.text)) {
                // «Failed to create …»: no DONE follows a load that failed.
                if (loadState == LoadState.LOADING) loadState = LoadState.NONE
                log(tr("오류: ${response.text}", "Error: ${response.text}", "错误: ${response.text}", "エラー: ${response.text}"))
            }
            else -> Unit
        }
    }

    /**
     * The engine reports database work as plain `MESSAGE` text ("Saved database
     * file using 0 ms", "Deleted 12 records", …). There is no marker to key on,
     * so the log filters on the vocabulary those messages use.
     */
    private fun looksLikeDbMessage(text: String): Boolean {
        val lower = text.lowercase()
        return DB_MESSAGE_KEYWORDS.any { it in lower }
    }

    private fun log(line: String) {
        _state.update { current ->
            val out = current.log + line
            current.copy(log = if (out.size > LOG_LIMIT) out.takeLast(LOG_LIMIT) else out)
        }
    }

    override fun clearLog() = _state.update { it.copy(log = emptyList()) }

    // ---- queries -----------------------------------------------------------

    override suspend fun setPosition(position: Position) {
        val changed = _position.value != position
        _position.value = position
        if (changed) {
            // A new position invalidates the previous cell set immediately; the
            // engine also sends REFRESH, but only once its reply arrives.
            aggregator.clearCells()
            _state.update { it.copy(snapshot = aggregator.snapshot(), value = null) }
            refresh()
        }
    }

    /**
     * `show_database()` — ask for every cell value and text of this position.
     *
     * The desktop only ever calls it with the engine idle: each caller stops a
     * running search first (`stop_search_for_board_edit`), and the reply handler
     * calls it once the search has ended. A query sent into a running search is
     * not lost, but Rapfi answers it only when the search finishes, so the values
     * would arrive minutes late and out of order with the board they belong to.
     * Deferring here keeps that rule without every caller having to know it: the
     * Ready edge above re-runs the query the moment the engine is listening.
     */
    override suspend fun refresh() {
        if (!canQuery()) return
        if (engine.state.value == ConnectionState.Thinking) return
        pairing.onQuery(System.currentTimeMillis())
        send(DbQueryAll(_position.value.moves))
    }

    override suspend fun refreshBetweenSearches() {
        if (!canQuery()) return
        pairing.onQuery(System.currentTimeMillis())
        send(DbQueryAll(_position.value.moves))
    }

    override suspend fun queryValue(): DbOpResult = guarded(write = false) {
        send(DbQueryOne(_position.value.moves))
    }

    override suspend fun queryComment(): DbOpResult = guarded(write = false) {
        send(DbQueryText(_position.value.moves))
    }

    // ---- edits -------------------------------------------------------------

    override suspend fun editComment(comment: String): DbOpResult = guarded(write = true) {
        send(DbEditComment(comment, _position.value.moves))
        // The desktop re-reads the comment right after writing it (main.c:10939).
        send(DbQueryText(_position.value.moves))
        log(tr("주석 저장", "Note saved", "注释已保存", "コメントを保存"))
    }

    override suspend fun editCellLabel(cell: Move, label: String): DbOpResult =
        guarded(write = true) {
            send(DbEditLabel(cell, label, _position.value.moves))
            log(
                if (label.isBlank()) tr("${cell.label(_position.value.size)} 라벨 삭제", "${cell.label(_position.value.size)} label cleared", "已删除 ${cell.label(_position.value.size)} 的标签", "${cell.label(_position.value.size)} の文字を削除")
                else tr("${cell.label(_position.value.size)} 라벨 = $label", "${cell.label(_position.value.size)} label = $label", "${cell.label(_position.value.size)} 标签 = $label", "${cell.label(_position.value.size)} の文字 = ${label}"),
            )
            refresh()
        }

    override suspend fun editTag(tag: Char?): DbOpResult = guarded(write = true) {
        send(DbEditRecord.tag(tag, _position.value.moves))
        log(if (tag == null) tr("태그 삭제", "Tag cleared", "已清除标记", "タグを削除") else tr("태그 = $tag", "Tag = $tag", "标记 = $tag", "タグ = ${tag}"))
        refresh()
    }

    override suspend fun editValue(value: Int): DbOpResult = guarded(write = true) {
        send(DbEditRecord.value(value, _position.value.moves))
        log(tr("값 = $value", "Value = $value", "估值 = $value", "値 = ${value}"))
        refresh()
    }

    override suspend fun editDepth(depth: Int): DbOpResult = guarded(write = true) {
        send(DbEditRecord.depth(depth, _position.value.moves))
        log(tr("깊이 = $depth", "Depth = $depth", "深度 = $depth", "深さ = ${depth}"))
        refresh()
    }

    override suspend fun setBestMove(): DbOpResult = guarded(write = true) {
        send(DbSetBestMove(_position.value.moves))
        log(tr("최선수로 표시", "Marked as the best move", "已标记为最佳着法", "最善手に設定"))
        refresh()
    }

    override suspend fun clearBestMove(): DbOpResult = guarded(write = true) {
        send(DbClearBestMove(_position.value.moves))
        log(tr("최선수 표시 해제", "Best-move mark cleared", "已取消最佳着法标记", "最善手の設定を解除"))
        refresh()
    }

    // ---- deletes -----------------------------------------------------------

    override suspend fun deleteOne(): DbOpResult = guarded(write = true) {
        send(DbDeleteOne(_position.value.moves))
        log(tr("이 국면 기록 삭제", "This position's record deleted", "已删除此局面的记录", "この局面の記録を削除"))
        refresh()
    }

    override suspend fun deleteAll(scope: DbDeleteScope): DbOpResult =
        guarded(write = true, destructive = true) {
            send(DbDeleteAll(scope, _position.value.moves))
            log(tr("일괄 삭제: ${scope.title()}", "Bulk delete: ${scope.title()}", "批量删除: ${scope.title()}", "一括削除: ${scope.title()}"))
            refresh()
        }

    // ---- files -------------------------------------------------------------

    /**
     * `yxsavedatabase`. Not an append — the engine writes its whole in-memory
     * database over the file, so every condition that makes that unsafe is
     * checked here rather than at the call sites. A caller that forgets one
     * destroys data, which is how the auto-save timer came to be the only path
     * that knew searching mattered.
     *
     * A save goes out only when: the database is in use, the user has not asked
     * for read-only (both in [guarded]), the engine finished reading the file,
     * it is not searching — unless it is the on-device engine, which saves
     * beside a search ([EngineRepository.savesDuringSearch]) — and no earlier
     * save is still running.
     */
    override suspend fun save(): DbOpResult = save(attachIfMissing = true)

    override suspend fun saveIfLoaded(): DbOpResult = save(attachIfMissing = false)

    /** Same gates as the timer's save; only the command differs (L5-4). */
    override suspend fun compact(): DbOpResult = save(attachIfMissing = false, command = DbCompact)

    /**
     * @param attachIfMissing whether a missing database may be attached from
     *   here. True when a person asked for the save; **false for the timer** —
     *   an attach reloads the whole file into the engine, and a timer that did
     *   that every interval would be the RAM disaster of session 48 on a loop.
     */
    private suspend fun save(attachIfMissing: Boolean, command: EngineCommand = DbSave): DbOpResult {
        // Connected, database on, not read-only — asked first because they are
        // the answers the user can act on, and because attaching a database the
        // user turned off would be answering a question nobody asked.
        guarded(write = true) { }.let { if (it is DbOpResult.Refused) return it }
        when (loadState) {
            LoadState.NONE -> {
                // Nothing worth writing yet. If a person asked, attach the
                // database and let the next save go out once the engine reports
                // it read; `0` first because the attach guard passes that
                // through and re-arms the `1` (P11).
                if (!attachIfMissing) return DbOpResult.Refused("")
                send(EngineCommand.Info("usedatabase", "0"))
                send(EngineCommand.Info("usedatabase", "1"))
                return DbOpResult.Refused(
                    tr(
                        "아직 데이터베이스를 불러오지 않았습니다 — 지금 불러오는 중이니 잠시 뒤 다시 저장하세요",
                        "No database is loaded yet — loading it now, save again in a moment",
                        "尚未载入数据库，正在载入，请稍后再保存",
                        "データベースがまだ読み込まれていません — 読み込み中です。少し待ってからもう一度保存してください",
                    ),
                )
            }
            LoadState.LOADING -> return DbOpResult.Refused(
                tr(
                    "불러오기가 끝나지 않았습니다 — 지금 저장하면 파일이 읽다 만 사본으로 덮입니다",
                    "The load never finished — saving now would replace the file with a partial copy",
                    "载入尚未完成，现在保存会用不完整的副本覆盖文件",
                    "読み込みが終わっていません — 今保存すると、読みかけの内容でファイルが上書きされます",
                ),
            )
            LoadState.LOADED -> Unit
        }
        // The on-device engine saves beside a running search (DB1 · DB4); only an
        // upstream engine — the server — still has to be left alone until it ends.
        if (engineBusy() && !engine.savesDuringSearch) {
            return DbOpResult.Refused(
                tr(
                    "엔진이 탐색 중입니다 — 끝난 뒤에 저장합니다",
                    "The engine is still searching — the save waits for it",
                    "引擎正在搜索，搜索结束后再保存",
                    "エンジンが探索中です — 終わってから保存します",
                ),
            )
        }
        savingSince?.let { since ->
            val elapsed = System.currentTimeMillis() - since
            if (elapsed < SAVE_MAX_MS) {
                return DbOpResult.Refused(
                    tr(
                        "이전 저장이 ${elapsed / 1000}초째 진행 중입니다 — 겹쳐 쓰면 파일이 잘립니다",
                        "The previous save has run for ${elapsed / 1000}s — overlapping writes truncate the file",
                        "上一次保存已进行 ${elapsed / 1000} 秒，重叠写入会截断文件",
                        "前の保存が ${elapsed / 1000}秒続いています — 重ねて書くとファイルが壊れます",
                    ),
                )
            }
            // Past any plausible duration the DONE is not coming (a dropped
            // socket, an engine that died mid-write). Let this one through
            // rather than never saving again.
            savingSince = null
        }
        return guarded(write = true) {
            send(command)
            log(
                if (command == DbCompact) tr("접어 저장 요청", "Compact save requested", "已请求合并保存", "まとめ保存を依頼")
                else tr("저장 요청", "Save requested", "已请求保存", "保存を依頼"),
            )
        }
    }

    override suspend fun openFile(path: String): DbOpResult = guarded(write = true) {
        send(DbSetFile(path))
        log(tr("DB 파일 지정: $path", "Database file: $path", "数据库文件: $path", "DB ファイルを指定: ${path}"))
        refresh()
    }

    override suspend fun merge(path: String): DbOpResult = guarded(write = true) {
        send(DbMerge(path))
        log(tr("병합: $path", "Merge: $path", "合并: $path", "結合: ${path}"))
        refresh()
    }

    override suspend fun split(path: String): DbOpResult =
        guarded(write = true, destructive = true) {
            // main.c sends the board first so the engine splits at this position.
            send(EngineCommand.YxBoard(_position.value.placements()))
            send(DbSplit(path))
            log(tr("분할: $path", "Split: $path", "拆分: $path", "分割: ${path}"))
        }

    override suspend fun importLib(path: String): DbOpResult = guarded(write = true) {
        send(DbLibImport(path))
        log(tr("Lib 가져오기: $path", "Import Lib: $path", "导入 Lib: $path", "Lib の読み込み: ${path}"))
        refresh()
    }

    override suspend fun exportLib(path: String): DbOpResult = guarded(write = false) {
        send(DbLibExport(path))
        log(tr("Lib 내보내기: $path", "Export Lib: $path", "导出 Lib: $path", "Lib の書き出し: ${path}"))
    }

    override suspend fun exportText(path: String, all: Boolean): DbOpResult =
        guarded(write = false) {
            if (all) send(DbTextExportAll(path)) else send(DbTextExport(path))
            log(if (all) tr("전체 CSV 내보내기: $path", "Export everything as CSV: $path", "全部导出为 CSV: $path", "全体を CSV に書き出し: ${path}") else tr("이 분기 CSV 내보내기: $path", "Export this branch as CSV: $path", "将此分支导出为 CSV: $path", "この分岐を CSV に書き出し: ${path}"))
        }

    override suspend fun importText(path: String): DbOpResult = guarded(write = true) {
        send(DbTextImport(path))
        log(tr("CSV 가져오기: $path", "Import CSV: $path", "导入 CSV: $path", "CSV の読み込み: ${path}"))
        refresh()
    }

    override suspend fun exportPositions(path: String): DbOpResult = guarded(write = false) {
        send(DbToPos(path))
        log(tr("국면 목록 내보내기: $path", "Export position list: $path", "导出局面列表: $path", "局面一覧の書き出し: ${path}"))
    }

    override suspend fun check(): DbOpResult = guarded(write = false) {
        send(DbCheck)
        log(tr("무결성 검사 요청", "Integrity check requested", "已请求完整性检查", "整合性の検査を依頼"))
    }

    override suspend fun fix(): DbOpResult = guarded(write = true) {
        send(DbFix)
        log(tr("복구 요청", "Repair requested", "已请求修复", "修復を依頼"))
    }

    // ---- toggles -----------------------------------------------------------

    override suspend fun setEnabled(on: Boolean) {
        // settings.txt line 32 is the source of truth; EngineParams turns the
        // change into `info usedatabase <n>` so there is exactly one sender.
        settings.set("useDatabase", if (on) "1" else "0")
    }

    override suspend fun setReadOnly(on: Boolean) {
        settings.set("databaseReadonly", if (on) "1" else "0")
    }


    // ---- plumbing ----------------------------------------------------------

    /**
     * Stops the internal collectors and the auto-save loop. The app keeps one
     * singleton for its whole lifetime, so this is only used by tests (and by any
     * future teardown) — without it a virtual-time test scheduler would never go
     * idle, since the loop delays forever.
     */
    fun shutdown() {
        repoScope.cancel()
    }

    private suspend fun send(command: EngineCommand) = engine.send(command)

    private fun canQuery(): Boolean = _state.value.enabled && engine.state.value.isLive

    /**
     * Is a search running? `Thinking` covers an analysis or a balance search;
     * [EngineBusy] covers a review, which drives the engine directly
     * and would otherwise look idle for their whole run.
     */
    private fun engineBusy(): Boolean =
        engine.state.value == ConnectionState.Thinking || busy.isBusy

    /**
     * Run [block] if the guards allow it. Mirrors the desktop's preconditions:
     * `usedatabase` on (`show_database` no-ops otherwise), not read-only for
     * writes, plus this port's extra lock on destructive operations.
     */
    private suspend inline fun guarded(
        write: Boolean,
        destructive: Boolean = false,
        block: () -> Unit,
    ): DbOpResult {
        val current = _state.value
        if (!engine.state.value.isLive) return DbOpResult.Refused(tr("엔진에 연결되어 있지 않습니다", "Not connected to the engine", "未连接引擎", "エンジンに接続していません"))
        if (!current.enabled) return DbOpResult.Refused(tr("데이터베이스 사용이 꺼져 있습니다", "The database is turned off", "数据库未开启", "データベースの使用がオフです"))
        if (write && current.readOnly) return DbOpResult.Refused(tr("읽기 전용 상태입니다", "The database is read-only", "数据库处于只读模式", "読み取り専用です"))
        if (destructive && !current.destructiveUnlocked) {
            return DbOpResult.Refused(tr("일괄 삭제 · 분할은 고급 사용자 모드에서 합니다 (설정)", "Bulk delete and split need expert mode (Settings)", "批量删除 · 拆分需要高级用户模式 (设置)", "一括削除と分割は上級者モードで行います (設定)"))
        }
        block()
        return DbOpResult.Sent
    }

    /**
     * Periodic `yxsavedatabase`, the port of `db_autosave_tick`. Every
     * precondition lives in [save] now, so the timer cannot be the one path that
     * knows a rule the buttons do not — which is exactly how it came to be the
     * only caller that checked whether the engine was searching.
     */
    private suspend fun autoSaveLoop() {
        // Ticks once a minute and counts, so changing the interval takes effect
        // right away (the desktop re-arms its GTK timer for the same reason).
        var elapsed = 0
        while (true) {
            delay(60_000L)
            elapsed++
            val interval = settings.settings.value.dbAutoSaveMinutes.coerceAtLeast(1)
            if (elapsed < interval) continue
            elapsed = 0
            if (!settings.settings.value.dbAutoSave) continue
            val result = runCatching { save(attachIfMissing = false) }.getOrNull()
            if (result is DbOpResult.Sent) {
                log(tr("자동 저장 (${interval}분 주기)", "Auto-saved (every $interval min)", "自动保存 (每 $interval 分钟)", "自動保存 (${interval}分ごと)"))
            }
        }
    }

    private companion object {
        const val LOG_LIMIT = 200

        /** Longer than any plausible save; past it a missing DONE means the save
         *  is gone, not slow. */
        const val SAVE_MAX_MS = 10L * 60 * 1000
        val DB_MESSAGE_KEYWORDS = listOf(
            "database", "db ", "record", "delete", "deleted", "merge", "split",
            "lib", "saved", "loading", "loaded", "txt",
        )
    }
}
