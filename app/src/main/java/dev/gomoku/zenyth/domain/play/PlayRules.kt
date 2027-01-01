package dev.gomoku.zenyth.domain.play

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotDefinition
import dev.gomoku.zenyth.domain.bots.BotGrid
import dev.gomoku.zenyth.domain.bots.BotRng
import dev.gomoku.zenyth.domain.bots.ThreatKind
import dev.gomoku.zenyth.domain.bots.threatsAt

/** The rules of a bot game: whose turn, when it ends, what may be undone. Port of the web's `playRules.ts`. */

fun colorOf(ply: Int): StoneColor = if (ply % 2 == 0) StoneColor.BLACK else StoneColor.WHITE

val PlayGame.humanColor: StoneColor get() = if (humanBlack) StoneColor.BLACK else StoneColor.WHITE

/** The side to move, whether it owes a stone or the swap decision, is the player's. */
val PlayGame.humanToMove: Boolean get() = colorOf(cells.size) == humanColor

/** The swap after move 1 is still open; the side to move decides it. */
val PlayGame.swapPending: Boolean
    get() = setup.opening == PlayOpening.SWAP_FIRST && cells.size == 1 && !swapDecided && result == null

/** Could Black, the player, have forbidden points here? Needs three black stones. */
val PlayGame.needsForbidden: Boolean
    get() = result == null && humanBlack && humanToMove && cells.size >= 6

fun PlayGame.play(m: Move): PlayGame = copy(cells = cells + (m.y * PLAY_SIZE + m.x))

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
private val PlayGame.undoFloor: Int get() = if (setup.opening == PlayOpening.SWAP_FIRST) 1 else 0

/**
 * Stones left after an undo: the bot's reply and the player's move go. Null when there
 * is no move of the player's to take back — the bot would only repeat itself.
 */
fun PlayGame.undoTarget(): Int? {
    var n = cells.size
    if (n > undoFloor && colorOf(n - 1) != humanColor) n--
    return if (n > undoFloor && colorOf(n - 1) == humanColor) n - 1 else null
}

val PlayGame.canUndo: Boolean get() = undos < setup.mode.undos && !swapPending && undoTarget() != null
val PlayGame.canHint: Boolean
    get() = result == null && !swapPending && humanToMove && hints < setup.mode.hints

fun PlayGame.undone(): PlayGame {
    val n = undoTarget() ?: return this
    val back = undoStack.firstOrNull { it.ply >= n }
    return copy(
        cells = cells.take(n),
        botState = back?.state ?: botState,
        undoStack = undoStack.filter { it.ply < n },
        undos = undos + 1,
        result = null,
        endedOnce = endedOnce || result != null,
    )
}

/**
 * Would walking away now count as a loss? In a challenge, once the player has made two
 * moves past the opening: otherwise lost games could simply be dropped.
 */
val PlayGame.forfeits: Boolean
    get() = result == null && setup.mode == PlayMode.CHALLENGE && !swapPending &&
        (undoFloor until cells.size).count { colorOf(it) == humanColor } >= 2

fun PlayGame.record(date: Long, end: PlayResult): PlayRecord = PlayRecord(
    gameId = id, date = date, botId = botId, botVersion = botVersion, opening = setup.opening,
    humanBlack = humanBlack,
    score = when (end.winner) {
        null -> 0.5
        humanColor -> 1.0
        else -> 0.0
    },
    end = end.end, mode = setup.mode, hints = hints, undos = undos, swaps = swaps, cells = cells,
    continued = endedOnce,
)

/** Where the bot's last stone threatens: the points that make its threes and fours good. */
fun PlayGame.botThreats(): Set<Move> {
    val last = moves.lastOrNull()
    if (last == null || colorOf(cells.size - 1) == humanColor) return emptySet()
    return BotGrid.of(moves).threatsAt(last).filter { it.kind != ThreatKind.FIVE }.flatMap { it.points }.toSet()
}

// ---- choosing a bot ----

/** The categories in the order they are offered. */
val PLAY_CATEGORIES = listOf("intro", "beginner", "intermediate", "style", PlaySetup.ENGINE)

/** A category's bots, weakest first as in the roster. */
fun BotCatalog.inCategory(category: String): List<BotDefinition> =
    if (category == PlaySetup.ENGINE) levels else characters.filter { it.category == category }

/** The bot a setup stands for; a name this version does not have falls back to its category's first. */
fun BotCatalog.chosen(setup: PlaySetup): BotDefinition {
    if (setup.category == PlaySetup.ENGINE) return level(setup.level)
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
    return if (setup.category == PlaySetup.ENGINE) setup.copy(level = i + 1) else setup.copy(botId = bot.id)
}
