package dev.gomoku.zenyth.core.model

import kotlinx.serialization.Serializable

/** A board as it is written to disk. Cells are `y * size + x`. */
@Serializable
data class SavedBoard(
    val size: Int = Move.DEFAULT_SIZE,
    val moves: List<Int> = emptyList(),
    val future: List<Int> = emptyList(),
    /** [GameEnd] name, when the game was decided. */
    val end: String? = null,
    /** [StoneColor] name of the winner; null for a draw. */
    val winner: String? = null,
    /** The game file this line came from, if any. */
    val name: String? = null,
) {
    fun moves(): List<Move> = moves.map { Move(it % size, it / size) }
    fun future(): List<Move> = future.map { Move(it % size, it / size) }
    fun result(): GameResult? = end?.let { e ->
        val ending = runCatching { GameEnd.valueOf(e) }.getOrNull() ?: return null
        GameResult(ending, winner?.let { w -> runCatching { StoneColor.valueOf(w) }.getOrNull() })
    }

    companion object {
        fun of(size: Int, moves: List<Move>, future: List<Move>, result: GameResult?, name: String?) =
            SavedBoard(
                size = size,
                moves = moves.map { it.y * size + it.x },
                future = future.map { it.y * size + it.x },
                end = result?.end?.name,
                winner = result?.winner?.name,
                name = name,
            )
    }
}

/**
 * What is kept of the board. Until 0.16.0 it had two halves, analysis and a game
 * against the engine; [mode] says which one was showing and [base] is the game
 * line the analysis forked from. Only [analysis] is written now, and [game] until
 * its line has been handed over.
 */
@Serializable
data class BoardSessions(
    val mode: String = "ANALYSIS",
    val game: SavedBoard = SavedBoard(),
    val analysis: SavedBoard? = null,
    val base: List<Int>? = null,
) {
    companion object {
        /** [mode] of someone who left 0.16.0 in the middle of a game. */
        const val OLD_GAME = "GAME"
    }
}
