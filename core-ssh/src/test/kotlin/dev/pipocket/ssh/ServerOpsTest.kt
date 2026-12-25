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
}
