package dev.gomoku.zenyth.domain.play

import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.Referee
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.domain.bots.BotCandidate
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotGameState
import dev.gomoku.zenyth.domain.bots.BotPolicy
import dev.gomoku.zenyth.domain.bots.EV_SCALE
import java.io.IOException
import kotlin.math.exp
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayState(
    /** Null until the bots are read. */
    val catalog: BotCatalog? = null,
    val setup: PlaySetup = PlaySetup(),
    val game: PlayGame? = null,
    /** The bot is choosing its move or answering the swap. */
    val thinking: Boolean = false,
    /** A hint is on its way. */
    val hinting: Boolean = false,
    /** Black's forbidden points on the player's turn; null while unknown, and then no stone may go down. */
    val forbidden: List<Move>? = null,
    /** The hint for this very position. */
    val hint: Move? = null,
    /** Black's chance in this very position, 0..1 ([PlayMode.CUSTOM]). */
    val blackWinRate: Double? = null,
    /** The engine failed; [PlaySession.retry] asks again. */
    val stalled: Boolean = false,
    /** Oldest first. */
    val records: List<PlayRecord> = emptyList(),
    /** The last finished game is on no record. */
    val recordFailed: Boolean = false,
    /** Something to tell once. */
    val notice: String? = null,
) {
    /** The swap after move 1 is the player's to decide. */
    val askSwap: Boolean get() = game?.let { it.swapPending && it.humanToMove } == true
}

/**
 * One player against one bot: whose turn it is, what the bot answers, and what is kept.
 * Port of Zenyth Web's `playStore.ts`. The board tab's own game is not touched, and the
 * bots have an engine of their own, so analysis may go on meanwhile.
 *
 * Call from one thread, the one [scope] runs on. The bot only thinks while the screen is
 * [attach]ed; away from it the engine is gone, and the game waits. The bot's draws come
 * from the game's seed, so a move asked for again comes out the same.
 */
