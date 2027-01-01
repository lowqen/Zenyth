package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Placement
import dev.gomoku.zenyth.core.model.Position
import kotlin.math.floor
import kotlinx.serialization.Serializable

/**
 * The two things a bot asks the engine. An implementation uses one thread, clears the
 * hash before every query and stops on nodes, never on time — the conditions the
 * ratings were measured under.
 */
interface BotEngine {
    /**
     * The [lines] best moves, best first, within [nodes]. Empty when the engine has no
     * answer; a move without a value when it replied without searching. [stones] may
     * contain [PASS].
     */
    suspend fun search(stones: List<Placement>, nodes: Int, lines: Int): List<BotCandidate>

    /** Black's forbidden points after [moves], with Black to play. */
    suspend fun forbidden(moves: List<Move>): List<Move>

    companion object {
        /** A skipped turn, Rapfi's `-1,-1`. It stands for the stone a bot did not notice. */
        val PASS = Move(-1, -1)
    }
}

enum class BotReason { WIN, BLOCK, LOST, SELECT, LAPSE, BOOK }

/** What a bot carries from move to move within one game. Saved with the game. */
@Serializable
data class BotGameState(
    val lapsesUsed: Int = 0,
    /** This game's vision, drawn at the first engine move; [visionDrawn] tells «all» from «not yet». */
    val vision: Int? = null,
    val visionDrawn: Boolean = false,
    /** The value of the bot's last move, to notice a sudden drop. */
    val lastValue: Double? = null,
)

data class BotDecision(
    val move: Move,
    val reason: BotReason,
    val lapse: BotLapseKind?,
    /** The chosen move's value for the bot, when known. */
    val value: Double?,
    /** How long a person would seem to think; the screen waits at least this long. */
    val thinkMs: Int,
    val state: BotGameState,
)

/**
 * One move of a bot: Zenyth Web's `core/bots/policy.ts`, step for step. The random
 * draws happen in the same order, so equal seeds and equal engine answers give equal
 * moves; `BotPolicyTest` replays the web's own decisions.
 *
 * 1. Make five. 2. Block a four, unless a weak bot misses it. 3. Play the even fourth or
 * fifth move of the table, or the book. 4. List candidates: by shape (L) or by engine
 * (M, H). 5. Perhaps overlook the last move and list them again without it. 6. Choose by
 * vision, strength and style. 7. Read the choice again early and in the middle game.
 */
class BotPolicy(private val openings: BotOpenings, private val engine: BotEngine) {

    /** Null when nothing can be played: a full board, or only forbidden points for Black. */
    suspend fun choose(
        moves: List<Move>,
        bot: BotDefinition,
        rng: BotRng,
        state: BotGameState,
    ): BotDecision? = Turn(moves, bot, rng, state).choose()

