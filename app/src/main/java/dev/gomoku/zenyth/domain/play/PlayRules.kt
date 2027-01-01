package dev.gomoku.zenyth.domain.play

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.core.model.T10Choice
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.core.model.Taraguchi10
import dev.gomoku.zenyth.domain.bots.AdaptiveBot
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotDefinition
import dev.gomoku.zenyth.domain.bots.BotGrid
import dev.gomoku.zenyth.domain.bots.BotRng
import dev.gomoku.zenyth.domain.bots.ThreatKind
import dev.gomoku.zenyth.domain.bots.threatsAt
import kotlin.math.abs

/** The rules of a bot game: whose turn, when it ends, what may be undone. Port of the web's `playRules.ts`. */

fun colorOf(ply: Int): StoneColor = if (ply % 2 == 0) StoneColor.BLACK else StoneColor.WHITE

val PlayGame.humanColor: StoneColor get() = if (humanBlack) StoneColor.BLACK else StoneColor.WHITE

/** The side to move is the player's. */
val PlayGame.humanToMove: Boolean get() = colorOf(cells.size) == humanColor

/** The decision of the opening that is due before the next stone, whoever owes it. */
val PlayGame.pending: T10Step?
    get() = when {
        result != null -> null
        setup.opening == PlayOpening.SWAP_FIRST -> T10Step.Swap(1).takeIf { cells.size == 1 && !swapDecided }
        else -> t10?.pending(cells.size)
    }

/** The step due now — a decision or a stone — is the player's. White, not to move, keeps one of the offers. */
val PlayGame.humanTurn: Boolean get() = if (pending == T10Step.Pick) !humanToMove else humanToMove

/** Half the side of the central square the next stone must land in, or null. */
val PlayGame.zone: Int?
    get() = if (t10 == null || result != null || pending != null) null else Taraguchi10.zoneRadius(cells.size + 1)

/** The answer to a swap after move [after]; a swap takes the colour that just moved. */
fun PlayGame.swapAnswered(after: Int, yes: Boolean): PlayGame = copy(
    humanBlack = humanBlack != yes,
    swaps = if (yes) swaps + after else swaps,
    swapDecided = swapDecided || t10 == null,
    t10 = t10?.copy(decided = after),
)

/** Black's choice after move 4. After a swap the new Black plays one fifth move. */
fun PlayGame.fifthChosen(choice: T10Choice): PlayGame {
    val game = swapAnswered(4, choice == T10Choice.SWAP)
    return game.copy(t10 = game.t10?.copy(option = if (choice == T10Choice.TEN) 2 else 1))
}

fun PlayGame.offered(moves: List<Move>): PlayGame = copy(t10 = t10?.copy(offers = moves.map { it.toCell() }))

/** Could Black, the player, have forbidden points here? Needs three black stones. */
val PlayGame.needsForbidden: Boolean
    get() = result == null && humanBlack && humanToMove && cells.size >= 6

fun PlayGame.play(m: Move): PlayGame = copy(cells = cells + m.toCell())

/** Draws for one purpose ([salt]) at this move; the web's `rngFor`. */
internal fun PlayGame.rng(salt: Int): BotRng =
    BotRng(seed xor ((cells.size + 1) * -0x61c8864f) xor ((salt + 1) * -0x7a143595))

/** How the last stone ended the game, or null. Black's six is no five: the engine's forbidden points rule it out. */
fun judge(moves: List<Move>): PlayResult? {
    val last = moves.lastOrNull() ?: return null
    return when {
        BotGrid.of(moves).threatsAt(last).any { it.kind == ThreatKind.FIVE } ->
            PlayResult(colorOf(moves.size - 1), PlayEnd.FIVE)
        moves.size >= PLAY_SIZE * PLAY_SIZE -> PlayResult(null, PlayEnd.BOARD_FULL)
        else -> null
    }
}

/** Moves of the opening agreement, which stay. */
private val PlayGame.undoFloor: Int
    get() = when (setup.opening) {
        PlayOpening.NONE -> 0
        PlayOpening.SWAP_FIRST -> 1
        PlayOpening.TARAGUCHI10, PlayOpening.BALANCED -> Taraguchi10.LAST_PLY
    }

/**
 * Stones left after an undo: the bot's reply and the player's move go. Null when there
 * is no move of the player's to take back — the bot would only repeat itself.
 */
fun PlayGame.undoTarget(): Int? {
    var n = cells.size
    if (n > undoFloor && colorOf(n - 1) != humanColor) n--
    return if (n > undoFloor && colorOf(n - 1) == humanColor) n - 1 else null
}

val PlayGame.canUndo: Boolean get() = undos < setup.mode.undos && pending == null && undoTarget() != null
val PlayGame.canHint: Boolean
    get() = result == null && pending == null && zone == null && humanToMove && hints < setup.mode.hints

