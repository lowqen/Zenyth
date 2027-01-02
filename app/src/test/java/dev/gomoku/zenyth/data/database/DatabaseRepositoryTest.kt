package dev.gomoku.zenyth.data.database

import dev.gomoku.zenyth.core.model.AnalysisSnapshot
import dev.gomoku.zenyth.core.model.AnalyzeParams
import dev.gomoku.zenyth.core.model.AppSettings
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.ConsoleLine
import dev.gomoku.zenyth.core.model.DbDeleteFilter
import dev.gomoku.zenyth.core.model.DbDeleteScope
import dev.gomoku.zenyth.core.model.DbFileState
import dev.gomoku.zenyth.core.model.DbOpResult
import dev.gomoku.zenyth.core.model.EngineCapabilities
import dev.gomoku.zenyth.core.model.EngineBusy
import dev.gomoku.zenyth.core.model.EngineTarget
import dev.gomoku.zenyth.core.model.EngineParams
import dev.gomoku.zenyth.core.model.LinkHealth
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.SettingsFile
import dev.gomoku.zenyth.domain.engine.CoordMapper
import dev.gomoku.zenyth.domain.engine.EngineCommand
import dev.gomoku.zenyth.domain.engine.EngineResponse
import dev.gomoku.zenyth.domain.engine.ResponseParser
import dev.gomoku.zenyth.domain.repository.DatabaseRepository
import dev.gomoku.zenyth.domain.repository.DbPreferences
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Repository-level P7 checks: the guards (read-only, database off, destructive
 * lock, not connected), the query pairing that protects the position value from
 * stale replies, and the fact that each API call puts the desktop's exact wire
 * text on the socket.
 *
 * Uses `runCurrent()` rather than `advanceUntilIdle()`: the repository owns an
 * endless auto-save loop, so advancing virtual time to idle would never return.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseRepositoryTest {

    private val coord = CoordMapper()

    // ---- fakes --------------------------------------------------------------

    private class FakeEngine : EngineRepository {
        val sent = mutableListOf<String>()
        val responseFlow = MutableSharedFlow<EngineResponse>(extraBufferCapacity = 64)
        val stateFlow = MutableStateFlow<ConnectionState>(ConnectionState.Ready)
        var local = false
        override val savesDuringSearch: Boolean get() = local

        override val state: StateFlow<ConnectionState> get() = stateFlow
        override val responses: SharedFlow<EngineResponse> get() = responseFlow
        override val console: SharedFlow<ConsoleLine> = MutableSharedFlow()
        override val capabilities: StateFlow<EngineCapabilities> =
            MutableStateFlow(EngineCapabilities())
        override val health: StateFlow<LinkHealth> = MutableStateFlow(LinkHealth())

        override suspend fun connect(target: EngineTarget) = Unit
        override suspend fun send(command: EngineCommand) {
            sent += command.serialize(CoordMapper())
        }

        override fun disconnect() = Unit
        override suspend fun retryNow() = Unit
        override val thermalThreads: StateFlow<Int?> = MutableStateFlow(null)
        override fun park() = Unit
        override suspend fun resumeParked() = Unit
        override suspend fun applyParams(params: EngineParams) = Unit
        override fun analyze(position: Position, params: AnalyzeParams): Flow<AnalysisSnapshot> =
            emptyFlow()

        override suspend fun forbidden(position: Position): List<Move> = emptyList()
        override suspend fun balance(position: Position, two: Boolean, bias: Int): List<Move> =
            emptyList()

        override suspend fun stop() = Unit
    }

    private class FakeSettings(
        initial: AppSettings = AppSettings(),
    ) : SettingsRepository {
        val flow = MutableStateFlow(initial)
        val writes = mutableListOf<Pair<String, String>>()

        override val settings: StateFlow<AppSettings> get() = flow
        override val loaded: StateFlow<Boolean> = MutableStateFlow(true)
        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            flow.value = transform(flow.value)
        }

        override suspend fun set(id: String, raw: String) {
            writes += id to raw
        }

        override suspend fun resetToDefaults() = Unit
        override fun export(file: SettingsFile): String = ""
        override suspend fun import(text: String, file: SettingsFile): Int = 0
    }

    private class FakePrefs(unlocked: Boolean = false) : DbPreferences {
        override val destructiveUnlocked = MutableStateFlow(unlocked)
        override val lastPath = MutableStateFlow("rapfi.db")

        override suspend fun setLastPath(path: String) {
            lastPath.value = path
        }
    }

    private class Harness(
        val engine: FakeEngine,
        val settings: FakeSettings,
        val prefs: FakePrefs,
        val busy: EngineBusy,
        val repository: DatabaseRepository,
    )

    private fun harness(
        settings: AppSettings = AppSettings(),
        unlocked: Boolean = false,
        state: ConnectionState = ConnectionState.Ready,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
    ): Harness {
        val engine = FakeEngine().apply { stateFlow.value = state }
        val fakeSettings = FakeSettings(settings)
        val prefs = FakePrefs(unlocked)
        val busy = EngineBusy()
        return Harness(
            engine, fakeSettings, prefs, busy,
            DatabaseRepositoryImpl(engine, fakeSettings, prefs, busy, dispatcher),
        )
    }

    /**
     * Builds a repository on the test scheduler, runs [body], then shuts the
     * repository's own scope down so `runTest` can finish (its cleanup advances
     * virtual time, and the auto-save loop would otherwise delay forever).
     */
    private fun dbTest(
        settings: AppSettings = AppSettings(),
        unlocked: Boolean = false,
        state: ConnectionState = ConnectionState.Ready,
        body: suspend kotlinx.coroutines.test.TestScope.(Harness) -> Unit,
    ) = runTest {
        val h = harness(settings, unlocked, state, StandardTestDispatcher(testScheduler))
        try {
            body(h)
        } finally {
            (h.repository as DatabaseRepositoryImpl).shutdown()
        }
    }

    private val path = listOf(Move(7, 7), Move(8, 6))

    // ---- happy paths --------------------------------------------------------

    @Test
    fun `setting the position queries the database with that path`() = dbTest { h ->
        runCurrent()
        h.engine.sent.clear()

        h.repository.setPosition(Position(moves = path))
        runCurrent()

        assertEquals(listOf("yxquerydatabaseallt\n7,7\n6,8\ndone"), h.engine.sent)
    }

    @Test
    fun `edits send the desktop's command and re-query`() = dbTest { h ->
        h.repository.setPosition(Position(moves = path))
        runCurrent()
        h.engine.sent.clear()

        assertEquals(DbOpResult.Sent, h.repository.editCellLabel(Move(9, 5), "A"))
        runCurrent()

        assertEquals(
            listOf(
                "yxeditlabeldatabase 5,9 A\n7,7\n6,8\ndone",
                "yxquerydatabaseallt\n7,7\n6,8\ndone",
            ),
            h.engine.sent,
        )
    }

    @Test
    fun `comment edit is followed by a text query, like main c`() = dbTest { h ->
        runCurrent()
        h.engine.sent.clear()

        h.repository.editComment("hello")
        runCurrent()

        assertEquals(
            listOf("yxedittextdatabase \"hello\"\ndone", "yxquerydatabasetext\ndone"),
            h.engine.sent,
        )
    }

    @Test
    fun `split sends the board first so the engine splits here`() = dbTest(unlocked = true) { h ->
        h.repository.setPosition(Position(moves = path))
        runCurrent()
        h.engine.sent.clear()

        assertEquals(DbOpResult.Sent, h.repository.split("part.db"))
        runCurrent()

        assertEquals(2, h.engine.sent.size)
        assertTrue(h.engine.sent[0].startsWith("YXBOARD\n"))
        assertEquals("yxdbsplit\npart.db", h.engine.sent[1])
    }

    // ---- guards -------------------------------------------------------------

    @Test
    fun `read-only refuses writes but allows queries`() = dbTest(settings = AppSettings(databaseReadonly = true)) { h ->
        runCurrent()
        h.engine.sent.clear()

        val refused = h.repository.editComment("x")
        assertTrue(refused is DbOpResult.Refused)
        assertEquals(DbOpResult.Sent, h.repository.queryValue())
        runCurrent()

        assertEquals(listOf("yxquerydatabaseone\ndone"), h.engine.sent)
    }

    @Test
    fun `database off refuses everything`() = dbTest(settings = AppSettings(useDatabase = false)) { h ->
        runCurrent()
        h.engine.sent.clear()

        assertTrue(h.repository.queryValue() is DbOpResult.Refused)
        assertTrue(h.repository.save() is DbOpResult.Refused)
        h.repository.setPosition(Position(moves = path))
        runCurrent()

        assertTrue(h.engine.sent.isEmpty())
    }

    @Test
    fun `bulk delete and split need the unlock`() = dbTest { h ->
        runCurrent()
        h.engine.sent.clear()

        val scope = DbDeleteScope(DbDeleteFilter.WL, recursive = true)
        assertTrue(h.repository.deleteAll(scope) is DbOpResult.Refused)
        assertTrue(h.repository.split("x.db") is DbOpResult.Refused)
        // a single-record delete is not gated
        assertEquals(DbOpResult.Sent, h.repository.deleteOne())
        runCurrent()

        h.prefs.destructiveUnlocked.value = true
        runCurrent()
        h.engine.sent.clear()
        assertEquals(DbOpResult.Sent, h.repository.deleteAll(scope))
        runCurrent()

        assertEquals("yxdeletedatabaseall wlrecursive\ndone", h.engine.sent.first())
    }

    @Test
    fun `nothing is sent while disconnected`() = dbTest(state = ConnectionState.Disconnected) { h ->
        runCurrent()

        assertTrue(h.repository.queryValue() is DbOpResult.Refused)
        h.repository.setPosition(Position(moves = path))
        runCurrent()
        assertTrue(h.engine.sent.isEmpty())
    }

    @Test
    fun `toggles go through the settings model so one sender pushes INFO`() = dbTest { h ->
        runCurrent()

        h.repository.setEnabled(false)
        h.repository.setReadOnly(true)
        runCurrent()

        assertEquals(
            listOf("useDatabase" to "0", "databaseReadonly" to "1"),
            h.settings.writes,
        )
    }

    // ---- query pairing ------------------------------------------------------

    @Test
    fun `a stale reply cannot change the position value`() = dbTest { h ->
        // Becoming Ready already triggers one query (like the desktop after
        // init_engine); answer it so the counters start balanced.
        runCurrent()
        emit(h, "MESSAGE DATABASE DONE")
        runCurrent()

        // Two queries in flight (the user moved on before the first reply landed).
        h.repository.setPosition(Position(moves = path))
        h.repository.setPosition(Position(moves = path + Move(9, 5)))
        runCurrent()

        // Reply #1 (stale): a win for the side to move — must NOT reach the state.
        emit(h, "MESSAGE DATABASE REFRESH")
        emit(h, "MESSAGE DATABASE 5 9 ${pack("w5")} 0 0 0 0")
        emit(h, "MESSAGE DATABASE DONE")
        runCurrent()
        assertNull(h.repository.state.value.value)

        // Reply #2 (current): now the value is adopted.
        emit(h, "MESSAGE DATABASE REFRESH")
        emit(h, "MESSAGE DATABASE 5 9 ${pack("63%")} 0 0 0 0")
        emit(h, "MESSAGE DATABASE DONE")
        runCurrent()
        val value = h.repository.state.value.value!!
        assertEquals(0.63, value.stmWinRate, 1e-9)
        // 3 stones on the board -> white to move, so black's bar is mirrored.
        assertEquals(0.37, value.blackWinRate, 1e-9)
    }

    @Test
    fun `cells and comment reach the state`() = dbTest { h ->
        runCurrent()
        emit(h, "MESSAGE DATABASE DONE") // answer the on-connect query
        h.repository.setPosition(Position(moves = path))
        runCurrent()

        emit(h, "MESSAGE DATABASE REFRESH")
        emit(h, "MESSAGE DATABASE 7 8 ${pack("w39")} 0 0 0 0 hot")
        emit(h, "MESSAGE DATABASE DONE")
        emit(h, """MESSAGE DATABASE TEXT "note here"""")
        runCurrent()

        val snapshot = h.repository.state.value.snapshot
        assertEquals("W39", snapshot.cells[Move(8, 7)]?.tagLabel)
        assertEquals("hot", snapshot.cells[Move(8, 7)]?.text)
        assertEquals("note here", snapshot.comment)
    }

    // ---- queries wait for the engine to stop searching -----------------------

    /**
     * The desktop never queries mid-search — every `show_database()` caller stops
     * the search first. Rapfi does answer a query sent into a running search, but
     * only once that search ends, so the values would land late and against the
     * wrong board.
     */
    @Test
    fun `a query is not sent into a running search`() = dbTest { h ->
        runCurrent()
        h.engine.stateFlow.value = ConnectionState.Thinking
        runCurrent()
        h.engine.sent.clear()

        h.repository.setPosition(Position(moves = path))
        runCurrent()

        assertTrue(h.engine.sent.isEmpty())
    }

    /**
     * …and the engine going idle is what sends it. That edge is the end of a
     * search (the engine reports its move and goes back to Ready), which is where
     * main.c:13961 re-reads the database — a search with the database on writes
     * to it, so the board has to be re-read whether or not the position changed.
     */
    @Test
    fun `the query goes out when the search ends`() = dbTest { h ->
        runCurrent()
        h.engine.stateFlow.value = ConnectionState.Thinking
        runCurrent()
        h.repository.setPosition(Position(moves = path))
        runCurrent()
        h.engine.sent.clear()

        h.engine.stateFlow.value = ConnectionState.Ready
        runCurrent()

        assertEquals(listOf("yxquerydatabaseallt\n7,7\n6,8\ndone"), h.engine.sent)
    }

    // ---- saving cannot destroy the file --------------------------------------

    /**
     * A save is not an append: the engine writes its whole in-memory database
     * over the file. A load that started and never reported DONE leaves that
     * memory incomplete, and saving then replaces a good file with a partial one
     * — which is how a 700 MB database came back as 10 MB.
     */
    @Test
    fun `a save is refused while a load has not finished`() = dbTest { h ->
        runCurrent()
        emit(h, "MESSAGE DATABASE LOAD START rapfi.db")
        runCurrent()
        h.engine.sent.clear()

        val result = h.repository.save()
        runCurrent()

        assertTrue(result is DbOpResult.Refused)
        assertTrue(h.engine.sent.isEmpty())
    }

    @Test
    fun `a save goes out once the load has finished`() = dbTest { h ->
        runCurrent()
        emit(h, "MESSAGE DATABASE LOAD START rapfi.db")
        emit(h, "MESSAGE DATABASE LOAD DONE")
        runCurrent()
        h.engine.sent.clear()

        val result = h.repository.save()
        runCurrent()

        assertEquals(DbOpResult.Sent, result)
        assertEquals(listOf("yxsavedatabase"), h.engine.sent)
    }

    /**
     * "No load seen" used to allow the save, on the theory that the engine might
     * have read the file before this connection existed. With the server's
     * `enable_by_default = false` that is backwards: an engine that has not
     * reported a load holds *no* database, and saving would write nothing over
     * everything. A person asking for it gets the database attached instead.
     */
    @Test
    fun `no database loaded attaches one instead of saving`() = dbTest { h ->
        runCurrent()
        h.engine.sent.clear()

        assertTrue(h.repository.save() is DbOpResult.Refused)
        runCurrent()

        assertEquals(listOf("INFO usedatabase 0", "INFO usedatabase 1"), h.engine.sent)
    }

    /** …but the timer must never attach: that reloads the whole file into the
     *  engine, and on a timer it is session 48's RAM exhaustion on a loop. */
    @Test
    fun `the auto-save timer never attaches a database`() = dbTest(
        settings = AppSettings(dbAutoSave = true, dbAutoSaveMinutes = 1),
    ) { h ->
        runCurrent()
        h.engine.sent.clear()

        advanceTimeBy(70_000)
        runCurrent()

        assertTrue(h.engine.sent.isEmpty())
    }

    /** A save the engine has begun rewrites the whole file; a second one on top
     *  of it interleaves into a truncated result. */
    @Test
    fun `a save is refused while the previous one is still running`() = dbTest { h ->
        runCurrent()
        emit(h, "MESSAGE DATABASE LOAD START rapfi.db")
        emit(h, "MESSAGE DATABASE LOAD DONE")
        runCurrent()
        assertEquals(DbOpResult.Sent, h.repository.save())
        emit(h, "MESSAGE DATABASE SAVE START rapfi.db")
        runCurrent()
        h.engine.sent.clear()

        assertTrue(h.repository.save() is DbOpResult.Refused)
        runCurrent()
        assertTrue(h.engine.sent.isEmpty())

        // …and allowed again once the engine says it finished.
        emit(h, "MESSAGE DATABASE SAVE DONE")
        runCurrent()
        assertEquals(DbOpResult.Sent, h.repository.save())
    }

    /**
     * A review drives the engine directly, so the connection stays
     * `Ready` for its whole run. Without [EngineBusy] the timer read that as
     * "idle" and rewrote the file out from under a search still adding to it.
     */
    @Test
    fun `a save is refused while a review holds the engine`() = dbTest { h ->
        runCurrent()
        emit(h, "MESSAGE DATABASE LOAD START rapfi.db")
        emit(h, "MESSAGE DATABASE LOAD DONE")
        runCurrent()
        h.busy.acquire(EngineBusy.REVIEW)
        h.engine.sent.clear()

        assertTrue(h.repository.save() is DbOpResult.Refused)
        runCurrent()
        assertTrue(h.engine.sent.isEmpty())

        h.busy.release(EngineBusy.REVIEW)
        assertEquals(DbOpResult.Sent, h.repository.save())
    }

    /**
     * The on-device engine carries DB1 · DB4: a save writes `<file>.tmp` beside
     * the search and swaps it in, so neither waits for the other — a save during
     * an analysis or a review goes out.
     */
    @Test
    fun `the on-device engine saves during a search`() = dbTest { h ->
        h.engine.local = true
        runCurrent()
        emit(h, "MESSAGE DATABASE LOAD START rapfi.db")
        emit(h, "MESSAGE DATABASE LOAD DONE")
        runCurrent()
        h.engine.stateFlow.value = ConnectionState.Thinking
        h.busy.acquire(EngineBusy.REVIEW)
        runCurrent()
        h.engine.sent.clear()

        assertEquals(DbOpResult.Sent, h.repository.save())
        runCurrent()
        assertEquals(listOf("yxsavedatabase"), h.engine.sent)
    }

    /** …the server's upstream Rapfi still stops a search for a save, or drops it. */
    @Test
    fun `the server engine still waits for the search`() = dbTest { h ->
        runCurrent()
        emit(h, "MESSAGE DATABASE LOAD START rapfi.db")
        emit(h, "MESSAGE DATABASE LOAD DONE")
        runCurrent()
        h.engine.stateFlow.value = ConnectionState.Thinking
        runCurrent()
        h.engine.sent.clear()

        assertTrue(h.repository.save() is DbOpResult.Refused)
        runCurrent()
        assertTrue(h.engine.sent.isEmpty())
    }

    /** A new engine process holds nothing the old one told us about. */
    @Test
    fun `a dropped connection forgets that the database was loaded`() = dbTest { h ->
        runCurrent()
        emit(h, "MESSAGE DATABASE LOAD START rapfi.db")
        emit(h, "MESSAGE DATABASE LOAD DONE")
        runCurrent()

        h.engine.stateFlow.value = ConnectionState.Error("dropped")
        runCurrent()
        h.engine.stateFlow.value = ConnectionState.Ready
        runCurrent()
        h.engine.sent.clear()

        assertTrue(h.repository.save() is DbOpResult.Refused)
    }

    private suspend fun emit(h: Harness, line: String) {
        h.engine.responseFlow.emit(ResponseParser.parse(line, coord))
    }

    private fun pack(text: String): Int = text.fold(0) { acc, c -> (acc shl 8) or c.code }

    // ---- library L5-4 -------------------------------------------------------

    @Test
    fun `compact folds under the save's rules and never attaches`() = dbTest { h ->
        runCurrent()
        h.engine.sent.clear()
        // Nothing loaded: refused, and no attach either (unlike a person's save).
        assertTrue(h.repository.compact() is DbOpResult.Refused)
        runCurrent()
        assertTrue(h.engine.sent.isEmpty())

        emit(h, "MESSAGE DATABASE LOAD START /x/library/a.db")
        emit(h, "MESSAGE DATABASE LOAD DONE")
        runCurrent()
        assertEquals(DbOpResult.Sent, h.repository.compact())
        runCurrent()
        assertEquals(listOf("yxcompactdatabase"), h.engine.sent)
    }

    @Test
    fun `file state follows the engine's load and save lines`() = dbTest { h ->
        runCurrent()
        assertEquals(DbFileState(), h.repository.fileState.value)
        emit(h, "MESSAGE DATABASE LOAD START /x/library/a.db")
        runCurrent()
        assertEquals(DbFileState(loaded = false, loading = true), h.repository.fileState.value)
        emit(h, "MESSAGE DATABASE LOAD DONE")
        runCurrent()
        assertEquals(DbFileState(loaded = true), h.repository.fileState.value)
        emit(h, "MESSAGE DATABASE SAVE START /x/library/a.db")
        runCurrent()
        assertEquals(DbFileState(loaded = true, saving = true), h.repository.fileState.value)
        emit(h, "MESSAGE DATABASE SAVE DONE")
        runCurrent()
        assertEquals(DbFileState(loaded = true, saving = false), h.repository.fileState.value)
        emit(h, "MESSAGE DATABASE LOAD START /x/library/b.db")
        emit(h, "ERROR Failed to create yixindb database: /x/library/b.db")
        runCurrent()
        assertEquals(DbFileState(), h.repository.fileState.value)
        h.engine.stateFlow.value = ConnectionState.Disconnected
        runCurrent()
        assertEquals(DbFileState(), h.repository.fileState.value)
    }
}
