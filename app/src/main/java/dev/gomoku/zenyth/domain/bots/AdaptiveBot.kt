package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import kotlinx.serialization.Serializable

/**
 * A bot whose strength follows the player: it borrows the engine levels, one weaker when
 * it is clearly winning and one stronger when losing, and starts the next game where this
 * one pointed. Port of the web's `adaptive.ts`. It has no rating of its own.
 */
@Serializable
data class AdaptiveBot(
    val id: String,
    val version: Int,
    val name: BotText,
    val color: String,
    /** The weakest and the strongest engine level it uses. */
    val levels: List<Int>,
    val blurb: BotText,
    val lines: Map<String, List<BotText>>,
) {
    val range: IntRange get() = levels.first()..levels.last()

    /** Where a game starts: where the last one pointed, else the middle. Halves round up, as on the web. */
    fun startLevel(remembered: Int?): Int = remembered?.coerceIn(range) ?: ((range.first + range.last + 1) / 2)

    /** The level of the next game, by how this one went for the player. */
    fun nextLevel(state: AdaptState, humanScore: Double): Int =
        (state.level + humanScore.compareTo(0.5)).coerceIn(range)

    companion object {
        const val CATEGORY = "adaptive"
    }
}

/** The level in use, where the game began, and the level of each bot move so far. Saved with the game. */
@Serializable
data class AdaptState(
    val level: Int,
    val start: Int = level,
    val lastShift: Int = -GAP_PLIES,
    val path: List<Int> = emptyList(),
) {
    /** After the bot's move number [ply], worth [value] to it. */
    fun step(bot: AdaptiveBot, ply: Int, value: Double?): AdaptState {
        var next = level
        if (value != null && ply - lastShift >= GAP_PLIES) {
            val signal = value / EV_SCALE
            val want = when {
                signal >= SWING -> level - 1
                signal <= -SWING -> level + 1
                else -> level
            }
            // Equally far up and down, so a start at the end of the range does not lean one way.
            val drift = minOf(MAX_DRIFT, start - bot.range.first, bot.range.last - start).coerceAtLeast(0)
            next = want.coerceIn(start - drift, start + drift)
        }
        return copy(level = next, lastShift = if (next != level) ply else lastShift, path = path + level)
    }

    companion object {
        private const val SWING = 1.0
        private const val GAP_PLIES = 2
        private const val MAX_DRIFT = 3
        private const val EVAL_NODES = 2_000

        /**
         * How the bot stands after [decision]. The weakest levels think in shapes, which say
         * nothing about who is ahead, so for them the engine has a short look.
         */
        internal suspend fun standing(
            bot: BotDefinition,
            moves: List<Move>,
            decision: BotDecision,
            engine: BotEngine,
        ): Double? = when {
            bot.tier != BotTier.L -> decision.value
            decision.reason == BotReason.WIN -> null
            else -> engine.search(Position(moves = moves + decision.move).placements(), EVAL_NODES, 1)
                .firstOrNull()?.let { -it.rawValue }
        }
    }
}
