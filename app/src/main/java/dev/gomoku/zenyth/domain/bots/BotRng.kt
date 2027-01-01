package dev.gomoku.zenyth.domain.bots

/**
 * mulberry32, the web's generator (`core/bots/rng.ts`). Every random choice of a bot
 * comes from one of these in a fixed order, so the same seed and the same engine
 * answers give the same move in both apps.
 */
class BotRng(seed: Int) {
    private var a = seed

    /** [0, 1) */
    fun next(): Double {
        a += 0x6d2b79f5
        var t = a
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        return ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
    }

    /** One of [n] items, evenly. */
    fun index(n: Int): Int = minOf(n - 1, (next() * n).toInt())

    /** An index drawn by [weights], which need not sum to 1; the first when all are 0. */
    fun sample(weights: List<Double>): Int {
        val total = weights.sumOf { maxOf(it, 0.0) }
        if (total.isNaN() || total <= 0.0) return 0
        var r = next() * total
        weights.forEachIndexed { i, weight ->
            val w = maxOf(weight, 0.0)
            if (r < w) return i
            r -= w
        }
        return weights.lastIndex
    }
}
