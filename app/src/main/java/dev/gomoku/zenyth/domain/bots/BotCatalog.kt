package dev.gomoku.zenyth.domain.bots

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** Every bot with a measured rating: the characters, and the engine's 25 levels from weak to strong. */
class BotCatalog(val characters: List<BotDefinition>, val levels: List<BotDefinition>) {

    private val byId = (characters + levels).associateBy { it.id }

    operator fun get(id: String): BotDefinition? = byId[id]

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * [roster] and [engineLevels] are the web's `content/bots` files, unchanged. They
         * hold no Chinese, so [chinese] adds it: bot id → `name`, `blurb`.
         */
        fun parse(roster: String, engineLevels: String, chinese: String = "{}"): BotCatalog {
            val zh = json.decodeFromString<Map<String, Map<String, String>>>(chinese)
            fun BotDefinition.withChinese(): BotDefinition {
                val t = zh[id] ?: return this
                return copy(name = name.copy(zh = t["name"]), blurb = blurb?.copy(zh = t["blurb"]))
            }
            fun list(file: String, key: String) =
                json.parseToJsonElement(file).jsonObject.getValue(key).jsonArray
            return BotCatalog(
                characters = list(roster, "bots").map { json.decodeFromJsonElement<BotDefinition>(it).withChinese() },
                levels = list(engineLevels, "levels")
                    .map { json.decodeFromJsonElement<BotDefinition>(it.jsonObject.getValue("bot")) },
            )
        }
    }
}
