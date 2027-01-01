package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.model.Move

internal const val EMPTY = 0
internal const val BLACK = 1
internal const val WHITE = 2
private const val OUTSIDE = -1

internal fun opponentOf(color: Int) = if (color == BLACK) WHITE else BLACK
internal fun colorToMove(plies: Int) = if (plies % 2 == 0) BLACK else WHITE
internal fun distance(a: Move, b: Move) = maxOf(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y))

/**
 * A light board for counting shapes. It knows nothing about Renju's forbidden points;
 * those are the engine's to say (`core/bots/grid.ts`, `shapes.ts`).
 */
internal class BotGrid(val size: Int = Move.DEFAULT_SIZE) {
    private val cells = IntArray(size * size)

    fun at(x: Int, y: Int): Int =
        if (x in 0 until size && y in 0 until size) cells[y * size + x] else OUTSIDE

    fun at(m: Move): Int = at(m.x, m.y)
    fun isEmpty(m: Move): Boolean = at(m) == EMPTY
    operator fun set(m: Move, color: Int) { cells[m.y * size + m.x] = color }

    fun copy(): BotGrid = BotGrid(size).also { cells.copyInto(it.cells) }

    /** All cells, row by row. */
    fun points(): Sequence<Move> = (0 until size * size).asSequence().map { Move(it % size, it / size) }

    /** Run [block] with [color] on [m], then put the cell back. */
    inline fun <T> with(m: Move, color: Int, block: () -> T): T {
        val was = at(m)
        set(m, color)
        try {
            return block()
        } finally {
            set(m, was)
        }
    }

    companion object {
        fun of(moves: List<Move>, size: Int = Move.DEFAULT_SIZE) = BotGrid(size).apply {
            moves.forEachIndexed { i, m -> this[m] = colorToMove(i) }
        }
    }
}

internal enum class ThreatKind { FIVE, OPEN_FOUR, FOUR, THREE }

/** What one stone makes along one line. [points] complete it: fives for a four, open fours for a three. */
internal data class Threat(
    val kind: ThreatKind,
    val diagonal: Boolean,
    val split: Boolean = false,
    val points: List<Move> = emptyList(),
)

/** Horizontal, vertical, then the two diagonals. */
internal val DIRECTIONS = listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)

private fun BotGrid.runLength(m: Move, dir: Int, color: Int): Int {
    val (dx, dy) = DIRECTIONS[dir]
    var n = 1
    var k = 1
    while (at(m.x + k * dx, m.y + k * dy) == color) { n++; k++ }
    k = 1
    while (at(m.x - k * dx, m.y - k * dy) == color) { n++; k++ }
    return n
}

/** Renju: Black needs exactly five, White five or more. */
private fun BotGrid.isFive(m: Move, dir: Int): Boolean {
    val color = at(m)
    if (color != BLACK && color != WHITE) return false
    val run = runLength(m, dir, color)
    return if (color == BLACK) run == 5 else run >= 5
}

/** Every cell where [color] would make five at once. */
internal fun BotGrid.fivePoints(color: Int): List<Move> = points().filter { m ->
    isEmpty(m) && with(m, color) { DIRECTIONS.indices.any { isFive(m, it) } }
}.toList()

/** Empty cells on the line through [m] within four steps, in order. */
private fun BotGrid.lineCells(m: Move, dir: Int): List<Move> {
    val (dx, dy) = DIRECTIONS[dir]
    return (-4..4).filter { it != 0 }.map { Move(m.x + it * dx, m.y + it * dy) }.filter { isEmpty(it) }
}

private fun BotGrid.fivesOnLine(m: Move, dir: Int): List<Move> {
    val color = at(m)
    return lineCells(m, dir).filter { e -> with(e, color) { isFive(m, dir) } }
}

/** The threats of the stone standing on [m], the strongest per line. */
internal fun BotGrid.threatsAt(m: Move): List<Threat> {
    val color = at(m)
    if (color != BLACK && color != WHITE) return emptyList()
    return DIRECTIONS.indices.mapNotNull { dir ->
        val diagonal = dir >= 2
        if (isFive(m, dir)) return@mapNotNull Threat(ThreatKind.FIVE, diagonal)
        val fives = fivesOnLine(m, dir)
        if (fives.isNotEmpty()) {
            val kind = if (fives.size >= 2) ThreatKind.OPEN_FOUR else ThreatKind.FOUR
            return@mapNotNull Threat(kind, diagonal, points = fives)
        }
        val fours = lineCells(m, dir).filter { e -> with(e, color) { fivesOnLine(m, dir).size >= 2 } }
        if (fours.isEmpty()) null
        else Threat(ThreatKind.THREE, diagonal, split = runLength(m, dir, color) < 3, points = fours)
    }
}

/** The threats [color] would have by playing the empty cell [m]. */
internal fun BotGrid.threatsIfPlaced(m: Move, color: Int): List<Threat> =
    if (!isEmpty(m)) emptyList() else with(m, color) { threatsAt(m) }
