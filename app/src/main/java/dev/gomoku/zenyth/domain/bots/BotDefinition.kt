package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.i18n.tr
import kotlinx.serialization.Serializable

/**
 * One bot, as Zenyth Web's `content/bots` JSON describes it (`core/bots/definition.ts`).
 * The files are shared: the web's arena measures the ratings and writes them, the app
 * only reads. Changing a strength field here without measuring makes the rating a lie.
 *
 * Tiers: L picks by shape alone, M and H ask the engine with a node limit.
 */
@Serializable
enum class BotTier { L, M, H }

@Serializable
data class BotText(val ko: String, val en: String, val zh: String? = null, val ja: String? = null) {
    /** In the app's language. */
    val text: String get() = tr(ko, en, zh ?: en, ja ?: en)
}

@Serializable
data class BotDefinition(
    val id: String,
    /** Raised whenever the definition changes; game records keep it. */
    val version: Int,
    val name: BotText,
    val category: String,
    val tier: BotTier,
    val color: String,
    val target: Double,
    val rating: Double? = null,
    val ratingCi: Double? = null,
    val skill: BotSkill,
    val style: BotStyle,
    val book: BotBookUse? = null,
    val think: BotThink,
    val lines: Map<String, List<BotText>> = emptyMap(),
    val blurb: BotText? = null,
    /** An engine level's name in the web's arena, where its rating was measured. */
    val arenaBot: String? = null,
) {
    /** The measured rating, or the target while the arena has not measured it. */
    val strength: Double get() = rating ?: target
}

@Serializable
data class BotSkill(
    val nodes: Double,
    val nbest: Int,
    /** Regan's sensitivity and consistency. */
    val s: Double,
    val c: Double,
    /** Longest win the bot sees, in the attacker's moves; fractions are drawn per game; null = all. */
    val vcfVision: Double? = null,
    val lapse: BotLapse,
    val lossGuard: Boolean = false,
    val midGuard: BotGuard? = null,
    val openGuard: BotGuard? = null,
)

/** A move losing more than [maxLoss] logits stays only with probability [keep]. */
@Serializable
data class BotGuard(val maxLoss: Double, val keep: Double)

@Serializable
data class BotLapse(
    val rates: Rates,
    val diagonalFactor: Double,
    val multiFactor: Double,
    val nearFactor: Double,
    val scale: Double,
    val perGame: Int,
    val swingThreshold: Double,
) {
    @Serializable
    data class Rates(
        val four: Double,
        val openThree: Double,
        val splitThree: Double,
        val indirect: Double,
    )
}

@Serializable
data class BotStyle(
    val attack: Double,
    val defense: Double,
    val center: Double,
    val trap: Double,
    /** Candidates losing more logits than this are left alone. */
    val window: Double,
)

@Serializable
data class BotBookUse(
    val depth: Int,
    val band: Int? = null,
    val temperature: Double? = null,
    val joseki: Double? = null,
)

@Serializable
data class BotThink(val minMs: Int, val maxMs: Int)
