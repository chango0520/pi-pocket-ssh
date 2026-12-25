package dev.pipocket.rpc

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ModelParsingTest {

    @Test
    fun parsesModelsWithNullsAndFloatNumbers() {
        val raw = """
            {
              "id": "claude-sonnet-4-5",
              "name": null,
              "provider": "my-relay",
              "api": "openai-completions",
              "reasoning": null,
              "input": null,
              "contextWindow": 200000.0,
              "maxTokens": null,
              "cost": null
            }
        """.trimIndent()
        val parsed = parseModelInfo(Json.parseToJsonElement(raw))
        assertNotNull(parsed)
        assertEquals("claude-sonnet-4-5", parsed!!.id)
        assertEquals("my-relay", parsed.provider)
        assertEquals(200000, parsed.contextWindow)
        assertEquals(0, parsed.maxTokens)
    }
}
