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
    fun listsSessionsWithCwdTitleAndMatchesHyphenatedProject() {
        val tmpHome = Files.createTempDirectory("pi-pocket-sess").toFile()
        try {
            val projDir = ProjectDir("my-app", "${tmpHome.absolutePath}/code/my-app", true)
            val sessDir = File(tmpHome, ".pi/agent/sessions/--tmp-code-my-app--").apply { mkdirs() }
            val sessFile = File(sessDir, "2026-12-25.jsonl")
            sessFile.writeText(
                listOf(
                    """{"type":"session","id":"s1","cwd":"${projDir.fullPath}"}""",
                    """{"type":"message","message":{"role":"user","content":[{"type":"text","text":"修复登录bug\n并测试"}]}}""",
                    """{"type":"session_info","name":"登录修复"}""",
                ).joinToString("\n") + "\n",
            )

            val cmd = ServerOps.buildListSessionsCommand(10)
            val proc = ProcessBuilder("bash", "-c", cmd).apply {
                environment()["HOME"] = tmpHome.absolutePath
            }.start()
            val stdout = proc.inputStream.bufferedReader().readText()
            assertEquals(0, proc.waitFor())

            val parsed = ServerOps.parseRecentSessions(stdout)
            assertEquals(1, parsed.size)
            assertEquals(projDir.fullPath, parsed[0].cwd)
            assertEquals("登录修复", parsed[0].title)
            assertTrue(ServerOps.sessionMatchesProject(parsed[0], projDir))
            assertFalse(ServerOps.sessionMatchesProject(parsed[0], ProjectDir("app", "${tmpHome.absolutePath}/code/app", false)))
        } finally {
            tmpHome.deleteRecursively()
        }
    }

    @Test
    fun deleteProjectOnlyAllowsDirectChildOfWorkspaceRoot() {
        val tmpHome = Files.createTempDirectory("pi-pocket-del").toFile()
        try {
            val root = File(tmpHome, "code").apply { mkdirs() }
            val child = File(root, "temp-proj").apply { mkdirs() }
            File(child, "hello.txt").writeText("hi")

            val okCmd = ServerOps.buildDeleteProjectCommand(root.absolutePath, child.absolutePath)
            assertEquals(0, ProcessBuilder("bash", "-c", okCmd).start().waitFor())
            assertFalse(child.exists())

            val badCmd = ServerOps.buildDeleteProjectCommand(root.absolutePath, root.absolutePath)
            assertTrue(ProcessBuilder("bash", "-c", badCmd).start().waitFor() != 0)
            assertTrue(root.exists())
        } finally {
            tmpHome.deleteRecursively()
        }
    }

    @Test
    fun deleteSessionRejectsTraversalAndNonJsonl() {
        val ok = ServerOps.buildDeleteSessionCommand("/home/dev/.pi/agent/sessions/--proj--/abc.jsonl")
        assertTrue(ok.contains("rm -f --"))
        var threw = false
        try {
            ServerOps.buildDeleteSessionCommand("/home/dev/.pi/agent/sessions/../models.json")
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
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
