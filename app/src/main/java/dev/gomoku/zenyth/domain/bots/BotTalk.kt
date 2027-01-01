package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.model.Move
import kotlinx.serialization.Serializable

/** When a bot speaks. [key] names its lines in the bot files. */
enum class BotLineEvent(val key: String) {
    GREET("greet"), GOOD_MOVE("goodMove"), BLUNDER("blunder"), THREAT("threat"), WIN("win"), LOSE("lose"), DRAW("draw")
}

/** When the bot last spoke during play and what it thought of its last move. Saved with the game. */
@Serializable
data class BotTalk(val lastPly: Int = -LINE_GAP, val prevValue: Double? = null)

/** At least this many plies between two remarks, and even then only with this chance. */
private const val LINE_GAP = 6
private const val LINE_CHANCE = 0.6

private const val BLUNDER_RISE = 1.2
private const val GOOD_DROP = 1.0
private const val TALK_CLAMP = 5 * EV_SCALE

/**
 * What the bot remarks on after its own [decision] on [moves], from what it knows anyway:
 * its value jumped (the player's mistake), fell (a good move), or its stone threatens.
 * Port of the web's `lines.ts`.
 */
internal fun lineEvent(bot: BotDefinition, moves: List<Move>, decision: BotDecision, prevValue: Double?): BotLineEvent? {
    if (decision.reason == BotReason.WIN || decision.reason == BotReason.BOOK) return null
    val grid = BotGrid.of(moves)
    if (bot.tier != BotTier.L) {
        if (decision.value != null && prevValue != null) {
            fun clamp(v: Double) = v.coerceIn(-TALK_CLAMP, TALK_CLAMP)
            val rise = (clamp(decision.value) - clamp(prevValue)) / EV_SCALE
            if (rise >= BLUNDER_RISE) return BotLineEvent.BLUNDER
            if (rise <= -GOOD_DROP) return BotLineEvent.GOOD_MOVE
        }
    } else if (moves.isNotEmpty() && strong(grid.threatsAt(moves.last()))) {
        return BotLineEvent.GOOD_MOVE
    }
    return if (strong(grid.threatsIfPlaced(decision.move, colorToMove(moves.size)))) BotLineEvent.THREAT else null
}

private fun strong(threats: List<Threat>) = threats.any {
    it.kind == ThreatKind.OPEN_FOUR || it.kind == ThreatKind.FOUR || (it.kind == ThreatKind.THREE && !it.split)
}

/** One of the bot's own lines for [event], or null when it has none. */
internal fun BotDefinition.line(event: BotLineEvent, rng: BotRng): String? {
    val list = lines[event.key].orEmpty()
    return if (list.isEmpty()) null else list[rng.index(list.size)].text
}

/** The remark after a move, if any, and what to remember. */
internal fun BotTalk.after(bot: BotDefinition, moves: List<Move>, decision: BotDecision, rng: BotRng): Pair<String?, BotTalk> {
    val event = lineEvent(bot, moves, decision, prevValue)
    val said = if (event != null && moves.size - lastPly >= LINE_GAP && rng.next() < LINE_CHANCE) bot.line(event, rng) else null
    return said to BotTalk(if (said != null) moves.size else lastPly, decision.value)
}
