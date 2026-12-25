package dev.pipocket.rpc

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.UUID

/**
 * Pure state reducer reconstructing chat transcript items from Pi JSON / RPC session events
 * as well as historical `get_messages` responses.
 */
object TranscriptReducer {

    fun fromHistoryMessages(messages: JsonArray): List<ChatEntry> {
        val result = ArrayList<ChatEntry>()
        messages.forEachIndexed { idx, elem ->
            val obj = elem as? JsonObject ?: return@forEachIndexed
            val role = obj["role"]?.jsonPrimitive?.contentOrNull ?: return@forEachIndexed
            when (role) {
                "user" -> {
                    val text = extractMessageText(obj["content"])
                    if (text.isNotBlank()) {
                        result.add(
                            ChatEntry.UserMessage(
                                id = "hist-u-$idx",
                                text = text,
                                timestampMs = obj["timestamp"]?.jsonPrimitive?.longOrNull ?: 0L,
                            ),
                        )
                    }
                }

                "assistant" -> {
                    val blocks = parseContentBlocks(obj["content"])
                    val err = obj["errorMessage"]?.jsonPrimitive?.contentOrNull
                    val stopReason = obj["stopReason"]?.jsonPrimitive?.contentOrNull
                    result.add(
                        ChatEntry.AssistantMessage(
                            id = "hist-a-$idx",
                            blocks = blocks,
                            isStreaming = false,
                            stopReason = stopReason,
                            errorMessage = err,
                        ),
                    )
                }

                "toolResult" -> {
                    val toolCallId = obj["toolCallId"]?.jsonPrimitive?.contentOrNull ?: "hist-t-$idx"
                    val toolName = obj["toolName"]?.jsonPrimitive?.contentOrNull ?: "tool"
                    val isError = obj["isError"]?.jsonPrimitive?.booleanOrNull == true
                    val output = extractMessageText(obj["content"])
                    result.add(
                        ChatEntry.ToolExecution(
                            id = "tool-$toolCallId",
                            toolCallId = toolCallId,
                            toolName = toolName,
                            argsSummary = "",
                            output = output,
                            status = if (isError) ToolStatus.FAILED else ToolStatus.SUCCEEDED,
                        ),
                    )
                }

                "bashExecution" -> {
                    val cmd = obj["command"]?.jsonPrimitive?.contentOrNull ?: ""
                    val out = obj["output"]?.jsonPrimitive?.contentOrNull ?: ""
                    val exitCode = obj["exitCode"]?.jsonPrimitive?.intOrNull ?: 0
                    result.add(
                        ChatEntry.ToolExecution(
                            id = "hist-bash-$idx",
                            toolCallId = "hist-bash-$idx",
                            toolName = "bash",
                            argsSummary = cmd,
                            output = out,
                            status = if (exitCode == 0) ToolStatus.SUCCEEDED else ToolStatus.FAILED,
                        ),
                    )
                }
            }
        }
        return result
    }

