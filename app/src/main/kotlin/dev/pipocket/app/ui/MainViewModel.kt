package dev.pipocket.app.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.pipocket.app.data.CustomProviderEntry
import dev.pipocket.app.data.HostRepository
import dev.pipocket.app.data.ProviderRepository
import dev.pipocket.app.data.ProviderSnapshot
import dev.pipocket.app.data.SshSessionManager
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
import dev.pipocket.ssh.ProjectDir
import dev.pipocket.ssh.RemoteSessionFile
import dev.pipocket.ssh.ServerOps
import dev.pipocket.ssh.SshCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.UUID

enum class AppScreen {
    HOST_SETUP,
    CHAT,
}

data class HostKeyPrompt(
    val host: String,
    val message: String,
    val decision: CompletableDeferred<Boolean>,
)

data class AppUiState(
    val isBooting: Boolean = true,
    val screen: AppScreen = AppScreen.CHAT,
    val savedProfile: HostProfile? = null,
    val savedKeyPresent: Boolean = false,
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorBanner: String? = null,
    val infoBanner: String? = null,
    val probe: HostProbe? = null,
    val projects: List<ProjectDir> = emptyList(),
    val recentSessions: List<RemoteSessionFile> = emptyList(),
    val activeProject: ProjectDir? = null,
    val activeSessionFile: String? = null,
    val isStartingRpc: Boolean = false,
    val rpcConnected: Boolean = false,
    val transcript: TranscriptState = TranscriptState(),
    val currentModel: ModelInfo? = null,
    val availableModels: List<ModelInfo> = emptyList(),
    val availableThinkingLevels: List<String> = listOf("off"),
    val thinkingLevel: String = "off",
    val sessionStats: SessionStats? = null,
    val pendingUiRequest: ExtensionUiRequest? = null,
    val pendingHostKeyPrompt: HostKeyPrompt? = null,
    val showProviderSheet: Boolean = false,
    val isManagingProviders: Boolean = false,
    val customProviders: List<CustomProviderEntry> = emptyList(),
    val envStatus: Map<String, Boolean> = emptyMap(),
    val modelsDiagnostic: String? = null,
    val hasProviderWarning: Boolean = false,
    val isDiscoveringModels: Boolean = false,
    val discoveredModelIds: List<String>? = null,
    val discoverError: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = HostRepository(application)
    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private val sessionManager = SshSessionManager(
        knownHostsFile = repo.knownHostsFile,
        onConfirmNewHost = { target, msg ->
            val deferred = CompletableDeferred<Boolean>()
            _state.update { it.copy(pendingHostKeyPrompt = HostKeyPrompt(target, msg, deferred)) }
            runBlocking { deferred.await() }
        },
        onConnectionStateChanged = { connected, label ->
            if (connected && label != null) {
                SshForegroundService.start(getApplication(), "已连接 $label")
            } else {
                SshForegroundService.stop(getApplication())
            }
            _state.update { it.copy(isConnected = connected) }
        },
    )

    private var rpc: PiRpcClient? = null
    private var rpcCollectorJob: Job? = null
    private var openProjectJob: Job? = null
    private var openProjectSeq: Long = 0L
    private var savedCreds: SshCredentials? = null
    private var lastWorkspaceRefreshMs: Long = 0L

    init {
        // Decrypt Keystore credentials off the main thread so frame 1 renders immediately.
        viewModelScope.launch {
            val (loaded, lastProj) = withContext(Dispatchers.IO) {
                repo.loadHost() to repo.loadLastProject()
            }
            if (loaded != null) {
                savedCreds = loaded.second
                _state.update {
                    it.copy(
                        isBooting = false,
                        savedProfile = loaded.first,
                        savedKeyPresent = true,
                        activeProject = lastProj,
                        screen = AppScreen.CHAT,
                    )
                }
                connect(loaded.first, loaded.second, preferProject = lastProj)
            } else {
                _state.update {
                    it.copy(isBooting = false, screen = AppScreen.HOST_SETUP)
                }
            }
        }
    }

    fun openHostSettings() {
        _state.update { it.copy(screen = AppScreen.HOST_SETUP, errorBanner = null) }
    }

    fun backToChat() {
        if (_state.value.savedProfile != null && _state.value.savedKeyPresent) {
            _state.update { it.copy(screen = AppScreen.CHAT, errorBanner = null) }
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
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { repo.saveHost(profile, creds) }
            }.onFailure { err ->
                _state.update { it.copy(errorBanner = "保存密钥失败: ${err.message}") }
                return@launch
            }
            savedCreds = creds
            _state.update { it.copy(savedProfile = profile, savedKeyPresent = true, screen = AppScreen.CHAT) }
            connect(profile, creds, preferProject = _state.value.activeProject ?: repo.loadLastProject())
        }
    }

    fun quickConnectSaved() {
        val profile = _state.value.savedProfile ?: return
        val creds = savedCreds ?: return
        _state.update { it.copy(screen = AppScreen.CHAT) }
        connect(profile, creds, preferProject = _state.value.activeProject ?: repo.loadLastProject())
    }

    private fun connect(profile: HostProfile, creds: SshCredentials, preferProject: ProjectDir?) {
        viewModelScope.launch {
            _state.update {
                it.copy(isConnecting = true, errorBanner = null, infoBanner = null)
            }
            try {
                cancelOpenProject()
                closeRpc()
                val connection = sessionManager.connect(profile, creds)
                _state.update { it.copy(isConnecting = false, isConnected = true) }

                // Start RPC immediately for the cached project while loading workspace metadata in parallel.
                if (preferProject != null) {
                    openProject(preferProject, continueLast = true)
                }

                val summary = runCatching {
                    ServerOps.fetchWorkspaceSummary(connection, profile.workspaceRoot)
                }.getOrNull()

                if (summary != null) {
                    val (probe, projects) = summary
                    lastWorkspaceRefreshMs = SystemClock.elapsedRealtime()
                    val targetStillExists = preferProject != null && projects.any { it.fullPath == preferProject.fullPath }
                    _state.update {
                        it.copy(
                            probe = probe,
                            projects = projects,
                            infoBanner = if (probe.piVersion == null) "未在默认 PATH 中检测到 pi" else it.infoBanner,
                        )
                    }
                    if (!targetStillExists && projects.isNotEmpty()) {
                        openProject(projects.first(), continueLast = true)
                    } else if (!targetStillExists && preferProject != null) {
                        repo.clearLastProject()
                        cancelOpenProject()
                        closeRpc()
                        _state.update { it.copy(activeProject = null, activeSessionFile = null, rpcConnected = false) }
                    }
                }

                // Lazily fetch session history and provider health without delaying chat readiness.
                viewModelScope.launch {
                    runCatching { ServerOps.listRecentSessions(connection, limit = 40) }
                        .onSuccess { sessions -> _state.update { it.copy(recentSessions = sessions) } }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _state.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = false,
                        rpcConnected = false,
                        errorBanner = "连接失败: ${t.message ?: t::class.simpleName}",
                    )
                }
            }
        }
    }

    private suspend fun ensureConnected() =
        sessionManager.ensureConnected(_state.value.savedProfile, savedCreds)

    fun refreshWorkspaceIfStale() {
        val elapsed = SystemClock.elapsedRealtime() - lastWorkspaceRefreshMs
        if (elapsed < 15_000L && _state.value.projects.isNotEmpty()) return
        refreshWorkspace()
    }

    fun refreshWorkspace() {
        val profile = _state.value.savedProfile ?: return
        if (_state.value.isRefreshing) return
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true) }
            runCatching {
                val connection = ensureConnected()
                coroutineScope {
                    val summaryDef = async { ServerOps.fetchWorkspaceSummary(connection, profile.workspaceRoot) }
                    val sessionsDef = async {
                        runCatching { ServerOps.listRecentSessions(connection, limit = 40) }
                            .getOrDefault(_state.value.recentSessions)
                    }
                    val (probe, projects) = summaryDef.await()
                    val sessions = sessionsDef.await()
                    Triple(probe, projects, sessions)
                }
            }.onSuccess { (probe, projects, sessions) ->
                lastWorkspaceRefreshMs = SystemClock.elapsedRealtime()
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        probe = probe,
                        projects = projects,
                        recentSessions = sessions,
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
                val createdPath = res.stdout.trim().lines().lastOrNull().orEmpty()
                val projects = ServerOps.listProjects(connection, profile.workspaceRoot)
                val target = projects.firstOrNull { it.fullPath == createdPath || it.name == name.trim() }
                lastWorkspaceRefreshMs = SystemClock.elapsedRealtime()
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        projects = projects,
                        infoBanner = "已创建项目: ${name.trim()}",
                    )
                }
                if (target != null) {
                    openProject(target, continueLast = false)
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

    fun openRecentSession(project: ProjectDir, session: RemoteSessionFile) {
        openProject(project, continueLast = false, resumeSessionPath = session.path)
    }

    fun openOrphanSession(session: RemoteSessionFile) {
        val current = _state.value
        val fallback = ProjectDir(
            name = session.projectHint.ifBlank { "session" },
            fullPath = session.cwd.ifBlank { current.savedProfile?.workspaceRoot ?: "~/code" },
            isGitRepo = false,
        )
        openProject(fallback, continueLast = false, resumeSessionPath = session.path)
    }

    fun deleteSession(session: RemoteSessionFile) {
        viewModelScope.launch {
            runCatching {
                val connection = ensureConnected()
                val res = ServerOps.deleteSession(connection, session.path)
                if (res.exitCode != 0) {
                    error(res.stderr.ifBlank { "删除对话失败 (exit ${res.exitCode})" })
                }
                val wasActive = _state.value.activeSessionFile == session.path
                _state.update {
                    it.copy(
                        recentSessions = it.recentSessions.filterNot { s -> s.path == session.path },
                        infoBanner = "已删除对话",
                    )
                }
                if (wasActive) {
                    val proj = _state.value.activeProject
                    if (proj != null) {
                        openProject(proj, continueLast = false)
                    } else {
                        cancelOpenProject()
                        closeRpc()
                        _state.update {
                            it.copy(
                                activeSessionFile = null,
                                transcript = TranscriptState(currentThinkingLevel = it.thinkingLevel),
                            )
                        }
                    }
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBanner = "删除对话失败: ${err.message}") }
            }
        }
    }

    fun deleteProject(project: ProjectDir) {
        val profile = _state.value.savedProfile ?: return
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true, errorBanner = null) }
            runCatching {
                val connection = ensureConnected()
                val res = ServerOps.deleteProject(connection, profile.workspaceRoot, project.fullPath)
                if (res.exitCode != 0) {
                    error(res.stderr.ifBlank { "删除项目失败 (exit ${res.exitCode})" })
                }
                val wasActive = _state.value.activeProject?.fullPath == project.fullPath
                val projects = ServerOps.listProjects(connection, profile.workspaceRoot)
                lastWorkspaceRefreshMs = SystemClock.elapsedRealtime()
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        projects = projects,
                        infoBanner = "已删除项目: ${project.name}",
                    )
                }
                if (wasActive) {
                    val next = projects.firstOrNull()
                    if (next != null) {
                        openProject(next, continueLast = true)
                    } else {
                        repo.clearLastProject()
                        cancelOpenProject()
                        closeRpc()
                        _state.update {
                            it.copy(
                                activeProject = null,
                                activeSessionFile = null,
                                rpcConnected = false,
                                transcript = TranscriptState(),
                                sessionStats = null,
                            )
                        }
                    }
                }
                runCatching { ServerOps.listRecentSessions(connection, limit = 40) }.onSuccess { updated ->
                    _state.update { it.copy(recentSessions = updated) }
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        errorBanner = "删除项目失败: ${err.message}",
                    )
                }
            }
        }
    }

    private fun cancelOpenProject() {
        openProjectSeq++
        openProjectJob?.cancel()
        openProjectJob = null
    }

    fun openProject(
        project: ProjectDir,
        continueLast: Boolean = true,
        resumeSessionPath: String? = null,
    ) {
        repo.saveLastProject(project)
        val seq = ++openProjectSeq
        openProjectJob?.cancel()
        closeRpc()
        _state.update {
            it.copy(
                activeProject = project,
                activeSessionFile = resumeSessionPath,
                screen = AppScreen.CHAT,
                isStartingRpc = true,
                rpcConnected = false,
                transcript = TranscriptState(),
                sessionStats = null,
                errorBanner = null,
            )
        }
        openProjectJob = viewModelScope.launch {
            var openedClient: PiRpcClient? = null
            try {
                val connection = ensureConnected()
                val client = connection.openPiRpc(
                    workingDir = project.fullPath,
                    resumeSessionPath = resumeSessionPath,
                    continueLast = continueLast,
                )
                if (seq != openProjectSeq) {
                    client.close()
                    return@launch
                }
                openedClient = client
                rpc = client
                attachRpcCollectors(client)

                // Fetch state first, then fan out independent RPC queries concurrently.
                val st = client.getState()
                if (seq != openProjectSeq) return@launch

                val (models, levels, history, stats) = coroutineScope {
                    val modelsDef = async { runCatching { client.getAvailableModels() }.getOrDefault(emptyList()) }
                    val levelsDef = async { runCatching { client.getAvailableThinkingLevels() }.getOrDefault(listOf("off")) }
                    val historyDef = async {
                        if (st.messageCount > 0) {
                            runCatching { TranscriptReducer.fromHistoryMessages(client.getMessages()) }
                                .getOrDefault(emptyList())
                        } else {
                            emptyList()
                        }
                    }
                    val statsDef = async { runCatching { client.getSessionStats() }.getOrNull() }
                    Quad(modelsDef.await(), levelsDef.await(), historyDef.await(), statsDef.await())
                }
                if (seq != openProjectSeq) return@launch

                _state.update {
                    it.copy(
                        isStartingRpc = false,
                        rpcConnected = true,
                        activeSessionFile = st.sessionFile ?: resumeSessionPath,
                        currentModel = st.model,
                        availableModels = models,
                        availableThinkingLevels = levels,
                        thinkingLevel = st.thinkingLevel,
                        sessionStats = stats,
                        transcript = it.transcript.copy(
                            entries = history,
                            isAgentRunning = st.isStreaming,
                            isCompacting = st.isCompacting,
                            sessionName = st.sessionName,
                            currentThinkingLevel = st.thinkingLevel,
                        ),
                    )
                }
                if (models.isEmpty()) {
                    viewModelScope.launch {
                        runCatching { ProviderRepository.loadSnapshot(connection) }
                            .onSuccess { applyProviderSnapshot(it) }
                    }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // Ignore stale closes caused by switching projects/sessions while an older boot was in flight.
                if (seq != openProjectSeq || (openedClient != null && rpc !== openedClient)) return@launch
                _state.update {
                    it.copy(
                        isStartingRpc = false,
                        rpcConnected = false,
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
                        refreshStats()
                    }
                }
            }
            launch {
                client.uiRequests.collect { req ->
                    _state.update { it.copy(pendingUiRequest = req) }
                }
            }
            launch {
                client.closed.collect { reason ->
                    if (rpc === client) {
                        _state.update {
                            it.copy(
                                rpcConnected = false,
                                transcript = it.transcript.copy(isAgentRunning = false, isCompacting = false),
                                infoBanner = if (reason != null) "会话已断开: ${reason.message}" else "会话已结束",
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
        when {
            text == "/provider" || text.startsWith("/provider ") -> {
                openProviderManager()
                return
            }
            text == "/compact" -> {
                compactContext()
                return
            }
            text == "/new" -> {
                newSession()
                return
            }
            text == "/login" || text.startsWith("/login ") -> {
                _state.update {
                    it.copy(
                        transcript = it.transcript.copy(
                            entries = it.transcript.entries + ChatEntry.SystemNotice(
                                id = "notice-${UUID.randomUUID()}",
                                text = "RPC 模式不支持交互式 /login。请在左上角抽屉打开「中转站与模型」，直接填入明文 API Key。",
                            ),
                        ),
                    )
                }
                return
            }
        }
        val client = rpc ?: run {
            _state.update { it.copy(errorBanner = "Pi 会话尚未就绪") }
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
        _state.update {
            it.copy(
                showProviderSheet = true,
                discoverError = null,
                discoveredModelIds = null,
            )
        }
        refreshProviders()
    }

    fun dismissProviderManager() {
        _state.update {
            it.copy(
                showProviderSheet = false,
                discoverError = null,
                discoveredModelIds = null,
            )
        }
    }

    fun clearDiscovery() {
        _state.update { it.copy(discoveredModelIds = null, discoverError = null) }
    }

    fun refreshProviders() {
        viewModelScope.launch {
            _state.update { it.copy(isManagingProviders = true) }
            runCatching {
                val connection = ensureConnected()
                ProviderRepository.loadSnapshot(connection)
            }.onSuccess { snapshot ->
                applyProviderSnapshot(snapshot)
                _state.update { it.copy(isManagingProviders = false) }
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

    fun discoverModels(api: String, baseUrl: String, apiKey: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(isDiscoveringModels = true, discoverError = null, discoveredModelIds = null)
            }
            runCatching {
                val connection = ensureConnected()
                ProviderRepository.discoverModels(connection, api, baseUrl, apiKey)
            }.onSuccess { ids ->
                _state.update { it.copy(isDiscoveringModels = false, discoveredModelIds = ids) }
            }.onFailure { err ->
                _state.update {
                    it.copy(isDiscoveringModels = false, discoverError = err.message ?: "拉取失败")
                }
            }
        }
    }

    fun saveProvider(entry: CustomProviderEntry) {
        viewModelScope.launch {
            _state.update { it.copy(isManagingProviders = true) }
            runCatching {
                val connection = ensureConnected()
                ProviderRepository.saveProvider(connection, entry)
            }.onSuccess { snapshot ->
                applyProviderSnapshot(snapshot)
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        infoBanner = "已保存并重载: ${entry.id}",
                    )
                }
                reloadActiveProjectIfNeeded()
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        errorBanner = "保存中转站失败: ${err.message}",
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
                ProviderRepository.deleteProvider(connection, providerId)
            }.onSuccess { snapshot ->
                applyProviderSnapshot(snapshot)
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        infoBanner = "已删除: $providerId",
                    )
                }
                reloadActiveProjectIfNeeded()
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isManagingProviders = false,
                        errorBanner = "删除中转站失败: ${err.message}",
                    )
                }
            }
        }
    }

    private fun applyProviderSnapshot(snapshot: ProviderSnapshot) {
        _state.update {
            it.copy(
                customProviders = snapshot.providers,
                envStatus = snapshot.envStatus,
                modelsDiagnostic = snapshot.diagnostic,
                hasProviderWarning = snapshot.hasEnvWarning,
            )
        }
    }

    private fun reloadActiveProjectIfNeeded() {
        val current = _state.value
        val proj = current.activeProject ?: return
        if (current.screen == AppScreen.CHAT) {
            openProject(proj, continueLast = current.transcript.entries.isNotEmpty())
        }
    }

    fun abortRun() {
        val client = rpc ?: return
        viewModelScope.launch {
            runCatching { client.abort() }
                .onFailure { err -> _state.update { it.copy(errorBanner = "停止失败: ${err.message}") } }
        }
    }

    fun newSession() {
        val client = rpc ?: run {
            _state.value.activeProject?.let { openProject(it, continueLast = false) }
            return
        }
        viewModelScope.launch {
            runCatching {
                val cancelled = client.newSession()
                if (!cancelled) {
                    val newSessionFile = runCatching { client.getState().sessionFile }.getOrNull()
                    _state.update {
                        it.copy(
                            activeSessionFile = newSessionFile,
                            transcript = TranscriptState(currentThinkingLevel = it.thinkingLevel),
                            sessionStats = null,
                            infoBanner = "已开启新会话",
                        )
                    }
                    lastWorkspaceRefreshMs = 0L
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
                        infoBanner = "已切换: ${updated.displayName}",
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
                    it.copy(availableModels = models, infoBanner = "已刷新 ${models.size} 个模型")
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

    private fun refreshStats() {
        viewModelScope.launch {
            val stats = rpc?.let { runCatching { it.getSessionStats() }.getOrNull() }
            if (stats != null) {
                _state.update {
                    it.copy(
                        sessionStats = stats,
                        activeSessionFile = stats.sessionFile ?: it.activeSessionFile,
                    )
                }
            }
            lastWorkspaceRefreshMs = 0L
        }
    }

    fun disconnect() {
        cancelOpenProject()
        closeRpc()
        sessionManager.close()
        _state.update {
            it.copy(
                isConnected = false,
                rpcConnected = false,
                screen = AppScreen.HOST_SETUP,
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

    override fun onCleared() {
        cancelOpenProject()
        closeRpc()
        sessionManager.close()
        super.onCleared()
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
