package dev.gomoku.zenyth.domain.play

import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.Referee
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.core.model.T10Choice
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.core.model.Taraguchi10
import dev.gomoku.zenyth.domain.bots.AdaptState
import dev.gomoku.zenyth.domain.bots.BotCandidate
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotLineEvent
import dev.gomoku.zenyth.domain.bots.BotNegotiator
import dev.gomoku.zenyth.domain.bots.BotPolicy
import dev.gomoku.zenyth.domain.bots.EV_SCALE
import dev.gomoku.zenyth.domain.bots.after
import dev.gomoku.zenyth.domain.bots.line
import java.io.IOException
import kotlin.math.abs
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
    /** What the bot says, until it says something else. */
    val bubble: String? = null,
    /** The fifth moves the player has put down to offer. */
    val draft: List<Move> = emptyList(),
    /** The last finished game is on no record. */
    val recordFailed: Boolean = false,
    /** The player's own rating, worked out from [records]; null until it is. */
    val rating: MyRating? = null,
    val reference: ReferenceState = ReferenceState(),
    /** Something to tell once. */
    val notice: String? = null,
) {
    /** The decision of the opening that the player owes. */
    val ask: T10Step? get() = game?.let { if (it.humanTurn) it.pending else null }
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
    private var ratingJob: Job? = null

    init {
        scope.launch {
            val read = loadData()
            val saved = store.load()
            val known = saved.game?.takeIf { read.catalog.botOf(it) != null }
            data = read
            _state.update {
                it.copy(
                    catalog = read.catalog,
                    setup = saved.setup.offered(),
                    game = known,
                    records = store.records(),
                    reference = store.reference(),
                    notice = if (saved.damaged || known != saved.game) {
                        tr("저장된 판을 이어 둘 수 없어 걷었습니다", "The saved game could not be continued", "已保存的对局无法继续", "保存された対局を続けられないため片付けました")
                    } else {
                        null
                    },
                )
            }
            rate()
            advance()
        }
    }

    // ---- the screen ----

    fun attach() {
        attached = true
        rate()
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
        val setup = s.catalog?.next(s.game?.setup ?: s.setup)?.offered() ?: return
        // A reference game's setup is its own; of it, only the level is the player's choice.
        val reference = setup.category == PlaySetup.REFERENCE
        _state.update { it.copy(setup = if (reference) it.setup.copy(category = setup.category, level = setup.level) else setup) }
        begin(setup)
    }

    private fun begin(chosen: PlaySetup) {
        val play = data ?: return
        val catalog = play.catalog
        val state = _state.value
        val profile = state.reference.profile.takeIf { chosen.category == PlaySetup.REFERENCE }
        val round = profile?.let { play.references.ofRound(state.reference.round) }
        val setup = when {
            profile != null -> chosen.copy(
                level = chosen.level.coerceIn(REFERENCE_LEVELS),
                opening = PlayOpening.BALANCED, mode = PlayMode.REFERENCE, blind = PlayBlind.OFF,
            )
            chosen.category == PlaySetup.REFERENCE -> chosen.copy(category = PlaySetup.ENGINE)
            else -> chosen.offered()
        }
        val bot = catalog.chosen(setup)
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
                humanBlack = round?.second ?: when (setup.color) {
                    ColorChoice.BLACK -> true
                    ColorChoice.WHITE -> false
                    ColorChoice.RANDOM -> random.nextBoolean()
                },
                cells = round?.first?.cells.orEmpty(),
                reference = profile?.run { GameReference(rating, uncertainty, lastOfficial, round!!.first.name) },
                t10 = if (setup.opening == PlayOpening.TARAGUCHI10) PlayT10() else null,
                adaptive = catalog.adaptive(bot.id)?.let { 
                    // Until it is confirmed the estimate leans towards its starting value.
                    val mine = state.rating?.estimate?.takeIf { e -> e.confirmed }?.rating
                    AdaptState(catalog.startLevel(it, mine, state.records))
                 },
            ),
        )
        _state.update { it.copy(recordFailed = false) }
        say(BotLineEvent.GREET, 47) { tr("잘 부탁해요", "Let's have a good game", "请多指教", "よろしくお願いします") }
        advance()
    }

    // ---- reference games, and records on the move ----

    fun setProfile(profile: ReferenceProfile) {
        if (profile.valid) setReference(_state.value.reference.copy(profile = profile))
    }

    /** Choose reference games, at the level nearest to the public rating. */
    fun chooseReference() {
        val levels = data?.catalog?.levels ?: return
        val profile = _state.value.reference.profile ?: ReferenceProfile(DEFAULT_RATING).also(::setProfile)
        val level = REFERENCE_LEVELS.minBy { abs(levels[it - 1].strength - profile.rating) }
        setSetup(_state.value.setup.copy(category = PlaySetup.REFERENCE, botId = null, level = level))
    }

    private fun setReference(reference: ReferenceState) {
        _state.update { it.copy(reference = reference) }
        scope.launch { withContext(NonCancellable) { store.saveReference(reference) } }
    }

    fun exportRecords(): String = RecordFile.write(_state.value.records, now())

    /** Null without a public rating. */
    fun exportReference(): String? {
        val s = _state.value
        return RecordFile.writeReference(s.records, s.reference.profile ?: return null, s.catalog ?: return null, now())
    }

    /** Adds the games of [text] that are not here yet. Null when it is no record file. */
    suspend fun importRecords(text: String): ImportResult? {
        val (games, unreadable) = withContext(compute) { RecordFile.read(text) } ?: return null
        val have = _state.value.records.mapTo(HashSet()) { it.key }
        val new = games.filter { have.add(it.key) }
        val ok = new.isEmpty() || withContext(NonCancellable) { store.addAll(new) }
        if (!ok) return ImportResult(0, 0, failed = true)
        _state.update { it.copy(records = (it.records + new).sortedBy { r -> r.date }) }
        rate()
        return ImportResult(new.size, games.size - new.size + unreadable)
    }

    // ---- the player ----

    /** A tap on the board; what comes back says why nothing happened. */
    fun tap(cell: Move): String? {
        val s = _state.value
        val g = s.game ?: return null
        if (g.result != null) return null
        if (cell in g.moves) {
            // Blindfold, the board does not show why nothing happens.
            return if (g.setup.blind == PlayBlind.OFF) null else tr("이미 돌이 있는 자리입니다", "There is a stone here already", "这里已经有棋子", "すでに石がある場所です")
        }
        val zone = g.zone
        return when {
            !g.humanTurn -> tr("봇의 차례입니다", "It is the bot's turn", "轮到机器人", "ボットの番です")
            s.ask == T10Step.Offer -> draft(g, s.draft, cell)
            s.ask == T10Step.Pick ->
                if (cell in g.t10!!.offers.toMoves()) {
                    place(g.play(cell))
                    null
                } else {
                    tr("봇이 낸 후보 중에서 골라 주세요", "Choose one of the bot's candidates", "请从机器人提出的候选点中选择", "ボットが出した候補から選んでください")
                }
            s.ask != null -> tr("먼저 아래 물음에 답해 주세요", "Answer the question below first", "请先回答下方的问题", "先に下の質問に答えてください")
            zone != null && !Taraguchi10.inZone(cell, g.cells.size + 1, PLAY_SIZE) ->
                if (zone == 0) {
                    tr("첫 수는 천원에 둡니다", "The first move goes to the centre", "第一手须下在天元", "1手目は天元に打ちます")
                } else {
                    (2 * zone + 1).let { tr("이 수는 가운데 $it×$it 안에 둡니다", "This move goes inside the central $it×$it", "这一手须下在中央 $it×$it 内", "この手は中央の ${it}×${it} の中に打ちます") }
                }
            g.needsForbidden && s.forbidden == null ->
                tr("금수 자리를 확인하는 중입니다", "Checking the forbidden points", "正在确认禁手点", "禁手の場所を確認しています")
            s.forbidden?.contains(cell) == true ->
                tr("금수입니다 (${cell.label()})", "Forbidden (${cell.label()})", "禁手 (${cell.label()})", "禁手です (${cell.label()})")
            else -> {
                place(g.play(cell))
                null
            }
        }
    }

    /** A tap while ten fifth moves are put down: one more, or one less. */
    private fun draft(g: PlayGame, draft: List<Move>, cell: Move): String? {
        val next = when {
            cell in draft -> draft - cell
            draft.size >= Taraguchi10.OFFERS ->
                return tr("후보는 열 개입니다. 하나를 빼고 다시 놓으세요", "Ten are enough. Remove one first", "候选点为十个，请先去掉一个", "候補は十個です。一つ外してから置いてください")
            !Taraguchi10.offerAllowed(g.moves, draft, cell, PLAY_SIZE) ->
                return tr("이미 낸 후보와 대칭인 자리입니다", "That mirrors a candidate already there", "与已有候选点对称", "出した候補と対称の場所です")
            else -> draft + cell
        }
        _state.update { it.copy(draft = next) }
        return null
    }

    /** The player's answer to [PlayState.ask]; one that does not fit the question is ignored. */
    fun answer(choice: T10Choice) {
        val s = _state.value
        val g = s.game ?: return
        val ask = s.ask ?: return
        setGame(
            when {
                ask is T10Step.Swap && (choice == T10Choice.SWAP || choice == T10Choice.KEEP) ->
                    g.swapAnswered(ask.after, choice == T10Choice.SWAP)
                ask == T10Step.Choice && (choice == T10Choice.SWAP || choice == T10Choice.ONE || choice == T10Choice.TEN) ->
                    g.fifthChosen(choice)
                ask == T10Step.Offer && choice == T10Choice.OFFER && s.draft.size == Taraguchi10.OFFERS -> g.offered(s.draft)
                else -> return
            },
        )
        advance()
    }

    fun undo() {
        val g = _state.value.game ?: return
        if (!g.canUndo) return
        setGame(g.undone())
        _state.update { it.copy(bubble = null) }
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
        _state.update { it.copy(bubble = null) }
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
                    g.pending != null -> if (!g.humanTurn) botDecision(g, g.pending!!)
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

    /** The bot's part of the opening that is not a stone. What it decides, it says. */
    private suspend fun botDecision(g: PlayGame, step: T10Step) {
        _state.update { it.copy(thinking = true) }
        val began = now()
        val play = data!!
        val bot = play.catalog.botOf(g)!!
        // The engine only starts when something is asked of it: a swap after move 1 alone needs none.
        fun negotiator() = BotNegotiator(play.openings, engine())
        val next: PlayGame
        val think: Int
        val said: String
        when (step) {
            is T10Step.Swap -> {
                val yes = if (g.t10 == null) {
                    // The desktop's fixed answer; its coin comes from the game's seed.
                    Referee.swapAfterFirstMove(g.moves.first(), PLAY_SIZE, g.rng(7).next() < 0.5)
                } else {
                    val n = negotiator()
                    withContext(compute) { n.wantsSwap(bot, g.moves, g.rng(11)) }
                }
                next = g.swapAnswered(step.after, yes)
                think = if (g.t10 == null) SWAP_MS else DECIDE_MS
                said = swapRemark(next, yes)
            }
            T10Step.Choice -> {
                val n = negotiator()
                val choice = when {
                    withContext(compute) { n.wantsSwap(bot, g.moves, g.rng(13)) } -> T10Choice.SWAP
                    n.offersTen(bot, g.rng(17)) -> T10Choice.TEN
                    else -> T10Choice.ONE
                }
                next = g.fifthChosen(choice)
                think = DECIDE_MS
                said = when (choice) {
                    T10Choice.SWAP -> swapRemark(next, true)
                    T10Choice.TEN -> tr("5수 후보 열 개를 낼게요", "I'll offer ten fifth moves", "我来提出十个第五手候选点", "5手目の候補を十個出しますね")
                    else -> tr("5수를 9×9 안에 둘게요", "I'll play move 5 inside 9×9", "第五手我下在 9×9 内", "5手目を 9×9 の中に打ちますね")
                }
            }
            T10Step.Offer -> {
                val n = negotiator()
                next = g.offered(withContext(compute) { n.offers(bot, g.moves, g.rng(19)) })
                think = OFFER_MS
                said = tr("후보 열 개예요. 하나를 골라 남기세요", "Here are ten. Keep one of them", "这是十个候选点，请留下一个", "候補は十個です。一つ選んで残してください")
            }
            T10Step.Pick -> {
                val n = negotiator()
                val kept = withContext(compute) { n.pick(bot, g.moves, g.t10!!.offers.toMoves(), g.rng(23)) }
                next = g.play(kept)
                think = OFFER_MS
                said = tr("${kept.label()} 자리를 남길게요", "I'll keep ${kept.label()}", "我留下 ${kept.label()}", "${kept.label()} を残しますね")
            }
        }
        delay((think * thinkScale).toLong() - (now() - began))
        setGame(next)
        _state.update { it.copy(bubble = said) }
        advance()
    }

    private fun swapRemark(next: PlayGame, yes: Boolean): String = when {
        !yes -> tr("그대로 둘게요", "I'll keep my colour", "我不交换", "このままにします")
        next.humanBlack -> tr("색을 바꿀게요. 이제 제가 백이에요", "I'll swap. I'm White now", "我要交换，现在我执白", "色を交換します。これから私が白です")
        else -> tr("색을 바꿀게요. 이제 제가 흑이에요", "I'll swap. I'm Black now", "我要交换，现在我执黑", "色を交換します。これから私が黒です")
    }

    private suspend fun botMove(g: PlayGame) {
        _state.update { it.copy(thinking = true) }
        val began = now()
        val n = g.cells.size
        val play = data!!
        val bot = play.catalog.botOf(g)!!
        val after: PlayGame
        val think: Int
        // A move of its own judgement ends the last remark; until then the greeting stays.
        var said = _state.value.bubble
        if (n == 0) {
            // With a swap coming, an edge move as the desktop plays it; else the centre.
            after = g.play(if (g.setup.opening == PlayOpening.SWAP_FIRST) Move(7, 1) else Move(7, 7))
            think = FIRST_MS
        } else if (g.zone != null) {
            val engine = engine()
            after = g.play(withContext(compute) { BotNegotiator(play.openings, engine).zoneMove(bot, g.moves, g.rng(31)) })
            think = DECIDE_MS
        } else {
            val engine = engine()
            val decision = withContext(compute) {
                BotPolicy(play.openings, engine).choose(g.moves, bot, g.rng(37), g.botState)
            }
            if (decision == null) {
                finish(g, PlayResult(null, PlayEnd.NO_MOVE))
                return
            }
            val adaptive = g.adaptive?.let { state ->
                val value = withContext(compute) { AdaptState.standing(bot, g.moves, decision, engine) }
                state.step(play.catalog.adaptive(g.botId)!!, n, value)
            }
            val (remark, talk) = g.talk.after(bot, g.moves, decision, g.rng(43))
            after = g.play(decision.move).copy(
                // Another level sees another distance: it is drawn again.
                botState = if (adaptive?.level == g.adaptive?.level) decision.state
                else decision.state.copy(vision = null, visionDrawn = false),
                talk = talk,
                adaptive = adaptive,
                undoStack = g.undoStack.filter { it.ply < n } + BotSnapshot(n, g.botState, g.talk, g.adaptive),
            )
            think = decision.thinkMs
            said = remark
        }
        coroutineScope {
            // Ask for the player's forbidden points while the bot still seems to think.
            val ban = if (after.needsForbidden && judge(after.moves) == null) async { engine().forbidden(after.moves) } else null
            delay((think * thinkScale).toLong() - (now() - began))
            val known = ban?.await()
            _state.update { it.copy(bubble = said) }
            place(after, known)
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

    // ---- ending and keeping ----

    private fun finish(g: PlayGame, end: PlayResult) {
        val over = g.copy(result = end)
        setGame(over)
        dropEngine()
        when (end.winner) {
            null -> say(BotLineEvent.DRAW, 41) { tr("비겼어요. 좋은 판이었어요", "A draw. That was a good game", "和棋，这局很精彩", "引き分けですね。いい対局でした") }
            g.humanColor -> say(BotLineEvent.LOSE, 41) { tr("졌어요. 잘 두셨어요", "You won. Well played", "我输了，下得真好", "負けました。お見事です") }
            else -> say(BotLineEvent.WIN, 41) { tr("이겼어요. 한 판 더 해요", "I won. Shall we play again?", "我赢了，再来一局吧", "勝ちました。もう一局打ちましょう") }
        }
        keep(over, end)
    }

    /** One of the bot's own lines, or [otherwise]: the engine levels have none. */
    private fun say(event: BotLineEvent, salt: Int, otherwise: () -> String) {
        val g = _state.value.game ?: return
        val line = data?.catalog?.botOf(g)?.line(event, g.rng(salt))
        _state.update { it.copy(bubble = line ?: otherwise()) }
    }

    /** Write down the game about to be dropped, if dropping it is losing it. */
    private fun forfeit() {
        val g = _state.value.game?.takeIf { it.forfeits } ?: return
        keep(g, PlayResult(g.humanColor.other(), PlayEnd.ABANDONED))
    }

    /** Work the player's rating out again; the day matters too, so also when the screen opens. */
    private fun rate() {
        val model = data?.rating ?: return
        ratingJob?.cancel()
        ratingJob = scope.launch {
            val records = _state.value.records
            val rating = withContext(compute) { model.rate(records, now()) }
            _state.update { it.copy(rating = rating) }
        }
    }

    private fun keep(g: PlayGame, end: PlayResult) {
        val record = g.record(now(), end, data?.catalog?.adaptive(g.botId))
        _state.update { it.copy(records = it.records + record) }
        rate()
        // The first end moves on to the next opening and colour.
        if (g.reference != null && !g.endedOnce) setReference(_state.value.reference.run { copy(round = round + 1) })
        scope.launch {
            val ok = withContext(NonCancellable) { store.append(record) }
            if (!ok) {
                _state.update { s -> s.copy(records = s.records - record, recordFailed = s.game?.id == record.gameId) }
                rate()
            }
        }
    }

    /** Everything known about the old position goes with it. */
    private fun setGame(game: PlayGame?) {
        stop()
        _state.update {
            it.copy(game = game, forbidden = null, hint = null, blackWinRate = null, stalled = false, draft = emptyList())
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
        const val DECIDE_MS = 900
        const val OFFER_MS = 1_200
        const val READ_NODES = 50_000
        const val DEFAULT_RATING = 1900.0
    }
}
