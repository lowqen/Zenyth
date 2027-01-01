package dev.gomoku.zenyth.domain.play

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.domain.bots.BotGameState
import kotlinx.serialization.Serializable

/** Bot games are always 15×15: that is where the ratings were measured. */
const val PLAY_SIZE = Move.DEFAULT_SIZE

@Serializable
enum class PlayOpening { NONE, SWAP_FIRST }

@Serializable
enum class ColorChoice { BLACK, WHITE, RANDOM }

/** How much help a game allows. Only games without help say how strong the player is. */
@Serializable
enum class PlayMode(val hints: Int, val undos: Int) {
    CHALLENGE(0, 0),
    FRIENDLY(3, 3),
    /** Everything, with the evaluation and the bot's threats on show. */
    CUSTOM(Int.MAX_VALUE, Int.MAX_VALUE),
}

/** What is picked before a game. [category] is a roster category, or [ENGINE] for the 25 levels. */
@Serializable
data class PlaySetup(
    val category: String = ENGINE,
    val botId: String? = null,
    val level: Int = 10,
    val opening: PlayOpening = PlayOpening.NONE,
    val color: ColorChoice = ColorChoice.BLACK,
    val mode: PlayMode = PlayMode.CHALLENGE,
) {
    companion object {
        const val ENGINE = "engine"
    }
}

@Serializable
enum class PlayEnd {
    FIVE, BOARD_FULL, RESIGNED, NO_MOVE,

    /** Left after the opening without resigning; counts as a loss. */
    ABANDONED,
}

/** [winner] is null for a draw. */
@Serializable
data class PlayResult(val winner: StoneColor?, val end: PlayEnd)

/** What the bot knew before its move number [ply] (from 0), to go back to on undo. */
@Serializable
data class BotSnapshot(val ply: Int, val state: BotGameState)

/** One game against a bot, complete enough to go on with after the app was closed. */
@Serializable
data class PlayGame(
    val id: String,
    val setup: PlaySetup,
    val botId: String,
    /** The bot's version when the game began; a record means nothing without it. */
    val botVersion: Int,
    /** Every draw of the bot comes from this and the move number: reopened, it plays the same move. */
    val seed: Int,
    val startedAt: Long,
    val humanBlack: Boolean,
    /** `y * 15 + x` of each stone in order. */
    val cells: List<Int> = emptyList(),
    /** «Swap after move 1» is settled. */
    val swapDecided: Boolean = false,
    /** Moves after which the colours changed hands. */
    val swaps: List<Int> = emptyList(),
    val botState: BotGameState = BotGameState(),
    val undoStack: List<BotSnapshot> = emptyList(),
    val hints: Int = 0,
    val undos: Int = 0,
    val result: PlayResult? = null,
    /** It ended once and went on after an undo: the next end is no first result. */
    val endedOnce: Boolean = false,
) {
    val moves: List<Move> get() = cells.map { Move(it % PLAY_SIZE, it / PLAY_SIZE) }
}

/** A finished game. Never changed afterwards. */
@Serializable
data class PlayRecord(
    val gameId: String,
    val date: Long,
    val botId: String,
    val botVersion: Int,
    val opening: PlayOpening,
    /** The player's colour at the end. */
    val humanBlack: Boolean,
    /** The player's score: 1, 0.5 or 0. */
    val score: Double,
    val end: PlayEnd,
    val mode: PlayMode,
    val hints: Int,
    val undos: Int,
    val swaps: List<Int>,
    val cells: List<Int>,
    /** An undone end played to another one; the first record is the result that counts. */
    val continued: Boolean = false,
) {
    val moves: List<Move> get() = cells.map { Move(it % PLAY_SIZE, it / PLAY_SIZE) }
}
