package dev.pipocket.app.data

import dev.pipocket.ssh.ServerOps
import dev.pipocket.ssh.SshConnection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ProviderSnapshot(
    val rawJson: String?,
    val providers: List<CustomProviderEntry>,
    val envStatus: Map<String, Boolean>,
    val diagnostic: String?,
) {
    val hasEnvWarning: Boolean
        get() = providers.any { it.missingEnvVars(envStatus).isNotEmpty() || it.apiKeyMode == ApiKeyMode.EMPTY }
}

/**
 * Remote `~/.pi/agent/models.json` repository with non-interactive env var checks
 * and stdin-safe `/models` discovery.
 */
object ProviderRepository {

    suspend fun loadSnapshot(ssh: SshConnection): ProviderSnapshot {
        val raw = ServerOps.readModelsJson(ssh)
        return buildSnapshot(ssh, raw)
    }

    suspend fun saveProvider(ssh: SshConnection, entry: CustomProviderEntry): ProviderSnapshot {
        val currentRaw = ServerOps.readModelsJson(ssh)
        val nextJson = ModelsJsonStore.upsertProvider(currentRaw, entry)
        val res = ServerOps.writeModelsJson(ssh, nextJson)
        if (res.exitCode != 0) {
            error(res.stderr.ifBlank { "写入 models.json 失败 (exit ${res.exitCode})" })
        }
        return buildSnapshot(ssh, nextJson)
    }

    suspend fun deleteProvider(ssh: SshConnection, providerId: String): ProviderSnapshot {
        val currentRaw = ServerOps.readModelsJson(ssh)
        val nextJson = ModelsJsonStore.removeProvider(currentRaw, providerId)
        val res = ServerOps.writeModelsJson(ssh, nextJson)
        if (res.exitCode != 0) {
            error(res.stderr.ifBlank { "更新 models.json 失败 (exit ${res.exitCode})" })
        }
        return buildSnapshot(ssh, nextJson)
    }

    suspend fun discoverModels(
        ssh: SshConnection,
        api: String,
        baseUrl: String,
        apiKey: String,
    ): List<String> {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "请先填写明文 API Key 再拉取模型" }
        require(!cleanKey.startsWith("$") && !cleanKey.startsWith("!")) {
            "拉取模型列表需要明文 API Key（请直接粘贴 Key）"
        }
        val (status, body) = ServerOps.fetchRemoteModelsRaw(ssh, api, baseUrl, cleanKey)
        if (status != null && status !in 200..299) {
            val apiErr = runCatching {
                val root = Json.parseToJsonElement(body).jsonObject
                (root["error"] as? kotlinx.serialization.json.JsonObject)
                    ?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: root["message"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            error("HTTP $status: ${apiErr ?: body.take(180).ifBlank { "请求失败" }}")
        }
        val ids = ModelsJsonStore.parseDiscoveredModelIds(body)
        if (ids.isEmpty()) error("接口未返回可用模型，请检查 Base URL 或手动填写")
        return ids
    }

    private suspend fun buildSnapshot(ssh: SshConnection, rawJson: String?): ProviderSnapshot {
        val parsed = ModelsJsonStore.parseProviders(rawJson)
        val envVars = parsed.flatMap { it.envVarRefs }.distinct()
        val envStatus = if (envVars.isNotEmpty()) {
            runCatching { ServerOps.checkEnvVars(ssh, envVars) }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
        val diag = runCatching { ServerOps.diagnosePiModels(ssh, envVars) }.getOrNull()
        return ProviderSnapshot(
            rawJson = rawJson,
            providers = parsed,
            envStatus = envStatus,
            diagnostic = diag,
        )
    }
}
