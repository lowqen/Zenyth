package dev.gomoku.zenyth.data.game

import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.AppSettings
import dev.gomoku.zenyth.core.model.BoardSessions
import dev.gomoku.zenyth.core.model.GameState
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.MoveCursor
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.Referee
import dev.gomoku.zenyth.core.model.SavedBoard
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.core.model.TapResult
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.GameRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The analysis board: places stones, judges the line, asks the engine where
 * Black may not play, and keeps it all across a restart.
 */
@Singleton
class GameRepositoryImpl @Inject constructor(
    private val engine: EngineRepository,
    private val settingsRepository: SettingsRepository,
    @IoDispatcher io: CoroutineDispatcher,
    private val sessions: BoardSessionStore = BoardSessionStore.NONE,
) : GameRepository {

    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _position = MutableStateFlow(Position(size = Move.DEFAULT_SIZE))
    override val position: StateFlow<Position> = _position.asStateFlow()

    private val _future = MutableStateFlow<List<Move>>(emptyList())
    override val future: StateFlow<List<Move>> = _future.asStateFlow()

    private val _forbidden = MutableStateFlow<List<Move>>(emptyList())
    override val forbidden: StateFlow<List<Move>> = _forbidden.asStateFlow()

    private val _state = MutableStateFlow(GameState())
    override val state: StateFlow<GameState> = _state.asStateFlow()

    private val _enginePlayed = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    override val enginePlayed: Flow<Int> = _enginePlayed.asSharedFlow()

    private val _gameName = MutableStateFlow<String?>(null)
    override val gameName: StateFlow<String?> = _gameName.asStateFlow()

    private val settings: AppSettings get() = settingsRepository.settings.value

    /** The rule the board was last judged under. */
    private var judgedRule: Int? = null

    @Volatile
    private var analyzing = false

    /** The game the old «대국» half of the board was left with; see [takeParkedGame]. */
    private var parkedGame: SavedBoard? = null

    private var saveJob: Job? = null

    init {
        restoreSessions()
        scope.launch {
            settingsRepository.settings.collect { s -> onSettings(s) }
        }
    }

    /** Stops the collectors (tests; the app keeps the singleton alive). */
    fun shutdown() {
        scope.cancel()
    }

    private suspend fun onSettings(s: AppSettings) {
        val sizeChanged = s.boardSize != _position.value.size
        if (sizeChanged) {
            parkedGame = null
            newGame()
        }
        // The stones stay; whether six wins and where Black may not play do not.
        val ruleChanged = judgedRule != null && judgedRule != s.engineRule
        judgedRule = s.engineRule
        if (ruleChanged && !sizeChanged) afterPositionChange()
    }

    // ---- stones -------------------------------------------------------------

    override suspend fun tap(cell: Move): TapResult {
        val pos = _position.value
        if (!cell.isInside(pos.size)) return TapResult.Ignored
        // The desktop swallows clicks once the game is decided (main.c:2676).
        if (_state.value.over) return TapResult.Rejected(tr("대국이 끝났습니다 — 무르거나 새 대국을 시작하세요", "The game is over — undo or start a new game", "对局已结束，请悔棋或开始新对局", "対局は終わりました — 待ったをするか、新しい対局を始めてください"))
        if (cell in pos.moves) return TapResult.Ignored
        // Renju forbidden point: refused, exactly like the desktop's dialog.
        if (pos.sideToMove == StoneColor.BLACK && cell in _forbidden.value) {
            _state.update { it.copy(forbiddenTap = cell) }
            return TapResult.Rejected(tr("금수입니다 (${cell.label(pos.size)})", "Forbidden point (${cell.label(pos.size)})", "禁手 (${cell.label(pos.size)})", "禁手です (${cell.label(pos.size)})"))
        }
        _future.value = MoveCursor.tailAfter(_future.value, cell)
        _position.value = pos.play(cell)
        afterPositionChange()
        return TapResult.Placed
    }

    override fun dismissForbidden() {
        _state.update { it.copy(forbiddenTap = null) }
    }

    override suspend fun newGame() {
        _position.value = Position(size = settings.boardSize)
        _future.value = emptyList()
        _gameName.value = null
        _state.value = GameState()
        refreshForbidden()
    }

    override suspend fun undo() = jumpTo(_position.value.moves.size - 1)
    override suspend fun redo() = jumpTo(_position.value.moves.size + 1)
    override suspend fun toStart() = jumpTo(0)
    override suspend fun toEnd() = jumpTo(Int.MAX_VALUE)

    override suspend fun jumpTo(index: Int) {
        val pos = _position.value
        val (played, tail) = MoveCursor.splitAt(pos.moves + _future.value, index)
        if (played.size == pos.moves.size) return
        _position.value = pos.copy(moves = played)
        _future.value = tail
        afterPositionChange()
    }

    override suspend fun replaceLine(moves: List<Move>) {
        _position.value = _position.value.copy(moves = moves)
        _future.value = emptyList()
        afterPositionChange()
    }

    override suspend fun loadLine(moves: List<Move>, name: String?) {
        replaceLine(moves)
        _gameName.value = name
    }

    override suspend fun playEngineMoves(moves: List<Move>) {
        replaceLine(_position.value.moves + moves)
        _enginePlayed.emit(_position.value.moves.size)
    }

    // ---- judging ------------------------------------------------------------

    private fun afterPositionChange() {
        judge()
        refreshForbidden()
    }

    /** Win/draw check after every board change (the desktop does it in make_move). */
    private fun judge() {
        val pos = _position.value
        val result = Referee.result(pos.moves, pos.size, settings.allowsOverlineWin)
        _state.update { it.copy(result = result) }
    }

    override fun setAnalyzing(on: Boolean) {
        analyzing = on
        refreshForbidden()
    }

    /**
     * `show_forbid`: only when it is Black's move on a renju base rule with the
     * display setting on — and never during a search, where the extra `YXBOARD`
     * would disturb the engine.
     */
    private fun refreshForbidden() {
        val s = settings
        val pos = _position.value
        val wanted = s.showForbidden && s.isRenju && !analyzing &&
            pos.sideToMove == StoneColor.BLACK && engine.state.value.isLive
        if (!wanted) {
            _forbidden.value = emptyList()
            return
        }
        scope.launch {
            _forbidden.value = runCatching { engine.forbidden(pos) }.getOrDefault(emptyList())
        }
    }

    // ---- across a restart (Zenyth Web autosave) -------------------------------

    override suspend fun takeParkedGame(): SavedBoard? {
        val game = parkedGame ?: return null
        parkedGame = null
        persist()
        return game
    }

    /**
     * Until 0.16.0 the board had two halves, each with its own line. Whoever was
     * on «대국» comes back to that game, unless it was already being analysed.
     */
    private fun restoreSessions() {
        val saved = sessions.load() ?: BoardSessions()
        val game = saved.game.takeIf { it.moves.isNotEmpty() }
        val analysis = saved.analysis
        parkedGame = game
        val forked = analysis != null && saved.base == saved.game.moves && analysis.size == saved.game.size
        val live = if (saved.mode == BoardSessions.OLD_GAME && !forked) saved.game else analysis ?: game
        _position.value = live?.let { Position(it.size, it.moves()) } ?: Position(size = settings.boardSize)
        _future.value = live?.future().orEmpty()
        _gameName.value = live?.name
        judge()
        if (sessions !== BoardSessionStore.NONE) {
            scope.launch { _position.collect { persist() } }
            scope.launch { _future.collect { persist() } }
            scope.launch { _state.map { it.result }.distinctUntilChanged().collect { persist() } }
        }
    }

    /** Written a moment after the last change, so a burst of moves is one write. */
    private fun persist() {
        if (sessions === BoardSessionStore.NONE) return
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DELAY_MS)
            val pos = _position.value
            sessions.save(
                BoardSessions(
                    game = parkedGame ?: SavedBoard(size = pos.size),
                    analysis = SavedBoard.of(pos.size, pos.moves, _future.value, _state.value.result, _gameName.value),
                ),
            )
        }
    }

    private companion object {
        const val SAVE_DELAY_MS = 300L
    }
}
