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

enum class ApiKeyMode {
    EMPTY,
    LITERAL,
    ENV_VAR,
    COMMAND,
}

data class CustomProviderEntry(
    val id: String,
    val baseUrl: String,
    val api: String,
    val apiKey: String,
    val modelIds: List<String>,
) {
    val apiKeyMode: ApiKeyMode
        get() = when {
            apiKey.isBlank() -> ApiKeyMode.EMPTY
            apiKey.startsWith("!") -> ApiKeyMode.COMMAND
            envVarRefs.isNotEmpty() -> ApiKeyMode.ENV_VAR
            else -> ApiKeyMode.LITERAL
        }

    /** Extracts `$NAME` / `${NAME}` env var references (ignoring escaped `$$`). */
    val envVarRefs: List<String>
        get() {
            if (apiKey.isBlank() || apiKey.startsWith("!")) return emptyList()
            val cleaned = apiKey.replace("$$", "")
            val braced = Regex("\\$\\{([A-Za-z_][A-Za-z0-9_]*)\\}").findAll(cleaned).map { it.groupValues[1] }
            val bare = Regex("\\$([A-Za-z_][A-Za-z0-9_]*)").findAll(cleaned).map { it.groupValues[1] }
            return (braced + bare).distinct().toList()
        }

    val maskedKey: String
        get() = when (apiKeyMode) {
            ApiKeyMode.EMPTY -> "(未填写)"
            ApiKeyMode.ENV_VAR, ApiKeyMode.COMMAND -> apiKey
            ApiKeyMode.LITERAL -> if (apiKey.length <= 8) "••••" else "${apiKey.take(4)}••••${apiKey.takeLast(4)}"
        }

    fun missingEnvVars(envStatus: Map<String, Boolean>): List<String> =
        envVarRefs.filter { envStatus[it] == false }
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

    fun apiShortLabel(api: String): String = when (api) {
        "openai-completions" -> "OpenAI"
        "anthropic-messages" -> "Anthropic"
        "openai-responses" -> "Responses"
        "google-generative-ai" -> "Gemini"
        else -> api
    }

    fun normalizeBaseUrl(raw: String, api: String): String {
        val clean = raw.trim().trimEnd('/')
        if (clean.isEmpty()) return clean
        val path = clean.substringAfter("://", "").substringAfter('/', "")
        return when (api) {
            "anthropic-messages" -> clean.removeSuffix("/v1").trimEnd('/')
            "openai-completions", "openai-responses" -> if (path.isBlank()) "$clean/v1" else clean
            else -> clean
        }
    }

    fun cleanClipboardApiKey(raw: String): String =
        raw.trim()
            .removePrefix("Bearer ")
            .removePrefix("bearer ")
            .trim()
            .trim('"', '\'')

    fun parseProviders(rawJson: String?): List<CustomProviderEntry> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val root = runCatching { Json.parseToJsonElement(stripJsonComments(rawJson)).jsonObject }.getOrNull()
            ?: return emptyList()
        val providersObj = root["providers"] as? JsonObject ?: return emptyList()
        return providersObj.entries.mapNotNull { (id, elem) ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val modelObjs = (obj["models"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            val models = modelObjs.mapNotNull { m ->
                m["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            }
            val inferredApi = obj["api"]?.jsonPrimitive?.contentOrNull
                ?: modelObjs.firstNotNullOfOrNull { it["api"]?.jsonPrimitive?.contentOrNull }
                ?: "openai-completions"
            CustomProviderEntry(
                id = id,
                baseUrl = obj["baseUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                api = inferredApi,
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

    /** Parses model IDs from OpenAI/Anthropic `{ "data": [{ "id": ... }] }` or Gemini `{ "models": [{ "name": ... }] }`. */
    fun parseDiscoveredModelIds(responseBody: String): List<String> {
        val root = runCatching { Json.parseToJsonElement(responseBody).jsonObject }.getOrNull() ?: return emptyList()
        val dataList = (root["data"] as? JsonArray)?.mapNotNull { elem ->
            (elem as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }.orEmpty()
        if (dataList.isNotEmpty()) return dataList.distinct().sortedBy { it.lowercase() }

        val geminiList = (root["models"] as? JsonArray)?.mapNotNull { elem ->
            (elem as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
                ?.removePrefix("models/")?.trim()?.takeIf { it.isNotEmpty() }
        }.orEmpty()
        return geminiList.distinct().sortedBy { it.lowercase() }
    }

    private fun parseRootMap(rawJson: String?): MutableMap<String, JsonElement> {
        if (rawJson.isNullOrBlank()) return mutableMapOf()
        return runCatching {
            Json.parseToJsonElement(stripJsonComments(rawJson)).jsonObject.toMutableMap()
        }.getOrElse { mutableMapOf() }
    }

    // Minimal stripper for full-line // comments and trailing commas commonly allowed by Pi's models.json parser.
    private fun stripJsonComments(input: String): String =
        input
            .replace(Regex("(?m)^\\s*//.*$"), "")
            .replace(Regex(",(\\s*[}\\]])"), "$1")
}
