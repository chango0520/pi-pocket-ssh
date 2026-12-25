package dev.pipocket.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class CustomProviderEntry(
    val id: String,
    val baseUrl: String,
    val api: String,
    val apiKey: String,
    val modelIds: List<String>,
) {
    val maskedKey: String
        get() = when {
            apiKey.isBlank() -> "(未填写)"
            apiKey.startsWith("$") || apiKey.startsWith("!") -> apiKey
            apiKey.length <= 8 -> "••••"
            else -> "${apiKey.take(4)}••••${apiKey.takeLast(4)}"
        }
}

object ModelsJsonStore {
    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    val supportedApis = listOf(
        "openai-completions",
        "anthropic-messages",
        "openai-responses",
        "google-generative-ai",
    )

    fun parseProviders(rawJson: String?): List<CustomProviderEntry> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val root = runCatching { Json.parseToJsonElement(stripJsonComments(rawJson)).jsonObject }.getOrNull()
            ?: return emptyList()
        val providersObj = root["providers"] as? JsonObject ?: return emptyList()
        return providersObj.entries.mapNotNull { (id, elem) ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val models = (obj["models"] as? JsonArray)?.mapNotNull { m ->
                (m as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            }.orEmpty()
            CustomProviderEntry(
                id = id,
                baseUrl = obj["baseUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                api = obj["api"]?.jsonPrimitive?.contentOrNull ?: "openai-completions",
                apiKey = obj["apiKey"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                modelIds = models,
            )
        }.sortedBy { it.id.lowercase() }
    }

    fun upsertProvider(rawJson: String?, entry: CustomProviderEntry): String {
        val rootMap = parseRootMap(rawJson)
        val providersMap = (rootMap["providers"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
        val existingObj = (providersMap[entry.id] as? JsonObject)?.toMutableMap() ?: mutableMapOf()

        val existingModelsById = ((existingObj["models"] as? JsonArray) ?: JsonArray(emptyList()))
            .mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val mid = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                mid to obj
            }
            .toMap()

        existingObj["baseUrl"] = JsonPrimitive(entry.baseUrl.trim().trimEnd('/'))
        existingObj["api"] = JsonPrimitive(entry.api.trim())
        if (entry.apiKey.isNotBlank()) {
            existingObj["apiKey"] = JsonPrimitive(entry.apiKey.trim())
        }
        existingObj["models"] = buildJsonArray {
            entry.modelIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { mid ->
                val prev = existingModelsById[mid]
                if (prev != null) {
                    add(prev)
                } else {
                    add(buildJsonObject { put("id", mid) })
                }
            }
        }

        providersMap[entry.id.trim()] = JsonObject(existingObj)
        rootMap["providers"] = JsonObject(providersMap)
        return prettyJson.encodeToString(JsonElement.serializer(), JsonObject(rootMap)) + "\n"
    }

    fun removeProvider(rawJson: String?, providerId: String): String {
        val rootMap = parseRootMap(rawJson)
        val providersMap = (rootMap["providers"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
        providersMap.remove(providerId)
        rootMap["providers"] = JsonObject(providersMap)
        return prettyJson.encodeToString(JsonElement.serializer(), JsonObject(rootMap)) + "\n"
    }

    private fun parseRootMap(rawJson: String?): MutableMap<String, JsonElement> {
        if (rawJson.isNullOrBlank()) return mutableMapOf()
        return runCatching {
            Json.parseToJsonElement(stripJsonComments(rawJson)).jsonObject.toMutableMap()
        }.getOrElse { mutableMapOf() }
    }

    // Minimal stripper for // comments and trailing commas commonly allowed by Pi's models.json parser.
    private fun stripJsonComments(input: String): String =
        input
            .replace(Regex("(?m)^\\s*//.*$"), "")
            .replace(Regex(",(\\s*[}\\]])"), "$1")
}
