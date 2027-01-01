package dev.gomoku.zenyth.domain.play

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotDefinition
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The player's Renju rating, estimated from the games against bots: what
 * rating.renju.net might give after tournaments. Port of the web's
 * `core/bots/my-rating.ts`, where the constants and their simulations are explained.
 *
 * It is the same Whole History Rating: a rating a day, drifting from day to day, fitted
 * to all games at once. The bots' ratings are known, so only the player's move. Nothing
 * is kept but the games; every number is worked out from them again.
 */

/** Why a game is left out. */
enum class Exclusion { CUSTOM, HELP, BLIND, CONTINUED, UNKNOWN_BOT, ADAPTIVE, VERSION, ENGINE }

/** A bot with what the estimate needs of it. Bots of one [family] share their weaknesses. */
class RatedBot(val def: BotDefinition, val family: String) {
    val id: String get() = def.id
    val rating: Double get() = def.strength

    /** Half the 95 % range of the measurement. */
    val ci95: Double get() = def.ratingCi ?: 150.0
}

/** [advantage] is what the player's colour was worth. */
class CountedGame(val record: PlayRecord, val bot: RatedBot, val weight: Double, val advantage: Double, val day: Int)

/** [day] counts calendar days from 1970-01-01. */
data class RatingPoint(val day: Int, val rating: Double, val ci95: Double)

data class Estimate(
    val rating: Double,
    /** Half the 95 % range; the three parts squared and added. */
    val ci95: Double,
    /** From the number of games, the bots' own ratings, and the scale they are on. */
    val games95: Double,
    val bots95: Double,
    val scale95: Double,
    /** The first two parts, which more games make smaller, and how small they must be. */
    val own95: Double,
    val ownLimit: Double,
    val counted: Int,
    /** The games' weights added up. */
    val effective: Double,
    val distinctBots: Int,
    /** Different bots near the estimate. */
    val nearBots: Int,
    val black: Int,
    val white: Int,
    val confirmed: Boolean,
    /** About how many more games until [confirmed]. */
    val needMore: Int,
    /** Outside the ratings where human games were measured. */
    val extrapolated: Boolean,
    val history: List<RatingPoint>,
)

/** A bot worth playing next, and the player's chance against it. */
data class Suggestion(val bot: BotDefinition, val chance: Double)

/** Everything the rating page shows; [estimate] is null before the first game that counts. */
data class MyRating(
    val estimate: Estimate? = null,
    val suggestions: List<Suggestion> = emptyList(),
    val excluded: Map<Exclusion, Int> = emptyMap(),
    /** By game id; an end after an undo is the later one. */
    val excludedGames: Map<String, Exclusion> = emptyMap(),
    val humanRange: IntRange = 0..0,
)

/** The web's measurements of the bots' scale and of Black's advantage. */
class RatingTables(private val scale: Scale, private val advantage: Advantage) {
    @Serializable
    class Scale(val humanRange: List<Int>, val band: List<Point>) {
        @Serializable
        class Point(val display: Double, val ci95: Double)
    }

    @Serializable
    class Advantage(val free: Kind, val swapFirst: Kind, val t10: Kind) {
        @Serializable
        class Kind(val bands: List<Band>) {
            fun at(rating: Double) = (bands.find { rating >= it.from && rating < it.to } ?: bands.last()).use
        }

        @Serializable
        class Band(val from: Double, val to: Double, val use: Double)
    }

    val humanRange: IntRange = scale.humanRange.let { (lo, hi) -> lo..hi }

    /** 95 % error of the scale itself; flat beyond the ends of the table. */
    fun scale95(rating: Double): Double {
        val band = scale.band
        if (rating <= band.first().display) return band.first().ci95
        val i = band.indexOfFirst { rating <= it.display }
        if (i < 0) return band.last().ci95
        val lo = band[i - 1]
        val hi = band[i]
        return lo.ci95 + (hi.ci95 - lo.ci95) * (rating - lo.display) / (hi.display - lo.display)
    }

