package dev.gomoku.zenyth.data.game

import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.AppSettings
import dev.gomoku.zenyth.core.model.BoardMode
import dev.gomoku.zenyth.core.model.BoardSessions
import dev.gomoku.zenyth.core.model.SavedBoard
import dev.gomoku.zenyth.core.model.ClockSide
import dev.gomoku.zenyth.core.model.ComputerSide
import dev.gomoku.zenyth.core.model.GameClock
import dev.gomoku.zenyth.core.model.GameEnd
import dev.gomoku.zenyth.core.model.GamePrompt
import dev.gomoku.zenyth.core.model.GameResult
import dev.gomoku.zenyth.core.model.GameState
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.MoveCursor
import dev.gomoku.zenyth.core.model.OpeningProtocol
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.Referee
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.core.model.Swap2Choice
import dev.gomoku.zenyth.core.model.T10Choice
import dev.gomoku.zenyth.core.model.T10State
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.core.model.TapResult
import dev.gomoku.zenyth.core.model.Taraguchi10
import dev.gomoku.zenyth.core.model.t10Ask
import dev.gomoku.zenyth.core.model.t10EngineDue
import dev.gomoku.zenyth.core.model.t10Step
import dev.gomoku.zenyth.domain.engine.EngineCommand
import dev.gomoku.zenyth.domain.engine.EngineResponse
import dev.gomoku.zenyth.domain.engine.Taraguchi10Player
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.GameRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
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
import kotlin.random.Random

/**
 * The game state machine, ported from the desktop.
 *
 * Three pieces of main.c between them define every behaviour here:
 * `on_button_press_windowmain` (2656) decides what a tap means,
 * `iochannelout_watch` (13340) applies what the engine sends back, and the four
 * swap dialogs (2339-2522) carry the opening negotiations. Where a desktop
 * dialog blocks, this raises a [GamePrompt] instead and continues when the
 * answer arrives.
 */
