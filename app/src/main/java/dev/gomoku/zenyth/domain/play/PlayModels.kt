package dev.gomoku.zenyth.domain.play

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.StoneColor
import dev.gomoku.zenyth.core.model.T10State
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.domain.bots.AdaptState
import dev.gomoku.zenyth.domain.bots.BotGameState
import dev.gomoku.zenyth.domain.bots.BotTalk
import kotlinx.serialization.Serializable

/** Bot games are always 15×15: that is where the ratings were measured. */
const val PLAY_SIZE = Move.DEFAULT_SIZE

@Serializable
enum class PlayOpening {
    NONE,

    /** No longer offered (0.17.0). Kept so that old games and records, this app's and the web's, still open. */
    SWAP_FIRST,

    TARAGUCHI10,

    /** Five stones already down, about even: the reference games' ([Reference]). */
    BALANCED,
}

@Serializable
enum class ColorChoice { BLACK, WHITE, RANDOM }

/** How much help a game allows. Only games without help say how strong the player is. */
@Serializable
enum class PlayMode(val hints: Int, val undos: Int) {
    CHALLENGE(0, 0),
    FRIENDLY(3, 3),
    /** Everything, with the evaluation and the bot's threats on show. */
    CUSTOM(Int.MAX_VALUE, Int.MAX_VALUE),
    /** A reference game: no help, and opening and colour are set ([Reference]). */
    REFERENCE(0, 0),
}

/** A blindfold game draws only the latest [shown] stones until it ends; null draws them all. */
@Serializable
enum class PlayBlind(val shown: Int?) { OFF(null), EIGHT(8), FOUR(4), TWO(2), ALL(0) }

/**
 * The engine this app's bots play with, by its upstream commit (`ENGINE_VERSION.txt`).
 * Games played with another engine say nothing about these bots' ratings.
 */
const val BOT_ENGINE = "android:3e4856ad"

/** What is picked before a game. [category] is a roster category, [ENGINE] for the 25 levels, [REFERENCE], or adaptive. */
@Serializable
data class PlaySetup(
    val category: String = ENGINE,
    val botId: String? = null,
    val level: Int = 10,
    val opening: PlayOpening = PlayOpening.NONE,
    /** In [PlayOpening.TARAGUCHI10], the colour held first. */
    val color: ColorChoice = ColorChoice.BLACK,
    val mode: PlayMode = PlayMode.CHALLENGE,
    val blind: PlayBlind = PlayBlind.OFF,
) {
    /** This setup for a new game: an opening no longer offered becomes free Renju. */
    fun offered(): PlaySetup = if (opening == PlayOpening.SWAP_FIRST) copy(opening = PlayOpening.NONE) else this

    companion object {
        const val ENGINE = "engine"

        /** Engine levels again, for reference games. */
        const val REFERENCE = "reference"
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
data class BotSnapshot(
    val ply: Int,
    val state: BotGameState,
    val talk: BotTalk = BotTalk(),
    val adaptive: AdaptState? = null,
)

/** Where the Taraguchi-10 negotiation stands; [T10State] has the rules. */
@Serializable
data class PlayT10(val decided: Int = 0, val option: Int? = null, val offers: List<Int> = emptyList()) {
    fun pending(stones: Int): T10Step? = T10State(decided, option, offers.toMoves()).pending(stones)
}

internal fun List<Int>.toMoves(): List<Move> = map { Move(it % PLAY_SIZE, it / PLAY_SIZE) }
internal fun Move.toCell(): Int = y * PLAY_SIZE + x

/** What a reference game keeps of its player — the public rating, no name — and its opening. */
@Serializable
data class GameReference(
    val rating: Double,
    val uncertainty: Double?,
    val lastOfficial: String?,
    val opening: String,
)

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
    /** Set for [PlayOpening.TARAGUCHI10] and no other. */
    val t10: PlayT10? = null,
    /** «Swap after move 1» is settled. */
    val swapDecided: Boolean = false,
    /** Moves after which the colours changed hands. */
    val swaps: List<Int> = emptyList(),
    val botState: BotGameState = BotGameState(),
    val talk: BotTalk = BotTalk(),
    /** Set for adaptive bots and no others. */
    val adaptive: AdaptState? = null,
    /** Set for reference games and no others. */
    val reference: GameReference? = null,
    val undoStack: List<BotSnapshot> = emptyList(),
    val hints: Int = 0,
    val undos: Int = 0,
    val result: PlayResult? = null,
    /** It ended once and went on after an undo: the next end is no first result. */
    val endedOnce: Boolean = false,
) {
    val moves: List<Move> get() = cells.toMoves()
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
    /** Stones shown in a blindfold game. */
    val blind: Int? = null,
    /** An adaptive bot's level at each of its moves, and the one its next game starts at. */
    val adaptiveLevels: List<Int> = emptyList(),
    val nextLevel: Int? = null,
    /**
     * The engine the bot played with: [BOT_ENGINE] then, or the web's in games brought from
     * there. The default is for records older than this field and never changes.
     */
    val engine: String = "android:3e4856ad",
    val reference: GameReference? = null,
) {
    val moves: List<Move> get() = cells.toMoves()
}
