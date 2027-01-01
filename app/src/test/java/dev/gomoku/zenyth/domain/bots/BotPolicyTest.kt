package dev.gomoku.zenyth.domain.bots

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Placement
import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/**
 * The port against the original: `bots/decisions.jsonl` holds moves Zenyth Web's own
 * `chooseMove` made with a real engine, with every question it asked and every answer
 * it got. Each must come out the same here, from the same questions in the same order.
 * Bot ratings were measured on the web's policy, so any difference makes them wrong.
 */
class BotPolicyTest {

    private val assets = File("src/main/assets")
    private val catalog = BotCatalog.parse(
        File(assets, "bots/roster.json").readText(),
        File(assets, "bots/engine-levels.json").readText(),
    )
    private val fifthMoves = File(assets, "opening_evals.txt").readLines()
        .map { it.split('\t') }
        .filter { it.size >= 3 && it[0] == "5" }
        .map { f -> f[1].trim().split(' ').map { Move.fromLabel(it)!! } to f[2].trim().removePrefix("+").toInt() }
    private val openings = BotOpenings(
        File(assets, "bots/human-openings.json").readText(),
        File(assets, "bots/joseki-book.json").readText(),
        fifthMoves,
    )

    private fun cell(k: Int) = if (k < 0) BotEngine.PASS else Move(k % 15, k / 15)
    private fun index(m: Move) = if (m == BotEngine.PASS) -1 else m.y * 15 + m.x
    private fun JsonElement?.ints() = this!!.jsonArray.map { it.jsonPrimitive.int }
    private fun JsonElement?.double() = this?.jsonPrimitive?.doubleOrNull
    private fun JsonElement?.text() = this?.jsonPrimitive?.contentOrNull

    private fun state(e: JsonElement?): BotGameState = with(e!!.jsonObject) {
        BotGameState(
            lapsesUsed = getValue("lapsesUsed").jsonPrimitive.int,
            vision = this["vision"].double()?.toInt(),
            visionDrawn = "vision" in this,
            lastValue = this["lastValue"].double(),
        )
    }

    /** Answers from the record, and only the recorded questions. */
    private inner class Recorded(log: JsonElement?) : BotEngine {
        val left = ArrayDeque(log!!.jsonArray.map { it.jsonObject })

        override suspend fun search(stones: List<Placement>, nodes: Int, lines: Int): List<BotCandidate> {
            val q = left.removeFirst()
            assertThat(stones.flatMap { listOf(index(it.move), if (it.own) 1 else 2) }).isEqualTo(q["q"].ints())
            assertThat(nodes).isEqualTo(Math.round(q["nodes"].double()!!).toInt())
            assertThat(lines).isEqualTo(q["n"]!!.jsonPrimitive.int)
            return q["a"]!!.jsonArray.map { it.jsonArray }
                .map { (m, ev, mate) -> BotCandidate(cell(m.jsonPrimitive.int), ev.double(), mate.double()?.toInt()) }
        }

        override suspend fun forbidden(moves: List<Move>): List<Move> {
            val q = left.removeFirst()
            assertThat(moves.map(::index)).isEqualTo(q["f"].ints())
            return q["a"].ints().map(::cell)
        }
    }

    private fun lapseName(kind: BotLapseKind?) = when (kind) {
        null -> null
        BotLapseKind.FOUR -> "four"
        BotLapseKind.OPEN_THREE -> "openThree"
        BotLapseKind.SPLIT_THREE -> "splitThree"
        BotLapseKind.INDIRECT -> "indirect"
    }

    @Test
    fun `plays the moves the web's bots play`() = runTest {
        val rows = javaClass.getResourceAsStream("/bots/decisions.jsonl")!!.bufferedReader().readLines()
            .map { Json.parseToJsonElement(it).jsonObject }
        for (row in rows) check(row)
        val played = rows.map { it["bot"].text()!! }.toSet()
        assertThat((catalog.characters + catalog.levels).map { it.id } - played).isEmpty()
    }

    private suspend fun check(row: JsonObject) {
        val bot = catalog[row["bot"].text()!!]!!
        val engine = Recorded(row["io"])
        val seed = row.getValue("seed").jsonPrimitive.int
        val got = BotPolicy(openings, engine)
            .choose(row["moves"].ints().map(::cell), bot, BotRng(seed), state(row["state"]))!!
        val at = "${bot.id} seed $seed"
        assertWithMessage(at).that(index(got.move)).isEqualTo(row.getValue("move").jsonPrimitive.int)
        assertWithMessage(at).that(got.reason.name.lowercase()).isEqualTo(row["reason"].text())
        assertWithMessage(at).that(lapseName(got.lapse)).isEqualTo(row["lapse"].text())
        assertWithMessage(at).that(got.value).isEqualTo(row["value"].double())
        assertWithMessage(at).that(got.thinkMs).isEqualTo(row.getValue("ms").jsonPrimitive.int)
        assertWithMessage(at).that(got.state).isEqualTo(state(row["next"]))
        assertWithMessage("$at: questions not asked").that(engine.left).isEmpty()
    }

    @Test
    fun `levels are in order and every rating is measured`() {
        assertThat(catalog.levels.map { it.id }).isEqualTo((1..25).map { "engine-%02d".format(it) })
        assertThat(catalog.levels.map { it.strength }).isInOrder()
        assertThat((catalog.characters + catalog.levels).filter { it.rating == null }).isEmpty()
    }
}
