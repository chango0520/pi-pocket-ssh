package dev.pipocket.rpc

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object RpcJson {
    val codec = Json {
        ignoreUnknownKeys = true
        isLenient = false
        encodeDefaults = true
        explicitNulls = false
    }
}

@Serializable
data class ModelCost(
    val input: Double = 0.0,
    val output: Double = 0.0,
    val cacheRead: Double = 0.0,
    val cacheWrite: Double = 0.0,
)

@Serializable
data class ModelInfo(
    val id: String = "",
    val name: String = "",
    val provider: String = "",
    val api: String = "",
    val baseUrl: String = "",
    val reasoning: Boolean = false,
    val input: List<String> = emptyList(),
    val contextWindow: Int = 0,
    val maxTokens: Int = 0,
    val cost: ModelCost = ModelCost(),
) {
    val displayName: String get() = name.ifBlank { id }
    val qualifiedId: String get() = if (provider.isNotBlank()) "$provider/$id" else id
    val isResolved: Boolean get() = id.isNotBlank() && id != "unknown" && contextWindow > 0
}

@Serializable
data class SessionState(
    val model: ModelInfo? = null,
    val thinkingLevel: String = "off",
    val isStreaming: Boolean = false,
    val isCompacting: Boolean = false,
    val steeringMode: String = "one-at-a-time",
    val followUpMode: String = "one-at-a-time",
    val sessionFile: String? = null,
    val sessionId: String? = null,
    val sessionName: String? = null,
    val autoCompactionEnabled: Boolean = true,
    val messageCount: Int = 0,
    val pendingMessageCount: Int = 0,
)

@Serializable
data class UsageSummary(
    val input: Long = 0,
    val output: Long = 0,
    val cacheRead: Long = 0,
    val cacheWrite: Long = 0,
    val totalTokens: Long = 0,
)

@Serializable
data class ContextUsage(
    val tokens: Long? = null,
    val contextWindow: Long = 0,
    val percent: Double? = null,
)

@Serializable
data class SessionStats(
    val sessionFile: String? = null,
    val sessionId: String? = null,
    val userMessages: Int = 0,
    val assistantMessages: Int = 0,
    val toolCalls: Int = 0,
    val toolResults: Int = 0,
    val totalMessages: Int = 0,
    val tokens: UsageSummary = UsageSummary(),
    val cost: Double = 0.0,
    val contextUsage: ContextUsage? = null,
)

data class RpcResponse(
    val id: String?,
    val command: String,
    val success: Boolean,
    val data: JsonElement? = null,
    val error: String? = null,
)

data class ExtensionUiRequest(
    val id: String,
    val method: String,
    val title: String,
    val message: String,
    val options: List<String> = emptyList(),
    val placeholder: String? = null,
    val prefill: String? = null,
    val raw: JsonObject,
)

sealed interface RpcIncoming {
    data class Response(val response: RpcResponse) : RpcIncoming
    data class Event(val type: String, val payload: JsonObject) : RpcIncoming
    data class UiRequest(val request: ExtensionUiRequest) : RpcIncoming
}

enum class ToolStatus {
    RUNNING,
    SUCCEEDED,
    FAILED,
}

sealed interface ContentBlock {
    val index: Int

    data class Text(
        override val index: Int,
        val text: String,
    ) : ContentBlock

    data class Thinking(
        override val index: Int,
        val text: String,
    ) : ContentBlock

    data class ToolCall(
        override val index: Int,
        val id: String,
        val name: String,
        val argsText: String,
    ) : ContentBlock
}

sealed interface ChatEntry {
    val id: String

    data class UserMessage(
        override val id: String,
        val text: String,
        val timestampMs: Long = System.currentTimeMillis(),
        val isSteer: Boolean = false,
    ) : ChatEntry

    data class AssistantMessage(
        override val id: String,
        val blocks: List<ContentBlock>,
        val isStreaming: Boolean,
        val stopReason: String? = null,
        val errorMessage: String? = null,
    ) : ChatEntry

    data class ToolExecution(
        override val id: String,
        val toolCallId: String,
        val toolName: String,
        val argsSummary: String,
        val output: String,
        val status: ToolStatus,
        val durationMs: Long? = null,
    ) : ChatEntry

    data class SystemNotice(
        override val id: String,
        val text: String,
        val isError: Boolean = false,
    ) : ChatEntry
}

data class TranscriptState(
    val entries: List<ChatEntry> = emptyList(),
    val isAgentRunning: Boolean = false,
    val isCompacting: Boolean = false,
    val currentThinkingLevel: String? = null,
    val queuedSteering: List<String> = emptyList(),
    val queuedFollowUp: List<String> = emptyList(),
    val retryStatus: String? = null,
    val sessionName: String? = null,
)

object RpcCommandBuilders {
    fun extensionUiCancel(id: String): JsonObject = buildJsonObject {
        put("type", "extension_ui_response")
        put("id", id)
        put("cancelled", true)
    }

    fun extensionUiConfirm(id: String, confirmed: Boolean): JsonObject = buildJsonObject {
        put("type", "extension_ui_response")
        put("id", id)
        put("confirmed", confirmed)
    }

    fun extensionUiValue(id: String, value: String): JsonObject = buildJsonObject {
        put("type", "extension_ui_response")
        put("id", id)
        put("value", value)
    }
}