    /** What holding Black is worth against a bot of this rating. */
    fun blackAdvantage(opening: PlayOpening, cells: List<Int>, botRating: Double): Double = when (opening) {
        PlayOpening.NONE -> advantage.free
        // Only edge first moves were measured; a bot swaps an inner one and then holds Black as in free Renju.
        PlayOpening.SWAP_FIRST -> if (innerFirst(cells.firstOrNull())) advantage.free else advantage.swapFirst
        PlayOpening.TARAGUCHI10 -> advantage.t10
        PlayOpening.BALANCED -> null
    }?.at(botRating) ?: 0.0

    private fun innerFirst(cell: Int?): Boolean {
        if (cell == null) return false
        val x = (cell % PLAY_SIZE).let { minOf(it, PLAY_SIZE - 1 - it) }
        val y = (cell / PLAY_SIZE).let { minOf(it, PLAY_SIZE - 1 - it) }
        return x > 1 && y > 1 && x + y > 5
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The web's `arena-scale.json` and `color-advantage.json`, unchanged. */
        fun parse(scale: String, advantage: String) =
            RatingTables(json.decodeFromString(scale), json.decodeFromString(advantage))
    }
}

class RatingModel(private val catalog: BotCatalog, private val tables: RatingTables) {

    /** The bots with a rating of their own. The five simplest think alike and make one family. */
    val bots: List<RatedBot> = catalog.levels.map { RatedBot(it, it.id) } +
        catalog.characters.map { RatedBot(it, if (it.category == "intro") "intro" else it.id) }
    private val byId = bots.associateBy { it.id }

    fun exclusionOf(r: PlayRecord): Exclusion? = when {
        r.mode == PlayMode.CUSTOM -> Exclusion.CUSTOM
        r.hints > 0 || r.undos > 0 -> Exclusion.HELP
        r.blind != null -> Exclusion.BLIND
        r.continued -> Exclusion.CONTINUED
        catalog.adaptive(r.botId) != null -> Exclusion.ADAPTIVE
        else -> when {
            r.botId !in byId -> Exclusion.UNKNOWN_BOT
            byId.getValue(r.botId).def.version != r.botVersion -> Exclusion.VERSION
            // The same bots were matched on both engines and came out alike (docs/engineering-notes.md §10).
            r.engine != BOT_ENGINE && r.engine != catalog.arenaEngine -> Exclusion.ENGINE
            else -> null
        }
    }

    /**
     * The games that count, by date. A bot played again and again counts less each time, and
     * a line repeated against it hardly at all: a weakness learnt by heart is no strength.
     */
    fun weigh(records: List<PlayRecord>): List<CountedGame> {
        val seen = HashMap<String, MutableList<PlayRecord>>()
        val family = HashMap<String, Int>()
        return records.sortedBy { it.date }.filter { exclusionOf(it) == null }.map { r ->
            val bot = byId.getValue(r.botId)
            val before = seen.getOrPut(bot.id) { ArrayList() }
            val kin = (family[bot.family] ?: 0) - before.size
            val weight = 1 / (1 + before.size / BOT_DECAY) / (1 + kin / FAMILY_DECAY) *
                if (before.any { samePrefix(it.cells, r.cells) }) REPEAT_WEIGHT else 1.0
            before += r
            family[bot.family] = (family[bot.family] ?: 0) + 1
            val black = tables.blackAdvantage(r.opening, r.cells, bot.rating)
            CountedGame(r, bot, weight, if (r.humanBlack) black else -black, dayOf(r.date))
        }
    }

    fun rate(records: List<PlayRecord>, now: Long): MyRating {
        val games = weigh(records)
        val estimate = estimate(games, now)
        val out = records.mapNotNull { r -> exclusionOf(r)?.let { r.gameId to it } }
        return MyRating(
            estimate = estimate,
            suggestions = estimate?.let { e -> recommend(e.rating, games).map { Suggestion(it.def, winChance(e.rating, it.rating)) } }.orEmpty(),
            excluded = out.groupingBy { it.second }.eachCount().toSortedMap(),
            excludedGames = out.toMap(),
            humanRange = tables.humanRange,
        )
    }

