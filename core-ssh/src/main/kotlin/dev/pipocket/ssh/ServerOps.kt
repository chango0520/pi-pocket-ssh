package dev.pipocket.ssh

/**
 * High-level remote server operations executed over SSH.
 * All paths, variable names, and identifiers are validated/escaped before hitting the remote shell.
 */
object ServerOps {
    private val envVarNameRegex = Regex("^[A-Za-z_][A-Za-z0-9_]*$")
    private val httpStatusRegex = Regex("__HTTP__(\\d{3})\\s*$")
    private val jsonCwdRegex = Regex("\"cwd\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    private val jsonNameRegex = Regex("\"name\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    private val jsonTextRegex = Regex("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    private val jsonContentStringRegex = Regex("\"content\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")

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

    internal fun buildDeleteProjectCommand(workspaceRoot: String, projectPath: String): String {
        val rootExpr = expandTildeForShell(workspaceRoot)
        val targetExpr = expandTildeForShell(projectPath)
        // Refuse anything that is not a direct child of workspaceRoot after resolving symlinks.
        return """
            ROOT="${'$'}(cd $rootExpr 2>/dev/null && pwd -P)" || { echo "INVALID_ROOT" >&2; exit 2; }
            TARGET="${'$'}(cd $targetExpr 2>/dev/null && pwd -P)" || { echo "NOT_FOUND" >&2; exit 2; }
            PARENT="${'$'}(dirname "${'$'}TARGET")"
            if [ "${'$'}TARGET" = "${'$'}ROOT" ] || [ "${'$'}PARENT" != "${'$'}ROOT" ]; then
                echo "REFUSED_PATH" >&2
                exit 2
            fi
            rm -rf -- "${'$'}TARGET"
        """.trimIndent()
    }

    suspend fun deleteProject(
        ssh: SshConnection,
        workspaceRoot: String,
        projectPath: String,
    ): ExecResult {
        require(!projectPath.split('/').contains("..")) { "非法项目路径" }
        return ssh.exec(buildDeleteProjectCommand(workspaceRoot, projectPath))
    }

    suspend fun fetchWorkspaceSummary(
        ssh: SshConnection,
        workspaceRoot: String,
    ): Pair<HostProbe, List<ProjectDir>> {
        val rootExpr = expandTildeForShell(workspaceRoot)
        val script = """
            export PATH="${'$'}HOME/.pi/agent/bin:${'$'}HOME/.local/bin:${'$'}PATH"
            echo "USER=${'$'}(whoami)"
            if command -v pi >/dev/null 2>&1; then echo "PI=${'$'}(pi --version 2>/dev/null | head -n1)"; else echo "PI="; fi
            ROOT=$rootExpr
            mkdir -p "${'$'}ROOT"
            find "${'$'}ROOT" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort | while IFS= read -r d; do
                name="${'$'}(basename "${'$'}d")"
                if [ -d "${'$'}d/.git" ]; then git=1; else git=0; fi
                printf "DIR\t%s\t%s\t%s\n" "${'$'}name" "${'$'}d" "${'$'}git"
            done
        """.trimIndent()
        val res = ssh.exec(script)
        val map = res.stdout.lineSequence()
            .filter { !it.startsWith("DIR\t") }
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1).trim()
            }
            .toMap()
        val probe = HostProbe(
            whoami = map["USER"].orEmpty(),
            piVersion = map["PI"]?.takeIf { it.isNotBlank() },
            hasTmux = false,
            memory = null,
            diskSummary = "",
        )
        return probe to parseProjectList(res.stdout)
    }

    internal fun buildListSessionsCommand(limit: Int): String = """
        if [ -d "${'$'}HOME/.pi/agent/sessions" ]; then
            find "${'$'}HOME/.pi/agent/sessions" -type f -name '*.jsonl' -printf '%T@\t%p\n' 2>/dev/null \
            | sort -rn | head -n $limit | while IFS=${'$'}'\t' read -r ts p; do
                [ -n "${'$'}p" ] || continue
                awk -v ts="${'$'}ts" -v p="${'$'}p" '
                    FNR==1 { hdr = substr(${'$'}0, 1, 400) }
                    /"type"[[:space:]]*:[[:space:]]*"session_info"/ { info = substr(${'$'}0, 1, 300) }
                    usr=="" && /"role"[[:space:]]*:[[:space:]]*"user"/ { usr = substr(${'$'}0, 1, 400) }
                    END {
                        gsub(/[\t\r\n]/, " ", hdr)
                        gsub(/[\t\r\n]/, " ", info)
                        gsub(/[\t\r\n]/, " ", usr)
                        printf "SESS\t%s\t%s\t%s\t%s\t%s\n", ts, p, hdr, info, usr
                    }
                ' "${'$'}p" 2>/dev/null
            done
        fi
    """.trimIndent()

    suspend fun listRecentSessions(ssh: SshConnection, limit: Int = 40): List<RemoteSessionFile> {
        val res = ssh.exec(buildListSessionsCommand(limit), timeoutMs = 20_000L)
        return parseRecentSessions(res.stdout)
    }

    internal fun parseRecentSessions(stdout: String): List<RemoteSessionFile> =
        stdout.lineSequence()
            .mapNotNull { line ->
                when {
                    line.startsWith("SESS\t") -> {
                        val parts = line.split('\t', limit = 6)
                        if (parts.size < 3) return@mapNotNull null
                        val ts = parts[1].substringBefore('.').toLongOrNull() ?: 0L
                        val path = parts[2].trim()
                        val hdr = parts.getOrNull(3).orEmpty()
                        val info = parts.getOrNull(4).orEmpty()
                        val usr = parts.getOrNull(5).orEmpty()
                        val cwd = extractJsonField(jsonCwdRegex, hdr)
                        val sessionName = extractJsonField(jsonNameRegex, info)
                        val firstPrompt = extractJsonField(jsonTextRegex, usr)
                            .ifBlank { extractJsonField(jsonContentStringRegex, usr) }
                            .replace(Regex("\\s+"), " ")
                            .trim()
                        val title = sessionName.ifBlank { firstPrompt.take(48) }
                        val hint = cwd.trimEnd('/').substringAfterLast('/', "")
                            .ifBlank { extractProjectHintFromSessionPath(path) }
                        RemoteSessionFile(
                            path = path,
                            name = path.substringAfterLast('/'),
                            modifiedEpochSec = ts,
                            projectHint = hint,
                            cwd = cwd,
                            title = title,
                        )
                    }
                    else -> null
                }
            }
            .toList()

    fun sessionMatchesProject(session: RemoteSessionFile, project: ProjectDir): Boolean {
        val normProj = project.fullPath.trimEnd('/')
        if (session.cwd.isNotBlank()) {
            return session.cwd.trimEnd('/') == normProj
        }
        val parent = session.path.substringBeforeLast('/', "").substringAfterLast('/', "")
        val encoded = "--" + normProj.trim('/').replace('/', '-') + "--"
        if (parent == encoded) return true
        return session.projectHint.isNotBlank() && session.projectHint.equals(project.name, ignoreCase = true)
    }

    internal fun buildDeleteSessionCommand(sessionPath: String): String {
        val trimmed = sessionPath.trim()
        require(trimmed.contains("/.pi/agent/sessions/")) { "只能删除 ~/.pi/agent/sessions 内的会话文件" }
        require(trimmed.endsWith(".jsonl")) { "非法的会话文件类型" }
        require(!trimmed.split('/').contains("..")) { "非法的会话路径" }
        return "rm -f -- ${expandTildeForShell(trimmed)}"
    }

    suspend fun deleteSession(ssh: SshConnection, sessionPath: String): ExecResult =
        ssh.exec(buildDeleteSessionCommand(sessionPath))

    internal fun extractProjectHintFromSessionPath(path: String): String {
        val parent = path.substringBeforeLast('/', "").substringAfterLast('/', "")
        if (!parent.startsWith("--") || !parent.endsWith("--")) return ""
        return parent.removePrefix("--").removeSuffix("--").substringAfterLast('-').ifBlank { parent }
    }

    private fun extractJsonField(regex: Regex, input: String): String {
        val raw = regex.find(input)?.groupValues?.getOrNull(1) ?: return ""
        return unescapeJsonString(raw)
    }

    private fun unescapeJsonString(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    '"', '\\', '/' -> { out.append(next); i += 2 }
                    'n' -> { out.append('\n'); i += 2 }
                    'r' -> { out.append('\r'); i += 2 }
                    't' -> { out.append('\t'); i += 2 }
                    'b' -> { out.append('\b'); i += 2 }
                    'f' -> { out.append('\u000C'); i += 2 }
                    'u' -> {
                        if (i + 5 < raw.length) {
                            val code = raw.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                out.append(code.toChar())
                                i += 6
                            } else {
                                out.append(ch); i++
                            }
                        } else {
                            out.append(ch); i++
                        }
                    }
                    else -> { out.append(next); i += 2 }
                }
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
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
