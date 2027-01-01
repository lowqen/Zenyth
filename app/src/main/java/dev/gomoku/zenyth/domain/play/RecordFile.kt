package dev.gomoku.zenyth.domain.play

import dev.gomoku.zenyth.domain.bots.BotCatalog
import java.time.Instant
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

/** [skipped] were here already or could not be read. */
data class ImportResult(val added: Int, val skipped: Int, val failed: Boolean = false)

/** Two records with the same key are the same game. */
internal val PlayRecord.key: Triple<Long, String, List<Int>> get() = Triple(date, botId, cells)

/**
 * Bot games as a file, in the form of Zenyth Web's `zenyth-bot-games.json`, so they can
 * move between phones and to and from the web.
 */
object RecordFile {
    const val NAME = "zenyth-bot-games.json"
    const val REFERENCE_NAME = "zenyth-reference.json"
    private const val KIND = "zenyth-bot-games"
    private const val REFERENCE_KIND = "zenyth-reference"
    private val json = Json { ignoreUnknownKeys = true }

    /** The web's `BotGameRow`. Fields with a default are left out when they have it; [opening] is written even if null. */
    @Serializable
    private data class Row(
        val date: Long,
        val botId: String,
        val botVersion: Int,
        val engineSha: String,
        val rule: String,
        val opening: String?,
        val humanColor: String,
        val score: Double,
        val end: String,
        val mode: String,
        val hints: Int,
        val undos: Int,
        val swaps: List<Int>,
        val moves: List<Int>,
        val gameId: String? = null,
        val continued: Boolean = false,
        val blind: Int? = null,
        val adaptiveLevels: List<Int> = emptyList(),
        /** The app's own; the web passes it over. */
        val nextLevel: Int? = null,
        val reference: GameReference? = null,
    )

    private val ends = mapOf(
        PlayEnd.FIVE to "five", PlayEnd.BOARD_FULL to "boardFull", PlayEnd.RESIGNED to "resigned",
        PlayEnd.NO_MOVE to "noMove", PlayEnd.ABANDONED to "abandoned",
    )
    private val openings = mapOf(
        PlayOpening.NONE to "none", PlayOpening.SWAP_FIRST to "swapFirst",
        PlayOpening.BALANCED to "balanced", PlayOpening.TARAGUCHI10 to null,
    )

    fun write(records: List<PlayRecord>, now: Long): String = buildJsonObject {
        put("kind", KIND)
        put("version", 1)
        put("exportedAt", Instant.ofEpochMilli(now).toString())
        put("games", JsonArray(records.map { json.encodeToJsonElement(it.row()) }))
    }.toString()

    private fun PlayRecord.row() = Row(
        date = date, botId = botId, botVersion = botVersion, engineSha = engine,
        rule = if (opening == PlayOpening.TARAGUCHI10) "taraguchi10" else "renju",
        opening = openings.getValue(opening),
        humanColor = if (humanBlack) "black" else "white",
        score = score, end = ends.getValue(end), mode = mode.name.lowercase(),
        hints = hints, undos = undos, swaps = swaps, moves = cells, gameId = gameId, continued = continued,
        blind = blind, adaptiveLevels = adaptiveLevels, nextLevel = nextLevel, reference = reference,
    )

    /** The games of a file and how many of its rows make no sense; null when it is another kind of file. */
    fun read(text: String): Pair<List<PlayRecord>, Int>? {
        val file = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
        if ((file?.get("kind") as? JsonPrimitive)?.contentOrNull != KIND) return null
        val rows = file["games"] as? JsonArray ?: return null
        val games = rows.mapNotNull { element ->
            // Also thrown for a number out of range, which is no SerializationException.
            try {
                json.decodeFromJsonElement<Row>(element).record()
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        return games to rows.size - games.size
    }

    /** Strict: a wrong value would make the estimate wrong without a word. */
    private fun Row.record(): PlayRecord? {
        val opening = when (rule) {
            "taraguchi10" -> PlayOpening.TARAGUCHI10.takeIf { opening == null }
            "renju" -> openings.entries.find { it.value != null && it.value == opening }?.key
            else -> null
        } ?: return null
        val end = ends.entries.find { it.value == end }?.key ?: return null
        val mode = PlayMode.entries.find { it.name.lowercase() == mode } ?: return null
        val sound = date > 0 && botId.isNotEmpty() && humanColor in setOf("black", "white") &&
            score in setOf(0.0, 0.5, 1.0) && hints >= 0 && undos >= 0 && swaps.all { it >= 0 } &&
            moves.all { it in 0 until PLAY_SIZE * PLAY_SIZE } && moves.distinct().size == moves.size &&
            (blind == null || blind >= 0) && (mode == PlayMode.REFERENCE) == (reference != null)
        if (!sound) return null
        return PlayRecord(
            gameId = gameId ?: "web-${date.toString(36)}", date = date, botId = botId, botVersion = botVersion,
            opening = opening, humanBlack = humanColor == "black", score = score, end = end, mode = mode,
            hints = hints, undos = undos, swaps = swaps, cells = moves, continued = continued, blind = blind,
            adaptiveLevels = adaptiveLevels, nextLevel = nextLevel, engine = engineSha, reference = reference,
        )
    }

    // ---- reference games ----

    @Serializable
    private data class ReferenceRow(
        val date: Long,
        val botId: String,
        val botVersion: Int,
        val arenaBot: String?,
        val engineSha: String,
        val opening: String,
        val humanColor: String,
        val score: Double,
        val moves: List<Int>,
    )

    /** Written out even when null, as the web reads it. */
    @Serializable
    private data class Participant(val rating: Double, val uncertainty: Double?, val lastOfficial: String?)

    /** Only the reference games, with the public rating and no name. */
    fun writeReference(records: List<PlayRecord>, profile: ReferenceProfile, catalog: BotCatalog, now: Long): String =
        buildJsonObject {
            put("kind", REFERENCE_KIND)
            put("version", 1)
            put("exportedAt", Instant.ofEpochMilli(now).toString())
            put("participant", json.encodeToJsonElement(profile.run { Participant(rating, uncertainty, lastOfficial) }))
            put(
                "games",
                JsonArray(
                    records.filter { it.reference != null }.map {
                        json.encodeToJsonElement(
                            ReferenceRow(
                                it.date, it.botId, it.botVersion, catalog[it.botId]?.arenaBot, it.engine, it.reference!!.opening,
                                if (it.humanBlack) "black" else "white", it.score, it.cells,
                            ),
                        )
                    },
                ),
            )
        }.toString()
}
