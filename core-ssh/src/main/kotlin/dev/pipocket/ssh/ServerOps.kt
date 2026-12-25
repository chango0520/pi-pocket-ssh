package dev.pipocket.ssh

/**
 * High-level remote server operations executed over SSH.
 * All paths and names are safely escaped before hitting the remote shell.
 */
object ServerOps {

    suspend fun probe(ssh: SshConnection): HostProbe {
        val script = """
            export PATH="${'$'}HOME/.pi/agent/bin:${'$'}HOME/.local/bin:${'$'}PATH"
            echo "USER=${'$'}(whoami)"
            if command -v pi >/dev/null 2>&1; then echo "PI=${'$'}(pi --version 2>/dev/null | head -n1)"; else echo "PI="; fi
            if command -v tmux >/dev/null 2>&1; then echo "TMUX=1"; else echo "TMUX=0"; fi
            echo "MEM=${'$'}(free -m 2>/dev/null | awk '/^Mem:/ {printf "%d/%d", ${'$'}3, ${'$'}2}')"
            echo "SWAP=${'$'}(free -m 2>/dev/null | awk '/^Swap:/ {printf "%d/%d", ${'$'}3, ${'$'}2}')"
            echo "DISK=${'$'}(df -h ~ 2>/dev/null | awk 'NR==2 {printf "%s/%s (%s)", ${'$'}3, ${'$'}2, ${'$'}5}')"
        """.trimIndent()
        val res = ssh.exec(script)
        val map = res.stdout.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1).trim()
            }
            .toMap()

        val memory = parseMemory(map["MEM"].orEmpty(), map["SWAP"].orEmpty())
        return HostProbe(
            whoami = map["USER"].orEmpty(),
            piVersion = map["PI"]?.takeIf { it.isNotBlank() },
            hasTmux = map["TMUX"] == "1",
            memory = memory,
            diskSummary = map["DISK"].orEmpty(),
        )
    }

    suspend fun fetchMemory(ssh: SshConnection): MemorySnapshot? {
        val res = ssh.exec(
            """
            free -m 2>/dev/null | awk '/^Mem:/ {printf "MEM=%d/%d\n", ${'$'}3, ${'$'}2} /^Swap:/ {printf "SWAP=%d/%d\n", ${'$'}3, ${'$'}2}'
            """.trimIndent(),
        )
        var mem = ""
        var swap = ""
        res.stdout.lineSequence().forEach { line ->
            when {
                line.startsWith("MEM=") -> mem = line.removePrefix("MEM=").trim()
                line.startsWith("SWAP=") -> swap = line.removePrefix("SWAP=").trim()
            }
        }
        return parseMemory(mem, swap)
    }

    internal fun buildListProjectsCommand(workspaceRoot: String): String {
        val rootExpr = expandTildeForShell(workspaceRoot)
        return """
            ROOT=$rootExpr
            mkdir -p "${'$'}ROOT"
            find "${'$'}ROOT" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort | while IFS= read -r d; do
                name="${'$'}(basename "${'$'}d")"
                if [ -d "${'$'}d/.git" ]; then git=1; else git=0; fi
                printf "DIR\t%s\t%s\t%s\n" "${'$'}name" "${'$'}d" "${'$'}git"
            done
        """.trimIndent()
    }

    internal fun parseProjectList(stdout: String): List<ProjectDir> =
        stdout.lineSequence()
            .filter { it.startsWith("DIR\t") }
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 4) null
                else ProjectDir(parts[1], parts[2], parts[3].trim() == "1")
            }
            .sortedBy { it.name.lowercase() }
            .toList()

    suspend fun listProjects(ssh: SshConnection, workspaceRoot: String): List<ProjectDir> {
        val res = ssh.exec(buildListProjectsCommand(workspaceRoot))
        val parsed = parseProjectList(res.stdout)
        if (parsed.isEmpty() && res.exitCode != 0 && res.stderr.isNotBlank()) {
            throw IllegalStateException("读取目录失败 (code=${res.exitCode}): ${res.stderr.trim()}")
        }
        return parsed
    }

    suspend fun createProject(
        ssh: SshConnection,
        workspaceRoot: String,
        projectName: String,
        initGit: Boolean = true,
    ): ExecResult {
        val safeName = projectName.trim()
        require(safeName.matches(Regex("^[a-zA-Z0-9._-]+$"))) {
            "项目名只能包含字母、数字、点、下划线和短横线"
        }
        val target = "${workspaceRoot.trimEnd('/')}/$safeName"
        val targetExpr = expandTildeForShell(target)
        val cmd = if (initGit) {
            "mkdir -p $targetExpr && cd $targetExpr && (git init -b main >/dev/null 2>&1 || git init >/dev/null 2>&1 || true) && pwd"
        } else {
            "mkdir -p $targetExpr && cd $targetExpr && pwd"
        }
        return ssh.exec(cmd)
    }

    suspend fun listRecentSessions(ssh: SshConnection, limit: Int = 12): List<RemoteSessionFile> {
        val cmd = """
            if [ -d "${'$'}HOME/.pi/agent/sessions" ]; then
                find "${'$'}HOME/.pi/agent/sessions" -type f -name '*.jsonl' -printf '%T@\t%p\n' 2>/dev/null \
                | sort -rn | head -n $limit
            fi
        """.trimIndent()
        val res = ssh.exec(cmd)
        return res.stdout.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split('\t', limit = 2)
                if (parts.size < 2) null
                else {
                    val ts = parts[0].substringBefore('.').toLongOrNull() ?: 0L
                    val path = parts[1].trim()
                    RemoteSessionFile(
                        path = path,
                        name = path.substringAfterLast('/'),
                        modifiedEpochSec = ts,
                    )
                }
            }
            .toList()
    }

    suspend fun runInProject(ssh: SshConnection, projectPath: String, command: String): ExecResult {
        val cmd = "cd ${expandTildeForShell(projectPath)} && $command"
        return ssh.exec(cmd, timeoutMs = 45_000L)
    }

    suspend fun readModelsJson(ssh: SshConnection): String? {
        val cmd = """
            FILE="${'$'}HOME/.pi/agent/models.json"
            if [ -f "${'$'}FILE" ]; then cat "${'$'}FILE"; else printf "__MISSING__"; fi
        """.trimIndent()
        val res = ssh.exec(cmd)
        val out = res.stdout
        return if (out == "__MISSING__" || out.isBlank()) null else out
    }

    suspend fun writeModelsJson(ssh: SshConnection, jsonContent: String): ExecResult {
        val b64 = java.util.Base64.getEncoder().encodeToString(jsonContent.toByteArray(Charsets.UTF_8))
        val cmd = """
            DIR="${'$'}HOME/.pi/agent"
            TMP="${'$'}DIR/models.json.tmp"
            mkdir -p "${'$'}DIR"
            printf '%s' '$b64' | base64 -d > "${'$'}TMP" && chmod 600 "${'$'}TMP" && mv "${'$'}TMP" "${'$'}DIR/models.json"
        """.trimIndent()
        return ssh.exec(cmd)
    }

    suspend fun diagnosePiModels(ssh: SshConnection): String {
        val cmd = """
            export PATH="${'$'}HOME/.pi/agent/bin:${'$'}HOME/.local/bin:${'$'}PATH"
            echo "models.json:"
            if [ -f "${'$'}HOME/.pi/agent/models.json" ]; then ls -l "${'$'}HOME/.pi/agent/models.json"; else echo "  (不存在)"; fi
            echo "--- pi --list-models ---"
            pi --list-models 2>&1 | head -n 40
        """.trimIndent()
        val res = ssh.exec(cmd, timeoutMs = 20_000L)
        return buildString {
            if (res.stdout.isNotBlank()) append(res.stdout.trim())
            if (res.stderr.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(res.stderr.trim())
            }
        }.ifBlank { "(无输出)" }
    }

    private fun parseMemory(mem: String, swap: String): MemorySnapshot? {
        val mp = mem.split('/')
        if (mp.size != 2) return null
        val sp = swap.split('/')
        return MemorySnapshot(
            ramUsedMb = mp[0].toIntOrNull() ?: 0,
            ramTotalMb = mp[1].toIntOrNull() ?: 0,
            swapUsedMb = sp.getOrNull(0)?.toIntOrNull() ?: 0,
            swapTotalMb = sp.getOrNull(1)?.toIntOrNull() ?: 0,
        )
    }
}
