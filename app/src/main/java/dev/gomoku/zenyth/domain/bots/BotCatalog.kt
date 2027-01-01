package dev.gomoku.zenyth.domain.bots

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The bots: characters and the engine's 25 levels (weak to strong), all with a measured
 * rating, and the [adaptive] ones, which move between levels.
 */
class BotCatalog(
    val characters: List<BotDefinition>,
    val levels: List<BotDefinition>,
    val adaptive: List<AdaptiveBot> = emptyList(),
    /** SHA-256 of the web's bot engine, the one the ratings were measured with. */
    val arenaEngine: String = "",
) {
    private val byId = (characters + levels + adaptive.map { at(it, it.startLevel(null)) }).associateBy { it.id }

    /** An adaptive bot comes at its middle level. */
    operator fun get(id: String): BotDefinition? = byId[id]

    fun adaptive(id: String): AdaptiveBot? = adaptive.find { it.id == id }

    /** The strength of an engine level under an adaptive bot's name. */
    fun at(bot: AdaptiveBot, level: Int): BotDefinition = levels[level - 1].copy(
        id = bot.id, version = bot.version, name = bot.name, category = AdaptiveBot.CATEGORY,
        color = bot.color, lines = bot.lines, blurb = bot.blurb,
    )

    /** What [parse] adds in Chinese; lines are in the order of the bot files. */
    @Serializable
    private data class Chinese(val name: String, val blurb: String, val lines: Map<String, List<String>> = emptyMap()) {
        fun lines(own: Map<String, List<BotText>>) =
            own.mapValues { (event, list) -> list.mapIndexed { i, t -> t.copy(zh = lines[event]?.getOrNull(i)) } }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * [roster], [engineLevels] and [adaptive] are the web's `content/bots` files,
         * unchanged. They hold no Chinese, so [chinese] adds it by bot id.
         */
        fun parse(
            roster: String,
            engineLevels: String,
            chinese: String = "{}",
            adaptive: String = """{"bots":[]}""",
        ): BotCatalog {
            val zh = json.decodeFromString<Map<String, Chinese>>(chinese)
            fun list(file: String, key: String) =
                json.parseToJsonElement(file).jsonObject.getValue(key).jsonArray
            return BotCatalog(
                characters = list(roster, "bots").map { json.decodeFromJsonElement<BotDefinition>(it) }.map { b ->
                    zh[b.id]?.let { b.copy(name = b.name.copy(zh = it.name), blurb = b.blurb?.copy(zh = it.blurb), lines = it.lines(b.lines)) } ?: b
                },
                levels = list(engineLevels, "levels").map { level ->
                    json.decodeFromJsonElement<BotDefinition>(level.jsonObject.getValue("bot"))
                        .copy(arenaBot = level.jsonObject["arenaBot"]?.jsonPrimitive?.content)
                },
                arenaEngine = json.parseToJsonElement(engineLevels).jsonObject["engine"]
                    ?.jsonObject?.get("sha256")?.jsonPrimitive?.content.orEmpty(),
                adaptive = list(adaptive, "bots").map { json.decodeFromJsonElement<AdaptiveBot>(it) }.map { b ->
                    zh[b.id]?.let { b.copy(name = b.name.copy(zh = it.name), blurb = b.blurb.copy(zh = it.blurb), lines = it.lines(b.lines)) } ?: b
                },
            )
        }
    }
}