    fun estimate(games: List<CountedGame>, now: Long): Estimate? {
        val days = fit(games)
        val last = days.lastOrNull() ?: return null
        val rating = last.rating
        // Each day without a game makes today less certain.
        val sd = sqrt(last.sd * last.sd + DAY_VARIANCE * (dayOf(now) - last.day).coerceAtLeast(0))
        val games95 = 1.96 * sd
        val bots95 = botPart(games, rating)
        val scale95 = tables.scale95(rating)
        val own95 = norm(games95, bots95)
        val limit = (sqrt(SLACK * SLACK - 1) * scale95).coerceIn(OWN_MIN, OWN_MAX)
        val bots = games.map { it.bot }.distinctBy { it.id }
        val near = bots.count { abs(it.rating - rating) <= NEAR }
        val black = games.count { it.record.humanBlack }
        val white = games.size - black
        val confirmed = games.size >= MIN_GAMES && own95 <= limit && bots.size >= MIN_BOTS && near >= MIN_NEAR &&
            black > 0 && white > 0
        return Estimate(
            rating = rating,
            ci95 = norm(own95, scale95),
            games95 = games95,
            bots95 = bots95,
            scale95 = scale95,
            own95 = own95,
            ownLimit = limit,
            counted = games.size,
            effective = games.sumOf { it.weight },
            distinctBots = bots.size,
            nearBots = near,
            black = black,
            white = white,
            confirmed = confirmed,
            needMore = if (confirmed) 0 else maxOf(
                maxOf(1, MIN_GAMES - games.size, MIN_BOTS - bots.size),
                maxOf(MIN_NEAR - near, (if (black > 0) 0 else 1) + (if (white > 0) 0 else 1)),
                gamesForRange(limit, bots95, sd),
            ),
            extrapolated = rating < tables.humanRange.first || rating > tables.humanRange.last,
            history = days.map { RatingPoint(it.day, it.rating, norm(1.96 * it.sd, bots95, tables.scale95(it.rating))) },
        )
    }

    /** Games against even bots until the range is narrow enough, each worth its weight of about 0.8. */
    private fun gamesForRange(limit: Double, bots95: Double, sd: Double): Int {
        val room = limit * limit - bots95 * bots95
        if (room <= 0) return MOST_MORE
        val target = 1 / square(sqrt(room) / 1.96 * Q)
        val have = 1 / square(sd * Q)
        return ceil((target - have) / (0.25 * 0.8)).coerceIn(0.0, MOST_MORE.toDouble()).toInt()
    }

    /** Most can be learnt from an even game with a bot not played much. */
    fun recommend(rating: Double, games: List<CountedGame>, count: Int = 3): List<RatedBot> {
        val played = games.groupingBy { it.bot.id }.eachCount()
        fun worth(b: RatedBot): Double {
            val p = winChance(rating, b.rating)
            return 1 / (1 + (played[b.id] ?: 0) / BOT_DECAY) * p * (1 - p)
        }
        return bots.sortedWith(compareByDescending(::worth).thenBy { it.rating }).take(count)
    }

    internal class Day(val day: Int, val rating: Double, val sd: Double)

    /** Newton's method on the days' ratings at once; the Hessian is tridiagonal (Coulom 2008). */
    internal fun fit(games: List<CountedGame>): List<Day> {
        if (games.isEmpty()) return emptyList()
        val byDay = games.groupBy { it.day }.toSortedMap()
        val days = byDay.keys.toIntArray()
        val n = days.size
        val played = byDay.values.toList()
        val prior = PRIOR * Q
        val drift = DoubleArray(n - 1) { DAY_VARIANCE * Q * Q * (days[it + 1] - days[it]) }
        val r = DoubleArray(n) { prior }
        val grad = DoubleArray(n)
        val diag = DoubleArray(n)
        val off = DoubleArray(n - 1) { -1 / drift[it] }

        fun build() {
            for (i in 0 until n) {
                var g = 0.0
                var h = 0.0
                for (c in played[i]) {
                    val p = logistic(r[i] - (c.bot.rating - c.advantage) * Q)
                    g += c.weight * (c.record.score - p)
                    h += c.weight * p * (1 - p)
                }
                if (i == 0) {
                    // Two draws with an average player, so the first games do not decide everything.
                    val p = logistic(r[0] - prior)
                    g += VIRTUAL_DRAWS * (0.5 - p)
                    h += VIRTUAL_DRAWS * p * (1 - p)
                }
                grad[i] = g
                diag[i] = h
            }
            for (i in 0 until n - 1) {
                val d = (r[i + 1] - r[i]) / drift[i]
                grad[i] += d
                grad[i + 1] -= d
                diag[i] += 1 / drift[i]
                diag[i + 1] += 1 / drift[i]
            }
        }

        for (round in 0 until 200) {
            build()
            val c = DoubleArray(n)
            val step = DoubleArray(n)
            for (i in 0 until n) {
                val den = if (i == 0) diag[0] else diag[i] - off[i - 1] * c[i - 1]
                c[i] = if (i < n - 1) off[i] / den else 0.0
                step[i] = (if (i == 0) grad[0] else grad[i] - off[i - 1] * step[i - 1]) / den
            }
            for (i in n - 2 downTo 0) step[i] -= c[i] * step[i + 1]
            var worst = 0.0
            for (i in 0 until n) {
                val s = step[i].coerceIn(-1.0, 1.0)
                r[i] += s
                worst = maxOf(worst, abs(s))
            }
            if (worst < 1e-7) break
        }
        build()
        // The inverse's diagonal, from elimination forwards and backwards.
        val f = diag.copyOf()
        for (i in 1 until n) f[i] -= off[i - 1] * off[i - 1] / f[i - 1]
        val b = diag.copyOf()
        for (i in n - 2 downTo 0) b[i] -= off[i] * off[i] / b[i + 1]
        return List(n) { Day(days[it], r[it] / Q, sqrt(1 / (f[it] + b[it] - diag[it])) / Q) }
    }

