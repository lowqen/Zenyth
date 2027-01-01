package dev.gomoku.zenyth.data.game

import dev.gomoku.zenyth.data.explorer.ExplorerPackStore
import dev.gomoku.zenyth.domain.engine.FifthMoveTable
import javax.inject.Inject

/** Where the game reads the graded fifth moves from. */
fun interface OpeningLines {
    suspend fun fifthMoves(): FifthMoveTable

    companion object {
        val NONE = OpeningLines { FifthMoveTable(emptyList()) }
    }
}

/** `opening_evals.txt`: the user's copy if there is one, else the bundled table. */
class PackStoreOpeningLines @Inject constructor(private val store: ExplorerPackStore) : OpeningLines {
    override suspend fun fifthMoves(): FifthMoveTable = store.fifthMoveTable()
}
