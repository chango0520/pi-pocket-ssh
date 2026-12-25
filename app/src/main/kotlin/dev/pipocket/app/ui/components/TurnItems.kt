package dev.pipocket.app.ui.components

import dev.pipocket.rpc.ChatEntry
import dev.pipocket.rpc.ContentBlock
import dev.pipocket.rpc.ToolStatus

sealed interface ProcessStep {
    val id: String

    data class Thinking(
        override val id: String,
        val text: String,
    ) : ProcessStep

    data class Tool(
        val execution: ChatEntry.ToolExecution,
    ) : ProcessStep {
        override val id: String get() = execution.id
    }

    data class Narration(
        override val id: String,
        val text: String,
    ) : ProcessStep
}

sealed interface DisplayTurnItem {
    val id: String
    val startsNewTurn: Boolean

    data class User(
        val msg: ChatEntry.UserMessage,
    ) : DisplayTurnItem {
        override val id: String get() = msg.id
        override val startsNewTurn: Boolean get() = true
    }

    data class Process(
        override val id: String,
        val steps: List<ProcessStep>,
        val isActive: Boolean,
        override val startsNewTurn: Boolean = false,
    ) : DisplayTurnItem {
        val toolCount: Int get() = steps.count { it is ProcessStep.Tool }
        val thoughtCount: Int get() = steps.count { it is ProcessStep.Thinking }
        val hasError: Boolean get() = steps.any { it is ProcessStep.Tool && it.execution.status == ToolStatus.FAILED }
        val hasRunning: Boolean get() = steps.any { it is ProcessStep.Tool && it.execution.status == ToolStatus.RUNNING }

        val summaryLabel: String
            get() {
                val parts = buildList {
                    if (toolCount > 0) add("$toolCount 次工具调用")
                    if (thoughtCount > 0) add("$thoughtCount 段思考")
                }
                return when {
                    hasRunning -> "执行中 · ${parts.joinToString(" · ")}"
                    hasError -> "含失败 · ${parts.joinToString(" · ")}"
                    isActive -> "进行中 · ${parts.joinToString(" · ")}"
                    parts.isNotEmpty() -> "已完成 · ${parts.joinToString(" · ")}"
                    else -> "已完成"
                }
            }
    }

    data class Reply(
        override val id: String,
        val text: String,
        val isStreaming: Boolean,
        val errorMessage: String?,
        override val startsNewTurn: Boolean = false,
    ) : DisplayTurnItem

    data class Notice(
        val notice: ChatEntry.SystemNotice,
    ) : DisplayTurnItem {
        override val id: String get() = notice.id
        override val startsNewTurn: Boolean get() = false
    }
}

/**
 * Groups flat RPC transcript entries into compact mobile display items:
 * intermediate thinking, tool calls, and narration fold into a single `Process`
 * row per turn, while the final assistant reply renders directly on the canvas.
 */
