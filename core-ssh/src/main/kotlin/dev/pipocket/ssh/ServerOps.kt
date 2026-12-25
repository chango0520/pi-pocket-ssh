package dev.pipocket.ssh

/**
 * High-level remote server operations executed over SSH.
 * All paths, variable names, and identifiers are validated/escaped before hitting the remote shell.
 */
object ServerOps {
    private val envVarNameRegex = Regex("^[A-Za-z_][A-Za-z0-9_]*$")
    private val httpStatusRegex = Regex("__HTTP__(\\d{3})\\s*$")

    suspend fun probe(ssh: SshConnection): HostProbe {
        val script = """
            export PATH="${'$'}HOME/.pi/agent/bin:${'$'}HOME/.local/bin:${'$'}PATH"
            echo "USER=${'$'}(whoami)"
            if command -v pi >/dev/null 2>&1; then echo "PI=${'$'}(pi --version 2>/dev/null | head -n1)"; else echo "PI="; fi
            echo "MEM=${'$'}(free -m 2>/dev/null | awk '/^Mem:/ {printf "%d/%d", ${'$'}3, ${'$'}2}')"
            echo "SWAP=${'$'}(free -m 2>/dev/null | awk '/^Swap:/ {printf "%d/%d", ${'$'}3, ${'$'}2}')"
        """.trimIndent()
        val res = ssh.exec(script)
        val map = res.stdout.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1).trim()
            }
            .toMap()

        return HostProbe(
            whoami = map["USER"].orEmpty(),
            piVersion = map["PI"]?.takeIf { it.isNotBlank() },
            hasTmux = false,
            memory = parseMemory(map["MEM"].orEmpty(), map["SWAP"].orEmpty()),
            diskSummary = "",
        )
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
        return parseRecentSessions(res.stdout)
    }

    internal fun parseRecentSessions(stdout: String): List<RemoteSessionFile> =
        stdout.lineSequence()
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
                        projectHint = extractProjectHintFromSessionPath(path),
                    )
                }
            }
            .toList()

    internal fun extractProjectHintFromSessionPath(path: String): String {
        val parent = path.substringBeforeLast('/', "").substringAfterLast('/', "")
        if (!parent.startsWith("--") || !parent.endsWith("--")) return ""
        return parent.removePrefix("--").removeSuffix("--").substringAfterLast('-').ifBlank { parent }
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

    internal fun buildEnvCheckCommand(varNames: Collection<String>): String? {
        val safeNames = varNames.map { it.trim() }.filter { envVarNameRegex.matches(it) }.distinct()
        if (safeNames.isEmpty()) return null
        return safeNames.joinToString("\n") { name ->
            """if [ -n "${'$'}{$name:-}" ]; then printf "ENV\t%s\t1\n" "$name"; else printf "ENV\t%s\t0\n" "$name"; fi"""
        }
    }

    internal fun parseEnvCheckOutput(stdout: String): Map<String, Boolean> =
        stdout.lineSequence()
            .filter { it.startsWith("ENV\t") }
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 3) null else parts[1] to (parts[2].trim() == "1")
            }
            .toMap()

    /** Checks whether referenced env vars exist in the non-interactive SSH environment without leaking values. */
    suspend fun checkEnvVars(ssh: SshConnection, varNames: Collection<String>): Map<String, Boolean> {
        val cmd = buildEnvCheckCommand(varNames) ?: return emptyMap()
        val res = ssh.exec(cmd)
        return parseEnvCheckOutput(res.stdout)
    }

    suspend fun diagnosePiModels(ssh: SshConnection, envVarNames: Collection<String> = emptyList()): String {
        val envSection = buildEnvCheckCommand(envVarNames)?.let {
            """
            echo "--- env (非交互 SSH) ---"
            $it
            """.trimIndent()
        }.orEmpty()
        val cmd = """
            export PATH="${'$'}HOME/.pi/agent/bin:${'$'}HOME/.local/bin:${'$'}PATH"
            echo "models.json:"
            if [ -f "${'$'}HOME/.pi/agent/models.json" ]; then ls -l "${'$'}HOME/.pi/agent/models.json"; else echo "  (不存在)"; fi
            $envSection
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

    internal fun buildModelsEndpointUrl(baseUrl: String, api: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        val path = clean.substringAfter("://", "").substringAfter('/', "")
        return when (api) {
            "anthropic-messages" -> if (path.endsWith("v1") || path.contains("v1/")) "$clean/models" else "$clean/v1/models"
            "google-generative-ai" -> if (path.contains("v1")) "$clean/models" else "$clean/v1beta/models"
            else -> if (path.isBlank()) "$clean/v1/models" else "$clean/models"
        }
    }

    internal fun buildCurlModelsConfig(api: String, baseUrl: String, apiKey: String): String {
        val url = buildModelsEndpointUrl(baseUrl, api)
        require(!url.contains('\n') && !url.contains('\r')) { "Base URL 非法" }
        require(!apiKey.contains('\n') && !apiKey.contains('\r')) { "API Key 非法" }
        fun esc(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")
        return buildString {
            append("url = \"").append(esc(url)).append("\"\n")
            if (apiKey.isNotBlank()) {
                when (api) {
                    "anthropic-messages" -> {
                        append("header = \"x-api-key: ").append(esc(apiKey)).append("\"\n")
                        append("header = \"anthropic-version: 2023-06-01\"\n")
                    }
                    "google-generative-ai" -> {
                        append("header = \"x-goog-api-key: ").append(esc(apiKey)).append("\"\n")
                    }
                    else -> {
                        append("header = \"Authorization: Bearer ").append(esc(apiKey)).append("\"\n")
                    }
                }
            }
            append("header = \"Accept: application/json\"\n")
        }
    }

    internal fun splitHttpStatus(stdout: String): Pair<Int?, String> {
        val match = httpStatusRegex.find(stdout) ?: return null to stdout
        val code = match.groupValues[1].toIntOrNull()
        val body = stdout.substring(0, match.range.first).trimEnd('\r', '\n')
        return code to body
    }

    /**
     * Fetches the model list from the remote server using `curl -K -` so credentials
     * stay on stdin instead of appearing in shell command arguments.
     */
    suspend fun fetchRemoteModelsRaw(
        ssh: SshConnection,
        api: String,
        baseUrl: String,
        apiKey: String,
    ): Pair<Int?, String> {
        val config = buildCurlModelsConfig(api, baseUrl, apiKey)
        val cmd = "command -v curl >/dev/null 2>&1 || { echo '__NO_CURL__' >&2; exit 127; }; curl -sS --max-time 15 -w '\\n__HTTP__%{http_code}' -K -"
        val res = ssh.execWithStdin(cmd, config.toByteArray(Charsets.UTF_8), timeoutMs = 20_000L)
        if (res.exitCode != 0 && res.stdout.isBlank()) {
            val err = res.stderr.trim()
            if (err.contains("__NO_CURL__")) error("服务器未安装 curl，请手动填写模型 ID")
            error(err.ifBlank { "curl 请求失败 (exit=${res.exitCode})" })
        }
        return splitHttpStatus(res.stdout)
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
