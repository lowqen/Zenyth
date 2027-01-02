package dev.gomoku.zenyth.data.engine

import android.content.Context
import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.model.AnalysisSnapshot
import dev.gomoku.zenyth.core.model.AnalyzeParams
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.ConsoleLine
import dev.gomoku.zenyth.core.model.DatabaseAttachGuard
import dev.gomoku.zenyth.core.model.EngineCapabilities
import dev.gomoku.zenyth.core.model.EngineParams
import dev.gomoku.zenyth.core.model.EngineTarget
import dev.gomoku.zenyth.core.model.LinkHealth
import dev.gomoku.zenyth.core.model.LocalEngineProfile
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.capHash
import dev.gomoku.zenyth.core.model.capThreads
import dev.gomoku.zenyth.data.library.AttachedDbStore
import dev.gomoku.zenyth.data.prefs.LocalEngineStore
import dev.gomoku.zenyth.domain.engine.DbSetFile
import dev.gomoku.zenyth.domain.engine.CoordMapper
import dev.gomoku.zenyth.domain.engine.EngineCommand
import dev.gomoku.zenyth.domain.engine.EngineResponse
import dev.gomoku.zenyth.domain.engine.ResponseParser
import dev.gomoku.zenyth.domain.engine.SearchAggregator
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.gomoku.zenyth.core.i18n.tr
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EngineRepositoryImpl @Inject constructor(
    private val connection: EngineConnection,
    private val settingsRepository: SettingsRepository,
    private val localEngine: LocalEngineInstaller,
    private val localEngineStore: LocalEngineStore,
    private val thermal: ThermalMonitor,
    private val memoryGuard: MemoryGuard,
    private val attachedDb: AttachedDbStore,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : EngineRepository {

    private val scope = CoroutineScope(SupervisorJob() + io)

    // One coordinate convention for now; becomes a setting in a later phase.
    private val coord = CoordMapper()

    /** Mirror of the settings' engine subset; pushed on connect and on change. */
    @Volatile
    private var engineParams = EngineParams()

    /**
     * Whether *this* engine process already holds the database — per-connection
     * state, reset by the lifecycle collector below rather than by any one call
     * site, so a reconnect attaches again. See [DatabaseAttachGuard].
     */
    private val databaseGuard = DatabaseAttachGuard()

    private val _health = MutableStateFlow(LinkHealth())
    override val health: StateFlow<LinkHealth> = _health.asStateFlow()

    /** The engine to go back to; a reconnect has nowhere to aim without it. */
    @Volatile
    private var lastTarget: EngineTarget? = null

    override val savesDuringSearch: Boolean
        get() = lastTarget?.isLocal == true

    override val isLocal: Boolean
        get() = lastTarget?.isLocal == true

    override val holdsDatabase: Boolean
        get() = databaseGuard.isAttached

    /**
     * The database file this engine process loads on `usedatabase 1`: what was
     * baked into its `config.toml`, then whatever `YXSETDATABASE` named. When
     * the library has attached another entry since, the attach goes out as
     * `YXSETDATABASE <that entry>` instead (see [dispatch]).
     */
    @Volatile
    private var engineDbUrl: String? = null

    /**
     * Resource limits for the on-device engine, mirrored from [LocalEngineStore]
     * by the collector below. Its default has to be usable before that first
     * emission arrives: see [LocalEngineProfile] for what the desktop's own
     * numbers would do to a phone. The thread count is the stored one under the
     * [ThermalMonitor]'s cap (T1) — only here, never written back to the store.
     */
    @Volatile
    private var localProfile = localEngineStore.defaults

    /** The profile as stored, before the thermal cap — what [thermalThreads] compares against. */
    @Volatile
    private var storedProfile = localEngineStore.defaults

    private val _thermalThreads = MutableStateFlow<Int?>(null)
    override val thermalThreads: StateFlow<Int?> = _thermalThreads.asStateFlow()

    private fun publishThermal() {
        _thermalThreads.value = localProfile.threads.takeIf {
            lastTarget?.isLocal == true && it < storedProfile.threads
        }
    }

    /** The session [park] hung up, until [resumeParked] or the user's own connect/disconnect. */
    @Volatile
    private var parked: EngineTarget? = null

    /**
     * For the on-device engine the library decides the database first (L5-4):
     * the old `rapfi.db` moves in once, and the attached entry's path is baked
     * into `config.toml` — so `usedatabase 1` loads that entry.
     */
    private suspend fun transportFor(target: EngineTarget): EngineTransport = when (target) {
        is EngineTarget.Remote -> TcpTransport(target.endpoint)
        EngineTarget.Local -> {
            val url = runCatching { attachedDb.bootPath() }.getOrNull()
            engineDbUrl = url ?: TEMPLATE_DB_URL
            LocalEngineTransport(localEngine, localProfile, memoryGuard::onEngineKilled, url)
        }
    }

    /**
     * The parameters actually sent to the engine in front of us. The user's
     * settings are the desktop's settings — 4 threads, 8192 MB, database on —
     * and they stay untouched in [engineParams] so switching back to the server
     * restores them exactly. Only what leaves for a local engine is clamped.
     */
    private fun effective(params: EngineParams): EngineParams =
        if (lastTarget?.isLocal == true) localProfile.clamp(params) else params

    /**
     * The user's intent, not the socket's state: true from [connect] until
     * [disconnect]. Everything the reconnect loop does is gated on it, so a
     * deliberate hang-up is never undone by the retry.
     */
    private val _sessionWanted = MutableStateFlow(false)
    override val sessionWanted: StateFlow<Boolean> = _sessionWanted.asStateFlow()

    private var wantsConnection: Boolean
        get() = _sessionWanted.value
        set(value) {
            _sessionWanted.value = value
        }

    @Volatile
    private var lastLineAt = 0L

    private var retryJob: Job? = null

    override val state: StateFlow<ConnectionState> = connection.state

    private val _capabilities = MutableStateFlow(EngineCapabilities())
    override val capabilities: StateFlow<EngineCapabilities> = _capabilities.asStateFlow()

    private val _responses = MutableSharedFlow<EngineResponse>(
        replay = 0,
        extraBufferCapacity = 512,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val responses: SharedFlow<EngineResponse> = _responses.asSharedFlow()

    /** Rapfi is searching, as its replies say; see [awaitIdle]. */
    private val searching = MutableStateFlow(false)

    /** Analyses whose search went out and whose collector is still there (see [analyze]). */
    private val analysesOut = MutableStateFlow(0)

    override val analysisRunning: StateFlow<Boolean> =
        combine(analysesOut, searching) { out, busy -> out > 0 && busy }
            .stateIn(scope, SharingStarted.Eagerly, false)

    private val _console = MutableSharedFlow<ConsoleLine>(
        replay = CONSOLE_REPLAY,
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val console: SharedFlow<ConsoleLine> = _console.asSharedFlow()

    init {
        // A search ends with its move (or an opening reply, or an error); a
        // dead link ends whatever was running.
        scope.launch {
            responses.collect { r ->
                when (r) {
                    is EngineResponse.BestMove, is EngineResponse.OpeningMove,
                    is EngineResponse.OpeningSwap, is EngineResponse.SoosorvFifth,
                    is EngineResponse.Error -> searching.value = false
                    else -> Unit
                }
            }
        }
        scope.launch {
            connection.state.collect { st -> if (!st.isLive) searching.value = false }
        }
        // A dead socket means a dead engine process, and the next one starts
        // with no database. Tying the reset to the state rather than to
        // disconnect() covers the paths that reconnect on their own.
        scope.launch {
            connection.state.collect { state ->
                if (state is ConnectionState.Disconnected || state is ConnectionState.Error) {
                    databaseGuard.reset()
                    // The socket died on its own. If the user still wants to be
                    // connected, that is a problem to solve, not to report.
                    if (wantsConnection) {
                        scheduleReconnect((state as? ConnectionState.Error)?.reason)
                    }
                }
            }
        }
        scope.launch { livenessLoop() }
        scope.launch {
            // The table under the phone's own ceiling (T3, [MemoryGuard]), the threads
            // under the thermal cap (T1); the stored profile stays the user's.
            combine(localEngineStore.profile, localEngineStore.memoryCapMb, thermal.state) { stored, memCap, heat ->
                stored to stored.capHash(memCap).capThreads(heat.threadCap(stored.threads))
            }.collect { (stored, profile) ->
                // Computed against the old profile before it is replaced — the
                // whole point of `effective` is that it reads this field.
                val before = effective(engineParams)
                storedProfile = stored
                localProfile = profile
                publishThermal()
                if (lastTarget?.isLocal != true) return@collect
                val live = connection.state.value
                val settled = live is ConnectionState.Ready || live is ConnectionState.Thinking
                val after = effective(engineParams)
                if (!settled || before == after) return@collect
                // hash_size and usedatabase are live options, so this reaches the
                // running engine; only what config.toml sizes at startup would
                // need a new process, and INFO overrides that anyway.
                runCatching {
                    if (after.needsRestart(before)) handshake() else pushChanges(before, after)
                }
            }
        }
        scope.launch {
            connection.incoming.collect { line ->
                lastLineAt = System.currentTimeMillis()
                _console.emit(ConsoleLine(outbound = false, text = line))
                val response = ResponseParser.parse(line, coord)
                if (response is EngineResponse.Capability) {
                    _capabilities.update { it.with(response.key, response.value) }
                }
                // A bare `y,x` is the end of a search (main.c:13930): the engine
                // has settled on a move and is listening again. Marking it idle
                // *here* rather than when we tear the analysis flow down is what
                // keeps the next database query out of a search that is still
                // running — the engine would only answer it once the search
                // ended, which is exactly the delay the board values had.
                if (response is EngineResponse.BestMove) connection.markSettled()
                _responses.emit(response)
            }
        }
        // Settings own the engine parameters. Pushing only what changed keeps the
        // console readable; rule and board size are baked in by START, so those
        // need the whole handshake again.
        scope.launch {
            settingsRepository.settings.collect { settings ->
                val previous = engineParams
                engineParams = settings.toEngineParams()
                // Only once the session is settled: pushing mid-handshake would
                // interleave with the connect sequence.
                val live = connection.state.value
                val settled = live is ConnectionState.Ready || live is ConnectionState.Thinking
                // Compared after clamping, so a hash change the local profile
                // swallows (8192 -> 4096 MB, both 128 on device) is not a
                // needless restart.
                val before = effective(previous)
                val after = effective(engineParams)
                if (!settled || before == after) return@collect
                runCatching {
                    if (after.needsRestart(before)) handshake() else pushChanges(before, after)
                }
            }
        }
    }

    /**
     * Serialises [connect]. Two callers can ask at once — the shell's auto-start
     * when the app is opened again and [resumeParked] on the same return — and two
     * opens would mean two engine processes writing one `rapfi.db`.
     */
    private val connectLock = kotlinx.coroutines.sync.Mutex()

    override suspend fun connect(target: EngineTarget) {
        connectLock.withLock { open(target) }
    }

    private suspend fun open(target: EngineTarget) {
        parked = null
        val now = connection.state.value
        if (target == lastTarget && wantsConnection && (now.isLive || now is ConnectionState.Connecting)) return
        lastTarget = target
        publishThermal()
        // The transport first: for the local engine it reads the library's
        // attachment from disk (bootPath), and nothing should sit between the
        // service starting and the connection saying it is connecting.
        val transport = transportFor(target)
        wantsConnection = true
        EngineService.start(context)
        try {
            connection.open(transport)
            handshake()
            _health.value = LinkHealth()
            if (target.isLocal) memoryGuard.sessionOpened()
        } catch (e: Exception) {
            EngineService.stop(context)
            wantsConnection = false
            throw e
        }
    }

    /**
     * The reconnect loop. A dropped socket is not an error the user should have
     * to answer: the server is on-demand and the phone's radio sleeps, so the
     * link goes away routinely and the only sensible response is to keep asking.
     *
     * It runs only while [wantsConnection] — set by [connect], cleared by
     * [disconnect] — so hanging up stays hung up.
     */
    private suspend fun reconnectLoop() {
        val target = lastTarget ?: return
        while (wantsConnection && !connection.state.value.isLive) {
            val attempt = _health.value.attempt + 1
            for (left in LinkHealth.delaySecondsFor(attempt) downTo 1) {
                if (!wantsConnection) return
                _health.update { it.copy(reconnecting = true, attempt = attempt, retryInSeconds = left) }
                delay(1_000)
            }
            if (!wantsConnection) return
            _health.update { it.copy(retryInSeconds = 0) }
            val ok = runCatching {
                // For a local target this respawns the engine process, which is
                // the right answer to it having died: it starts from nothing and
                // the handshake puts the position back.
                connection.open(transportFor(target))
                handshake()
            }.isSuccess
            if (ok) {
                _health.update {
                    LinkHealth(recovered = it.recovered + 1)
                }
                return
            }
        }
    }

    override suspend fun retryNow() {
        retryJob?.cancel()
        val target = lastTarget ?: return
        wantsConnection = true
        _health.update { it.copy(reconnecting = true, retryInSeconds = 0) }
        runCatching {
            connection.open(transportFor(target))
            handshake()
        }.onSuccess { _health.update { LinkHealth(recovered = it.recovered) } }
            .onFailure { scheduleReconnect(it.message) }
    }

    private fun scheduleReconnect(reason: String?) {
        if (!wantsConnection) return
        if (retryJob?.isActive == true) return
        _health.update { it.copy(reconnecting = true, lastError = reason ?: it.lastError) }
        retryJob = scope.launch { reconnectLoop() }
    }

    /**
     * Liveness. A TCP socket over a VPN can be dead for minutes without either
     * end noticing, and the symptom — an analysis that never answers — reads as
     * a hung engine. So when a settled link has been silent for a while, ask it
     * something harmless: `ABOUT` is answered by every piskvork engine at any
     * time and costs the search nothing. No answer means the link is gone,
     * which the reader loop then reports like any other drop.
     */
    private suspend fun livenessLoop() {
        while (true) {
            delay(1_000)
            if (connection.state.value !is ConnectionState.Ready) continue
            val silentFor = (System.currentTimeMillis() - lastLineAt) / 1000
            if (silentFor < LinkHealth.IDLE_PING_SECONDS) continue
            val before = lastLineAt
            runCatching { dispatch(EngineCommand.About, echo = false) }
            withTimeoutOrNull(LinkHealth.PING_REPLY_SECONDS * 1000L) {
                while (lastLineAt == before) delay(200)
            } ?: connection.dropAsDead(tr("응답 없음 (${LinkHealth.IDLE_PING_SECONDS}초)", "No reply (${LinkHealth.IDLE_PING_SECONDS}s)", "无响应 (${LinkHealth.IDLE_PING_SECONDS} 秒)", "応答なし (${LinkHealth.IDLE_PING_SECONDS}秒)"))
        }
    }

    override suspend fun send(command: EngineCommand) = dispatch(command)

    /** @param echo false for the liveness ping, which is noise in the console. */
    private suspend fun dispatch(command: EngineCommand, echo: Boolean = true) {
        // One choke point for the whole app: the handshake, a settings push and
        // the `dbrefresh` console command all come through here, and any of them
        // repeating `usedatabase 1` would cost a second copy of the database.
        if (command is EngineCommand.Info && !databaseGuard.allow(command.key, command.value)) {
            return
        }
        if (command is EngineCommand.Info && redirectAttach(command)) return
        if (command is DbSetFile) {
            databaseGuard.markAttached()
            engineDbUrl = command.path.trim()
        }
        val text = command.serialize(coord)
        if (echo) _console.emit(ConsoleLine(outbound = true, text = text))
        for (line in text.split('\n')) connection.writeLine(line)
        if (startsSearch(command)) searching.value = true
    }

    /**
     * `usedatabase 1` to the on-device engine loads the url it was started with.
     * If the library attached another entry while no database was held (the
     * switch is then only recorded), that url is stale: load the entry itself
     * with `YXSETDATABASE` — which loads at once too, and the guard has already
     * counted this as the attach.
     */
    private suspend fun redirectAttach(command: EngineCommand.Info): Boolean {
        if (!command.key.equals(DatabaseAttachGuard.KEY, ignoreCase = true) || command.value.trim() != "1") return false
        if (lastTarget?.isLocal != true) return false
        val want = attachedDb.enginePath() ?: return false
        if (want == engineDbUrl) return false
        dispatch(DbSetFile(want))
        return true
    }

    private fun startsSearch(command: EngineCommand): Boolean = when (command) {
        is EngineCommand.YxNbest, EngineCommand.YxSearchDefend, is EngineCommand.Board,
        is EngineCommand.Turn, is EngineCommand.YxBalance, EngineCommand.Begin,
        is EngineCommand.YxSwap2Step, is EngineCommand.YxSoosorvStep -> true
        else -> false
    }

    override fun disconnect() {
        // Order matters: clear the intent before closing, or the state collector
        // sees the drop and starts reconnecting to the session just ended.
        wantsConnection = false
        retryJob?.cancel()
        retryJob = null
        _health.value = LinkHealth()
        parked = null
        connection.close()
        memoryGuard.sessionClosed()
        EngineService.stop(context)
    }

    override fun park() {
        val target = lastTarget ?: return
        disconnect()
        parked = target
    }

    override suspend fun resumeParked() {
        val target = parked ?: return
        parked = null
        if (!connection.state.value.isLive) runCatching { connect(target) }
    }

    /**
     * Starting and stopping analyses must not interleave. Cancelling one
     * analysis and starting the next used to race: the old one's `YXSTOP` went
     * out from a background job and could land *after* the new `YXNBEST`,
     * stopping the new search the moment it began. Both now take this lock,
     * and a stop belonging to an analysis that has already been superseded is
     * not sent at all — the newer analysis stops the old search itself, first.
     */
    private val searchLock = kotlinx.coroutines.sync.Mutex()

    /**
     * Whether Rapfi is in a search right now, as far as its replies say: set by
     * the commands that start one, cleared by the move (or error) that ends it.
     *
     * It matters because **Rapfi drops every command but STOP/YXSTOP/END while
     * it searches** (`gomocup.cpp`: `else if (thinking) return false;`). A new
     * board sent right behind a stop therefore vanished whenever the old search
     * had not finished unwinding: the analysis seemed to start and then just
     * stop, and the board's newest stone never reached the engine.
     *
     * (Declared with the response flow, above the init block that clears it.)
     */

    /** Stops a running search and waits until Rapfi says it has ended. */
    override suspend fun awaitIdle() {
        if (!searching.value) return
        dispatch(EngineCommand.YxStop)
        if (withTimeoutOrNull(STOP_WAIT_MS) { searching.first { !it } } == null) {
            // No reply (a dead link, mostly): carry on rather than hang.
            searching.value = false
        }
    }
    @Volatile
    private var analysisGen = 0

    override fun analyze(position: Position, params: AnalyzeParams): Flow<AnalysisSnapshot> =
        channelFlow {
            val aggregator = SearchAggregator(position.sideToMove)
            val collector = launch {
                responses.collect { response ->
                    aggregator.consume(response)?.let { trySend(it) }
                }
            }
            val gen = searchLock.withLock {
                val g = ++analysisGen
                // A search still running: stop it and let it finish before this
                // one's board goes out, or Rapfi throws the board away.
                awaitIdle()
                // The engine is idle only here between two analyses: what must
                // be answered at once (the board's database query) goes now.
                params.beforeSearch?.let { hook -> runCatching { hook.run() } }
                // settings.txt line 25: drop the TT first when the user asked for it,
                // so a search cannot be biased by the previous position's entries.
                if (settingsRepository.settings.value.hashAutoClear) {
                    dispatch(EngineCommand.YxHashClear)
                }
                // No START here: the desktop sends it once in init_engine and then
                // only `yxboard` per analysis (main.c send_board).
                dispatch(EngineCommand.YxBoard(position.placements()))
                params.timeLimitMs?.let { limit ->
                    analysisLimits(limit, position.size).forEach { (k, v) -> dispatch(EngineCommand.Info(k, v)) }
                }
                // `searchdefend` differs from an analysis only in its opening command.
                if (params.defend) {
                    dispatch(EngineCommand.YxSearchDefend)
                } else {
                    dispatch(EngineCommand.YxNbest(params.multiPv.coerceAtLeast(1)))
                }
                connection.markThinking()
                analysesOut.update { it + 1 }
                g
            }

            awaitClose {
                collector.cancel()
                analysesOut.update { it - 1 }
                scope.launch(NonCancellable) {
                    searchLock.withLock {
                        // Superseded: the newer analysis already stopped this search.
                        if (gen != analysisGen) return@withLock
                        // Stop, and wait for the search to really end: until
                        // then Rapfi drops whatever comes next (a database
                        // query, a forbidden check, the next board).
                        runCatching { awaitIdle() }
                        if (params.timeLimitMs != null) {
                            // Put the game's level back for the next engine turn.
                            runCatching {
                                settingsRepository.settings.value.toEngineParams().levelPairs()
                                    .forEach { (k, v) -> dispatch(EngineCommand.Info(k, v)) }
                            }
                        }
                        connection.markSettled()
                    }
                }
            }
        }

    /** An analysis budget as `INFO` pairs: [limitMs] per search, no node cap. */
    private fun analysisLimits(limitMs: Long, size: Int): List<Pair<String, String>> {
        val turn = if (limitMs <= 0) UNLIMITED_TURN_MS else limitMs
        return listOf(
            "timeout_turn" to turn.toString(),
            "timeout_match" to UNLIMITED_MATCH_MS.toString(),
            "time_left" to UNLIMITED_MATCH_MS.toString(),
            "max_node" to "-1",
            "max_depth" to (size * size).toString(),
        )
    }

    override suspend fun forbidden(position: Position): List<Move> {
        // Mid-search the board would be dropped, and the answer is not needed then.
        if (searching.value) return emptyList()
        val deferred = scope.async {
            responses.filterIsInstance<EngineResponse.Forbid>().first().cells
        }
        // yxboard alone is enough; a START here would reset the session mid-game.
        dispatch(EngineCommand.YxBoard(position.placements()))
        dispatch(EngineCommand.YxShowForbid)
        return withTimeoutOrNull(FORBID_TIMEOUT_MS) { deferred.await() }
            ?: emptyList<Move>().also { deferred.cancel() }
    }

    override suspend fun evaluate(position: Position, lines: Int, nodes: Long): AnalysisSnapshot? =
        searchLock.withLock {
            // An analysis still tidying up finds itself superseded and leaves the level to this.
            analysisGen++
            awaitIdle()
            val aggregator = SearchAggregator(position.sideToMove)
            var last: AnalysisSnapshot? = null
            try {
                coroutineScope {
                    val end = async(start = CoroutineStart.UNDISPATCHED) {
                        responses.onEach { r -> aggregator.consume(r)?.let { last = it } }
                            .first { it is EngineResponse.BestMove || it is EngineResponse.Error }
                    }
                    dispatch(EngineCommand.YxBoard(position.placements()))
                    analysisLimits(EVALUATE_MS, position.size).forEach { (k, v) ->
                        dispatch(EngineCommand.Info(k, if (k == "max_node") nodes.toString() else v))
                    }
                    dispatch(EngineCommand.YxNbest(lines.coerceAtLeast(1)))
                    connection.markThinking()
                    val answer = withTimeoutOrNull(EVALUATE_MS * 2) { end.await() }
                    end.cancel()
                    last.takeIf { answer is EngineResponse.BestMove }
                }
            } finally {
                withContext(NonCancellable) {
                    runCatching {
                        awaitIdle()
                        settingsRepository.settings.value.toEngineParams().levelPairs()
                            .forEach { (k, v) -> dispatch(EngineCommand.Info(k, v)) }
                    }
                    connection.markSettled()
                }
            }
        }

    /**
     * Balance search. The desktop does exactly three things (main.c:10862):
     * push the board, mark itself as thinking, send `yxbalanceone|two <bias>`.
     * The answer arrives on the ordinary best-move channel — one coordinate, or
     * two for `balancetwo`, which is why the parser accepts a pair.
     *
     * There is no time limit of our own: the engine stops when its own budget
     * runs out or when the user presses stop. The cap below only keeps a lost
     * reply from pinning the UI in "thinking" forever.
     */
    override suspend fun balance(position: Position, two: Boolean, bias: Int): List<Move> {
        val deferred = scope.async {
            responses.filterIsInstance<EngineResponse.BestMove>().first().moves
        }
        searchLock.withLock { awaitIdle() }
        dispatch(EngineCommand.YxBoard(position.placements()))
        dispatch(EngineCommand.YxBalance(two = two, bias = bias))
        connection.markThinking()
        return try {
            withTimeoutOrNull(BALANCE_TIMEOUT_MS) { deferred.await() }
                ?: emptyList<Move>().also { deferred.cancel() }
        } finally {
            connection.markSettled()
        }
    }

    override suspend fun stop() = dispatch(EngineCommand.YxStop)

    /**
     * Handshake, ported from the desktop `init_engine()` (main.c:14460). The
     * order matters and the first two lines are **not optional**: they switch
     * Rapfi into the detailed output mode that emits `INFO PV/DEPTH/EVAL/
     * WINRATE/BESTLINE`. Without them the engine only prints
     * `MESSAGE Depth 2-3 | Eval 814 | …`, which is why analysis appeared in the
     * console but never on the board.
     *
     * The server may print config/DB noise before this — tolerated, it lands in
     * the console. A socket failure flips state to Error via the reader loop.
     */
    private suspend fun handshake() {
        val params = effective(engineParams)
        dispatch(EngineCommand.ShowDetail(SHOW_DETAIL_LEVEL))
        dispatch(EngineCommand.YxShowInfo)
        dispatch(EngineCommand.DatabaseReadonly(params.databaseReadonly))
        // Rule first, then START, then the rest — exactly the desktop's order.
        // Skipping these left Rapfi on its own config (freestyle rule, default
        // threads/hash), so no score or best move matched the PC.
        val pairs = params.infoPairs()
        for ((key, value) in pairs) {
            if (key == RULE_KEY) dispatch(EngineCommand.Info(key, value))
        }
        dispatch(EngineCommand.Start(params.boardSize))
        for ((key, value) in pairs) {
            if (key !in PRE_START_KEYS) dispatch(EngineCommand.Info(key, value))
        }
        connection.markReady()
    }

    override suspend fun applyParams(params: EngineParams) {
        val previous = effective(engineParams)
        engineParams = params
        val next = effective(params)
        if (next.needsRestart(previous)) handshake() else pushChanges(previous, next)
    }

    /** Only the `INFO` pairs whose value actually changed (all of them on first push). */
    private suspend fun pushChanges(previous: EngineParams, next: EngineParams) {
        val before = previous.infoPairs().toMap()
        for ((key, value) in next.infoPairs()) {
            if (before[key] != value) dispatch(EngineCommand.Info(key, value))
        }
    }

    private companion object {
        const val CONSOLE_REPLAY = 300

        /** `[database] url` in the shipped `config.toml`, when nothing else is baked in. */
        const val TEMPLATE_DB_URL = "rapfi.db"
        const val FORBID_TIMEOUT_MS = 3_000L
        const val STOP_WAIT_MS = 3_000L

        /** An [evaluate] is bounded by its nodes; this is for a phone too slow to read them. */
        const val EVALUATE_MS = 5_000L
        const val UNLIMITED_TURN_MS = 2_000_000L
        const val UNLIMITED_MATCH_MS = 100_000_000L

        /** Balance searches are user-budgeted; this is only a leak guard. */
        const val BALANCE_TIMEOUT_MS = 15 * 60_000L
        const val SHOW_DETAIL_LEVEL = 3
        const val RULE_KEY = "rule"

        /** Sent before START: the rule is baked in by it, and the desktop pushes
         *  the read-only flag there too (as lowercase `info database_readonly`). */
        val PRE_START_KEYS = setOf(RULE_KEY, "database_readonly")
    }
}
