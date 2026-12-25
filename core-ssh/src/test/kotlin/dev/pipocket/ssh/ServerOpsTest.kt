package dev.pipocket.ssh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ServerOpsTest {

    @Test
    fun listProjectsCommandFindsDirsAndIgnoresStrayOutput() {
        val tmpHome = Files.createTempDirectory("pi-pocket-home").toFile()
        try {
            val codeDir = File(tmpHome, "code").apply { mkdirs() }
            File(codeDir, "test").mkdirs()
            File(codeDir, "alpha-git/.git").mkdirs()
            File(codeDir, "AGENTS.md").writeText("rules")

            val cmd = ServerOps.buildListProjectsCommand("~/code")
            val proc = ProcessBuilder("bash", "-c", cmd).apply {
                environment()["HOME"] = tmpHome.absolutePath
            }.start()
            val stdout = proc.inputStream.bufferedReader().readText()
            assertEquals(0, proc.waitFor())

            val parsed = ServerOps.parseProjectList("noise line from bashrc\n$stdout")
            assertEquals(2, parsed.size)
            assertEquals("alpha-git", parsed[0].name)
            assertTrue(parsed[0].isGitRepo)
            assertEquals("test", parsed[1].name)
            assertFalse(parsed[1].isGitRepo)
        } finally {
            tmpHome.deleteRecursively()
        }
    }

    @Test
    fun envCheckDistinguishesSetAndUnsetWithoutLeakingValues() {
        val cmd = ServerOps.buildEnvCheckCommand(listOf("PRESENT_KEY", "MISSING_KEY", "bad;name"))!!
        val proc = ProcessBuilder("bash", "-c", cmd).apply {
            environment()["PRESENT_KEY"] = "super-secret-value"
            environment().remove("MISSING_KEY")
        }.start()
        val stdout = proc.inputStream.bufferedReader().readText()
        assertEquals(0, proc.waitFor())
        assertFalse(stdout.contains("super-secret-value"))

        val parsed = ServerOps.parseEnvCheckOutput(stdout)
        assertEquals(true, parsed["PRESENT_KEY"])
        assertEquals(false, parsed["MISSING_KEY"])
        assertFalse(parsed.containsKey("bad;name"))
    }

    @Test
    fun buildsModelsUrlAndCurlConfigSafely() {
        assertEquals(
            "https://api.example.com/v1/models",
            ServerOps.buildModelsEndpointUrl("https://api.example.com", "openai-completions"),
        )
        assertEquals(
            "https://api.example.com/v1/models",
            ServerOps.buildModelsEndpointUrl("https://api.example.com/v1/", "openai-completions"),
        )
        assertEquals(
            "https://api.anthropic.com/v1/models",
            ServerOps.buildModelsEndpointUrl("https://api.anthropic.com", "anthropic-messages"),
        )
        val cfg = ServerOps.buildCurlModelsConfig("openai-completions", "https://api.example.com/v1", "sk-test\"1")
        assertTrue(cfg.contains("url = \"https://api.example.com/v1/models\""))
        assertTrue(cfg.contains("Authorization: Bearer sk-test\\\"1"))

        val (status, body) = ServerOps.splitHttpStatus("{\"data\":[]}\n__HTTP__200\n")
        assertEquals(200, status)
        assertEquals("{\"data\":[]}", body)
    }

    @Test
    fun extractsProjectHintFromPiSessionPath() {
        assertEquals(
            "test",
            ServerOps.extractProjectHintFromSessionPath("/home/dev/.pi/agent/sessions/--home-dev-code-test--/2026-12-25.jsonl"),
        )
    }
}
