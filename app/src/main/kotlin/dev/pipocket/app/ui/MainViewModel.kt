package dev.pipocket.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.pipocket.app.data.CustomProviderEntry
import dev.pipocket.app.data.HostRepository
import dev.pipocket.app.data.ModelsJsonStore
import dev.pipocket.app.service.SshForegroundService
import dev.pipocket.rpc.ChatEntry
import dev.pipocket.rpc.ExtensionUiRequest
import dev.pipocket.rpc.ModelInfo
import dev.pipocket.rpc.PiRpcClient
import dev.pipocket.rpc.RpcCommandBuilders
import dev.pipocket.rpc.SessionStats
import dev.pipocket.rpc.TranscriptReducer
import dev.pipocket.rpc.TranscriptState
import dev.pipocket.ssh.HostProbe
import dev.pipocket.ssh.HostProfile
import dev.pipocket.ssh.InteractiveShellHandle
import dev.pipocket.ssh.MemorySnapshot
import dev.pipocket.ssh.ProjectDir
import dev.pipocket.ssh.RemoteSessionFile
import dev.pipocket.ssh.ServerOps
import dev.pipocket.ssh.SshConnection
import dev.pipocket.ssh.SshCredentials
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.charset.StandardCharsets
import java.util.UUID

enum class AppScreen {
    HOST_SETUP,
    PROJECTS,
    CHAT,
    TERMINAL,
}

data class HostKeyPrompt(
    val host: String,
    val message: String,
    val decision: CompletableDeferred<Boolean>,
)

