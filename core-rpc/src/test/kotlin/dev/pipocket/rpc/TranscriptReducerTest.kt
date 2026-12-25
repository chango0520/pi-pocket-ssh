package dev.pipocket.rpc

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptReducerTest {

    @Test
    fun reconstructsStreamingTextAndToolLifecycle() {
        var state = TranscriptState()
        state = TranscriptReducer.reduce(state, "agent_start", JsonObject(emptyMap()))
        assertTrue(state.isAgentRunning)

        state = TranscriptReducer.reduce(
            state,
            "message_start",
            buildJsonObject {
                put("message", buildJsonObject {
                    put("role", "assistant")
                })
            },
        )
        state = TranscriptReducer.reduce(
            state,
            "message_update",
            buildJsonObject {
                put("assistantMessageEvent", buildJsonObject {
                    put("type", "text_delta")
                    put("contentIndex", 0)
                    put("delta", "你好 ")
                })
            },
        )
        state = TranscriptReducer.reduce(
            state,
            "message_update",
            buildJsonObject {
                put("assistantMessageEvent", buildJsonObject {
                    put("type", "text_delta")
                    put("contentIndex", 0)
                    put("delta", "Pi!")
                })
            },
        )
        state = TranscriptReducer.reduce(
            state,
            "tool_execution_start",
            buildJsonObject {
                put("toolCallId", "c1")
                put("toolName", "bash")
                put("args", buildJsonObject { put("command", "ls -la") })
            },
        )
        state = TranscriptReducer.reduce(
            state,
            "tool_execution_end",
            buildJsonObject {
                put("toolCallId", "c1")
                put("toolName", "bash")
                put("isError", false)
                put("durationMs", 42)
                put("result", buildJsonObject {
                    put("content", kotlinx.serialization.json.buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", "README.md")
                        })
                    })
                })
            },
        )
        state = TranscriptReducer.reduce(
            state,
            "agent_settled",
            buildJsonObject { put("aborted", false) },
        )

        assertFalse(state.isAgentRunning)
        val assistant = state.entries[0] as ChatEntry.AssistantMessage
        val text = (assistant.blocks[0] as ContentBlock.Text).text
        assertEquals("你好 Pi!", text)
        val tool = state.entries[1] as ChatEntry.ToolExecution
        assertEquals(ToolStatus.SUCCEEDED, tool.status)
        assertEquals("ls -la", tool.argsSummary)
        assertEquals("README.md", tool.output)
        assertEquals(42L, tool.durationMs)
    }
}
