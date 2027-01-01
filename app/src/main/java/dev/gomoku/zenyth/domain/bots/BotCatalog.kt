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

        /** [roster] and [engineLevels] are the web's `content/bots` files, unchanged. */
        fun parse(roster: String, engineLevels: String): BotCatalog {
            fun list(file: String, key: String) =
                json.parseToJsonElement(file).jsonObject.getValue(key).jsonArray
            return BotCatalog(
                characters = list(roster, "bots").map { json.decodeFromJsonElement<BotDefinition>(it) },
                levels = list(engineLevels, "levels")
                    .map { json.decodeFromJsonElement<BotDefinition>(it.jsonObject.getValue("bot")) },
            )
        }
    }
}
