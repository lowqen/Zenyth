package dev.gomoku.zenyth.core.model

import kotlin.math.abs
import kotlin.math.max

/**
 * The Taraguchi-10 opening, as Zenyth Web plays it (`core/bots/taraguchi.ts`).
 * «Black» and «White» are whoever holds the colour at that moment.
 *
 *  1. Move 1 on the centre, 2 inside 3×3, 3 inside 5×5, 4 inside 7×7. After each
 *     of the first three, whoever did not play it may swap colours.
 *  2. After move 4 Black chooses: swap · move 5 inside 9×9 · offer ten fifth moves.
 *     After that swap, the new Black plays move 5 inside 9×9.
 *  3. Move 5 inside 9×9: White may swap once more. Ten offers: White keeps one of
 *     them as move 5 and there is no swap. Move 6 goes anywhere.
 */
object Taraguchi10 {
    const val OFFERS = 10

    /** The move the negotiation ends with; from the next one on it is an ordinary game. */
    const val LAST_PLY = 5

    /** Half the side of the square move [n] (from 1) must land in, or null for anywhere. */
    fun zoneRadius(n: Int): Int? = if (n <= LAST_PLY) n - 1 else null

    fun inZone(cell: Move, n: Int, size: Int): Boolean {
        if (!cell.isInside(size)) return false
        val r = zoneRadius(n) ?: return true
        val c = size / 2
        return abs(cell.x - c) <= r && abs(cell.y - c) <= r
    }

    /** Every empty point of the board, nearest the centre first. */
    fun emptyCells(moves: List<Move>, size: Int): List<Move> {
        val c = size / 2
        val out = ArrayList<Move>(size * size)
        for (y in 0 until size) for (x in 0 until size) Move(x, y).let { if (it !in moves) out += it }
        return out.sortedBy { max(abs(it.x - c), abs(it.y - c)) * 100 + abs(it.x - c) + abs(it.y - c) }
    }

    fun zoneCells(moves: List<Move>, n: Int, size: Int): List<Move> =
        emptyCells(moves, size).filter { inZone(it, n, size) }

    /** May [cell] join [offers]: empty, and not the mirror or rotation of one already there. */
    fun offerAllowed(four: List<Move>, offers: List<Move>, cell: Move, size: Int): Boolean {
        if (!cell.isInside(size) || cell in four || cell in offers) return false
        val key = PosKey.of(four + cell, size).key
        return offers.none { PosKey.of(four + it, size).key == key }
    }
}

/** A decision the negotiation waits for that is not a stone. */
sealed interface T10Step {
    /** Swap after move [after]? Asked of whoever is to move. */
    data class Swap(val after: Int) : T10Step

    /** After move 4, Black: swap, one fifth move, or ten offers. */
    data object Choice : T10Step

    /** Black puts the ten fifth moves on the board. */
    data object Offer : T10Step

    /** White keeps one of them. */
    data object Pick : T10Step
}

/** The player's answers to the questions above. */
enum class T10Choice { KEEP, SWAP, ONE, TEN, OFFER }

/** Where the negotiation stands. */
data class T10State(
    /** The last move whose swap question is settled. */
    val decided: Int = 0,
    /** After move 4: 1 = one fifth move inside 9×9, 2 = ten offers. */
    val option: Int? = null,
    /** The ten fifth moves, once all are on offer. */
    val offers: List<Move> = emptyList(),
    /** The ones the player has put down so far. */
    val draft: List<Move> = emptyList(),
    /** What was last decided, for the line under the board. */
    val note: String? = null,
) {
    /** The decision due with [n] stones on the board, or null: then a stone is. */
    fun pending(n: Int): T10Step? = when {
        n in 1..3 && decided < n -> T10Step.Swap(n)
        n == 4 && option == null -> T10Step.Choice
        n == 4 && option == 2 -> if (offers.isEmpty()) T10Step.Offer else T10Step.Pick
        n == 5 && option == 1 && decided < 5 -> T10Step.Swap(5)
        else -> null
    }

    companion object {
        /**
         * A line that did not come from the negotiation (undo, a loaded game): what
         * was settled up to here stays settled, the choice after move 4 is open again.
         */
        fun at(n: Int) = T10State(decided = n)
    }
}

/** The decision due now with [n] stones on the board, whoever owes it. */
fun GameState.t10Step(n: Int): T10Step? =
    if (opening == OpeningProtocol.TARAGUCHI10 && !over) t10.pending(n) else null

private fun colorToMove(n: Int) = if (n % 2 == 0) StoneColor.BLACK else StoneColor.WHITE

/** Is the next step of the negotiation — a decision or a stone — the engine's? */
fun GameState.t10EngineDue(n: Int): Boolean {
    if (opening != OpeningProtocol.TARAGUCHI10 || over) return false
    val step = t10.pending(n)
    val mover = colorToMove(n)
    return when {
        // The one step owed by the side that is not to move: White keeps an offer.
        step == T10Step.Pick -> engineOwns(mover.other())
        step != null -> engineOwns(mover)
        else -> n < Taraguchi10.LAST_PLY && engineOwns(mover)
    }
}

/** The decision the player owes now, or null. */
fun GameState.t10Ask(n: Int): T10Step? = t10Step(n)?.takeIf { !thinking && !t10EngineDue(n) }

/** The square the player's next stone must land in (its half side), or null. */
fun GameState.t10Zone(n: Int): Int? {
    if (opening != OpeningProtocol.TARAGUCHI10 || over || thinking) return null
    if (n >= Taraguchi10.LAST_PLY || t10.pending(n) != null || t10EngineDue(n)) return null
    return Taraguchi10.zoneRadius(n + 1)
}
