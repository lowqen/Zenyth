package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.model.Move
import kotlin.math.ln
import kotlin.math.floor

/**
 * How bots overlook things (`salience.ts`, `blind.ts`) and how the weakest ones read
 * the board at all (`heuristic.ts`).
 */
enum class BotLapseKind { FOUR, OPEN_THREE, SPLIT_THREE, INDIRECT }

internal data class ThreatInfo(val kind: BotLapseKind, val diagonal: Boolean, val lines: Int)

/** What the opponent's last move threatens; an evaluation [swing] with no shape is indirect. */
internal fun classifyThreat(threats: List<Threat>, swing: Double?, swingThreshold: Double): ThreatInfo? {
    val fours = threats.filter { it.kind == ThreatKind.FOUR || it.kind == ThreatKind.OPEN_FOUR }
    val threes = threats.filter { it.kind == ThreatKind.THREE }
    val lines = fours.size + threes.size
    if (fours.isNotEmpty()) return ThreatInfo(BotLapseKind.FOUR, fours.all { it.diagonal }, lines)
    if (threes.isNotEmpty()) {
        val open = threes.filter { !it.split }
        return ThreatInfo(
            if (open.isNotEmpty()) BotLapseKind.OPEN_THREE else BotLapseKind.SPLIT_THREE,
            open.ifEmpty { threes }.all { it.diagonal },
            lines,
        )
    }
    if (swing != null && swing >= swingThreshold) return ThreatInfo(BotLapseKind.INDIRECT, false, 0)
    return null
}

internal fun lapseProbability(info: ThreatInfo, near: Boolean, p: BotLapse): Double {
    val rate = when (info.kind) {
        BotLapseKind.FOUR -> p.rates.four
        BotLapseKind.OPEN_THREE -> p.rates.openThree
        BotLapseKind.SPLIT_THREE -> p.rates.splitThree
        BotLapseKind.INDIRECT -> p.rates.indirect
    }
    var q = rate * p.scale
    if (info.diagonal) q *= p.diagonalFactor
    if (info.lines >= 2) q *= p.multiFactor
    if (near) q *= p.nearFactor
    return q.coerceIn(0.0, 0.95)
}

/** Did the threat appear within two cells of the bot's own last stone? */
internal fun nearBotLast(threats: List<Threat>, last: Move, botLast: Move?): Boolean {
    if (botLast == null || threats.isEmpty()) return false
    return distance(last, botLast) <= 2 || threats.any { t -> t.points.any { distance(it, botLast) <= 2 } }
}

/** A stone that blocked the bot's own three or four is never overlooked. */
internal fun BotGrid.blockedBot(hidden: Move, me: Int): Boolean = with(hidden, EMPTY) {
    threatsIfPlaced(hidden, me).any { it.kind != ThreatKind.THREE }
}

private fun weight(threats: List<Threat>): Int = threats.sumOf {
    when (it.kind) {
        ThreatKind.FIVE -> 0
        ThreatKind.OPEN_FOUR -> 35
        ThreatKind.FOUR -> 25
        ThreatKind.THREE -> 10
    }
}

private fun BotGrid.neutralizes(m: Move, me: Int, last: Move): Boolean {
    if (!isEmpty(m)) return false
    val before = weight(threatsAt(last))
    return before != 0 && with(m, me) { weight(threatsAt(last)) } < before
}

/** An engine loss this small is a good enough answer, not an oversight. */
private const val ADEQUATE_LOSS = 0.5 * EV_SCALE

/**
 * Candidates read with the last stone missing, made safe for the real board: moves that
 * happen to answer the threat are no oversight, touching the unseen stone looks odd, and
 * a win that exists only on the blind board is toned down.
 */
internal fun BotGrid.filterBlind(
    blind: List<BotCandidate>,
    me: Int,
    hidden: Move,
    forbidden: List<Move>,
    real: List<BotCandidate>?,
): List<BotCandidate> {
    val realBest = real?.maxOfOrNull { it.rawValue }
    fun adequate(m: Move): Boolean {
        if (neutralizes(m, me, hidden)) return true
        val r = real?.find { it.move == m } ?: return false
        return realBest!! - r.rawValue <= ADEQUATE_LOSS
    }
    val kept = blind.filter {
        isEmpty(it.move) && it.move !in forbidden && distance(it.move, hidden) > 1 && !adequate(it.move)
    }
    val plainBest = kept.filter { it.mate == null }.mapNotNull { it.ev }.maxOrNull()
    return kept.map { c ->
        val falseWin = c.mate != null && c.mate > 0 &&
            real?.any { it.move == c.move && (it.mate ?: 0) > 0 } != true
        if (falseWin) BotCandidate(c.move, (plainBest ?: 0.0) + 60, null) else c
    }
}

/* ---- Shape scores, the L tier's only reading ---- */

private val WINDOW_SCORE = intArrayOf(0, 2, 12, 70, 500, 100_000)
private const val EV_PER_LN = 120

private fun BotGrid.windowScore(m: Move, color: Int): Int {
    var total = 0
    for ((dx, dy) in DIRECTIONS) for (start in -4..0) {
        val window = (0 until 5).map { at(m.x + (start + it) * dx, m.y + (start + it) * dy) }
        if (window.all { it == EMPTY || it == color }) {
            total += WINDOW_SCORE[minOf(5, window.count { it == color } + 1)]
        }
    }
    return total
}

/** Empty cells within two of a stone, scored by the five-cell windows through them. */
internal fun BotGrid.heuristicCandidates(
    color: Int,
    forbidden: List<Move>,
    limit: Int = 12,
): List<BotCandidate> {
    val stones = points().filter { !isEmpty(it) }.toList()
    val near = points().filter { m -> isEmpty(m) && stones.any { distance(it, m) <= 2 } }.toList()
        .ifEmpty { listOf(Move(size / 2, size / 2)).filter { isEmpty(it) } }
    return near.filter { it !in forbidden }
        .map { m ->
            val score = windowScore(m, color) + 0.9 * windowScore(m, opponentOf(color))
            BotCandidate(m, floor(EV_PER_LN * ln(1 + score) + 0.5), null)
        }
        .sortedByDescending { it.ev } // stable: ties stay row by row
        .take(limit)
}
