package dev.gomoku.zenyth.domain.play

import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotEngine
import dev.gomoku.zenyth.domain.bots.BotOpenings

/** The choice of bot and the unfinished game. [damaged]: there was a game, but it cannot be read. */
data class SavedPlay(
    val setup: PlaySetup = PlaySetup(),
    val game: PlayGame? = null,
    val damaged: Boolean = false,
)

/** Where bot games survive the process. */
interface PlayStore {
    suspend fun load(): SavedPlay
    suspend fun save(setup: PlaySetup, game: PlayGame?)

    /** Oldest first. */
    suspend fun records(): List<PlayRecord>

    /** False when it could not be written. */
    suspend fun append(record: PlayRecord): Boolean

    /** All of them or, when that fails, none. */
    suspend fun addAll(records: List<PlayRecord>): Boolean

    suspend fun reference(): ReferenceState
    suspend fun saveReference(state: ReferenceState)
}

/** The bots and what they know, read from the assets once. */
class PlayData(
    val catalog: BotCatalog,
    val openings: BotOpenings,
    ratings: RatingTables,
    val references: List<ReferenceOpening>,
) {
    val rating = RatingModel(catalog, ratings)
}

/** An engine for one sitting; closing it ends its process. */
interface PlayEngine : BotEngine, AutoCloseable
