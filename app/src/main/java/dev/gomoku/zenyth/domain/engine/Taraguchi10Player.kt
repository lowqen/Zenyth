package dev.gomoku.zenyth.domain.engine

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PosKey
import dev.gomoku.zenyth.core.model.PvSnapshot
import dev.gomoku.zenyth.core.model.Taraguchi10
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/**
 * The fifth-move table (`opening_evals.txt`) as lines, which is what the opening
 * needs: which earlier moves lead to a graded fifth move. Grades are Black's view,
 * −5..+5. Port of Zenyth Web's `five-table.ts`; 15×15 only.
 */
class FifthMoveTable(lines: List<Pair<List<Move>, Int>>) {
    private val five = HashMap<String, Int>()

    /** Position after 1..5 moves of a line → the smallest |grade| it can reach. */
    private val balance = HashMap<String, Int>()

    init {
        for ((line, grade) in lines) {
            if (line.size != 5) continue
            five.putIfAbsent(key(line), grade)
            for (n in 1..5) balance.merge(key(line.take(n)), abs(grade)) { a, b -> minOf(a, b) }
        }
    }

    private fun key(moves: List<Move>) = PosKey.of(moves, Move.DEFAULT_SIZE).key

    fun grade(moves: List<Move>): Int? = if (moves.size == 5) five[key(moves)] else null

    /** Next moves that stay on a line of the table, the most balanced of them. */
    fun balanced(moves: List<Move>, cells: List<Move>): List<Move> {
        val rated = cells.mapNotNull { m -> balance[key(moves + m)]?.let { m to it } }
        val best = rated.minOfOrNull { it.second } ?: return emptyList()
        return rated.filter { it.second == best }.map { it.first }
    }
}

/**
 * How the engine negotiates Taraguchi-10. Rapfi knows no command for it, so the
 * decisions come from its evaluations and the fifth-move table, the way Zenyth
 * Web's strongest bots take them (`opening-bot.ts`). Values are win-rate logits.
 *
 * [read] searches a position and returns its lines, best first, or null when the
 * engine did not answer; every decision then still has an answer, without it.
 */
class Taraguchi10Player(
    private val table: FifthMoveTable,
    private val size: Int,
    private val random: Random,
    private val read: suspend (moves: List<Move>, lines: Int, nodes: Long) -> List<PvSnapshot>?,
) {
    private val onTable = size == Move.DEFAULT_SIZE

    /** The position's value for the side to move; 0 when unknown. */
    private suspend fun value(moves: List<Move>, nodes: Long = NODES): Double =
        read(moves, 1, nodes)?.firstOrNull()?.let(::valueOf) ?: 0.0

    /** The table's value of a five-stone position, for Black. */
    private fun tableValue(five: List<Move>): Double? =
        if (onTable) table.grade(five)?.let { GRADE_VALUE[it + 5] } else null

    /**
     * Take the colour that just moved? A clear advantage is always followed; short
     * of it, the swap rate of strong players at that move leans with the value.
     */
    suspend fun wantsSwap(moves: List<Move>): Boolean {
        // An even grade is a wide one: there the engine decides.
        val known = tableValue(moves)?.takeIf { it != 0.0 }
        val gain = known ?: -value(moves)
        val rate = SWAP_RATE[moves.size.coerceIn(1, 5) - 1]
        val p = when {
            gain >= CLEAR_GAIN -> 0.97
            gain <= -CLEAR_GAIN -> 0.03
            else -> 1 / (1 + exp(-(ln(rate / (1 - rate)) + SWAP_SLOPE * gain)))
        }
        return random.nextDouble() < p
    }

    /** Having declined the swap after move 4: ten offers rather than one move? */
    fun offersTen(): Boolean = random.nextDouble() < TEN_RATE / (1 - SWAP_RATE[3])

    /** Move 2..5 inside its square. The colours may change after it, so it looks for balance. */
    suspend fun zoneMove(moves: List<Move>): Move {
        val cells = Taraguchi10.zoneCells(moves, moves.size + 1, size)
        val known = if (onTable) table.balanced(moves, cells) else emptyList()
        if (known.size == 1) return known.first()
        if (known.isNotEmpty()) {
            if (moves.size < 4) return known.random(random)
            return known.shuffled(random).take(FIFTH_PROBE).map { it to abs(value(moves + it, PICK_NODES)) }
                .minBy { it.second }.first
        }
        val lines = read(moves, 12, NODES).orEmpty()
        return lines.filter { it.head in cells }.minByOrNull { abs(valueOf(it)) }?.head ?: cells.first()
    }

    /** Ten fifth moves, good for Black first: White will keep the worst of them. */
    suspend fun offers(four: List<Move>): List<Move> {
        val out = ArrayList<Move>()
        fun add(m: Move) {
            if (out.size < Taraguchi10.OFFERS && Taraguchi10.offerAllowed(four, out, m, size)) out += m
        }
        val cells = Taraguchi10.emptyCells(four, size)
        val graded = cells.mapNotNull { m -> tableValue(four + m)?.let { m to it } }
        val searched = read(four, 20, NODES).orEmpty().mapNotNull { pv -> pv.head?.let { it to valueOf(pv) } }
            .filter { (m, _) -> m in cells && graded.none { it.first == m } }
        (graded + searched).sortedByDescending { it.second }.forEach { add(it.first) }
        cells.forEach(::add)
        return out
    }

    /** The offer that is worst for Black. */
    suspend fun pick(four: List<Move>, offers: List<Move>): Move =
        offers.map { m -> m to (tableValue(four + m)?.let { -it } ?: value(four + m, PICK_NODES)) }
            .maxBy { it.second }.first

    companion object {
        const val NODES = 10_000L
        const val PICK_NODES = 5_000L
        private const val FIFTH_PROBE = 6

        /** About an 82 % win rate. */
        private const val CLEAR_GAIN = 1.5

        /** RenjuNet Taraguchi-10 games of players rated 2400 and up (Zenyth Web `T10_HUMAN`). */
        private val SWAP_RATE = doubleArrayOf(0.83, 0.223, 0.213, 0.705, 0.453)
        private const val SWAP_SLOPE = 0.968
        private const val TEN_RATE = 0.025

        /** Grades −5..+5 as values (Zenyth Web `GRADE_EV` / `EV_SCALE`). */
        private val GRADE_VALUE = doubleArrayOf(-15.0, -6.0, -3.0, -1.5, -0.6, 0.0, 0.6, 1.5, 3.0, 6.0, 15.0)

        internal fun valueOf(pv: PvSnapshot): Double {
            val mate = pv.mate ?: 0
            if (mate != 0) return if (mate > 0) 15.0 else -15.0
            val p = (pv.winRate ?: return 0.0).coerceIn(0.001, 0.999)
            return ln(p / (1 - p))
        }
    }
}