fun PlayGame.undone(): PlayGame {
    val n = undoTarget() ?: return this
    val back = undoStack.firstOrNull { it.ply >= n }
    return copy(
        cells = cells.take(n),
        botState = back?.state ?: botState,
        talk = back?.talk ?: talk,
        adaptive = back?.adaptive ?: adaptive,
        undoStack = undoStack.filter { it.ply < n },
        undos = undos + 1,
        result = null,
        endedOnce = endedOnce || result != null,
    )
}

/**
 * Would walking away now count as a loss? In a challenge or a reference game, once the player has made two
 * moves past the opening: otherwise lost games could simply be dropped.
 */
val PlayGame.forfeits: Boolean
    get() = result == null && (setup.mode == PlayMode.CHALLENGE || setup.mode == PlayMode.REFERENCE) && pending == null &&
        (undoFloor until cells.size).count { colorOf(it) == humanColor } >= 2

/** [adaptive] is the bot played, if it is one of those. */
fun PlayGame.record(date: Long, end: PlayResult, adaptive: AdaptiveBot? = null): PlayRecord {
    val score = when (end.winner) {
        null -> 0.5
        humanColor -> 1.0
        else -> 0.0
    }
    return PlayRecord(
        gameId = id, date = date, botId = botId, botVersion = botVersion, opening = setup.opening,
        humanBlack = humanBlack, score = score, end = end.end, mode = setup.mode, hints = hints, undos = undos, swaps = swaps, cells = cells,
        continued = endedOnce, blind = setup.blind.shown,
        adaptiveLevels = this.adaptive?.path.orEmpty(),
        nextLevel = this.adaptive?.let { adaptive?.nextLevel(it, score) },
        engine = BOT_ENGINE,
        reference = reference,
    )
}

/** Where the bot's last stone threatens: the points that make its threes and fours good. */
fun PlayGame.botThreats(): Set<Move> {
    val last = moves.lastOrNull()
    if (last == null || colorOf(cells.size - 1) == humanColor) return emptySet()
    return BotGrid.of(moves).threatsAt(last).filter { it.kind != ThreatKind.FIVE }.flatMap { it.points }.toSet()
}

// ---- choosing a bot ----

/** The categories in the order they are offered. */
val PLAY_CATEGORIES = listOf("intro", "beginner", "intermediate", "style", AdaptiveBot.CATEGORY, PlaySetup.ENGINE)

/** A category's bots, weakest first as in the roster. */
fun BotCatalog.inCategory(category: String): List<BotDefinition> =
    when (category) {
        PlaySetup.ENGINE, PlaySetup.REFERENCE -> levels
        AdaptiveBot.CATEGORY -> adaptive.mapNotNull { get(it.id) }
        else -> characters.filter { it.category == category }
    }

/** The bot as it plays now: an adaptive one at its present level. Null when this version does not have it. */
fun BotCatalog.botOf(game: PlayGame): BotDefinition? {
    val adaptive = adaptive(game.botId) ?: return get(game.botId)
    val level = game.adaptive?.level?.takeIf { it in adaptive.range } ?: return null
    return at(adaptive, level)
}

/**
 * The level an adaptive bot's next game starts at: the nearest to the player's [rating],
 * or while that is unknown, where the last first result pointed.
 */
fun BotCatalog.startLevel(bot: AdaptiveBot, rating: Double?, records: List<PlayRecord>): Int =
    if (rating != null) bot.range.minBy { abs(levels[it - 1].strength - rating) }
    else bot.startLevel(records.lastOrNull { it.botId == bot.id && !it.continued && it.nextLevel != null }?.nextLevel)

/** The bot a setup stands for; a name this version does not have falls back to its category's first. */
fun BotCatalog.chosen(setup: PlaySetup): BotDefinition {
    if (setup.category == PlaySetup.ENGINE) return level(setup.level)
    if (setup.category == PlaySetup.REFERENCE) return level(setup.level.coerceIn(REFERENCE_LEVELS))
    val list = inCategory(setup.category)
    return list.find { it.id == setup.botId } ?: list.firstOrNull() ?: level(setup.level)
}

private fun BotCatalog.level(n: Int) = levels[(n - 1).coerceIn(levels.indices)]

/** The level number of an engine bot, from 1, or null for a character. */
fun BotCatalog.levelOf(id: String): Int? = levels.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.plus(1)

/** The same game against the next stronger bot of the category, or null after the last. */
fun BotCatalog.next(setup: PlaySetup): PlaySetup? {
    val list = inCategory(setup.category)
    val i = list.indexOf(chosen(setup)) + 1
    val bot = list.getOrNull(i) ?: return null
    if (setup.category == PlaySetup.REFERENCE && i + 1 !in REFERENCE_LEVELS) return null
    return if (list === levels) setup.copy(level = i + 1) else setup.copy(botId = bot.id)
}