    /** 95 % error that comes from the bots' own ratings, each by its share in what is known. */
    private fun botPart(games: List<CountedGame>, rating: Double): Double {
        val info = games.groupBy { it.bot }.mapValues { (_, list) ->
            list.sumOf { c ->
                val p = winChance(rating + c.advantage, c.bot.rating)
                c.weight * p * (1 - p)
            }
        }
        val total = VIRTUAL_DRAWS * 0.25 + info.values.sum()
        return sqrt(info.entries.sumOf { (bot, x) -> square(x / total * bot.ci95) })
    }

    companion object {
        /** How much a rating may drift in a day (Elo²). */
        private const val DAY_VARIANCE = 19.3
        private const val VIRTUAL_DRAWS = 2
        private const val PRIOR = 1900.0
        private const val BOT_DECAY = 8.0
        private const val FAMILY_DECAY = 16.0
        private const val REPEAT_PLIES = 15
        private const val REPEAT_MIN = 9
        private const val REPEAT_WEIGHT = 0.2

        /** What must be there before a number is shown. */
        const val MIN_GAMES = 10
        const val MIN_BOTS = 5
        const val MIN_NEAR = 3
        const val NEAR = 200
        private const val SLACK = 1.2
        const val OWN_MIN = 120.0
        const val OWN_MAX = 160.0
        private const val MOST_MORE = 99

        private val Q = ln(10.0) / 400
        private fun logistic(x: Double) = 1 / (1 + exp(-x))
        private fun square(x: Double) = x * x
        private fun norm(vararg xs: Double) = sqrt(xs.sumOf { it * it })

        fun winChance(mine: Double, bot: Double): Double = logistic((mine - bot) * Q)

        /** The calendar day here, not in UTC: an evening's games belong together. */
        fun dayOf(ms: Long): Int = Math.floorDiv(ms + TimeZone.getDefault().getOffset(ms), 86_400_000L).toInt()

        /** Do two games begin alike, turned or mirrored? A game that ended sooner is compared whole. */
        fun samePrefix(a: List<Int>, b: List<Int>): Boolean {
            val n = minOf(REPEAT_PLIES, a.size, b.size)
            if (n < REPEAT_MIN) return false
            val from = a.take(n).toMoves()
            val to = b.take(n).toMoves()
            return SYMMETRIES.any { turn -> (0 until n).all { turn(from[it]) == to[it] } }
        }

        private val SYMMETRIES: List<(Move) -> Move> = buildList {
            val last = PLAY_SIZE - 1
            for (swap in listOf(false, true)) for (flipX in listOf(false, true)) for (flipY in listOf(false, true)) {
                add { m ->
                    val x = if (swap) m.y else m.x
                    val y = if (swap) m.x else m.y
                    Move(if (flipX) last - x else x, if (flipY) last - y else y)
                }
            }
        }
    }
}