    private inner class Turn(
        private val moves: List<Move>,
        private val bot: BotDefinition,
        private val rng: BotRng,
        private var state: BotGameState,
    ) {
        private val grid = BotGrid.of(moves)
        private val me = colorToMove(moves.size)
        private val last = moves.lastOrNull()
        private val skill = bot.skill
        private val shapeTier = bot.tier == BotTier.L
        private val threats = last?.let { grid.threatsAt(it) }.orEmpty()
        private var forbiddenCache: List<Move>? = null

        /** Candidates come from shape scores: an L bot, or an engine without an answer. */
        private var shapeOnly = shapeTier

        private suspend fun forbidden(): List<Move> =
            if (me != BLACK) emptyList()
            else forbiddenCache ?: engine.forbidden(moves).also { forbiddenCache = it }

        private fun done(
            move: Move,
            reason: BotReason,
            threatCount: Int = 0,
            lapse: BotLapseKind? = null,
            value: Double? = null,
        ): BotDecision {
            val f = minOf(1.0, 0.25 + 0.2 * minOf(3, threatCount) + 0.35 * rng.next())
            val ms = bot.think.minMs + (bot.think.maxMs - bot.think.minMs) * f
            return BotDecision(move, reason, lapse, value, floor(ms + 0.5).toInt(), state)
        }

        private fun forget() { state = state.copy(lastValue = null) }

        private val mayLapse = last != null && state.lapsesUsed < skill.lapse.perGame &&
            skill.lapse.scale > 0 && !grid.blockedBot(last, me)
        private val near = last != null && nearBotLast(threats, last, moves.getOrNull(moves.size - 2))

        private fun overlooks(info: ThreatInfo?): Boolean =
            mayLapse && info != null && rng.next() < lapseProbability(info, near, skill.lapse)

        suspend fun choose(): BotDecision? {
            grid.fivePoints(me).firstOrNull()?.let {
                forget()
                return done(it, BotReason.WIN)
            }

            var lapse: BotLapseKind? = null
            // Every answer to the four is forbidden: whatever is played loses.
            var dead = false
            val mustBlock = grid.fivePoints(opponentOf(me))
            if (mustBlock.isNotEmpty()) {
                val fours = threats.filter { it.kind == ThreatKind.FOUR || it.kind == ThreatKind.OPEN_FOUR }
                val info = ThreatInfo(
                    BotLapseKind.FOUR,
                    diagonal = fours.isNotEmpty() && fours.all { it.diagonal },
                    lines = fours.size,
                )
                if (overlooks(info)) {
                    lapse = BotLapseKind.FOUR
                } else {
                    val block = mustBlock.find { it !in forbidden() }
                    if (block != null) {
                        forget()
                        val reason = if (mustBlock.size >= 2) BotReason.LOST else BotReason.BLOCK
                        return done(block, reason, threats.size)
                    }
                    dead = true
                }
            }
            // The engine answers a dead position with a corner and no value; do not ask it.
            if (dead) shapeOnly = true

            var prefetched: List<BotCandidate>? = null
            if (lapse == null && !dead && threats.isEmpty()) {
                if (!shapeTier && moves.size in 3..4) {
                    val ban = forbidden()
                    val even = openings.balanced(moves) { it !in ban }
                    if (even.isNotEmpty()) {
                        forget()
                        return done(even[rng.index(even.size)], BotReason.BOOK)
                    }
                }
                if (bot.book != null) {
                    val ban = forbidden()
                    val move = openings.pick(bot.book, bot.strength, moves, rng) { it !in ban }
                    if (openingGuard) {
                        if (move != null) prefetched = realCandidates()
                    }
                    if (move != null && bookMoveHolds(move, prefetched)) {
                        forget()
                        return done(move, BotReason.BOOK)
                    }
                }
            }

            var candidates: List<BotCandidate>
            if (lapse == null) {
                candidates = prefetched ?: realCandidates()
                if (!dead && (!shapeTier || threats.isNotEmpty())) {
                    val info = classifyThreat(threats, swing(candidates), skill.lapse.swingThreshold)
                    if (overlooks(info)) {
                        val blind = blindCandidates(candidates)
                        if (blind.isNotEmpty()) {
                            lapse = info!!.kind
                            candidates = blind
                            shapeOnly = shapeTier
                        }
                    }
                }
            } else {
                candidates = blindCandidates(null)
                if (candidates.isEmpty()) {
                    lapse = null
                    candidates = realCandidates()
                }
            }
            if (lapse != null) state = state.copy(lapsesUsed = state.lapsesUsed + 1)
            if (candidates.isEmpty()) {
                val ban = forbidden()
                candidates = grid.points().filter { grid.isEmpty(it) && it !in ban }
                    .map { BotCandidate(it, 0.0, null) }.toList()
                if (candidates.isEmpty()) return null
            }
            return select(candidates, lapse, dead)
        }

        /** How far the best candidate fell since the bot's last move; M bots only. */
        private fun swing(candidates: List<BotCandidate>): Double? {
            val before = state.lastValue ?: return null
            if (bot.tier != BotTier.M || candidates.isEmpty()) return null
            return before - clamp(candidates.maxOf { it.rawValue })
        }

        private suspend fun realCandidates(): List<BotCandidate> {
            val ban = forbidden()
            if (!shapeOnly) {
                // A candidate on a stone means the engine read another board: ask once more.
                repeat(2) {
                    val found = engine.search(placements(moves), nodes(skill.nodes), skill.nbest)
                        .filter { grid.isEmpty(it.move) && it.move !in ban }
                    if (found.isNotEmpty()) return found
                }
                shapeOnly = true
            }
            return grid.heuristicCandidates(me, ban)
        }

        /** Candidates of the board without the opponent's last stone. */
        private suspend fun blindCandidates(real: List<BotCandidate>?): List<BotCandidate> {
            if (last == null) return emptyList()
            val ban = forbidden()
            val blind = if (shapeTier) {
                grid.copy().apply { this[last] = EMPTY }.heuristicCandidates(me, ban, limit = 24)
            } else {
                // Rapfi takes the turn from the order of stones, so a pass fills the gap.
                val stones = placements(moves).dropLast(1) + Placement(BotEngine.PASS, own = false)
                engine.search(stones, nodes(skill.nodes), skill.nbest)
            }
            return grid.filterBlind(blind, me, last, ban, real)
        }

        /* ---- Openings ---- */

        /** A bot that seeks rare moves keeps its character: no opening guard. */
        private val plainOpener = (bot.book?.temperature ?: 1.0) >= 0
        private val openingGuard = moves.size < GUARD_PLIES && !shapeTier && plainOpener

        /** White stays next to a black stone, Black within two of any stone. */
        private fun isNear(m: Move): Boolean = when {
            moves.isEmpty() -> true
            me == WHITE -> moves.filterIndexed { i, _ -> i % 2 == 0 }.any { distance(it, m) <= 1 }
            else -> moves.any { distance(it, m) <= 2 }
        }

        private suspend fun nearCells(): List<BotCandidate> =
            grid.heuristicCandidates(me, forbidden(), limit = 64).filter { isNear(it.move) }

        /** Books come from games with opening rules; in free Renju some of their moves lose at once. */
        private suspend fun bookMoveHolds(move: Move, real: List<BotCandidate>?): Boolean {
            if (openingGuard && !shapeOnly && !real.isNullOrEmpty()) {
                val best = real.maxOf { it.rawValue }
                val reply = engine.search(placements(moves + move), nodes(skill.nodes), 1).firstOrNull()
                if (reply != null && (best + reply.rawValue) / EV_SCALE > BOOK_MAX_LOSS) return false
            }
            return !(moves.size == 1 && plainOpener) || isNear(move)
        }

        /* ---- Selection ---- */

        private suspend fun select(
            listed: List<BotCandidate>,
            lapse: BotLapseKind?,
            dead: Boolean,
        ): BotDecision {
            var candidates = listed
            if (!state.visionDrawn) state = state.copy(vision = drawVision(), visionDrawn = true)
            val vision = state.vision
            var values = valuesWithVision(candidates, if (shapeTier) null else vision)
            var banned = candidates.map { false }
            if (skill.lossGuard && !shapeTier && !shapeOnly) {
                val (v, b) = guardLosses(candidates, values, vision)
                values = v
                banned = b
            }
            if (lapse == null && !shapeOnly && !dead && openingGuard) {
                val far = candidates.mapIndexed { i, c -> banned[i] || !isNear(c.move) }
                if (far.any { !it }) {
                    banned = far
                } else {
                    val probes = nearCells().take(GUARD_PROBES)
                    if (probes.isNotEmpty()) {
                        values = probes.map { p -> replyValue(p.move, GUARD_NODES)?.rawValue?.let { -it } ?: 0.0 }
                        candidates = probes.mapIndexed { i, p -> BotCandidate(p.move, values[i], null) }
                        banned = candidates.map { false }
                    }
                }
            } else if (lapse == null && moves.size == 1 && plainOpener) {
                if (candidates.any { isNear(it.move) }) {
                    val far = candidates.mapIndexed { i, c -> banned[i] || !isNear(c.move) }
                    if (!far.all { it }) banned = far
                } else {
                    val cells = nearCells()
                    if (cells.isNotEmpty()) {
                        candidates = cells
                        values = valuesWithVision(cells, null)
                        banned = cells.map { false }
                    }
                }
            }

            var weights = reganWeights(values, skill.s, skill.c, if (shapeOnly) 0.0 else EQUAL_BAND)
            weights = applyStyle(weights, values, features(candidates, values, banned), bot.style)
                .mapIndexed { i, w -> if (banned[i]) 0.0 else w }
            var index = rng.sample(weights)
            var confirmed: Double? = null
            val guard = when {
                openingGuard -> skill.openGuard ?: BotGuard(OPENING_MAX_LOSS, 0.0)
                moves.size >= GUARD_PLIES -> skill.midGuard
                else -> null
            }
            if (!shapeTier && lapse == null && !shapeOnly && !dead && guard != null) {
                val (i, v) = confirm(candidates, values, weights, index, guard)
                index = i
                confirmed = v
            }
            val chosen = candidates[index]
            state = state.copy(
                lastValue = if (lapse == null && !shapeOnly) clamp(confirmed ?: chosen.rawValue) else null,
            )
            return done(
                chosen.move,
                if (lapse == null) BotReason.SELECT else BotReason.LAPSE,
                threats.size,
                lapse,
                if (shapeOnly && !shapeTier) null else confirmed ?: values[index],
            )
        }

        /** 3.4 means 4 in 40% of games and 3 in the rest. */
        private fun drawVision(): Int? {
            val v = skill.vcfVision ?: return null
            val whole = floor(v)
            return whole.toInt() + if (v != whole && rng.next() < v - whole) 1 else 0
        }

        private suspend fun features(
            candidates: List<BotCandidate>,
            values: List<Double>,
            banned: List<Boolean>,
        ): List<StyleFeatures> {
            val middle = grid.size / 2
            val best = values.max()
            return candidates.mapIndexed { i, (move) ->
                val inStyle = (best - values[i]) / EV_SCALE <= bot.style.window && !banned[i]
                StyleFeatures(
                    attack = threatScore(grid.threatsIfPlaced(move, me)),
                    defense = threatScore(grid.threatsIfPlaced(move, opponentOf(me))),
                    center = 1 - distance(move, Move(middle, middle)).toDouble() / middle,
                    trap = if (bot.style.trap != 0.0 && me == WHITE && inStyle) {
                        trapScore(move, engine.forbidden(moves + move))
                    } else {
                        0.0
                    },
                )
            }
        }

        /** Does White's move put Black's defences, or the cells around it, on forbidden points? */
        private fun trapScore(move: Move, ban: List<Move>): Double {
            if (ban.isEmpty()) return 0.0
            val defences = grid.threatsIfPlaced(move, WHITE).flatMap { it.points }
            val close = ban.count { distance(it, move) <= 2 }
            return (if (ban.any { it in defences }) 1.0 else 0.0) + 0.25 * minOf(2, close)
        }

        private suspend fun replyValue(move: Move, nodes: Int): BotCandidate? =
            engine.search(placements(moves + move), nodes, 1).firstOrNull()

        /**
         * Play the choice and the bot's best on the board and read both with equal nodes:
         * reading many candidates at once leaves all but the first rough. Returns the final
         * index and its reread value, if it was read.
         */
        private suspend fun confirm(
            candidates: List<BotCandidate>,
            values: List<Double>,
            weights: List<Double>,
            first: Int,
            guard: BotGuard,
        ): Pair<Int, Double?> {
            val top = weights.indices.filter { weights[it] > 0 }.maxByOrNull { values[it] }
            if (top == null || guard.keep >= 1) return first to null
            val nodes = if (openingGuard) GUARD_NODES else MID_GUARD_NODES
            // The bot's own search already read each candidate this deeply.
            val own = !openingGuard && skill.nodes / maxOf(1, skill.nbest) >= MID_GUARD_OWN_NODES
            val read = HashMap<Int, Double>()
            suspend fun value(i: Int): Double {
                if (own) return values[i]
                read[i]?.let { return it }
                val reply = replyValue(candidates[i].move, nodes)
                // A win or loss beyond the bot's vision stays unknown to it.
                val mate = reply?.mate
                val vision = state.vision
                val unseen = mate != null && vision != null && attackerMoves(mate) > vision
                return (if (reply != null && !unseen) -reply.rawValue else values[i]).also { read[i] = it }
            }
            val left = weights.toMutableList()
            var i = first
            repeat(MID_GUARD_CHECKS) {
                if (i == top) return i to read[i]
                val v = value(i)
                val best = value(top)
                if ((clamp(best) - clamp(v)) / EV_SCALE <= guard.maxLoss) return i to read[i]
                if (rng.next() < guard.keep) return i to read[i]
                left[i] = 0.0
                if (left.none { it > 0 }) return top to read[top]
                i = rng.sample(left)
            }
            return top to read[top]
        }
    }

    private companion object {
        /** The opening guard covers the first eight moves, the middle-game check the rest. */
        const val GUARD_PLIES = 8
        const val GUARD_NODES = 12_000
        const val GUARD_PROBES = 4
        const val OPENING_MAX_LOSS = 0.3
        const val BOOK_MAX_LOSS = 2
        const val MID_GUARD_NODES = 4_000
        const val MID_GUARD_OWN_NODES = 6_000
        const val MID_GUARD_CHECKS = 2

        /** Five logits. Beyond it «winning a little less» must not read as a collapse. */
        fun clamp(v: Double) = v.coerceIn(-1000.0, 1000.0)

        fun nodes(n: Double) = maxOf(1, floor(n + 0.5).toInt())

        fun placements(moves: List<Move>) = Position(moves = moves).placements()

        fun threatScore(threats: List<Threat>): Double = minOf(
            1.5,
            threats.sumOf {
                when (it.kind) {
                    ThreatKind.FIVE -> 1.5
                    ThreatKind.OPEN_FOUR -> 1.0
                    ThreatKind.FOUR -> 0.6
                    ThreatKind.THREE -> if (it.split) 0.3 else 0.5
                }
            },
        )
    }
}
