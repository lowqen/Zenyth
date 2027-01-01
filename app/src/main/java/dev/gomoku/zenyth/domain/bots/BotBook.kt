package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PosKey
import kotlin.math.abs
import kotlin.math.pow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val SIZE = Move.DEFAULT_SIZE

/**
 * What bots know about openings: how often people of each strength played each move
 * (a ten-move tree from RenjuNet games), the official joseki lines, and the fifth-move
 * table. 15×15 only. Port of `core/bots/book.ts` and `five-table.ts`.
 */
class BotOpenings(
    humanOpenings: String,
    josekiBook: String,
    fifthMoves: List<Pair<List<Move>, Int>>,
) {
    private class Node(val cell: Move, val games: List<Int>, val next: List<Node>)

    private val plies: Int
    private val bandStarts: List<Int>
    private val tree: List<Node>
    private val joseki: List<List<Move>>

    /** Position after five moves → grade, and after four → Black's best graded fifth. */
    private val five = HashMap<String, Int>()
    private val four = HashMap<String, Int>()

    /** Position after 1..5 moves of a line → the smallest |grade| it can still reach. */
    private val evenness = HashMap<String, Int>()

    init {
        val file = Json.parseToJsonElement(humanOpenings).jsonObject
        plies = file.getValue("plies").jsonPrimitive.int
        bandStarts = file.getValue("bands").jsonArray
            .mapNotNull { it.jsonObject["from"]?.jsonPrimitive?.content?.toIntOrNull() }
        tree = file.getValue("tree").jsonArray.map { node(it.jsonArray) }
        joseki = Json.parseToJsonElement(josekiBook).jsonObject.getValue("lines").jsonArray
            .map { line -> line.jsonArray.map { it.jsonPrimitive.int.let { k -> Move(k % SIZE, k / SIZE) } } }
        for ((line, grade) in fifthMoves) {
            if (line.size != 5) continue
            for (n in 1..5) evenness.merge(key(line.take(n)), abs(grade), ::minOf)
            if (five.putIfAbsent(key(line), grade) != null) continue
            four.merge(key(line.take(4)), grade, ::maxOf)
        }
    }

    private fun node(a: JsonArray): Node = Node(
        cell = requireNotNull(Move.fromLabel(a[0].jsonPrimitive.content)),
        games = a[1].jsonArray.map { it.jsonPrimitive.int },
        next = a.drop(2).map { node(it.jsonArray) },
    )

    private fun key(moves: List<Move>) = PosKey.of(moves, SIZE).key

    /** Moves four and five that reach an exactly even position of the table. */
    fun balanced(moves: List<Move>, playable: (Move) -> Boolean): List<Move> {
        if (moves.size != 3 && (moves.size != 4 || key(moves) !in four)) return emptyList()
        val table = if (moves.size == 3) four else five
        return cells.filter { it !in moves && playable(it) && table[key(moves + it)] == 0 }
    }

    /** Black's grade of a five-stone position, −5..+5, or null when the table has none. */
    fun grade(moves: List<Move>): Int? = if (moves.size == 5) five[key(moves)] else null

    /** The graded fifth moves of a four-stone position, row by row. */
    fun fifths(moves: List<Move>): List<Pair<Move, Int>> {
        if (moves.size != 4 || key(moves) !in four) return emptyList()
        return cells.mapNotNull { m -> if (m in moves) null else five[key(moves + m)]?.let { m to it } }
    }

    /** Next moves, up to the fifth, that stay on a line of the table: the ones that can end most even. */
    fun onLine(moves: List<Move>, playable: (Move) -> Boolean): List<Move> {
        if (moves.size !in 1..4) return emptyList()
        val rated = cells.filter { it !in moves && playable(it) }.mapNotNull { m -> evenness[key(moves + m)]?.let { m to it } }
        val best = rated.minOfOrNull { it.second } ?: return emptyList()
        return rated.filter { it.second == best }.map { it.first }
    }

    /** The next moves of every joseki line the game is on, under any symmetry. */
    private fun josekiNext(moves: List<Move>): List<Move> {
        val out = LinkedHashSet<Move>()
        for (line in joseki) {
            if (line.size <= moves.size) continue
            for (t in 0 until 8) {
                if (moves.indices.any { PosKey.tf(t, SIZE, moves[it]) != line[it] }) continue
                val next = PosKey.tf(PosKey.inverse(t), SIZE, line[moves.size])
                if (next !in moves) out += next
            }
        }
        return out.toList()
    }

    /**
     * The tree's next moves with every board cell each stands for. The tree stores one
     * line per symmetry class: each move is the smallest cell any still-possible symmetry gives.
     */
    private fun options(moves: List<Move>): List<Pair<Node, List<Move>>>? {
        if (moves.size >= plies) return null
        var alive = (0 until 8).toList()
        var nodes = tree
        for (m in moves) {
            val best = alive.minOf { index(PosKey.tf(it, SIZE, m)) }
            alive = alive.filter { index(PosKey.tf(it, SIZE, m)) == best }
            nodes = nodes.find { index(it.cell) == best }?.next ?: return null
        }
        return nodes.map { n ->
            n to cells.filter { m -> m !in moves && alive.any { PosKey.tf(it, SIZE, m) == n.cell } }
        }
    }

    /** A book move for a bot of [rating], or null when it is out of book. */
    fun pick(
        use: BotBookUse,
        rating: Double,
        moves: List<Move>,
        rng: BotRng,
        playable: (Move) -> Boolean,
    ): Move? {
        if (moves.size >= minOf(use.depth, plies)) return null
        val chance = use.joseki ?: 0.0
        if (chance > 0) {
            val next = josekiNext(moves).filter(playable)
            if (next.isNotEmpty() && rng.next() < chance) return next[rng.index(next.size)]
        }
        val options = options(moves).orEmpty()
            .map { (node, cells) -> node to cells.filter(playable) }
            .filter { it.second.isNotEmpty() }
        if (options.isEmpty()) return null
        val band = use.band ?: bandStarts.count { rating >= it }
        val weights = options.map { (node, _) ->
            ((node.games.getOrNull(band) ?: 0) + 0.5).pow(use.temperature ?: 1.0)
        }
        var r = rng.next() * weights.sum()
        var i = 0
        while (i < weights.lastIndex && r >= weights[i]) r -= weights[i++]
        val boards = options[i].second
        return boards[rng.index(boards.size)]
    }

    private companion object {
        val cells = List(SIZE * SIZE) { Move(it % SIZE, it / SIZE) }
        fun index(m: Move) = m.y * SIZE + m.x
    }
}