@Singleton
class GameRepositoryImpl @Inject constructor(
    private val engine: EngineRepository,
    private val settingsRepository: SettingsRepository,
    @IoDispatcher io: CoroutineDispatcher,
    private val sessions: BoardSessionStore = BoardSessionStore.NONE,
    private val openingLines: OpeningLines = OpeningLines.NONE,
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

    private val settings: AppSettings get() = settingsRepository.settings.value

    /** The rule the board was last judged under. */
    private var judgedRule: Int? = null

    /** Last computer-side value taken from the settings, to tell user edits from swaps. */
    private var seededSide: ComputerSide? = null

    @Volatile
    private var analyzing = false

    // ---- the two tabs (Zenyth Web per-tab boards) ------------------------------

    /** One tab's board while the other is on screen. */
    private data class Slot(
        val position: Position,
        val future: List<Move>,
        val state: GameState,
        val name: String?,
    )

    private var currentMode: BoardMode = sessions.defaultMode
    private val _mode = MutableStateFlow(currentMode)
    override val mode: StateFlow<BoardMode> = _mode.asStateFlow()

    /** The game while the analysis tab is open. */
    private var parkedGame: Slot? = null

    /** The analysis board while the game tab is open. */
    private var parkedAnalysis: Slot? = null

    /** The game line the analysis board forked from. */
    private var analysisBase: List<Move>? = null

    private val _gameName = MutableStateFlow<String?>(null)
    override val gameName: StateFlow<String?> = _gameName.asStateFlow()

    private var saveJob: Job? = null

    init {
        restoreSessions()
        scope.launch {
            settingsRepository.settings.collect { s -> onSettings(s) }
        }
        scope.launch {
            engine.responses.collect { onResponse(it) }
        }
        // The desktop runs its clock off a GTK timeout; 250 ms is close enough to
        // keep the seconds honest, and it only runs while a game is on the clock.
        scope.launch {
            while (true) {
                delay(TICK_MS)
                tick()
            }
        }
    }

    /** Stops the ticker and collectors (tests; the app keeps the singleton alive). */
    fun shutdown() {
        scope.cancel()
    }

    // ---- settings mirror ----------------------------------------------------

    private suspend fun onSettings(s: AppSettings) {
        val side = s.computerSide
        val sideChanged = side != seededSide
        if (sideChanged) seededSide = side
        val sizeChanged = s.boardSize != _position.value.size
        fun seeded(it: GameState) = it.copy(
            computerSide = if (sideChanged) side else it.computerSide,
            opening = s.opening,
            clock = it.clock.withLimits(GameClock.fromSettings(s)),
        )
        // The analysis board plays no colours and negotiates no opening; the
        // settings belong to the game, wherever it is parked.
        if (currentMode == BoardMode.GAME) {
            _state.update { seeded(it) }
        } else {
            parkedGame = parkedGame?.let { it.copy(state = seeded(it.state)) }
        }
        // Board size and rule are baked into the engine by START, and the desktop
        // starts a fresh game for either (`isneedrestart`, plus a new board).
        if (sizeChanged) {
            _position.value = Position(size = s.boardSize)
            _future.value = emptyList()
            parkedGame = null
            parkedAnalysis = null
            analysisBase = null
            newGame(resetClock = true)
        }
        // The stones stay; whether six wins and where Black may not play do not.
        val ruleChanged = judgedRule != null && judgedRule != s.engineRule
        judgedRule = s.engineRule
        if (ruleChanged && !sizeChanged) afterPositionChange()
    }

    // ---- taps ---------------------------------------------------------------

    override suspend fun tap(cell: Move): TapResult {
        val s = _state.value
        val pos = _position.value
        if (!cell.isInside(pos.size)) return TapResult.Ignored
        // The desktop swallows clicks while the engine thinks and after the game
        // is decided (main.c:2663 / 2676).
        if (s.thinking) return TapResult.Rejected(tr("엔진이 생각 중입니다", "The engine is thinking", "引擎正在思考", "エンジンが考えています"))
        if (s.over) return TapResult.Rejected(tr("대국이 끝났습니다 — 무르거나 새 대국을 시작하세요", "The game is over — undo or start a new game", "对局已结束，请悔棋或开始新对局", "対局は終わりました — 待ったをするか、新しい対局を始めてください"))

        t10Tap(cell)?.let { return it }

        val occupied = pos.moves.contains(cell)

        // Swap2: the opening three (or five) stones are placed by hand.
        if (s.opening == OpeningProtocol.SWAP2 &&
            (pos.moves.size < 3 || (pos.moves.size < 5 && !s.swapDone))
        ) {
            return if (occupied) TapResult.Ignored else swap2Tap(cell)
        }

        // A tap while the engine is on move means "go ahead" (main.c:2725).
        if (!s.offeringFifth && engineOnMove(s, pos) && openingLetsEngineMove(s, pos)) {
            if (s.opening == OpeningProtocol.SWAP_FIRST && pos.moves.isEmpty() &&
                s.computerSide != ComputerSide.BOTH
            ) {
                // The desktop opens this rule with a canned move and then asks
                // the human whether to take over (main.c:2731).
                _state.update { it.copy(needsRestart = true) }
                place(SWAP_FIRST_OPENING)
                prompt(GamePrompt.Swap())
                return TapResult.Placed
            }
            engineTurn(pushWholeBoard = true)
            return TapResult.Ignored
        }

        if (occupied) {
            // Soosorv: choosing one of the fifth moves on offer (main.c:2752).
            if (s.opening == OpeningProtocol.SOOSORV && s.offeringFifth &&
                s.computerSide != ComputerSide.WHITE && moveNumberOf(pos, cell) >= 4
            ) {
                _state.update { it.copy(needsRestart = true, offeringFifth = false) }
                rewindTo(4)
                place(cell)
                log(tr("5수 선택: ${cell.label(pos.size)}", "5th move chosen: ${cell.label(pos.size)}", "选定第5手: ${cell.label(pos.size)}", "5手目の選択: ${cell.label(pos.size)}"))
                return TapResult.Placed
            }
            return TapResult.Ignored
        }

        // Renju forbidden point: refused, exactly like the desktop's dialog.
        if (!s.offeringFifth && pos.sideToMove == StoneColor.BLACK && cell in _forbidden.value) {
            prompt(GamePrompt.Forbidden(cell))
            return TapResult.Rejected(tr("금수입니다 (${cell.label(pos.size)})", "Forbidden point (${cell.label(pos.size)})", "禁手 (${cell.label(pos.size)})", "禁手です (${cell.label(pos.size)})"))
        }

        place(cell)
        val handled = openingAfterHumanMove(cell)
        val next = _state.value
        if (!next.over && !handled && openingLetsEngineMove(next, _position.value) &&
            engineOnMove(next, _position.value)
        ) {
            addIncrement(ClockSide.HUMAN)
            if (next.needsRestart) engineTurn(pushWholeBoard = true) else engineTurn(false, cell)
        }
        return TapResult.Placed
    }

    /** The Swap2 opening: two stones, judge, two more, judge (main.c:2683). */
    private suspend fun swap2Tap(cell: Move): TapResult {
        val s = _state.value
        val n = _position.value.moves.size
        val enginePlaysBlack = s.computerSide.plays(StoneColor.BLACK)
        val enginePlaysWhite = s.computerSide.plays(StoneColor.WHITE)
        return when {
            n < 2 && !enginePlaysBlack -> {
                place(cell)
                TapResult.Placed
            }
            n == 2 && !enginePlaysBlack -> {
                place(cell)
                askEngine(EngineCommand.YxSwap2Step(2))
                TapResult.Placed
            }
            n == 3 && !enginePlaysWhite && !s.swapDone -> {
                place(cell)
                TapResult.Placed
            }
            n == 4 && !enginePlaysWhite && !s.swapDone -> {
                place(cell)
                askEngine(EngineCommand.YxSwap2Step(3))
                TapResult.Placed
            }
            else -> TapResult.Ignored
        }
    }

    /**
     * Opening bookkeeping after a human stone, returning true when it already
     * handed the position to the engine (the desktop's `flag`).
     */
    private suspend fun openingAfterHumanMove(cell: Move): Boolean {
        val s = _state.value
        val pos = _position.value
        val n = pos.moves.size
        var handled = false

        if (s.opening == OpeningProtocol.SWAP_FIRST && n == 1 &&
            s.computerSide != ComputerSide.NONE
        ) {
            // The desktop flips a coin on the two borderline openings (main.c:2777).
            if (Referee.swapAfterFirstMove(cell, pos.size, Random.nextBoolean())) {
                applySwapSides()
                prompt(GamePrompt.SwapInfo)
            }
        }

        if (s.opening == OpeningProtocol.SOOSORV && n == 3 && s.computerSide != ComputerSide.BLACK) {
            if (!Referee.openingAreaOk(pos.moves, pos.size)) {
                newGame(resetClock = false)
                prompt(GamePrompt.IllegalOpening)
                return true
            }
        }
        if (s.opening == OpeningProtocol.SOOSORV && n == 3 &&
            s.computerSide != ComputerSide.NONE && s.computerSide != ComputerSide.BLACK
        ) {
            addIncrement(ClockSide.HUMAN)
            engine.send(EngineCommand.YxSoosorvStep(2, moves = pos.moves))
            handled = true
        }
        if (s.opening == OpeningProtocol.SOOSORV && n == 4 &&
            s.computerSide != ComputerSide.NONE && s.computerSide != ComputerSide.WHITE
        ) {
            // The desktop asks for N here and sends step 4 with the answer.
            prompt(GamePrompt.FifthCount)
            handled = true
        }
        if (s.opening == OpeningProtocol.SOOSORV && n in 5..(4 + s.fifthCount) &&
            s.computerSide != ComputerSide.NONE && s.computerSide != ComputerSide.BLACK
        ) {
            if (!s.fifthStageDone) _state.update { it.copy(offeringFifth = true) }
            if (_state.value.offeringFifth) handled = true
        }
        if (s.opening == OpeningProtocol.SOOSORV && n == 4 + s.fifthCount &&
            s.computerSide != ComputerSide.NONE && s.computerSide != ComputerSide.BLACK &&
            !s.fifthStageDone
        ) {
            _state.update {
                it.copy(offeringFifth = false, fifthStageDone = true, needsRestart = true)
            }
            addIncrement(ClockSide.HUMAN)
            engine.send(EngineCommand.YxSoosorvStep(6, moves = _position.value.moves))
            handled = true
        }
        return handled
    }

    // ---- engine dialogue ----------------------------------------------------

    /** Is the colour to move one the engine plays? */
    private fun engineOnMove(s: GameState, pos: Position): Boolean = s.engineOwns(pos.sideToMove)

    /**
     * RIF and Soosorv have the first three moves entered by hand, so the engine
     * is not asked to move inside them (main.c:2726 / 2865).
     */
    private fun openingLetsEngineMove(s: GameState, pos: Position): Boolean =
        !s.opening.handEnteredOpening || pos.moves.size >= 3 || pos.moves.isEmpty()

    override suspend fun engineMove(): TapResult {
        val s = _state.value
        if (s.thinking) return TapResult.Rejected(tr("이미 생각 중입니다", "Already thinking", "已在思考中", "すでに考えています"))
        if (s.over) return TapResult.Rejected(tr("대국이 끝났습니다", "The game is over", "对局已结束", "対局は終わりました"))
        if (!engine.state.value.isLive) return TapResult.Rejected(tr("엔진에 연결되지 않았습니다", "Not connected to the engine", "未连接引擎", "エンジンに接続していません"))
        if (s.t10EngineDue(_position.value.moves.size)) {
            t10Advance()
            return TapResult.Placed
        }
        if (!engineOnMove(s, _position.value)) {
            return TapResult.Rejected(tr("지금은 컴퓨터 차례가 아닙니다", "It is not the computer's turn", "现在不是计算机的回合", "今はコンピュータの手番ではありません"))
        }
        engineTurn(pushWholeBoard = true)
        return TapResult.Placed
    }

    override suspend fun stopThinking() {
        if (!_state.value.thinking) return
        engine.send(EngineCommand.YxStop)
    }

    /**
     * Hand the move to the engine. The desktop always precedes it with the
     * remaining time and an optional hash clear, then either the whole board
     * (after anything that disturbed the line) or a single `TURN`.
     */
    private suspend fun engineTurn(pushWholeBoard: Boolean, lastMove: Move? = null) {
        // An analysis may still be unwinding (the tab was just switched): until
        // it has, Rapfi would drop this turn and the game would never move.
        engine.awaitIdle()
        val s = _state.value
        engine.send(EngineCommand.InfoTimeLeft(s.clock.engineTimeLeftMs()))
        if (settings.hashAutoClear) engine.send(EngineCommand.YxHashClear)
        _state.update {
            it.copy(
                thinking = true,
                clock = it.clock.start(ClockSide.COMPUTER),
                needsRestart = if (pushWholeBoard) false else it.needsRestart,
            )
        }
        if (pushWholeBoard || lastMove == null) {
            lastTurnWasSingle = false
            pushBoard(think = true)
        } else {
            lastTurnWasSingle = true
            engine.send(EngineCommand.Turn(lastMove))
        }
    }

    /**
     * Ask the engine to judge the position the human just built (Swap2 steps 2
     * and 3): the board goes over as an analysis board first, then the step.
     */
    private suspend fun askEngine(step: EngineCommand) {
        engine.awaitIdle()
        addIncrement(ClockSide.HUMAN)
        engine.send(EngineCommand.InfoTimeLeft(_state.value.clock.engineTimeLeftMs()))
        if (settings.hashAutoClear) engine.send(EngineCommand.YxHashClear)
        _state.update {
            it.copy(thinking = true, clock = it.clock.start(ClockSide.COMPUTER), needsRestart = false)
        }
        pushBoard(think = false)
        engine.send(step)
    }

    /** `send_board`: the desktop re-sends `START` before every board push. */
    private suspend fun pushBoard(think: Boolean) {
        val pos = _position.value
        engine.send(EngineCommand.Start(pos.size))
        engine.send(
            if (think) EngineCommand.Board(pos.placements())
            else EngineCommand.YxBoard(pos.placements()),
        )
    }

    /** The last engine turn went out as a single `TURN` rather than the whole board. */
    private var lastTurnWasSingle = false

    private suspend fun onResponse(response: EngineResponse) {
        // The end of an evaluation is not a move of the game.
        if (t10Reads > 0 && (response is EngineResponse.BestMove || response is EngineResponse.Error)) {
            t10Reads--
            return
        }
        when (response) {
            // `TURN x,y` on a board the engine no longer shares with us is refused
            // ("Coord is not valid or empty") and no move ever comes: the game
            // would hang on «thinking». Send the whole board once instead.
            is EngineResponse.Error -> if (_state.value.thinking && lastTurnWasSingle) {
                lastTurnWasSingle = false
                pushBoard(think = true)
            }
            is EngineResponse.BestMove -> if (_state.value.thinking) onEngineMoves(response.moves)
            is EngineResponse.OpeningMove -> onOpeningMove(response)
            is EngineResponse.OpeningSwap -> onOpeningSwap(response)
            is EngineResponse.SoosorvFifth -> onSoosorvFifth(response)
            else -> Unit
        }
    }

    /** The engine's move(s) — one, or two for a balance search (main.c:13934). */
    private suspend fun onEngineMoves(moves: List<Move>) {
        val pos = _position.value
        addIncrement(ClockSide.COMPUTER)
        _state.update { it.copy(thinking = false, clock = it.clock.start(ClockSide.HUMAN)) }
        val legal = moves.filter { it.isInside(pos.size) && !pos.moves.contains(it) }
        if (legal.isEmpty()) {
            // main.c treats an illegal answer as the end of the game (13955).
            _state.update {
                it.copy(
                    result = GameResult(GameEnd.RESIGNED, pos.sideToMove.other()),
                    log = it.log + tr("엔진이 둘 수 없는 자리를 보냈습니다", "The engine sent a move that cannot be played", "引擎发来了无法落子的位置", "エンジンが打てない場所を返しました"),
                )
            }
            return
        }
        legal.forEach { place(it) }
        val next = _state.value
        if (!next.over && engineOnMove(next, _position.value)) {
            engineTurn(pushWholeBoard = true)
        }
    }

    private suspend fun onOpeningMove(response: EngineResponse.OpeningMove) {
        place(response.move)
        when {
            response.swap2 && response.index == 3 -> {
                addIncrement(ClockSide.COMPUTER)
                _state.update { it.copy(thinking = false, clock = it.clock.start(ClockSide.HUMAN)) }
                prompt(GamePrompt.Swap2)
            }
            response.swap2 && response.index == 5 -> {
                addIncrement(ClockSide.COMPUTER)
                _state.update {
                    it.copy(
                        swapDone = true,
                        thinking = false,
                        clock = it.clock.start(ClockSide.HUMAN),
                    )
                }
                prompt(GamePrompt.Swap())
            }
            !response.swap2 && response.index == 3 -> {
                addIncrement(ClockSide.COMPUTER)
                _state.update { it.copy(thinking = false, clock = it.clock.start(ClockSide.HUMAN)) }
                prompt(GamePrompt.Swap())
            }
            !response.swap2 && response.index == 4 -> {
                // MOVE4 also carries N, and the candidates start being shown.
                addIncrement(ClockSide.COMPUTER)
                _state.update {
                    it.copy(
                        thinking = false,
                        clock = it.clock.start(ClockSide.HUMAN),
                        fifthCount = response.fifthCount ?: it.fifthCount,
                        offeringFifth = if (it.fifthStageDone) it.offeringFifth else true,
                    )
                }
                prompt(GamePrompt.Swap(fifthCount = _state.value.fifthCount))
            }
            // MOVE1/2 (and Swap2 MOVE4) are just stones on the board.
            else -> Unit
        }
    }

    private suspend fun onOpeningSwap(response: EngineResponse.OpeningSwap) {
        val pos = _position.value
        when {
            // Swap2, first question: the engine keeps white and plays on, or takes
            // black and hands the move back (main.c:13367).
            response.swap2 && response.which == 1 && !response.yes -> {
                _state.update { it.copy(swapDone = true) }
                engineTurn(pushWholeBoard = true)
            }
            response.swap2 && response.which == 1 && response.yes -> {
                addIncrement(ClockSide.COMPUTER)
                _state.update {
                    it.copy(
                        swapDone = true,
                        thinking = false,
                        clock = it.clock.start(ClockSide.HUMAN),
                    )
                }
                applySwapSides()
                prompt(GamePrompt.SwapInfo)
            }
            // Swap2, second question (main.c:13405).
            response.swap2 && response.yes -> {
                addIncrement(ClockSide.COMPUTER)
                _state.update { it.copy(thinking = false, clock = it.clock.start(ClockSide.HUMAN)) }
                log(tr("컴퓨터가 흑을 선택했습니다", "The computer chose Black", "计算机选择执黑", "コンピュータが黒を選びました"))
            }
            response.swap2 -> {
                log(tr("컴퓨터가 백을 선택했습니다", "The computer chose White", "计算机选择执白", "コンピュータが白を選びました"))
                applySwapSides()
                engineTurn(pushWholeBoard = true)
            }
            // Soosorv: yes = the engine swaps, no = continue with the next step.
            response.yes -> {
                addIncrement(ClockSide.COMPUTER)
                _state.update { it.copy(thinking = false, clock = it.clock.start(ClockSide.HUMAN)) }
                applySwapSides()
                prompt(GamePrompt.SwapInfo)
            }
            response.which == 1 -> engine.send(
                EngineCommand.YxSoosorvStep(3, moves = pos.moves),
            )
            else -> engine.send(
                EngineCommand.YxSoosorvStep(5, fifthCount = _state.value.fifthCount, moves = pos.moves),
            )
        }
    }

    private suspend fun onSoosorvFifth(response: EngineResponse.SoosorvFifth) {
        when (response.kind) {
            EngineResponse.SoosorvFifth.Kind.CHOOSE -> {
                // The engine picked one of the offered fifth moves: the board goes
                // back to four stones and its choice becomes move five (13502).
                rewindTo(4)
                response.move?.let { place(it) }
                engineTurn(pushWholeBoard = true)
            }
            EngineResponse.SoosorvFifth.Kind.REFRESH ->
                _state.update { it.copy(offeringFifth = true) }
            EngineResponse.SoosorvFifth.Kind.DONE -> {
                addIncrement(ClockSide.COMPUTER)
                _state.update {
                    it.copy(
                        fifthStageDone = true,
                        offeringFifth = if (it.fifthCount == 1) false else it.offeringFifth,
                        thinking = false,
                        clock = it.clock.start(ClockSide.HUMAN),
                    )
                }
            }
            EngineResponse.SoosorvFifth.Kind.OFFER -> response.move?.let { place(it) }
        }
    }

    // ---- prompts ------------------------------------------------------------

    override suspend fun answerSwap(yes: Boolean) {
        val s = _state.value
        val pos = _position.value
        dismissPrompt()
        addIncrement(ClockSide.HUMAN)
        if (!yes) {
            // Swap2 hands the colours over even on "no" (main.c:2485).
            if (s.opening == OpeningProtocol.SWAP2) applySwapSides()
            return
        }
        when (s.opening) {
            OpeningProtocol.SWAP2 -> engineTurn(pushWholeBoard = true)
            OpeningProtocol.SOOSORV -> {
                _state.update { it.copy(needsRestart = true) }
                applySwapSides()
                if (pos.moves.size == 3) {
                    engine.send(EngineCommand.YxSoosorvStep(3, moves = pos.moves))
                } else {
                    engine.send(
                        EngineCommand.YxSoosorvStep(5, fifthCount = s.fifthCount, moves = pos.moves),
                    )
                }
            }
            OpeningProtocol.SWAP_FIRST -> {
                _state.update { it.copy(needsRestart = true) }
                place(SWAP_FIRST_REPLY)
                applySwapSides()
            }
            else -> Unit
        }
        log(tr("교환", "Swap", "交换", "交換"))
    }

    override suspend fun answerSwap2(choice: Swap2Choice) {
        dismissPrompt()
        when (choice) {
            Swap2Choice.STAY_WHITE -> _state.update { it.copy(swapDone = true) }
            Swap2Choice.SWAP -> {
                addIncrement(ClockSide.HUMAN)
                applySwapSides()
                log(tr("교환", "Swap", "交换", "交換"))
                _state.update { it.copy(swapDone = true) }
                engineTurn(pushWholeBoard = true)
            }
            // "Add two more": the human simply places the fourth and fifth stones.
            Swap2Choice.ADD_TWO -> Unit
        }
    }

    override suspend fun answerFifthCount(count: Int) {
        dismissPrompt()
        val n = count.coerceIn(1, MAX_FIFTH)
        _state.update { it.copy(fifthCount = n) }
        addIncrement(ClockSide.HUMAN)
        engine.send(
            EngineCommand.YxSoosorvStep(4, fifthCount = n, moves = _position.value.moves),
        )
    }

    // ---- Taraguchi-10 -------------------------------------------------------

    /** The engine is working on its part of the negotiation. */
    private var t10Job: Job? = null

    /** Evaluations whose final answer [onResponse] has still to let pass. */
    @Volatile
    private var t10Reads = 0

    /** Set by tests, which want the same choices every time. */
    internal var random: Random = Random.Default

    /** A tap while the opening is negotiated; null once the game is an ordinary one. */
    private suspend fun t10Tap(cell: Move): TapResult? {
        val s = _state.value
        val pos = _position.value
        val n = pos.moves.size
        if (s.opening != OpeningProtocol.TARAGUCHI10 || n > Taraguchi10.LAST_PLY) return null
        if (s.t10EngineDue(n)) {
            if (!engine.state.value.isLive) return TapResult.Rejected(tr("엔진에 연결되지 않았습니다", "Not connected to the engine", "未连接引擎", "エンジンに接続していません"))
            t10Advance()
            return TapResult.Ignored
        }
        return when (s.t10.pending(n)) {
            is T10Step.Swap -> TapResult.Rejected(tr("판 아래에서 교환할지 먼저 고르세요", "Choose under the board whether to swap first", "请先在棋盘下方选择是否交换", "交換するかどうかを、先に盤の下で選んでください"))
            T10Step.Choice -> TapResult.Rejected(tr("판 아래에서 5수를 정하는 방법을 먼저 고르세요", "Choose under the board how move 5 is decided first", "请先在棋盘下方选择第5手的方式", "5手目の決め方を、先に盤の下で選んでください"))
            T10Step.Offer -> t10Draft(cell)
            T10Step.Pick -> {
                if (cell !in s.t10.offers) return TapResult.Rejected(tr("번호가 붙은 후보 중 하나를 고르세요", "Pick one of the numbered points", "请从带编号的候选点中选择一个", "番号の付いた候補から一つ選んでください"))
                t10Play(cell)
            }
            null -> when {
                n == Taraguchi10.LAST_PLY -> null
                cell in pos.moves -> TapResult.Ignored
                !Taraguchi10.inZone(cell, n + 1, pos.size) -> TapResult.Rejected(
                    if (n == 0) {
                        tr("첫 수는 천원에 둡니다", "Move 1 goes on the centre", "第1手必须下在天元", "1手目は天元に打ちます")
                    } else {
                        val side = 2 * n + 1
                        tr("${n + 1}수는 가운데 $side×$side 안에 둡니다", "Move ${n + 1} goes inside the central $side×$side", "第${n + 1}手必须下在中央 $side×$side 内", "${n + 1}手目は中央の ${side}×${side} の中に打ちます")
                    },
                )
                else -> t10Play(cell)
            }
        }
    }

    private suspend fun t10Play(cell: Move): TapResult {
        addIncrement(ClockSide.HUMAN)
        _state.update { it.copy(needsRestart = true, t10 = it.t10.copy(note = null)) }
        place(cell)
        t10Advance()
        return TapResult.Placed
    }

    /** Puts a fifth-move candidate down, or takes it back. */
    private fun t10Draft(cell: Move): TapResult {
        val four = _position.value.moves
        val draft = _state.value.t10.draft
        val next = when {
            cell in four -> return TapResult.Ignored
            cell in draft -> draft - cell
            draft.size >= Taraguchi10.OFFERS -> return TapResult.Rejected(tr("후보 열 개를 다 골랐습니다", "All ten candidates are down", "十个候选点已选满", "候補を10個選び終えました"))
            !Taraguchi10.offerAllowed(four, draft, cell, _position.value.size) ->
                return TapResult.Rejected(tr("이미 고른 후보와 대칭인 자리입니다", "That point mirrors a candidate already down", "该点与已选候选点对称", "選んだ候補と対称の場所です"))
            else -> draft + cell
        }
        _state.update { it.copy(t10 = it.t10.copy(draft = next)) }
        return TapResult.Ignored
    }

    override suspend fun answerT10(choice: T10Choice) {
        val s = _state.value
        val step = s.t10Ask(_position.value.moves.size) ?: return
        when (step) {
            is T10Step.Swap -> when (choice) {
                T10Choice.SWAP -> t10Settle(step, swap = true, byEngine = false)
                T10Choice.KEEP -> t10Settle(step, swap = false, byEngine = false)
                else -> return
            }
            T10Step.Choice -> when (choice) {
                T10Choice.SWAP -> t10Settle(step, swap = true, byEngine = false)
                T10Choice.ONE -> t10Settle(step, swap = false, byEngine = false)
                T10Choice.TEN -> t10Settle(step, swap = false, byEngine = false, option = 2)
                else -> return
            }
            T10Step.Offer -> {
                if (choice != T10Choice.OFFER || s.t10.draft.size < Taraguchi10.OFFERS) return
                _state.update { it.copy(t10 = it.t10.copy(offers = it.t10.draft, draft = emptyList(), note = null)) }
            }
            T10Step.Pick -> return
        }
        addIncrement(ClockSide.HUMAN)
        t10Advance()
    }

    /** Records a decision, hands the colours over if it was a swap, and says so. */
    private suspend fun t10Settle(step: T10Step, swap: Boolean, byEngine: Boolean, option: Int = 1) {
        if (swap && (_state.value.computerSide == ComputerSide.BLACK || _state.value.computerSide == ComputerSide.WHITE)) {
            applySwapSides()
        }
        val side = _state.value.computerSide.label
        val note = when {
            swap && byEngine -> tr("$side · 컴퓨터가 색을 바꿨습니다", "$side · the computer swapped", "$side · 计算机交换了执子", "${side} · コンピュータが色を交換しました")
            swap -> tr("$side · 색을 바꿨습니다", "$side · swapped", "$side · 已交换执子", "${side} · 色を交換しました")
            !byEngine -> null
            option == 2 -> tr("컴퓨터가 5수 후보 열 개를 냅니다", "The computer offers ten fifth moves", "计算机提供十个第5手候选点", "コンピュータが5手目の候補を10個出します")
            else -> tr("컴퓨터가 색을 그대로 둡니다", "The computer keeps the colours", "计算机选择不交换", "コンピュータは色を変えません")
        }
        _state.update {
            it.copy(
                needsRestart = true,
                t10 = when (step) {
                    is T10Step.Swap -> it.t10.copy(decided = step.after, note = note)
                    else -> it.t10.copy(decided = 4, option = option, note = note)
                },
            )
        }
        note?.let(::log)
    }

    /** Lets the engine do whatever the negotiation wants of it next, up to the player's turn. */
    private suspend fun t10Advance() {
        val s = _state.value
        val pos = _position.value
        if (s.opening != OpeningProtocol.TARAGUCHI10 || s.over || s.thinking || !engine.state.value.isLive) return
        if (!s.t10EngineDue(pos.moves.size)) {
            if (s.t10Step(pos.moves.size) == null && pos.moves.size >= Taraguchi10.LAST_PLY && engineOnMove(s, pos)) {
                engineTurn(pushWholeBoard = true)
            }
            return
        }
        lastTurnWasSingle = false
        _state.update { it.copy(thinking = true, needsRestart = true, clock = it.clock.start(ClockSide.COMPUTER)) }
        t10Job = scope.launch {
            val player = Taraguchi10Player(openingLines.fifthMoves(), pos.size, random) { moves, lines, nodes ->
                t10Reads++
                val read = engine.evaluate(pos.copy(moves = moves), lines, nodes)
                // No final answer came, so none is left to let pass.
                if (read == null) t10Reads = 0
                read?.pvs?.sortedBy { it.index }
            }
            while (_state.value.t10EngineDue(_position.value.moves.size) && engine.state.value.isLive) {
                // Two steps in a row (a swap, then a stone) should be seen as two.
                delay(T10_PACE_MS)
                t10EngineStep(player)
            }
            t10Job = null
            addIncrement(ClockSide.COMPUTER)
            _state.update { it.copy(thinking = false, clock = it.clock.start(ClockSide.HUMAN)) }
            if (!_state.value.t10EngineDue(_position.value.moves.size)) t10Advance()
        }
    }

    private suspend fun t10EngineStep(player: Taraguchi10Player) {
        val moves = _position.value.moves
        when (val step = _state.value.t10.pending(moves.size)) {
            is T10Step.Swap -> t10Settle(step, player.wantsSwap(moves), byEngine = true)
            T10Step.Choice -> if (player.wantsSwap(moves)) {
                t10Settle(step, swap = true, byEngine = true)
            } else {
                t10Settle(step, swap = false, byEngine = true, option = if (player.offersTen()) 2 else 1)
            }
            T10Step.Offer -> {
                val offers = player.offers(moves)
                _state.update { it.copy(t10 = it.t10.copy(offers = offers)) }
            }
            T10Step.Pick -> place(player.pick(moves, _state.value.t10.offers))
            null -> place(
                if (moves.isEmpty()) (_position.value.size / 2).let { Move(it, it) } else player.zoneMove(moves),
            )
        }
    }

    /** The board is about to change under the engine's part of the negotiation: drop it. */
    private suspend fun t10Abandon() {
        val job = t10Job ?: return
        job.cancelAndJoin()
        t10Job = null
        t10Reads = 0
        _state.update { it.copy(thinking = false, clock = it.clock.start(ClockSide.HUMAN)) }
    }

    override suspend fun offerDraw() {
        t10Abandon()
        engine.send(EngineCommand.YxDraw)
        _state.update {
            it.copy(
                result = GameResult(GameEnd.DRAW_AGREED, null),
                thinking = false,
                clock = it.clock.stop(),
                log = it.log + tr("무승부를 제안했습니다 (yxdraw)", "Offered a draw (yxdraw)", "已提和 (yxdraw)", "引き分けを提案しました (yxdraw)"),
            )
        }
    }

    override suspend fun resign() {
        t10Abandon()
        val loser = _position.value.sideToMove
        engine.send(EngineCommand.YxResign)
        _state.update {
            it.copy(
                result = GameResult(GameEnd.RESIGNED, loser.other()),
                thinking = false,
                clock = it.clock.stop(),
                log = it.log + tr("기권했습니다 (yxresign)", "Resigned (yxresign)", "已认输 (yxresign)", "投了しました (yxresign)"),
            )
        }
    }

    override fun dismissPrompt() {
        _state.update { it.copy(prompt = null) }
    }

    private fun prompt(prompt: GamePrompt) {
        _state.update { it.copy(prompt = prompt) }
    }

    // ---- game / navigation --------------------------------------------------

    override suspend fun newGame(resetClock: Boolean) {
        t10Abandon()
        val s = settings
        _position.value = Position(size = s.boardSize)
        _future.value = emptyList()
        _forbidden.value = emptyList()
        _gameName.value = null
        _state.update {
            val clock = if (resetClock) {
                GameClock.fromSettings(s).copy(running = ClockSide.HUMAN)
            } else {
                it.clock
            }
            it.copy(
                thinking = false,
                result = null,
                prompt = null,
                // The rule may have been changed a moment ago, ahead of [onSettings].
                opening = if (currentMode == BoardMode.GAME) s.opening else it.opening,
                t10 = T10State(),
                clock = clock,
                needsRestart = true,
                swapDone = false,
                offeringFifth = false,
                fifthStageDone = false,
                fifthCount = 1,
                log = if (resetClock) emptyList() else it.log,
            )
        }
        if (resetClock) startOpening()
        refreshForbidden()
    }

    /**
     * The opening protocols where the engine moves first have to be kicked off
     * (`new_game_resetclock`, main.c:4263).
     */
    private suspend fun startOpening() {
        val s = _state.value
        if (s.computerSide != ComputerSide.BLACK) return
        when (s.opening) {
            OpeningProtocol.SWAP2 -> {
                _state.update { it.copy(thinking = true, clock = it.clock.start(ClockSide.COMPUTER)) }
                engine.send(EngineCommand.YxSwap2Step(1))
            }
            OpeningProtocol.SOOSORV -> {
                _state.update { it.copy(thinking = true, clock = it.clock.start(ClockSide.COMPUTER)) }
                engine.send(EngineCommand.YxSoosorvStep(1))
            }
            OpeningProtocol.TARAGUCHI10 -> t10Advance()
            else -> Unit
        }
    }

    override suspend fun setComputerSide(side: ComputerSide) {
        seededSide = side
        _state.update { it.copy(computerSide = side, needsRestart = true) }
        // Both at once: between two writes the settings would name both colours or neither,
        // and [onSettings] would take that for the user's choice.
        settingsRepository.update {
            it.copy(computerBlack = side.plays(StoneColor.BLACK), computerWhite = side.plays(StoneColor.WHITE))
        }
        refreshForbidden()
    }

    /** The desktop's paired `change_side_menu` calls: the engine takes the other colour. */
    private suspend fun applySwapSides() {
        setComputerSide(_state.value.computerSide.swapped())
    }

    override suspend fun undo() = jumpTo(_position.value.moves.size - 1)
    override suspend fun redo() = jumpTo(_position.value.moves.size + 1)
    override suspend fun toStart() = jumpTo(0)
    override suspend fun toEnd() = jumpTo(Int.MAX_VALUE)

    override suspend fun jumpTo(index: Int) {
        t10Abandon()
        if (_state.value.thinking) stopThinking()
        val pos = _position.value
        val (played, tail) = MoveCursor.splitAt(pos.moves + _future.value, index)
        if (played.size == pos.moves.size) return
        _position.value = pos.copy(moves = played)
        _future.value = tail
        // The engine still holds the old line: its next turn gets the whole board.
        _state.update { it.copy(needsRestart = true, t10 = T10State.at(played.size)) }
        afterPositionChange()
    }

    override suspend fun loadLine(moves: List<Move>, name: String?) {
        replaceLine(moves)
        _gameName.value = name
    }

    override suspend fun setMode(mode: BoardMode) {
        if (mode == currentMode) return
        t10Abandon()
        val st = _state.value
        // Leaving the game abandons the move the engine was working on: the stop
        // is sent, and its reply finds `thinking` off and is dropped.
        if (st.thinking) engine.send(EngineCommand.YxStop)
        val current = Slot(
            _position.value,
            _future.value,
            st.copy(thinking = false, clock = st.clock.stop()),
            _gameName.value,
        )
        val next: Slot
        if (mode == BoardMode.ANALYSIS) {
            parkedGame = current
            val reuse = parkedAnalysis?.takeIf {
                analysisBase == current.position.moves && it.position.size == current.position.size
            }
            next = reuse ?: Slot(current.position, current.future, analysisState(), current.name)
            analysisBase = current.position.moves
            parkedAnalysis = null
        } else {
            parkedAnalysis = current
            val game = parkedGame ?: freshGame()
            parkedGame = null
            val resumed = if (game.state.active && !game.state.over) {
                game.state.copy(clock = game.state.clock.start(ClockSide.HUMAN))
            } else {
                game.state
            }
            next = game.copy(state = resumed)
        }
        currentMode = mode
        _mode.value = mode
        _position.value = next.position
        _future.value = next.future
        // Analysis, database queries and forbidden checks all put their own
        // board into the engine; the game's next turn must send its own.
        _state.value = next.state.copy(needsRestart = true)
        _gameName.value = next.name
        refreshForbidden()
        persist()
    }

    override suspend fun takeParkedGame(): SavedBoard? {
        val slot = parkedGame ?: return null
        parkedGame = null
        persist()
        val moves = slot.position.moves
        if (moves.isEmpty()) return null
        return SavedBoard.of(slot.position.size, moves, slot.future, slot.state.result, slot.name)
    }

    /** The analysis board: no colours for the engine, no opening protocol. */
    private fun analysisState() = GameState(
        computerSide = ComputerSide.NONE,
        opening = OpeningProtocol.NONE,
        needsRestart = true,
    )

    private fun freshGame(): Slot {
        val s = settings
        return Slot(
            Position(size = s.boardSize),
            emptyList(),
            GameState(
                computerSide = s.computerSide,
                opening = s.opening,
                clock = GameClock.fromSettings(s),
            ),
            null,
        )
    }

    /** Back to the boards of the last session (Zenyth Web autosave). */
    private fun restoreSessions() {
        val saved = sessions.load()
        if (saved != null) {
            currentMode = runCatching { BoardMode.valueOf(saved.mode) }.getOrDefault(sessions.defaultMode)
            _mode.value = currentMode
        }
        val s = settings
        fun gameSlot(b: SavedBoard) = Slot(
            Position(b.size, b.moves()),
            b.future(),
            GameState(
                computerSide = s.computerSide,
                opening = s.opening,
                clock = GameClock.fromSettings(s),
                result = b.result(),
                t10 = T10State.at(b.moves().size),
            ),
            b.name,
        )
        fun analysisSlot(b: SavedBoard) =
            Slot(Position(b.size, b.moves()), b.future(), analysisState().copy(result = b.result()), b.name)

        val game = saved?.game?.let(::gameSlot)
        val analysis = saved?.analysis?.let(::analysisSlot)
        analysisBase = saved?.base?.let { base ->
            val size = saved.game.size
            base.map { Move(it % size, it / size) }
        }
        val live: Slot? = if (currentMode == BoardMode.GAME) {
            parkedAnalysis = analysis
            game
        } else {
            parkedGame = game
            analysis ?: game?.let { Slot(it.position, it.future, analysisState(), it.name) }
                ?: Slot(Position(size = s.boardSize), emptyList(), analysisState(), null)
        }
        if (live != null) {
            _position.value = live.position
            _future.value = live.future
            _state.value = live.state
            _gameName.value = live.name
        }
        if (sessions !== BoardSessionStore.NONE) {
            scope.launch { _position.collect { persist() } }
            scope.launch { _future.collect { persist() } }
            // The result only: the state also carries the clock, which ticks four
            // times a second and would keep pushing the write back forever.
            scope.launch { _state.map { it.result }.distinctUntilChanged().collect { persist() } }
        }
    }

    /** Written a moment after the last change, so a burst of moves is one write. */
    private fun persist() {
        if (sessions === BoardSessionStore.NONE) return
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DELAY_MS)
            sessions.save(snapshotSessions())
        }
    }

    private fun snapshotSessions(): BoardSessions {
        val st = _state.value
        val live = SavedBoard.of(_position.value.size, _position.value.moves, _future.value, st.result, _gameName.value)
        fun Slot.saved() = SavedBoard.of(position.size, position.moves, future, state.result, name)
        val game = if (currentMode == BoardMode.GAME) live else parkedGame?.saved() ?: SavedBoard(size = _position.value.size)
        val analysis = if (currentMode == BoardMode.ANALYSIS) live else parkedAnalysis?.saved()
        val size = _position.value.size
        return BoardSessions(
            mode = currentMode.name,
            game = game,
            analysis = analysis,
            base = analysisBase?.map { it.y * size + it.x },
        )
    }

    override suspend fun replaceLine(moves: List<Move>) {
        t10Abandon()
        if (_state.value.thinking) stopThinking()
        _position.value = _position.value.copy(moves = moves)
        _future.value = emptyList()
        _state.update { it.copy(needsRestart = true, t10 = T10State.at(moves.size)) }
        afterPositionChange()
    }

    /** Drop back to [count] stones, as the desktop's repeated `change_piece` does. */
    private fun rewindTo(count: Int) {
        val pos = _position.value
        if (pos.moves.size <= count) return
        _position.value = pos.copy(moves = pos.moves.take(count))
    }

    private fun place(cell: Move) {
        val pos = _position.value
        if (pos.moves.contains(cell) || !cell.isInside(pos.size)) return
        _future.value = MoveCursor.tailAfter(_future.value, cell)
        _position.value = pos.play(cell)
        judge()
        refreshForbidden()
    }

    private fun afterPositionChange() {
        judge()
        refreshForbidden()
    }

    /** Win/draw check after every board change (the desktop does it in make_move). */
    private fun judge() {
        val pos = _position.value
        val result = Referee.result(pos.moves, pos.size, settings.allowsOverlineWin)
        _state.update {
            when {
                result != null && it.result != result -> it.copy(
                    result = result,
                    thinking = false,
                    clock = it.clock.stop(),
                    log = it.log + result.describe(),
                )
                result == null && it.result != null -> it.copy(result = null)
                else -> it
            }
        }
    }

    override fun setAnalyzing(on: Boolean) {
        analyzing = on
        refreshForbidden()
    }

    /**
     * `show_forbid`: only when the human plays black and it is Black's move, on a
     * renju base rule, with the display setting on — and never during a search,
     * where the extra `YXBOARD` would disturb the engine.
     */
    private fun refreshForbidden() {
        val s = settings
        val pos = _position.value
        val st = _state.value
        val wanted = s.showForbidden && s.isRenju && !st.thinking && !analyzing &&
            // No forbidden point exists this early, and the query would cut into the negotiation.
            (st.opening != OpeningProtocol.TARAGUCHI10 || pos.moves.size > Taraguchi10.LAST_PLY) &&
            pos.sideToMove == StoneColor.BLACK && !st.computerSide.plays(StoneColor.BLACK) &&
            engine.state.value.isLive
        if (!wanted) {
            _forbidden.value = emptyList()
            return
        }
        scope.launch {
            _forbidden.value = runCatching { engine.forbidden(pos) }.getOrDefault(emptyList())
        }
    }

    // ---- clock --------------------------------------------------------------

    private fun tick() {
        val s = _state.value
        if (!s.active || s.over || s.clock.running == null) return
        val ticked = s.clock.tick(TICK_MS)
        val warn = settings.checkTimeout && !ticked.timedOutNotified && ticked.playerTimedOut()
        _state.value = s.copy(
            clock = if (warn) ticked.copy(timedOutNotified = true) else ticked,
            prompt = if (warn) GamePrompt.Timeout else s.prompt,
        )
    }

    private fun addIncrement(side: ClockSide) {
        _state.update { it.copy(clock = it.clock.addIncrement(side)) }
    }

    private fun log(text: String) {
        _state.update { it.copy(log = (it.log + text).takeLast(LOG_LIMIT)) }
    }

    private fun moveNumberOf(pos: Position, cell: Move): Int = pos.moves.indexOf(cell) + 1

    private companion object {
        const val TICK_MS = 250L
        const val SAVE_DELAY_MS = 300L
        const val LOG_LIMIT = 30
        const val T10_PACE_MS = 450L
        /** The desktop's N dialog accepts 1..8 and re-asks otherwise (main.c:3857). */
        const val MAX_FIFTH = 8

        /**
         * The canned first and second moves the desktop plays under "swap after
         * 1st move" (main.c:2733 `make_move(1, 7)` and 2468 `make_move(4, 5)`) —
         * y,x in the desktop's order.
         */
        val SWAP_FIRST_OPENING = Move(x = 7, y = 1)
        val SWAP_FIRST_REPLY = Move(x = 5, y = 4)
    }
}
