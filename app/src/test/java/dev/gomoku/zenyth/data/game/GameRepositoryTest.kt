package dev.gomoku.zenyth.data.game

import dev.gomoku.zenyth.core.model.AnalysisSnapshot
import dev.gomoku.zenyth.core.model.AnalyzeParams
import dev.gomoku.zenyth.core.model.AppSettings
import dev.gomoku.zenyth.core.model.BoardSessions
import dev.gomoku.zenyth.core.model.SavedBoard
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.ConsoleLine
import dev.gomoku.zenyth.core.model.EngineCapabilities
import dev.gomoku.zenyth.core.model.EngineTarget
import dev.gomoku.zenyth.core.model.EngineParams
import dev.gomoku.zenyth.core.model.LinkHealth
import dev.gomoku.zenyth.core.model.GameEnd
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.SettingsFile
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.core.model.TapResult
import dev.gomoku.zenyth.domain.engine.CoordMapper
import dev.gomoku.zenyth.domain.engine.EngineCommand
import dev.gomoku.zenyth.domain.engine.EngineResponse
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The analysis board: what a tap does, when the line is decided, where Black may
 * not play, and that it all survives a restart — also from the two boards
 * 0.16.0 kept.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GameRepositoryTest {

    private class FakeEngine : EngineRepository {
        val sent = mutableListOf<String>()
        val responseFlow = MutableSharedFlow<EngineResponse>(extraBufferCapacity = 64)
        val stateFlow = MutableStateFlow<ConnectionState>(ConnectionState.Ready)
        var forbidden: List<Move> = emptyList()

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

        override suspend fun forbidden(position: Position): List<Move> = forbidden
        override suspend fun balance(position: Position, two: Boolean, bias: Int): List<Move> =
            emptyList()

        override suspend fun stop() {
            sent += "YXSTOP"
        }
    }

    private class FakeSettings(initial: AppSettings) : SettingsRepository {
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

    private class FakeStore(var saved: BoardSessions? = null) : BoardSessionStore {
        override fun load(): BoardSessions? = saved
        override fun save(sessions: BoardSessions) {
            saved = sessions
        }
    }

    private class Harness(val engine: FakeEngine, val settings: FakeSettings, val game: GameRepositoryImpl) {
        fun labels(): List<String> = game.position.value.moves.map { it.label(game.position.value.size) }
    }

    private fun gameTest(
        config: AppSettings = AppSettings(rule = 0),
        store: BoardSessionStore = BoardSessionStore.NONE,
        body: suspend TestScope.(Harness) -> Unit,
    ) = runTest {
        val engine = FakeEngine()
        val settings = FakeSettings(config)
        val repository = GameRepositoryImpl(engine, settings, StandardTestDispatcher(testScheduler), store)
        try {
            runCurrent()
            body(Harness(engine, settings, repository))
        } finally {
            repository.shutdown()
        }
    }

    private val h8 = Move.fromLabel("H8")!!
    private val i9 = Move.fromLabel("I9")!!
    private val g7 = Move.fromLabel("G7")!!

    /** Black's five on one row, White's four on another. */
    private val won: List<Move> = (0..8).map { Move(x = 3 + it / 2, y = if (it % 2 == 0) 7 else 0) }

    private fun saved(vararg moves: Move) = SavedBoard.of(15, moves.toList(), emptyList(), null, null)

    @Test
    fun `a tap places a stone and asks the engine for nothing`() = gameTest { h ->
        assertEquals(TapResult.Placed, h.game.tap(h8))
        assertEquals(TapResult.Placed, h.game.tap(i9))
        assertEquals(TapResult.Ignored, h.game.tap(h8))
        runCurrent()
        assertEquals(listOf("H8", "I9"), h.labels())
        assertTrue(h.engine.sent.isEmpty())
    }

    @Test
    fun `the PC file's colours and opening rules leave the board free`() {
        for (rule in 3..7) {
            gameTest(AppSettings(rule = rule, computerBlack = true, computerWhite = true)) { h ->
                assertEquals(TapResult.Placed, h.game.tap(Move(0, 0)))
                assertEquals(TapResult.Placed, h.game.tap(h8))
                runCurrent()
                assertEquals(listOf("A15", "H8"), h.labels())
                assertTrue(h.engine.sent.isEmpty())
            }
        }
    }

    @Test
    fun `five in a row ends the line and undoing reopens it`() = gameTest { h ->
        won.forEach { h.game.tap(it) }
        assertEquals(GameEnd.FIVE, h.game.state.value.result?.end)
        assertEquals(StoneColor.BLACK, h.game.state.value.result?.winner)
        assertTrue(h.game.tap(Move(10, 10)) is TapResult.Rejected)

        h.game.undo()
        assertNull(h.game.state.value.result)
        // The undone move is kept for redo, like the desktop's movepath tail.
        assertEquals(1, h.game.future.value.size)
        h.game.redo()
        assertEquals(GameEnd.FIVE, h.game.state.value.result?.end)
    }

    @Test
    fun `a forbidden point is refused and explained`() =
        gameTest(AppSettings(rule = 2, showForbidden = true)) { h ->
            h.engine.forbidden = listOf(i9)
            h.game.tap(h8)
            h.game.tap(g7)
            runCurrent()
            assertTrue(h.game.tap(i9) is TapResult.Rejected)
            assertEquals(i9, h.game.state.value.forbiddenTap)
            h.game.dismissForbidden()
            assertNull(h.game.state.value.forbiddenTap)

            // Never asked for while the engine searches.
            h.game.setAnalyzing(true)
            runCurrent()
            assertTrue(h.game.forbidden.value.isEmpty())
        }

    @Test
    fun `the engine's moves join the line and are reported`() = gameTest { h ->
        val seen = mutableListOf<Int>()
        backgroundScope.launch { h.game.enginePlayed.collect { seen += it } }
        runCurrent()
        h.game.tap(h8)
        h.game.playEngineMoves(listOf(i9))
        h.game.playEngineMoves(listOf(g7, Move(0, 0)))
        h.game.replaceLine(listOf(h8))
        runCurrent()
        assertEquals(listOf(2, 4), seen)
        assertEquals(listOf("H8"), h.labels())
    }

    @Test
    fun `a new board drops the line and its name, a new size too`() = gameTest { h ->
        h.game.loadLine(listOf(h8, i9), "game")
        assertEquals("game", h.game.gameName.value)
        h.game.newGame()
        assertTrue(h.labels().isEmpty())
        assertNull(h.game.gameName.value)

        h.game.tap(h8)
        h.settings.flow.value = AppSettings(rule = 0, boardSize = 19)
        runCurrent()
        assertEquals(19, h.game.position.value.size)
        assertTrue(h.labels().isEmpty())
    }

    // ---- across a restart -----------------------------------------------------

    @Test
    fun `the board is saved and comes back`() {
        val store = FakeStore()
        gameTest(store = store) { h ->
            h.game.loadLine(listOf(h8, i9, g7), "game")
            h.game.undo()
            advanceTimeBy(1_000)
            runCurrent()
        }
        gameTest(store = store) { h ->
            assertEquals(listOf("H8", "I9"), h.labels())
            assertEquals(listOf(g7), h.game.future.value)
            assertEquals("game", h.game.gameName.value)
            assertNull(h.game.takeParkedGame())
        }
    }

    @Test
    fun `a decided line comes back decided`() =
        gameTest(store = FakeStore(BoardSessions(analysis = saved(*won.toTypedArray())))) { h ->
            assertEquals(GameEnd.FIVE, h.game.state.value.result?.end)
        }

    @Test
    fun `the old tab's game is handed over once and for good`() {
        val store = FakeStore(BoardSessions(game = saved(h8), analysis = saved()))
        gameTest(store = store) { h ->
            assertTrue(h.labels().isEmpty())
            h.game.tap(g7)
            advanceTimeBy(1_000)
            runCurrent()
            // Not taken yet: a restart must still find it.
            assertEquals(1, store.saved!!.game.moves.size)
            assertEquals(listOf(h8), h.game.takeParkedGame()?.moves())
            assertNull(h.game.takeParkedGame())
            advanceTimeBy(1_000)
            runCurrent()
        }
        assertTrue(store.saved!!.game.moves.isEmpty())
        assertEquals(1, store.saved!!.analysis!!.moves.size)
    }

    @Test
    fun `whoever was on the old tab comes back to that game`() {
        val game = saved(h8, i9)
        gameTest(store = FakeStore(BoardSessions(mode = BoardSessions.OLD_GAME, game = game))) { h ->
            assertEquals(listOf("H8", "I9"), h.labels())
        }
        // The analysis was of another line.
        gameTest(store = FakeStore(BoardSessions(BoardSessions.OLD_GAME, game, saved(g7), base = emptyList()))) { h ->
            assertEquals(listOf("H8", "I9"), h.labels())
        }
        // It was of this very game: what was explored on it is still there.
        gameTest(
            store = FakeStore(BoardSessions(BoardSessions.OLD_GAME, game, saved(h8, i9, g7), base = game.moves)),
        ) { h ->
            assertEquals(listOf("H8", "I9", "G7"), h.labels())
        }
    }
}