    fun reduce(state: TranscriptState, eventType: String, payload: JsonObject): TranscriptState {
        return when (eventType) {
            "agent_start" -> state.copy(isAgentRunning = true, retryStatus = null)

            "agent_end" -> {
                val willRetry = payload["willRetry"]?.jsonPrimitive?.booleanOrNull == true
                state.copy(
                    isAgentRunning = willRetry,
                    retryStatus = if (willRetry) state.retryStatus else null,
                )
            }

            "agent_settled" -> {
                val aborted = payload["aborted"]?.jsonPrimitive?.booleanOrNull == true
                val finalized = finalizeStreamingMessages(state.entries)
                val updatedEntries = if (aborted) {
                    finalized + ChatEntry.SystemNotice(
                        id = newId("sys"),
                        text = "已中止当前运行",
                    )
                } else {
                    finalized
                }
                state.copy(
                    entries = updatedEntries,
                    isAgentRunning = false,
                    retryStatus = null,
                )
            }

            "message_start" -> {
                val msg = payload["message"] as? JsonObject ?: return state
                val role = msg["role"]?.jsonPrimitive?.contentOrNull ?: return state
                when (role) {
                    "user" -> {
                        val text = extractMessageText(msg["content"])
                        if (text.isBlank()) return state
                        // Avoid duplicating if UI optimistically appended the exact same user text
                        val lastUser = state.entries.lastOrNull() as? ChatEntry.UserMessage
                        if (lastUser != null && lastUser.text == text && lastUser.id.startsWith("local-")) {
                            state
                        } else {
                            state.copy(
                                entries = state.entries + ChatEntry.UserMessage(
                                    id = newId("u"),
                                    text = text,
                                    timestampMs = msg["timestamp"]?.jsonPrimitive?.longOrNull
                                        ?: System.currentTimeMillis(),
                                ),
                            )
                        }
                    }

                    "assistant" -> {
                        state.copy(
                            entries = finalizeStreamingMessages(state.entries) + ChatEntry.AssistantMessage(
                                id = newId("a"),
                                blocks = parseContentBlocks(msg["content"]),
                                isStreaming = true,
                                stopReason = msg["stopReason"]?.jsonPrimitive?.contentOrNull,
                            ),
                        )
                    }

                    else -> state
                }
            }

            "message_update" -> {
                val update = payload["assistantMessageEvent"] as? JsonObject ?: return state
                val updateType = update["type"]?.jsonPrimitive?.contentOrNull ?: return state
                val contentIndex = update["contentIndex"]?.jsonPrimitive?.intOrNull ?: 0
                val entries = state.entries.toMutableList()
                val targetIndex = entries.indexOfLast { it is ChatEntry.AssistantMessage && it.isStreaming }
                val current = if (targetIndex >= 0) {
                    entries[targetIndex] as ChatEntry.AssistantMessage
                } else {
                    val created = ChatEntry.AssistantMessage(
                        id = newId("a"),
                        blocks = emptyList(),
                        isStreaming = true,
                    )
                    entries.add(created)
                    created
                }
                val idx = if (targetIndex >= 0) targetIndex else entries.lastIndex
                val updatedBlocks = applyDelta(current.blocks, updateType, contentIndex, update)
                val updatedMsg = if (updateType == "error") {
                    val errText = (update["error"] as? JsonObject)
                        ?.get("errorMessage")?.jsonPrimitive?.contentOrNull
                        ?: update["error"]?.toString()
                    current.copy(
                        blocks = updatedBlocks,
                        isStreaming = false,
                        errorMessage = errText,
                    )
                } else {
                    current.copy(blocks = updatedBlocks)
                }
                entries[idx] = updatedMsg
                state.copy(entries = entries)
            }

            "message_end" -> {
                val msg = payload["message"] as? JsonObject ?: return state
                val role = msg["role"]?.jsonPrimitive?.contentOrNull ?: return state
                if (role != "assistant") return state
                val blocks = parseContentBlocks(msg["content"])
                val stopReason = msg["stopReason"]?.jsonPrimitive?.contentOrNull
                val errorMsg = msg["errorMessage"]?.jsonPrimitive?.contentOrNull
                val entries = state.entries.toMutableList()
                val targetIndex = entries.indexOfLast { it is ChatEntry.AssistantMessage && it.isStreaming }
                if (targetIndex >= 0) {
                    val prev = entries[targetIndex] as ChatEntry.AssistantMessage
                    entries[targetIndex] = prev.copy(
                        blocks = if (blocks.isNotEmpty()) blocks else prev.blocks,
                        isStreaming = false,
                        stopReason = stopReason,
                        errorMessage = errorMsg,
                    )
                } else if (blocks.isNotEmpty() || errorMsg != null) {
                    entries.add(
                        ChatEntry.AssistantMessage(
                            id = newId("a"),
                            blocks = blocks,
                            isStreaming = false,
                            stopReason = stopReason,
                            errorMessage = errorMsg,
                        ),
                    )
                }
                state.copy(entries = entries)
            }

            "tool_execution_start" -> {
                val callId = payload["toolCallId"]?.jsonPrimitive?.contentOrNull ?: newId("tc")
                val name = payload["toolName"]?.jsonPrimitive?.contentOrNull ?: "tool"
                val argsSummary = summarizeToolArgs(name, payload["args"])
                val item = ChatEntry.ToolExecution(
                    id = "tool-$callId",
                    toolCallId = callId,
                    toolName = name,
                    argsSummary = argsSummary,
                    output = "",
                    status = ToolStatus.RUNNING,
                )
                state.copy(entries = state.entries + item)
            }

            "tool_execution_update" -> {
                val callId = payload["toolCallId"]?.jsonPrimitive?.contentOrNull ?: return state
                val partial = extractToolContent(payload["partialResult"])
                val entries = state.entries.map { entry ->
                    if (entry is ChatEntry.ToolExecution && entry.toolCallId == callId) {
                        entry.copy(output = partial)
                    } else {
                        entry
                    }
                }
                state.copy(entries = entries)
            }

            "tool_execution_end" -> {
                val callId = payload["toolCallId"]?.jsonPrimitive?.contentOrNull ?: return state
                val isError = payload["isError"]?.jsonPrimitive?.booleanOrNull == true
                val durationMs = payload["durationMs"]?.jsonPrimitive?.longOrNull
                val output = extractToolContent(payload["result"])
                val entries = state.entries.map { entry ->
                    if (entry is ChatEntry.ToolExecution && entry.toolCallId == callId) {
                        entry.copy(
                            output = output.ifEmpty { entry.output },
                            status = if (isError) ToolStatus.FAILED else ToolStatus.SUCCEEDED,
                            durationMs = durationMs,
                        )
                    } else {
                        entry
                    }
                }
                state.copy(entries = entries)
            }

            "queue_update" -> {
                val steering = (payload["steering"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                val followUp = (payload["followUp"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                state.copy(queuedSteering = steering, queuedFollowUp = followUp)
            }

            "thinking_level_changed" -> {
                val level = payload["level"]?.jsonPrimitive?.contentOrNull
                state.copy(currentThinkingLevel = level)
            }

            "session_info_changed" -> {
                state.copy(sessionName = payload["name"]?.jsonPrimitive?.contentOrNull)
            }

            "compaction_start" -> state.copy(isCompacting = true)

            "compaction_end" -> {
                val errorMsg = payload["errorMessage"]?.jsonPrimitive?.contentOrNull
                val aborted = payload["aborted"]?.jsonPrimitive?.booleanOrNull == true
                val notice = when {
                    errorMsg != null -> ChatEntry.SystemNotice(newId("cmp"), "上下文压缩失败: $errorMsg", true)
                    aborted -> ChatEntry.SystemNotice(newId("cmp"), "已中止上下文压缩")
                    else -> {
                        val tokensBefore = (payload["result"] as? JsonObject)
                            ?.get("tokensBefore")?.jsonPrimitive?.longOrNull
                        val after = (payload["result"] as? JsonObject)
                            ?.get("estimatedTokensAfter")?.jsonPrimitive?.longOrNull
                        val detail = if (tokensBefore != null && after != null) {
                            "（$tokensBefore → $after tokens）"
                        } else {
                            ""
                        }
                        ChatEntry.SystemNotice(newId("cmp"), "已完成上下文压缩 $detail")
                    }
                }
                state.copy(isCompacting = false, entries = state.entries + notice)
            }

            "auto_retry_start" -> {
                val attempt = payload["attempt"]?.jsonPrimitive?.intOrNull ?: 1
                val maxAttempts = payload["maxAttempts"]?.jsonPrimitive?.intOrNull ?: 1
                val err = payload["errorMessage"]?.jsonPrimitive?.contentOrNull.orEmpty()
                state.copy(retryStatus = "自动重试 $attempt/$maxAttempts ${err.take(60)}")
            }

            "auto_retry_end" -> {
                val success = payload["success"]?.jsonPrimitive?.booleanOrNull == true
                val finalErr = payload["finalError"]?.jsonPrimitive?.contentOrNull
                val entries = if (!success && finalErr != null) {
                    state.entries + ChatEntry.SystemNotice(newId("ret"), "重试失败: $finalErr", true)
                } else {
                    state.entries
                }
                state.copy(entries = entries, retryStatus = null)
            }

            "extension_error" -> {
                val err = payload["error"]?.jsonPrimitive?.contentOrNull ?: "扩展执行错误"
                state.copy(entries = state.entries + ChatEntry.SystemNotice(newId("ext"), "扩展错误: $err", true))
            }

            else -> state
        }
    }

    private fun applyDelta(
        blocks: List<ContentBlock>,
        updateType: String,
        index: Int,
        update: JsonObject,
    ): List<ContentBlock> {
        val list = blocks.toMutableList()
        val pos = list.indexOfFirst { it.index == index }
        when (updateType) {
            "text_start" -> if (pos < 0) list.add(ContentBlock.Text(index, ""))
            "text_delta" -> {
                val delta = update["delta"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (pos >= 0 && list[pos] is ContentBlock.Text) {
                    val prev = list[pos] as ContentBlock.Text
                    list[pos] = prev.copy(text = prev.text + delta)
                } else {
                    list.add(ContentBlock.Text(index, delta))
                }
            }
            "text_end" -> {
                val content = update["content"]?.jsonPrimitive?.contentOrNull
                if (content != null) {
                    if (pos >= 0) list[pos] = ContentBlock.Text(index, content)
                    else list.add(ContentBlock.Text(index, content))
                }
            }
            "thinking_start" -> if (pos < 0) list.add(ContentBlock.Thinking(index, ""))
            "thinking_delta" -> {
                val delta = update["delta"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (pos >= 0 && list[pos] is ContentBlock.Thinking) {
                    val prev = list[pos] as ContentBlock.Thinking
                    list[pos] = prev.copy(text = prev.text + delta)
                } else {
                    list.add(ContentBlock.Thinking(index, delta))
                }
            }
            "thinking_end" -> {
                val content = update["content"]?.jsonPrimitive?.contentOrNull
                if (content != null) {
                    if (pos >= 0) list[pos] = ContentBlock.Thinking(index, content)
                    else list.add(ContentBlock.Thinking(index, content))
                }
            }
            "toolcall_start" -> {
                val id = update["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val name = update["toolName"]?.jsonPrimitive?.contentOrNull ?: "tool"
                if (pos < 0) list.add(ContentBlock.ToolCall(index, id, name, ""))
            }
            "toolcall_delta" -> {
                val delta = update["delta"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (pos >= 0 && list[pos] is ContentBlock.ToolCall) {
                    val prev = list[pos] as ContentBlock.ToolCall
                    list[pos] = prev.copy(argsText = prev.argsText + delta)
                }
            }
            "toolcall_end" -> {
                val tc = update["toolCall"] as? JsonObject ?: return list
                val id = tc["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val name = tc["name"]?.jsonPrimitive?.contentOrNull ?: "tool"
                val args = tc["arguments"]?.toString().orEmpty()
                val updated = ContentBlock.ToolCall(index, id, name, args)
                if (pos >= 0) list[pos] = updated else list.add(updated)
            }
        }
        return list.sortedBy { it.index }
    }

    private fun finalizeStreamingMessages(entries: List<ChatEntry>): List<ChatEntry> {
        return entries.map {
            if (it is ChatEntry.AssistantMessage && it.isStreaming) it.copy(isStreaming = false) else it
        }
    }

    internal fun parseContentBlocks(content: JsonElement?): List<ContentBlock> {
        return when (content) {
            is JsonPrimitive -> {
                val text = content.contentOrNull.orEmpty()
                if (text.isNotEmpty()) listOf(ContentBlock.Text(0, text)) else emptyList()
            }
            is JsonArray -> content.mapIndexedNotNull { idx, elem ->
                val obj = elem as? JsonObject ?: return@mapIndexedNotNull null
                when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                    "text" -> ContentBlock.Text(idx, obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
                    "thinking" -> ContentBlock.Thinking(idx, obj["thinking"]?.jsonPrimitive?.contentOrNull.orEmpty())
                    "toolCall" -> ContentBlock.ToolCall(
                        index = idx,
                        id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "tool",
                        argsText = obj["arguments"]?.toString().orEmpty(),
                    )
                    else -> null
                }
            }
            else -> emptyList()
        }
    }

    internal fun extractMessageText(content: JsonElement?): String {
        return when (content) {
            is JsonPrimitive -> content.contentOrNull.orEmpty()
            is JsonArray -> content.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                if (obj["type"]?.jsonPrimitive?.contentOrNull == "text") {
                    obj["text"]?.jsonPrimitive?.contentOrNull
                } else {
                    null
                }
            }.joinToString("\n")
            else -> ""
        }
    }

    private fun extractToolContent(result: JsonElement?): String {
        val obj = result as? JsonObject ?: return result?.toString().orEmpty()
        return extractMessageText(obj["content"]).ifEmpty { obj.toString() }
    }

    private fun summarizeToolArgs(toolName: String, args: JsonElement?): String {
        val obj = args as? JsonObject ?: return args?.toString().orEmpty().take(120)
        val candidate = when (toolName) {
            "bash" -> obj["command"]?.jsonPrimitive?.contentOrNull
            "read", "write", "edit" -> obj["path"]?.jsonPrimitive?.contentOrNull
            else -> null
        }
        return (candidate ?: obj.toString()).take(160)
    }

    private fun newId(prefix: String): String = "$prefix-${UUID.randomUUID().toString().take(8)}"
}
