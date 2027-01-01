package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.core.model.Taraguchi10
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * How a bot of any strength negotiates Taraguchi-10: the web's `opening-bot.ts`, draw for
 * draw. The human-like noise — how often players of a strength swap, offer ten moves and
 * how good those are — comes from RenjuNet games. (`Taraguchi10Player` is the board tab's,
 * which always plays like the strongest.)
 */
class BotNegotiator(private val openings: BotOpenings, private val engine: BotEngine) {

    private suspend fun value(moves: List<Move>, nodes: Int = NODES): Double =
        engine.search(placements(moves), nodes, 1).firstOrNull()?.rawValue ?: 0.0

    /** The fifth-move table's value for Black. */
    private fun tableValue(five: List<Move>): Double? = openings.grade(five)?.let { GRADE_EV[it + 5] }

    /** Take the colour that just moved? */
    suspend fun wantsSwap(bot: BotDefinition, moves: List<Move>, rng: BotRng): Boolean {
        val band = band(bot)
        val rate = SWAP_RATE[moves.size.coerceIn(1, 5) - 1][band]
        // «Even» in the table is a wide grade: there the engine decides.
        val table = tableValue(moves)?.takeIf { it != 0.0 }
        val gain = (table ?: -value(moves)) / EV_SCALE
        val p = when {
            gain >= CLEAR_GAIN -> 0.97
            gain <= -CLEAR_GAIN -> 0.03
            else -> 1 / (1 + exp(-(ln(rate / (1 - rate)) + SWAP_SLOPE[band] * gain)))
        }
        return rng.next() < p
    }

    /** Having kept the colours after move 4: ten offers rather than one move? */
    fun offersTen(bot: BotDefinition, rng: BotRng): Boolean {
        val band = band(bot)
        return rng.next() < TEN_RATE[band] / (1 - SWAP_RATE[3][band])
    }

    /** Moves 2 to 5 in their square. The colours may change afterwards, so it looks for balance. */
    suspend fun zoneMove(bot: BotDefinition, moves: List<Move>, rng: BotRng): Move {
        fun free(m: Move) = m !in moves && Taraguchi10.inZone(m, moves.size + 1, Move.DEFAULT_SIZE)
        if (bot.tier != BotTier.L) {
            val even = openings.onLine(moves, ::free)
            if (even.size > 1 && moves.size == 4) return mostBalanced(moves, even, rng)
            if (even.isNotEmpty()) return even[rng.index(even.size)]
        }
        val candidates = engine.search(placements(moves), NODES, 12).filter { free(it.move) }.ifEmpty {
            BotGrid.of(moves).heuristicCandidates(colorToMove(moves.size), emptyList(), limit = 60).filter { free(it.move) }
        }
        if (candidates.isEmpty()) return Taraguchi10.zoneCells(moves, moves.size + 1, Move.DEFAULT_SIZE).first()
        val level = candidates.map { -abs(it.rawValue) }
        val i = if (bot.tier == BotTier.L) rng.sample(reganWeights(level, bot.skill.s, bot.skill.c, 0.0)) else level.indexOf(level.max())
        return candidates[i].move
    }

    /** Of fifth moves the table calls equal, the one the engine finds most even; a few are tried. */
    private suspend fun mostBalanced(four: List<Move>, even: List<Move>, rng: BotRng): Move {
        val pool = even.toMutableList()
        for (i in pool.lastIndex downTo 1) {
            val j = rng.index(i + 1)
            pool[i] = pool[j].also { pool[j] = pool[i] }
        }
        var best = pool.first()
        var least = Double.POSITIVE_INFINITY
        for (m in pool.take(FIFTH_PROBE)) {
            val v = abs(value(four + m, PICK_NODES))
            if (v < least) {
                best = m
                least = v
            }
        }
        return best
    }

    /** Ten fifth moves that are good for Black: White will keep the worst of them. */
    suspend fun offers(bot: BotDefinition, four: List<Move>, rng: BotRng): List<Move> {
        val pool = ArrayList<Pair<Move, Double>>()
        fun add(m: Move, value: Double) {
            if (allowed(four, pool.map { it.first }, m)) pool += m to value
        }
        openings.fifths(four).sortedByDescending { it.second }.forEach { (m, grade) -> add(m, GRADE_EV[grade + 5]) }
        engine.search(placements(four), NODES, 20).forEach { add(it.move, it.rawValue) }
        if (pool.size < Taraguchi10.OFFERS + 4) {
            BotGrid.of(four).heuristicCandidates(BLACK, emptyList(), limit = 40).forEach { add(it.move, it.ev!! - 400) }
        }
        val out = ArrayList<Move>()
        while (out.size < Taraguchi10.OFFERS && pool.isNotEmpty()) {
            out += pool.removeAt(rng.sample(reganWeights(pool.map { it.second }, OFFER_S[band(bot)], OFFER_C, 0.0))).first
        }
        for (m in Taraguchi10.emptyCells(four, Move.DEFAULT_SIZE)) {
            if (out.size >= Taraguchi10.OFFERS) break
            if (allowed(four, out, m)) out += m
        }
        return out
    }

    /** White keeps one of Black's offers. */
    suspend fun pick(bot: BotDefinition, four: List<Move>, offers: List<Move>, rng: BotRng): Move {
        val values = offers.map { m -> tableValue(four + m)?.let { -it } ?: value(four + m, PICK_NODES) }
        val best = values.max()
        if (best / EV_SCALE >= CLEAR_GAIN) return offers[values.indexOf(best)]
        val weights = reganWeights(values, bot.skill.s, bot.skill.c, 0.0)
            .mapIndexed { i, w -> if ((best - values[i]) / EV_SCALE > CLEAR_GAIN) 0.0 else w }
        return offers[rng.sample(weights)]
    }

    private companion object {
        const val NODES = 10_000
        const val PICK_NODES = 5_000
        const val FIFTH_PROBE = 6

        /** About an 82 % win rate: everyone sees who is better, whatever their strength. */
        const val CLEAR_GAIN = 1.5

        /** Below 1800, 2100, 2400, and from there on. */
        fun band(bot: BotDefinition) = listOf(1800, 2100, 2400).count { bot.strength >= it }

        /** RenjuNet Taraguchi-10 games: how often each strength swapped after moves 1 to 5. */
        val SWAP_RATE = listOf(
            listOf(0.261, 0.624, 0.783, 0.83),
            listOf(0.32, 0.243, 0.129, 0.223),
            listOf(0.339, 0.495, 0.339, 0.213),
            listOf(0.456, 0.649, 0.672, 0.705),
            listOf(0.268, 0.513, 0.539, 0.453),
        )

        /** How much the value of the position moves that rate. */
        val SWAP_SLOPE = listOf(-0.021, 0.133, 0.378, 0.968)
        val TEN_RATE = listOf(0.002, 0.0046, 0.0091, 0.025)

        /** Regan's sensitivity that fits the ten moves people offered (the web's `t10-offers.json`). */
        val OFFER_S = listOf(12.0, 12.0, 3.0, 0.02)
        const val OFFER_C = 1.5

        /** Table grades −5..+5 as engine values for Black. */
        val GRADE_EV = listOf(-3000.0, -1200.0, -600.0, -300.0, -120.0, 0.0, 120.0, 300.0, 600.0, 1200.0, 3000.0)

        fun placements(moves: List<Move>) = Position(moves = moves).placements()
        fun allowed(four: List<Move>, offers: List<Move>, m: Move) =
            Taraguchi10.offerAllowed(four, offers, m, Move.DEFAULT_SIZE)
    }
}