class PlaySession(
    private val scope: CoroutineScope,
    private val store: PlayStore,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val random: Random = Random.Default,
    private val now: () -> Long = System::currentTimeMillis,
    /** 0 skips the bot's thinking time. */
    private val thinkScale: Double = 1.0,
    private val newEngine: () -> PlayEngine,
    private val loadData: suspend () -> PlayData,
) {
    private val _state = MutableStateFlow(PlayState())
    val state: StateFlow<PlayState> = _state.asStateFlow()

    private var data: PlayData? = null
    private var engine: PlayEngine? = null
    private var attached = false

    /** What goes on at this position; cancelled whenever the position changes. */
    private var turn: Job? = null
    private var hintJob: Job? = null

    init {
        scope.launch {
            val read = loadData()
            val saved = store.load()
            val known = saved.game?.takeIf { read.catalog[it.botId] != null }
            data = read
            _state.update {
                it.copy(
                    catalog = read.catalog,
                    setup = saved.setup,
                    game = known,
                    records = store.records(),
                    notice = if (saved.damaged || known != saved.game) {
                        tr("저장된 판을 이어 둘 수 없어 걷었습니다", "The saved game could not be continued", "已保存的对局无法继续")
                    } else {
                        null
                    },
                )
            }
            advance()
        }
    }

    // ---- the screen ----

    fun attach() {
        attached = true
        advance()
    }

    /** The screen is gone: stop thinking and give the engine's memory back. */
    fun detach() {
        attached = false
        stop()
        dropEngine()
    }

    fun noticeShown() = _state.update { it.copy(notice = null) }

    // ---- choosing and starting ----

    fun setSetup(setup: PlaySetup) {
        _state.update { it.copy(setup = setup) }
        save()
    }

    fun start() = begin(_state.value.setup)

    fun rematch() = begin(_state.value.game?.setup ?: _state.value.setup)

    fun nextBot() {
        val s = _state.value
        val setup = s.catalog?.next(s.game?.setup ?: s.setup) ?: return
        _state.update { it.copy(setup = setup) }
        begin(setup)
    }

    private fun begin(setup: PlaySetup) {
        val bot = data?.catalog?.chosen(setup) ?: return
        forfeit()
        val startedAt = now()
        val seed = random.nextInt()
        setGame(
            PlayGame(
                id = "${startedAt.toString(36)}-${seed.toUInt().toString(36)}",
                setup = setup,
                botId = bot.id,
                botVersion = bot.version,
                seed = seed,
                startedAt = startedAt,
                humanBlack = when (setup.color) {
                    ColorChoice.BLACK -> true
                    ColorChoice.WHITE -> false
                    ColorChoice.RANDOM -> random.nextBoolean()
                },
            ),
        )
        _state.update { it.copy(recordFailed = false) }
        advance()
    }

    // ---- the player ----

    /** A tap on the board; what comes back says why nothing happened. */
    fun tap(cell: Move): String? {
        val s = _state.value
        val g = s.game ?: return null
        if (g.result != null || cell in g.moves) return null
        return when {
            s.askSwap -> tr("먼저 색을 바꿀지 골라 주세요", "Decide about the swap first", "请先决定是否交换")
            g.swapPending || !g.humanToMove -> tr("봇의 차례입니다", "It is the bot's turn", "轮到机器人")
            g.needsForbidden && s.forbidden == null ->
                tr("금수 자리를 확인하는 중입니다", "Checking the forbidden points", "正在确认禁手点")
            s.forbidden?.contains(cell) == true ->
                tr("금수입니다 (${cell.label()})", "Forbidden (${cell.label()})", "禁手 (${cell.label()})")
            else -> {
                place(g.play(cell))
                null
            }
        }
    }

    fun answerSwap(yes: Boolean) {
        if (!_state.value.askSwap) return
        swap(yes)
        advance()
    }

    fun undo() {
        val g = _state.value.game ?: return
        if (!g.canUndo) return
        setGame(g.undone())
        advance()
    }

    fun askHint() {
        val s = _state.value
        val g = s.game ?: return
        if (!g.canHint || s.hinting || s.hint != null) return
        _state.update { it.copy(hinting = true) }
        hintJob = scope.launch {
            asking {
                val best = read(g)
                _state.update { it.copy(hint = best?.move, game = if (best == null) g else g.copy(hints = g.hints + 1)) }
                save()
            }
            _state.update { it.copy(hinting = false) }
        }
    }

    fun resign() {
        val g = _state.value.game ?: return
        if (g.result == null) finish(g, PlayResult(g.humanColor.other(), PlayEnd.RESIGNED))
    }

    /** Back to the choice of bots. A challenge given up half way is on record as lost. */
    fun leave() {
        forfeit()
        setGame(null)
        dropEngine()
    }

    fun retry() {
        _state.update { it.copy(stalled = false) }
        advance()
    }

    // ---- the turn ----

    private fun advance() {
        val g = _state.value.game ?: return
        if (data == null || !attached || g.result != null) return
        turn?.cancel()
        turn = scope.launch {
            asking {
                when {
                    g.swapPending -> if (!g.humanToMove) botSwap(g)
                    g.humanToMove -> humanTurn(g)
                    else -> botMove(g)
                }
            }
        }
    }

    /** Runs what needs the engine; when that fails the game waits for [retry]. */
    private suspend fun asking(block: suspend () -> Unit) {
        try {
            block()
        } catch (_: IOException) {
            dropEngine()
            _state.update { it.copy(thinking = false, stalled = true) }
        }
    }

    private suspend fun botSwap(g: PlayGame) {
        _state.update { it.copy(thinking = true) }
        delay((SWAP_MS * thinkScale).toLong())
        // The desktop's fixed answer; its coin comes from the game's seed.
        val yes = Referee.swapAfterFirstMove(g.moves.first(), PLAY_SIZE, g.rng(7).next() < 0.5)
        swap(yes)
        _state.update {
            it.copy(
                thinking = false,
                notice = if (yes) {
                    tr("봇이 색을 바꿨습니다. 이제 내가 백입니다", "The bot swapped. You are White now", "机器人交换了执子，现在你执白")
                } else {
                    tr("봇이 색을 바꾸지 않았습니다", "The bot did not swap", "机器人没有交换执子")
                },
            )
        }
        advance()
    }

    private suspend fun botMove(g: PlayGame) {
        _state.update { it.copy(thinking = true) }
        val began = now()
        val n = g.cells.size
        val after: PlayGame
        val think: Int
        if (n == 0) {
            // With a swap coming, an edge move as the desktop plays it; else the centre.
            after = g.play(if (g.setup.opening == PlayOpening.SWAP_FIRST) Move(7, 1) else Move(7, 7))
            think = FIRST_MS
        } else {
            val play = data!!
            val engine = engine()
            val decision = withContext(compute) {
                BotPolicy(play.openings, engine).choose(g.moves, play.catalog[g.botId]!!, g.rng(37), g.botState)
            }
            if (decision == null) {
                finish(g, PlayResult(null, PlayEnd.NO_MOVE))
                return
            }
            after = g.play(decision.move).copy(
                botState = decision.state,
                undoStack = g.undoStack.filter { it.ply < n } + BotSnapshot(n, g.botState),
            )
            think = decision.thinkMs
        }
        coroutineScope {
            // Ask for the player's forbidden points while the bot still seems to think.
            val ban = if (after.needsForbidden && judge(after.moves) == null) async { engine().forbidden(after.moves) } else null
            delay((think * thinkScale).toLong() - (now() - began))
            place(after, ban?.await())
        }
    }

    private suspend fun humanTurn(g: PlayGame) {
        if (g.needsForbidden && _state.value.forbidden == null) {
            val ban = engine().forbidden(g.moves)
            _state.update { it.copy(forbidden = ban) }
        }
        if (g.setup.mode == PlayMode.CUSTOM && g.cells.isNotEmpty() && _state.value.blackWinRate == null) {
            val p = read(g)?.let { 1 / (1 + exp(-it.rawValue / EV_SCALE)) } ?: return
            _state.update { it.copy(blackWinRate = if (colorOf(g.cells.size) == StoneColor.BLACK) p else 1 - p) }
        }
    }

    /** The engine's own best move here, for hints and the evaluation. */
    private suspend fun read(g: PlayGame): BotCandidate? =
        engine().search(Position(moves = g.moves).placements(), READ_NODES, 1).firstOrNull()

    /** [next] is the game with one more stone. */
    private fun place(next: PlayGame, forbidden: List<Move>? = null) {
        val end = judge(next.moves)
        if (end != null) {
            finish(next, end)
            return
        }
        setGame(next)
        _state.update { it.copy(forbidden = forbidden) }
        advance()
    }

    private fun swap(yes: Boolean) {
        val g = _state.value.game ?: return
        setGame(
            if (yes) g.copy(humanBlack = !g.humanBlack, swaps = g.swaps + g.cells.size, swapDecided = true)
            else g.copy(swapDecided = true),
        )
    }

    // ---- ending and keeping ----

    private fun finish(g: PlayGame, end: PlayResult) {
        val over = g.copy(result = end)
        setGame(over)
        dropEngine()
        keep(over.record(now(), end))
    }

    /** Write down the game about to be dropped, if dropping it is losing it. */
    private fun forfeit() {
        val g = _state.value.game?.takeIf { it.forfeits } ?: return
        keep(g.record(now(), PlayResult(g.humanColor.other(), PlayEnd.ABANDONED)))
    }

    private fun keep(record: PlayRecord) {
        _state.update { it.copy(records = it.records + record) }
        scope.launch {
            val ok = withContext(NonCancellable) { store.append(record) }
            if (!ok) _state.update { s ->
                s.copy(records = s.records - record, recordFailed = s.game?.id == record.gameId)
            }
        }
    }

    /** Everything known about the old position goes with it. */
    private fun setGame(game: PlayGame?) {
        stop()
        _state.update {
            it.copy(game = game, forbidden = null, hint = null, blackWinRate = null, stalled = false)
        }
        save()
    }

    private fun stop() {
        turn?.cancel()
        hintJob?.cancel()
        _state.update { it.copy(thinking = false, hinting = false) }
    }

    private fun save() {
        val s = _state.value
        scope.launch { withContext(NonCancellable) { store.save(s.setup, s.game) } }
    }

    private fun engine(): PlayEngine = engine ?: newEngine().also { engine = it }

    private fun dropEngine() {
        engine?.close()
        engine = null
    }

    private companion object {
        const val SWAP_MS = 700
        const val FIRST_MS = 600
        const val READ_NODES = 50_000
    }
}