fun buildDisplayItems(entries: List<ChatEntry>, isAgentRunning: Boolean): List<DisplayTurnItem> {
    if (entries.isEmpty()) return emptyList()
    val result = ArrayList<DisplayTurnItem>(entries.size)
    var processSteps = ArrayList<ProcessStep>()
    var pendingReply: DisplayTurnItem.Reply? = null

    fun flushProcess(isActive: Boolean) {
        if (processSteps.isEmpty()) return
        val firstId = processSteps.first().id
        result.add(
            DisplayTurnItem.Process(
                id = "proc-$firstId",
                steps = processSteps.toList(),
                isActive = isActive,
            ),
        )
        processSteps = ArrayList()
    }

    fun flushReply() {
        val r = pendingReply ?: return
        result.add(r)
        pendingReply = null
    }

    // Single reverse pass to avoid O(n^2) subList allocations during streaming.
    val n = entries.size
    val isLastTurnFlags = BooleanArray(n)
    val hasMoreInTurnFlags = BooleanArray(n)
    var seenUserAfter = false
    var seenToolOrAssistantBeforeUser = false
    for (i in n - 1 downTo 0) {
        isLastTurnFlags[i] = !seenUserAfter
        hasMoreInTurnFlags[i] = seenToolOrAssistantBeforeUser
        when (entries[i]) {
            is ChatEntry.UserMessage -> {
                seenUserAfter = true
                seenToolOrAssistantBeforeUser = false
            }
            is ChatEntry.ToolExecution, is ChatEntry.AssistantMessage -> {
                seenToolOrAssistantBeforeUser = true
            }
            else -> {}
        }
    }

    for (i in entries.indices) {
        val entry = entries[i]
        val isLastTurn = isLastTurnFlags[i]
        when (entry) {
            is ChatEntry.UserMessage -> {
                flushProcess(isActive = false)
                flushReply()
                result.add(DisplayTurnItem.User(entry))
            }

            is ChatEntry.ToolExecution -> {
                // Any earlier reply in the same turn is actually intermediate narration before a tool call.
                pendingReply?.let { prev ->
                    if (prev.text.isNotBlank()) {
                        processSteps.add(ProcessStep.Narration("narr-${prev.id}", prev.text))
                    }
                    prev.errorMessage?.let { err ->
                        result.add(DisplayTurnItem.Reply(prev.id, "", false, err))
                    }
                    pendingReply = null
                }
                processSteps.add(ProcessStep.Tool(entry))
            }

            is ChatEntry.AssistantMessage -> {
                val thinkTexts = entry.blocks
                    .filterIsInstance<ContentBlock.Thinking>()
                    .map { it.text.trim() }
                    .filter { it.isNotEmpty() }
                if (thinkTexts.isNotEmpty()) {
                    pendingReply?.let { prev ->
                        if (prev.text.isNotBlank()) {
                            processSteps.add(ProcessStep.Narration("narr-${prev.id}", prev.text))
                        }
                        pendingReply = null
                    }
                    thinkTexts.forEachIndexed { idx, txt ->
                        processSteps.add(ProcessStep.Thinking("${entry.id}-th-$idx", txt))
                    }
                }
                val prose = entry.blocks
                    .filterIsInstance<ContentBlock.Text>()
                    .joinToString("\n\n") { it.text.trimEnd() }
                    .trim()
                val hasContent = prose.isNotEmpty() || entry.errorMessage != null || entry.isStreaming
                if (hasContent) {
                    val hasMoreInTurn = hasMoreInTurnFlags[i]
                    if (hasMoreInTurn && entry.errorMessage == null && !entry.isStreaming && prose.isNotEmpty()) {
                        processSteps.add(ProcessStep.Narration("narr-${entry.id}", prose))
                    } else {
                        flushProcess(isActive = isAgentRunning && isLastTurn)
                        pendingReply = DisplayTurnItem.Reply(entry.id, prose, entry.isStreaming, entry.errorMessage)
                    }
                }
            }

            is ChatEntry.SystemNotice -> {
                flushProcess(isActive = isAgentRunning && isLastTurn)
                flushReply()
                result.add(DisplayTurnItem.Notice(entry))
            }
        }
    }

    flushProcess(isActive = isAgentRunning)
    flushReply()
    return result
}

fun toolVerb(toolName: String): String = when (toolName.lowercase()) {
    "bash", "shell", "exec" -> "运行"
    "read", "read_file" -> "读取"
    "write", "write_file" -> "写入"
    "edit", "edit_file", "patch" -> "编辑"
    "grep", "search", "rg", "find", "glob", "ls" -> "查找"
    else -> toolName
}

fun currentActivityLabel(
    entries: List<ChatEntry>,
    isAgentRunning: Boolean,
    isCompacting: Boolean,
): String? {
    if (isCompacting) return "压缩上下文"
    if (!isAgentRunning) return null
    val last = entries.lastOrNull()
    return when (last) {
        is ChatEntry.ToolExecution -> if (last.status == ToolStatus.RUNNING) {
            val short = last.argsSummary.take(28).replace('\n', ' ')
            listOf(toolVerb(last.toolName), short).filter { it.isNotBlank() }.joinToString(" · ")
        } else {
            "处理结果"
        }
        is ChatEntry.AssistantMessage -> {
            val lastBlock = last.blocks.lastOrNull()
            when (lastBlock) {
                is ContentBlock.Thinking -> "思考中"
                is ContentBlock.ToolCall -> "准备 ${toolVerb(lastBlock.name)}"
                is ContentBlock.Text -> "生成回复"
                null -> "等待响应"
            }
        }
        else -> "思考中"
    }
}