data class AppUiState(
    val screen: AppScreen = AppScreen.HOST_SETUP,
    val savedProfile: HostProfile? = null,
    val savedKeyPresent: Boolean = false,
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorBanner: String? = null,
    val infoBanner: String? = null,
    val probe: HostProbe? = null,
    val memory: MemorySnapshot? = null,
    val projects: List<ProjectDir> = emptyList(),
    val recentSessions: List<RemoteSessionFile> = emptyList(),
    val activeProject: ProjectDir? = null,
    val isStartingRpc: Boolean = false,
    val transcript: TranscriptState = TranscriptState(),
    val currentModel: ModelInfo? = null,
    val availableModels: List<ModelInfo> = emptyList(),
    val availableThinkingLevels: List<String> = listOf("off"),
    val thinkingLevel: String = "off",
    val sessionStats: SessionStats? = null,
    val pendingUiRequest: ExtensionUiRequest? = null,
    val pendingHostKeyPrompt: HostKeyPrompt? = null,
    val terminalOutput: String = "",
    val terminalConnected: Boolean = false,
    val stderrLog: List<String> = emptyList(),
    val showProviderSheet: Boolean = false,
    val isManagingProviders: Boolean = false,
    val customProviders: List<CustomProviderEntry> = emptyList(),
    val modelsJsonRaw: String? = null,
    val modelsDiagnostic: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = HostRepository(application)
    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private val reconnectMutex = Mutex()

    private var ssh: SshConnection? = null
    private var rpc: PiRpcClient? = null
    private var shell: InteractiveShellHandle? = null
    private var rpcCollectorJob: Job? = null
    private var shellReaderJob: Job? = null
    private var memPollJob: Job? = null
    private var savedCreds: SshCredentials? = null

    init {
        val loaded = repo.loadHost()
        if (loaded != null) {
            savedCreds = loaded.second
            _state.update {
                it.copy(
                    savedProfile = loaded.first,
                    savedKeyPresent = true,
                )
            }
        }
    }

    fun navigateTo(screen: AppScreen) {
        _state.update { it.copy(screen = screen, errorBanner = null) }
        if (screen == AppScreen.TERMINAL && !(_state.value.terminalConnected)) {
            openTerminal()
        }
    }

    fun clearBanners() {
        _state.update { it.copy(errorBanner = null, infoBanner = null) }
    }

    fun resolveHostKey(allow: Boolean) {
        _state.value.pendingHostKeyPrompt?.decision?.complete(allow)
        _state.update { it.copy(pendingHostKeyPrompt = null) }
    }

    fun saveAndConnect(
        label: String,
        host: String,
        portText: String,
        username: String,
        workspaceRoot: String,
        privateKeyPem: String,
        passphrase: String,
    ) {
        val port = portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: run {
            _state.update { it.copy(errorBanner = "端口号必须在 1~65535 之间") }
            return
        }
        val cleanHost = host.trim()
        val cleanUser = username.trim().ifBlank { "dev" }
        if (cleanHost.isBlank()) {
            _state.update { it.copy(errorBanner = "请输入服务器 IP 或域名") }
            return
        }
        val effectiveKey = privateKeyPem.trim().ifBlank { savedCreds?.privateKeyPem.orEmpty() }
        if (effectiveKey.isBlank()) {
            _state.update { it.copy(errorBanner = "请导入或粘贴 SSH 私钥") }
            return
        }
        val effectivePass = passphrase.ifEmpty { savedCreds?.passphrase }
        val profile = HostProfile(
            id = _state.value.savedProfile?.id ?: UUID.randomUUID().toString(),
            label = label.trim().ifBlank { "$cleanUser@$cleanHost" },
            host = cleanHost,
            port = port,
            username = cleanUser,
            workspaceRoot = workspaceRoot.trim().ifBlank { "~/code" },
            hasPassphrase = !effectivePass.isNullOrEmpty(),
        )
        val creds = SshCredentials(effectiveKey, effectivePass)
        runCatching { repo.saveHost(profile, creds) }.onFailure { err ->
            _state.update { it.copy(errorBanner = "保存密钥失败: ${err.message}") }
            return
        }
        savedCreds = creds
        _state.update { it.copy(savedProfile = profile, savedKeyPresent = true) }
        connect(profile, creds)
    }

    fun quickConnectSaved() {
        val profile = _state.value.savedProfile ?: return
        val creds = savedCreds ?: return
        connect(profile, creds)
    }

    private fun connect(profile: HostProfile, creds: SshCredentials) {
        viewModelScope.launch {
            _state.update {
                it.copy(isConnecting = true, errorBanner = null, infoBanner = null)
            }
            try {
                disconnectInternal()
                val connection = SshConnection(
                    knownHostsFile = repo.knownHostsFile,
                    onConfirmNewHost = { target, msg ->
                        val deferred = CompletableDeferred<Boolean>()
                        _state.update {
                            it.copy(pendingHostKeyPrompt = HostKeyPrompt(target, msg, deferred))
                        }
                        kotlinx.coroutines.runBlocking { deferred.await() }
                    },
                )
                connection.connect(profile, creds)
                ssh = connection
                SshForegroundService.start(getApplication(), "已连接 ${profile.username}@${profile.host}")

                val probe = ServerOps.probe(connection)
                val projects = ServerOps.listProjects(connection, profile.workspaceRoot)
                val sessions = ServerOps.listRecentSessions(connection)

                _state.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = true,
                        probe = probe,
                        memory = probe.memory,
                        projects = projects,
                        recentSessions = sessions,
                        screen = AppScreen.PROJECTS,
                        infoBanner = if (probe.piVersion == null) {
                            "警告：未在默认 PATH 中检测到 pi，请检查安装"
                        } else {
                            null
                        },
                    )
                }
                startMemoryPolling()
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = false,
                        errorBanner = "连接失败: ${t.message ?: t::class.simpleName}",
                    )
                }
            }
        }
    }

    private suspend fun ensureConnected(): SshConnection = reconnectMutex.withLock {
        val current = ssh
        if (current != null && current.isConnected) return current

        val profile = _state.value.savedProfile ?: error("SSH 未连接")
        val creds = savedCreds ?: error("SSH 未连接")
        val newConn = SshConnection(
            knownHostsFile = repo.knownHostsFile,
            onConfirmNewHost = { target, msg ->
                val deferred = CompletableDeferred<Boolean>()
                _state.update {
                    it.copy(pendingHostKeyPrompt = HostKeyPrompt(target, msg, deferred))
                }
                kotlinx.coroutines.runBlocking { deferred.await() }
            },
        )
        newConn.connect(profile, creds)
        ssh = newConn
        SshForegroundService.start(getApplication(), "已连接 ${profile.username}@${profile.host}")
        _state.update { it.copy(isConnected = true) }
        startMemoryPolling()
        newConn
    }

    fun refreshProjects() {
        val profile = _state.value.savedProfile ?: return
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true) }
            runCatching {
                val connection = ensureConnected()
                val projects = ServerOps.listProjects(connection, profile.workspaceRoot)
                val sessions = ServerOps.listRecentSessions(connection)
                val mem = ServerOps.fetchMemory(connection)
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        projects = projects,
                        recentSessions = sessions,
                        memory = mem ?: it.memory,
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        errorBanner = "刷新失败: ${err.message}",
                    )
                }
            }
        }
    }

    fun createProject(name: String) {
        val profile = _state.value.savedProfile ?: return
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true, errorBanner = null) }
            runCatching {
                val connection = ensureConnected()
                val res = ServerOps.createProject(connection, profile.workspaceRoot, name, initGit = true)
                if (res.exitCode != 0) {
                    error(res.stderr.ifBlank { res.stdout.ifBlank { "创建目录失败 (exit ${res.exitCode})" } })
                }
                val projects = ServerOps.listProjects(connection, profile.workspaceRoot)
                val sessions = runCatching { ServerOps.listRecentSessions(connection) }
                    .getOrDefault(_state.value.recentSessions)
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        projects = projects,
                        recentSessions = sessions,
                        infoBanner = "已创建项目: $name",
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        errorBanner = err.message ?: "创建项目失败",
                    )
                }
            }
        }
    }

    fun openProject(
        project: ProjectDir,
        continueLast: Boolean = false,
        resumeSessionPath: String? = null,
    ) {
        viewModelScope.launch {
            closeRpc()
            _state.update {
                it.copy(
                    activeProject = project,
                    screen = AppScreen.CHAT,
                    isStartingRpc = true,
                    transcript = TranscriptState(),
                    errorBanner = null,
                    stderrLog = emptyList(),
                )
            }
            try {
                val connection = ensureConnected()
                val client = connection.openPiRpc(
                    workingDir = project.fullPath,
                    resumeSessionPath = resumeSessionPath,
                    continueLast = continueLast,
                )
                rpc = client
                attachRpcCollectors(client)

                val st = client.getState()
                val models = runCatching { client.getAvailableModels() }.getOrDefault(emptyList())
                val levels = runCatching { client.getAvailableThinkingLevels() }.getOrDefault(listOf("off"))
                val history = if (st.messageCount > 0) {
                    runCatching { TranscriptReducer.fromHistoryMessages(client.getMessages()) }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val stats = runCatching { client.getSessionStats() }.getOrNull()

                _state.update {
                    it.copy(
                        isStartingRpc = false,
                        currentModel = st.model,
                        availableModels = models,
                        availableThinkingLevels = levels,
                        thinkingLevel = st.thinkingLevel,
                        sessionStats = stats,
                        transcript = it.transcript.copy(
                            entries = history,
                            isAgentRunning = st.isStreaming,
                            sessionName = st.sessionName,
                            currentThinkingLevel = st.thinkingLevel,
                        ),
                    )
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        isStartingRpc = false,
                        errorBanner = "启动 pi --mode rpc 失败: ${t.message}",
                    )
                }
            }
        }
    }

    private fun attachRpcCollectors(client: PiRpcClient) {
        rpcCollectorJob?.cancel()
        rpcCollectorJob = viewModelScope.launch {
            launch {
                client.events.collect { ev ->
                    _state.update { current ->
                        val nextTranscript = TranscriptReducer.reduce(current.transcript, ev.type, ev.payload)
                        val nextThinking = nextTranscript.currentThinkingLevel ?: current.thinkingLevel
                        current.copy(transcript = nextTranscript, thinkingLevel = nextThinking)
                    }
                    if (ev.type == "agent_settled") {
                        refreshStatsAndMemory()
                    }
                }
            }
            launch {
                client.uiRequests.collect { req ->
                    _state.update { it.copy(pendingUiRequest = req) }
                }
            }
            launch {
                client.stderrLines.collect { line ->
                    _state.update {
                        it.copy(stderrLog = (it.stderrLog + line).takeLast(100))
                    }
                }
            }
            launch {
                client.closed.collect { reason ->
                    if (rpc === client) {
                        _state.update {
                            it.copy(
                                transcript = it.transcript.copy(isAgentRunning = false),
                                infoBanner = if (reason != null) "RPC 连接断开: ${reason.message}" else "RPC 会话已结束",
                            )
                        }
                    }
                }
            }
        }
    }

    fun sendPrompt(rawText: String, streamingBehavior: String? = null) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        if (text == "/provider" || text.startsWith("/provider ")) {
            openProviderManager()
            return
        }
        if (text == "/login" || text.startsWith("/login ")) {
            _state.update {
                it.copy(
                    transcript = it.transcript.copy(
                        entries = it.transcript.entries + ChatEntry.SystemNotice(
                            id = "notice-${UUID.randomUUID()}",
                            text = "RPC 模式无法直接弹出交互式 /login。你可以点击上方「中转站」直接配置 API Key / Base URL，或打开终端运行交互式 pi 执行 /login 或 /provider。",
                            isError = false,
                        ),
                    ),
                )
            }
            return
        }
        val client = rpc ?: run {
            _state.update { it.copy(errorBanner = "Pi RPC 尚未连接") }
            return
        }
        viewModelScope.launch {
            val isRunning = _state.value.transcript.isAgentRunning
            try {
                if (isRunning) {
                    val behavior = streamingBehavior ?: "steer"
                    _state.update {
                        it.copy(
                            transcript = it.transcript.copy(
                                entries = it.transcript.entries + ChatEntry.UserMessage(
                                    id = "local-${UUID.randomUUID()}",
                                    text = text,
                                    isSteer = behavior == "steer",
                                ),
                            ),
                        )
                    }
                    if (behavior == "steer") client.steer(text) else client.followUp(text)
                } else {
                    _state.update {
                        it.copy(
                            transcript = it.transcript.copy(
                                entries = it.transcript.entries + ChatEntry.UserMessage(
                                    id = "local-${UUID.randomUUID()}",
                                    text = text,
                                ),
                            ),
                        )
                    }
                    client.prompt(text)
                }
            } catch (t: Throwable) {
                val errMsg = t.message ?: t::class.simpleName ?: "发送失败"
                _state.update {
                    it.copy(
                        transcript = it.transcript.copy(
                            entries = it.transcript.entries + ChatEntry.SystemNotice(
                                id = "err-${UUID.randomUUID()}",
                                text = errMsg,
                                isError = true,
                            ),
                        ),
                    )
                }
            }
        }
    }

    fun openProviderManager() {
        _state.update { it.copy(showProviderSheet = true) }
        refreshProviders()
    }

    fun dismissProviderManager() {
        _state.update { it.copy(showProviderSheet = false) }
    }

    fun refreshProviders() {
        viewModelScope.launch {
            _state.update { it.copy(isManagingProviders = true) }
            runCatching {
                val connection = ensureConnected()
                val raw = ServerOps.readModelsJson(connection)
                val parsed = ModelsJsonStore.parseProviders(raw)
                val diag = runCatching { ServerOps.diagnosePiModels(connection) }.getOrNull()
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        modelsJsonRaw = raw,
                        customProviders = parsed,
                        modelsDiagnostic = diag,
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        errorBanner = "读取模型配置失败: ${err.message}",
                    )
                }
            }
        }
    }

    fun saveProvider(entry: CustomProviderEntry) {
        viewModelScope.launch {
            _state.update { it.copy(isManagingProviders = true) }
            runCatching {
                val connection = ensureConnected()
                val currentRaw = ServerOps.readModelsJson(connection)
                val nextJson = ModelsJsonStore.upsertProvider(currentRaw, entry)
                val res = ServerOps.writeModelsJson(connection, nextJson)
                if (res.exitCode != 0) {
                    error(res.stderr.ifBlank { "写入 models.json 失败 (exit ${res.exitCode})" })
                }
                val parsed = ModelsJsonStore.parseProviders(nextJson)
                val diag = runCatching { ServerOps.diagnosePiModels(connection) }.getOrNull()
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        modelsJsonRaw = nextJson,
                        customProviders = parsed,
                        modelsDiagnostic = diag,
                        infoBanner = "已保存提供商: ${entry.id}",
                    )
                }
                val proj = _state.value.activeProject
                if (proj != null && _state.value.screen == AppScreen.CHAT) {
                    openProject(proj, continueLast = true)
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        errorBanner = "保存提供商失败: ${err.message}",
                    )
                }
            }
        }
    }

    fun deleteProvider(providerId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isManagingProviders = true) }
            runCatching {
                val connection = ensureConnected()
                val currentRaw = ServerOps.readModelsJson(connection)
                val nextJson = ModelsJsonStore.removeProvider(currentRaw, providerId)
                val res = ServerOps.writeModelsJson(connection, nextJson)
                if (res.exitCode != 0) {
                    error(res.stderr.ifBlank { "更新 models.json 失败 (exit ${res.exitCode})" })
                }
                val parsed = ModelsJsonStore.parseProviders(nextJson)
                val diag = runCatching { ServerOps.diagnosePiModels(connection) }.getOrNull()
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        modelsJsonRaw = nextJson,
                        customProviders = parsed,
                        modelsDiagnostic = diag,
                        infoBanner = "已删除提供商: $providerId",
                    )
                }
                val proj = _state.value.activeProject
                if (proj != null && _state.value.screen == AppScreen.CHAT) {
                    openProject(proj, continueLast = true)
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        errorBanner = "删除提供商失败: ${err.message}",
                    )
                }
            }
        }
    }

    fun openPiInTerminal() {
        _state.update { it.copy(showProviderSheet = false, screen = AppScreen.TERMINAL, errorBanner = null) }
        openTerminal(initialCommand = "export PATH=\"\$HOME/.pi/agent/bin:\$HOME/.local/bin:\$PATH\"; pi")
    }

    fun abortRun() {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching { client.abort() }
                .onFailure { err -> _state.update { it.copy(errorBanner = "停止失败: ${err.message}") } }
        }
    }

    fun newSession() {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching {
                val cancelled = client.newSession()
                if (!cancelled) {
                    _state.update {
                        it.copy(
                            transcript = TranscriptState(currentThinkingLevel = it.thinkingLevel),
                            sessionStats = null,
                            infoBanner = "已开启新会话",
                        )
                    }
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBanner = "新建会话失败: ${err.message}") }
            }
        }
    }

    fun switchModel(model: ModelInfo) {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching {
                val updated = client.setModel(model.provider, model.id) ?: model
                val levels = runCatching { client.getAvailableThinkingLevels() }.getOrDefault(listOf("off"))
                _state.update {
                    it.copy(
                        currentModel = updated,
                        availableThinkingLevels = levels,
                        infoBanner = "已切换模型: ${updated.displayName}",
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBanner = "切换模型失败: ${err.message}") }
            }
        }
    }

    fun reloadModels() {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching {
                val models = client.getAvailableModels()
                _state.update {
                    it.copy(availableModels = models, infoBanner = "已刷新 ${models.size} 个可用模型")
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBanner = "刷新模型失败: ${err.message}") }
            }
        }
    }

    fun setThinkingLevel(level: String) {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching {
                client.setThinkingLevel(level)
                _state.update { it.copy(thinkingLevel = level) }
            }.onFailure { err ->
                _state.update { it.copy(errorBanner = "设置思考等级失败: ${err.message}") }
            }
        }
    }

    fun compactContext() {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching { client.compact() }
                .onFailure { err -> _state.update { it.copy(errorBanner = "压缩失败: ${err.message}") } }
        }
    }

    fun runQuickCommand(command: String, label: String) {
        val project = _state.value.activeProject ?: return
        viewModelScope.launch {
            runCatching {
                val connection = ensureConnected()
                val res = ServerOps.runInProject(connection, project.fullPath, command)
                val out = buildString {
                    if (res.stdout.isNotBlank()) append(res.stdout.trim())
                    if (res.stderr.isNotBlank()) {
                        if (isNotEmpty()) append("\n")
                        append(res.stderr.trim())
                    }
                    if (isEmpty()) append("(无输出，exit=${res.exitCode})")
                }
                _state.update {
                    it.copy(
                        transcript = it.transcript.copy(
                            entries = it.transcript.entries + ChatEntry.ToolExecution(
                                id = "quick-${UUID.randomUUID()}",
                                toolCallId = "quick-${UUID.randomUUID()}",
                                toolName = label,
                                argsSummary = command,
                                output = out,
                                status = if (res.exitCode == 0) {
                                    dev.pipocket.rpc.ToolStatus.SUCCEEDED
                                } else {
                                    dev.pipocket.rpc.ToolStatus.FAILED
                                },
                            ),
                        ),
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBanner = "命令失败: ${err.message}") }
            }
        }
    }

    fun answerExtensionUiConfirm(confirmed: Boolean) {
        val req = _state.value.pendingUiRequest ?: return
        _state.update { it.copy(pendingUiRequest = null) }
        viewModelScope.launch {
            rpc?.sendRaw(RpcCommandBuilders.extensionUiConfirm(req.id, confirmed))
        }
    }

    fun answerExtensionUiValue(value: String) {
        val req = _state.value.pendingUiRequest ?: return
        _state.update { it.copy(pendingUiRequest = null) }
        viewModelScope.launch {
            rpc?.sendRaw(RpcCommandBuilders.extensionUiValue(req.id, value))
        }
    }

    fun cancelExtensionUi() {
        val req = _state.value.pendingUiRequest ?: return
        _state.update { it.copy(pendingUiRequest = null) }
        viewModelScope.launch {
            rpc?.sendRaw(RpcCommandBuilders.extensionUiCancel(req.id))
        }
    }

    fun openTerminal(initialCommand: String? = null) {
        viewModelScope.launch {
            closeShell()
            try {
                val connection = ensureConnected()
                val handle = connection.openInteractiveShell()
                shell = handle
                _state.update { it.copy(terminalConnected = true, terminalOutput = "") }
                shellReaderJob = viewModelScope.launch(Dispatchers.IO) {
                    val buf = ByteArray(4096)
                    val ansiRegex = Regex("\u001B\\[[0-?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007")
                    try {
                        while (isActive && handle.isConnected) {
                            val n = handle.stdout.read(buf)
                            if (n < 0) break
                            val text = String(buf, 0, n, StandardCharsets.UTF_8)
                                .replace(ansiRegex, "")
                                .replace("\r", "")
                            _state.update { cur ->
                                val merged = (cur.terminalOutput + text).takeLast(18_000)
                                cur.copy(terminalOutput = merged)
                            }
                        }
                    } finally {
                        _state.update { it.copy(terminalConnected = false) }
                    }
                }
                if (!initialCommand.isNullOrBlank()) {
                    sendTerminalLine(initialCommand)
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(terminalConnected = false, errorBanner = "终端启动失败: ${t.message}")
                }
            }
        }
    }

    fun sendTerminalLine(line: String) {
        sendTerminalRaw(line + "\n")
    }

    fun sendTerminalRaw(text: String) {
        val handle = shell ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                handle.stdin.write(text.toByteArray(StandardCharsets.UTF_8))
                handle.stdin.flush()
            }
        }
    }

    private fun refreshStatsAndMemory() {
        viewModelScope.launch {
            val stats = rpc?.let { runCatching { it.getSessionStats() }.getOrNull() }
            val mem = ssh?.let { runCatching { ServerOps.fetchMemory(it) }.getOrNull() }
            _state.update {
                it.copy(
                    sessionStats = stats ?: it.sessionStats,
                    memory = mem ?: it.memory,
                )
            }
        }
    }

    private fun startMemoryPolling() {
        memPollJob?.cancel()
        memPollJob = viewModelScope.launch {
            while (isActive && ssh?.isConnected == true) {
                delay(20_000L)
                val mem = runCatching { ssh?.let { ServerOps.fetchMemory(it) } }.getOrNull()
                if (mem != null) {
                    _state.update { it.copy(memory = mem) }
                }
            }
        }
    }

    fun disconnect() {
        disconnectInternal()
        _state.update {
            it.copy(
                isConnected = false,
                screen = AppScreen.HOST_SETUP,
                activeProject = null,
                terminalConnected = false,
                infoBanner = "已断开 SSH 连接",
            )
        }
    }

    private fun closeRpc() {
        rpcCollectorJob?.cancel()
        rpcCollectorJob = null
        val oldRpc = rpc
        rpc = null
        if (oldRpc != null) {
            Thread { runCatching { oldRpc.close() } }.apply { isDaemon = true; start() }
        }
    }

    private fun closeShell() {
        shellReaderJob?.cancel()
        shellReaderJob = null
        val oldShell = shell
        shell = null
        if (oldShell != null) {
            Thread { runCatching { oldShell.close() } }.apply { isDaemon = true; start() }
        }
    }

    private fun disconnectInternal() {
        memPollJob?.cancel()
        memPollJob = null
        closeRpc()
        closeShell()
        val oldSsh = ssh
        ssh = null
        if (oldSsh != null) {
            Thread { runCatching { oldSsh.close() } }.apply { isDaemon = true; start() }
        }
        SshForegroundService.stop(getApplication())
    }

    override fun onCleared() {
        disconnectInternal()
        super.onCleared()
    }
}
