package dev.gomoku.zenyth.domain.play

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Reference games: players with a public rating on rating.renju.net play engine levels
 * without help, and send the result to have the bots' scale checked against real
 * ratings. Port of the web's `core/bots/reference.ts`.
 */

/** The levels rated where human games were measured; a test holds them against the data. */
val REFERENCE_LEVELS = 10..25

/** The player's public rating. No name is asked for. */
@Serializable
data class ReferenceProfile(
    val rating: Double,
    /** The site's ± (1σ). */
    val uncertainty: Double? = null,
    /** The last official game, `YYYY-MM-DD`. */
    val lastOfficial: String? = null,
) {
    val valid: Boolean
        get() = rating in RATINGS && (uncertainty == null || uncertainty in UNCERTAINTIES) &&
            (lastOfficial == null || DATE.matches(lastOfficial))

    companion object {
        val RATINGS = 800.0..3200.0
        val UNCERTAINTIES = 0.0..400.0
        private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")
    }
}

/** [round] counts the finished reference games: it picks the next one's opening and colour. */
@Serializable
data class ReferenceState(val profile: ReferenceProfile? = null, val round: Int = 0)

/** Five stones that leave the game about even. */
@Serializable
data class ReferenceOpening(val name: String, val moves: List<List<Int>>) {
    val cells: List<Int> get() = moves.map { (x, y) -> y * PLAY_SIZE + x }

    companion object {
        @Serializable
        private data class OpeningFile(val openings: List<ReferenceOpening>)

        fun parse(text: String): List<ReferenceOpening> = Json.decodeFromString<OpeningFile>(text).openings
    }
}

/** Each opening comes twice, once with either colour. */
fun List<ReferenceOpening>.ofRound(round: Int): Pair<ReferenceOpening, Boolean> = this[round / 2 % size] to (round % 2 == 0)
