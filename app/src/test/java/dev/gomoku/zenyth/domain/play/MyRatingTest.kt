package dev.gomoku.zenyth.domain.play

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.domain.bots.BotCatalog
import java.io.File
import java.util.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.After
import org.junit.Before
import org.junit.Test

class MyRatingTest {
    private fun asset(name: String) = File("src/main/assets/bots/$name").readText()
    private val catalog = BotCatalog.parse(asset("roster.json"), asset("engine-levels.json"), adaptive = asset("adaptive.json"))
    private val tables = RatingTables.parse(asset("arena-scale.json"), asset("color-advantage.json"))
    private val model = RatingModel(catalog, tables)
    private val zone = TimeZone.getDefault()

    // The samples' days were cut in Seoul.
    @Before fun seoul() = TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"))
    @After fun home() = TimeZone.setDefault(zone)

    /**
     * Made-up histories and what the web's `estimate`, `weighGames` and `recommend` say to
     * them. A change that breaks this changes the rating: record again from the web.
     */
    @Test
    fun `the rating is the web's`() {
        fun JsonObject.number(key: String) = getValue(key).jsonPrimitive.double
        fun JsonObject.count(key: String) = getValue(key).jsonPrimitive.int
        val lines = javaClass.getResource("/bots/ratings.jsonl")!!.readText().trim().lines()
        assertThat(lines.size).isAtLeast(20)
        lines.forEach { line ->
            val sample = Json.parseToJsonElement(line).jsonObject
            val (records, unreadable) = RecordFile.read(file(sample.getValue("games").jsonArray))!!
            assertThat(unreadable).isEqualTo(0)
            val weights = sample.getValue("weights").jsonArray.map { w -> w.jsonArray.map { it.jsonPrimitive.double } }
            model.weigh(records).zip(weights) { mine, (weight, advantage, day) ->
                assertThat(mine.weight).isWithin(1e-9).of(weight)
                assertThat(mine.advantage).isWithin(0.0).of(advantage)
                assertThat(mine.day).isEqualTo(day.toInt())
            }
            val rating = model.rate(records, sample.getValue("now").jsonPrimitive.long)
            assertThat(rating.excluded.mapKeys { it.key.name.replace("_", "").lowercase() })
                .isEqualTo(sample.getValue("excluded").jsonObject.entries.associate { it.key.lowercase() to it.value.jsonPrimitive.int })
            val web = sample.getValue("estimate") as? JsonObject
            val mine = rating.estimate
            assertThat(mine == null).isEqualTo(web == null)
            if (web == null || mine == null) return@forEach
            assertThat(mine.rating).isWithin(1e-6).of(web.number("rating"))
            assertThat(mine.ci95).isWithin(1e-6).of(web.number("ci95"))
            assertThat(mine.own95).isWithin(1e-6).of(web.number("own95"))
            assertThat(mine.ownLimit).isWithin(1e-6).of(web.number("ownLimit"))
            assertThat(mine.counted).isEqualTo(weights.size)
            assertThat(mine.distinctBots).isEqualTo(web.count("distinctBots"))
            assertThat(mine.nearBots).isEqualTo(web.count("nearBots"))
            assertThat(mine.needMore).isEqualTo(web.count("needMore"))
            assertThat(mine.confirmed).isEqualTo(web.getValue("confirmed").jsonPrimitive.boolean)
            val history = web.getValue("history").jsonArray.map { it.jsonObject }
            assertThat(mine.history.map { it.day }).isEqualTo(history.map { it.count("day") })
            mine.history.zip(history) { a, b -> assertThat(a.rating).isWithin(1e-6).of(b.number("rating")) }
            assertThat(rating.suggestions.map { it.bot.id }).isEqualTo(sample.getValue("next").jsonArray.map { it.jsonPrimitive.content })
        }
    }

    private fun file(games: JsonArray) = """{"kind":"zenyth-bot-games","version":1,"games":$games}"""

    private val record = PlayRecord(
        "a", 1_767_200_000_000, "engine-12", catalog["engine-12"]!!.version, PlayOpening.BALANCED, false, 0.5, PlayEnd.ABANDONED,
        PlayMode.REFERENCE, 0, 0, listOf(1), listOf(112, 97, 96), nextLevel = 4, engine = BOT_ENGINE,
        reference = GameReference(1850.0, null, "2026-05-03", "x"),
    )

    @Test
    fun `records come back from their file as they were`() {
        val records = PlayOpening.entries.flatMap { o -> PlayEnd.entries.map { record.copy(opening = o, end = it) } } +
            record.copy(mode = PlayMode.FRIENDLY, reference = null, blind = 0, continued = true, adaptiveLevels = listOf(3, 4), hints = 2)
        assertThat(RecordFile.read(RecordFile.write(records, 0))).isEqualTo(records to 0)
        // The web asks for an opening that is there and null.
        assertThat(RecordFile.write(listOf(record.copy(opening = PlayOpening.TARAGUCHI10)), 0)).contains("\"opening\":null")
    }

    @Test
    fun `rows that make no sense are left out`() {
        val good = RecordFile.write(listOf(record), 0)
        listOf(
            "\"score\":0.5" to "\"score\":0.7", "[112,97,96]" to "[112,112]", "[112,97,96]" to "[225]", "\"balanced\"" to "\"rif\"",
            "\"abandoned\"" to "\"lost\"", "\"white\"" to "\"red\"", "\"botVersion\":" to "\"botVersion\":9999999999,\"x\":",
        ).forEach { (from, to) ->
            assertThat(good).contains(from)
            assertThat(RecordFile.read(good.replace(from, to))).isEqualTo(emptyList<PlayRecord>() to 1)
        }
    }

    @Test
    fun `both engines' games count, others do not`() {
        val played = record.copy(mode = PlayMode.CHALLENGE, reference = null)
        assertThat(model.exclusionOf(played)).isNull()
        assertThat(model.exclusionOf(played.copy(engine = catalog.arenaEngine))).isNull()
        assertThat(model.exclusionOf(played.copy(engine = ""))).isEqualTo(Exclusion.ENGINE)
        assertThat(catalog.arenaEngine).hasLength(64)
    }

    @Test
    fun `the constants still fit the files they stand for`() {
        // A new engine needs a new name, or old games pass for its own.
        val upstream = Regex("""upstream\s*:\s*(\w+)""").find(File("src/main/jniLibs/ENGINE_VERSION.txt").readText())!!.groupValues[1]
        assertThat(upstream).startsWith(BOT_ENGINE.substringAfter(':'))
        val human = (tables.humanRange.first - 50)..tables.humanRange.last
        assertThat(catalog.levels.indices.map { it + 1 }.filter { catalog.levels[it - 1].strength.toInt() in human })
            .isEqualTo(REFERENCE_LEVELS.toList())
        assertThat(catalog[REFERENCE_LEVELS.first.let { "engine-$it" }]!!.arenaBot).isNotNull()
    }
}
