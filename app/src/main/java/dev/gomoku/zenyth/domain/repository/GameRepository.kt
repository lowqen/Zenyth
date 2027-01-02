package dev.gomoku.zenyth.domain.repository

import dev.gomoku.zenyth.core.model.GameState
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.SavedBoard
import dev.gomoku.zenyth.core.model.TapResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The analysis board: the stones, the moves taken back, and whether the line on
 * it is already decided. Games against the bots have their own session
 * (`domain/play`).
 *
 * It lives in the data layer as a singleton because the line must survive the
 * board screen: switching tabs pops that destination.
 */
interface GameRepository {
    /** The stones currently on the board. */
    val position: StateFlow<Position>

    /** Moves undone but kept for redo (the desktop keeps the whole line). */
    val future: StateFlow<List<Move>>

    /** Renju forbidden points for the side to move, or empty. */
    val forbidden: StateFlow<List<Move>>

    val state: StateFlow<GameState>

    /** A tap on the board: places a stone, or says why it cannot. */
    suspend fun tap(cell: Move): TapResult

    /** An empty board. */
    suspend fun newGame()

    suspend fun undo()
    suspend fun redo()
    suspend fun toStart()
    suspend fun toEnd()

    /** Park the cursor on [index] stones, keeping the rest of the line for redo. */
    suspend fun jumpTo(index: Int)

    /** Replace the whole line (shape transforms, pasted positions). */
    suspend fun replaceLine(moves: List<Move>)

    /** Add [moves], which the engine chose, and report them in [enginePlayed]. */
    suspend fun playEngineMoves(moves: List<Move>) = replaceLine(position.value.moves + moves)

    /** The number of stones on the board each time the engine's move lands. */
    val enginePlayed: Flow<Int> get() = emptyFlow()

    /** The analysis search is running; forbidden refreshes must not disturb it. */
    fun setAnalyzing(on: Boolean)

    /** The forbidden point was explained; see [GameState.forbiddenTap]. */
    fun dismissForbidden()

    /**
     * The game the board's «대국» tab was left with, taken out for good: the tab is
     * gone (2027-01-01) and its game would be out of reach. Null without one.
     */
    suspend fun takeParkedGame(): SavedBoard? = null

    /** The game file the current line was opened from, if any. */
    val gameName: StateFlow<String?> get() = NO_NAME

    /** Replace the line with one read from a file called [name]. */
    suspend fun loadLine(moves: List<Move>, name: String?) = replaceLine(moves)

    companion object {
        internal val NO_NAME: StateFlow<String?> = MutableStateFlow<String?>(null).asStateFlow()
    }
}
