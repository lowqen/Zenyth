package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.model.Move
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * One engine candidate, seen from the bot. [ev] / [EV_SCALE] is the win rate's logit.
 * [mate] counts plies: positive wins, negative loses, and **0 is already lost** — the
 * engine's `-M0`, a four whose only answer is forbidden.
 */
data class BotCandidate(val move: Move, val ev: Double?, val mate: Int?) {
    /** Shorter wins are better, longer losses are better. */
    internal val rawValue: Double
        get() = if (mate != null) mateSign(mate) * MATE_VALUE - mate * 10.0 else ev ?: 0.0
}

internal const val EV_SCALE = 200.0
internal const val MATE_VALUE = 20_000.0

internal fun mateSign(mate: Int) = if (mate > 0) 1 else -1

/** Moves the attacking side plays in a mate of [mate] plies. */
internal fun attackerMoves(mate: Int) = (abs(mate) + 1) / 2

/* ---- What the bot can see (vision.ts) ---- */

private const val UNSEEN_WIN_BONUS = 60
private const val UNSEEN_LOSS_PENALTY = 40
private const val SHORT_LOSS = 3
private const val LOSS_PLY_EV = 400

/** Values with wins and losses longer than [vision] blurred to «a bit better» and «a bit worse». */
internal fun valuesWithVision(candidates: List<BotCandidate>, vision: Int?): List<Double> {
    if (vision == null) return candidates.map { it.rawValue }
    val base = candidates.filter { it.mate == null }.mapNotNull { it.ev }.maxOrNull() ?: 0.0
    return candidates.map { c ->
        val mate = c.mate
        when {
            mate == null || attackerMoves(mate) <= vision -> c.rawValue
            mate > 0 -> base + UNSEEN_WIN_BONUS + maxOf(0, 60 - mate)
            else -> base - UNSEEN_LOSS_PENALTY
        }
    }
}

/** With a safe move on the list, never pick a loss the bot sees; with none, hold out longest. */
internal fun guardLosses(
    candidates: List<BotCandidate>,
    values: List<Double>,
    vision: Int?,
): Pair<List<Double>, List<Boolean>> {
    val seen = candidates.map { c ->
        c.mate != null && mateSign(c.mate) < 0 &&
            (vision == null || attackerMoves(c.mate) <= maxOf(vision, SHORT_LOSS))
    }
    if (seen.any { !it }) return values to seen
    return candidates.map { -MATE_VALUE + minOf(40, abs(it.mate!!)) * LOSS_PLY_EV } to candidates.map { false }
}

/* ---- Choosing (select.ts) ---- */

/** Losses up to this many logits count as the same move for engine bots. */
internal const val EQUAL_BAND = 0.1

/** Regan and Haworth's «Intrinsic Chess Ratings» choice: exp(−(loss / s)^c). */
internal fun reganWeights(values: List<Double>, s: Double, c: Double, band: Double): List<Double> {
    val best = values.maxOrNull() ?: return emptyList()
    val sensitivity = if (s > 1e-6) s else 1e-6
    return values.map { exp(-(maxOf(0.0, (best - it) / EV_SCALE - band) / sensitivity).pow(c)) }
}

internal data class StyleFeatures(
    val attack: Double,
    val defense: Double,
    val center: Double,
    val trap: Double = 0.0,
)

internal fun applyStyle(
    weights: List<Double>,
    values: List<Double>,
    features: List<StyleFeatures>,
    style: BotStyle,
): List<Double> {
    val best = values.maxOrNull() ?: return emptyList()
    return weights.mapIndexed { i, w ->
        if ((best - values[i]) / EV_SCALE > style.window) return@mapIndexed w
        val f = features[i]
        w * exp(
            style.attack * f.attack + style.defense * f.defense +
                style.center * f.center + style.trap * f.trap,
        )
    }
}
