package dev.pipocket.rpc

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class PiRpcException(message: String) : RuntimeException(message)

/**
 * Bidirectional JSONL RPC client for `pi --mode rpc`.
 *
 * Continuously drains stdout and stderr on background coroutines, correlates command
 * responses by `id`, and publishes session events and extension UI requests via flows.
 */
class PiRpcClient(
    private val stdout: InputStream,
    private val stderr: InputStream,
    private val stdin: OutputStream,
    private val onClose: () -> Unit = {},
) : Closeable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val reqCounter = AtomicLong(1L)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<RpcResponse>>()

    private val _events = MutableSharedFlow<RpcIncoming.Event>(extraBufferCapacity = 256)
    val events: SharedFlow<RpcIncoming.Event> = _events.asSharedFlow()

    private val _uiRequests = MutableSharedFlow<ExtensionUiRequest>(extraBufferCapacity = 32)
    val uiRequests: SharedFlow<ExtensionUiRequest> = _uiRequests.asSharedFlow()

    private val _stderrLines = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val stderrLines: SharedFlow<String> = _stderrLines.asSharedFlow()

    private val _closed = MutableSharedFlow<Throwable?>(extraBufferCapacity = 1)
    val closed: SharedFlow<Throwable?> = _closed.asSharedFlow()

    @Volatile
    private var isClosed = false

    private val stdoutJob: Job
    private val stderrJob: Job

    init {
        stdoutJob = scope.launch { readStdoutLoop() }
        stderrJob = scope.launch { readStderrLoop() }
    }

    private suspend fun readStdoutLoop() {
        val framer = JsonlFramer()
        val buf = ByteArray(8192)
        var closeReason: Throwable? = null
        try {
            while (!isClosed) {
                val read = stdout.read(buf)
                if (read < 0) break
                val lines = framer.feed(buf, read)
                for (line in lines) {
                    handleRecord(line)
                }
            }
        } catch (t: Throwable) {
            if (!isClosed) closeReason = t
        } finally {
            failAllPending(closeReason ?: PiRpcException("Pi RPC stdout closed"))
            _closed.tryEmit(closeReason)
        }
    }

    private suspend fun readStderrLoop() {
        val framer = JsonlFramer(maxRecordBytes = 256 * 1024)
        val buf = ByteArray(4096)
        try {
            while (!isClosed) {
                val read = stderr.read(buf)
                if (read < 0) break
                for (line in framer.feed(buf, read)) {
                    _stderrLines.tryEmit(line)
                }
            }
        } catch (_: Throwable) {
            // Stream closed during teardown.
        }
    }

    private fun handleRecord(rawLine: String) {
        val obj = runCatching { RpcJson.codec.parseToJsonElement(rawLine).jsonObject }
            .getOrElse {
                _stderrLines.tryEmit("Malformed JSONL record: ${rawLine.take(200)}")
                return
            }
        when (val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return) {
            "response" -> {
                val resp = RpcResponse(
                    id = obj["id"]?.jsonPrimitive?.contentOrNull,
                    command = obj["command"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    success = obj["success"]?.jsonPrimitive?.booleanOrNull == true,
                    data = obj["data"],
                    error = obj["error"]?.jsonPrimitive?.contentOrNull,
                )
                val reqId = resp.id
                if (reqId != null) {
                    pending.remove(reqId)?.complete(resp)
                } else if (!resp.success) {
                    _stderrLines.tryEmit("RPC error (${resp.command}): ${resp.error}")
                }
            }

            "extension_ui_request" -> {
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return
                val method = obj["method"]?.jsonPrimitive?.contentOrNull ?: "confirm"
                val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Pi 扩展请求"
                val message = obj["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val options = (obj["options"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                val req = ExtensionUiRequest(
                    id = id,
                    method = method,
                    title = title,
                    message = message,
                    options = options,
                    placeholder = obj["placeholder"]?.jsonPrimitive?.contentOrNull,
                    prefill = obj["prefill"]?.jsonPrimitive?.contentOrNull,
                    raw = obj,
                )
                _uiRequests.tryEmit(req)
            }

            else -> {
                _events.tryEmit(RpcIncoming.Event(type, obj))
            }
        }
    }

    suspend fun sendCommand(
        type: String,
        timeoutMs: Long = 30_000L,
        builder: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {},
    ): RpcResponse {
        if (isClosed) throw PiRpcException("RPC client is closed")
        val id = "req-${reqCounter.getAndIncrement()}"
        val payload = buildJsonObject {
            put("id", id)
            put("type", type)
            builder()
        }
        val deferred = CompletableDeferred<RpcResponse>()
        pending[id] = deferred
        try {
            writeJson(payload)
            return withTimeout(timeoutMs) { deferred.await() }
        } catch (t: Throwable) {
            pending.remove(id)
            throw t
        }
    }

    suspend fun sendRaw(obj: JsonObject) {
        if (isClosed) return
        writeJson(obj)
    }

    private suspend fun writeJson(obj: JsonObject) {
        val bytes = (obj.toString() + "\n").toByteArray(StandardCharsets.UTF_8)
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            writeMutex.withLock {
                stdin.write(bytes)
                stdin.flush()
            }
        }
    }

    suspend fun prompt(message: String, streamingBehavior: String? = null): String {
        val resp = sendCommand("prompt") {
            put("message", message)
            if (streamingBehavior != null) put("streamingBehavior", streamingBehavior)
        }
        if (!resp.success) throw PiRpcException(resp.error ?: "prompt failed")
        return (resp.data as? JsonObject)?.get("disposition")?.jsonPrimitive?.contentOrNull ?: "started"
    }

    suspend fun steer(message: String) {
        val resp = sendCommand("steer") { put("message", message) }
        if (!resp.success) throw PiRpcException(resp.error ?: "steer failed")
    }

    suspend fun followUp(message: String) {
        val resp = sendCommand("follow_up") { put("message", message) }
        if (!resp.success) throw PiRpcException(resp.error ?: "follow_up failed")
    }

    suspend fun abort() {
        runCatching { sendCommand("clear_queue", timeoutMs = 10_000L) }
        val resp = sendCommand("abort", timeoutMs = 20_000L)
        if (!resp.success) throw PiRpcException(resp.error ?: "abort failed")
    }

    suspend fun newSession(): Boolean {
        val resp = sendCommand("new_session")
        if (!resp.success) throw PiRpcException(resp.error ?: "new_session failed")
        return (resp.data as? JsonObject)?.get("cancelled")?.jsonPrimitive?.booleanOrNull == true
    }

    suspend fun getState(): SessionState {
        val resp = sendCommand("get_state")
        if (!resp.success) throw PiRpcException(resp.error ?: "get_state failed")
        val obj = resp.data as? JsonObject ?: return SessionState()
        return runCatching { RpcJson.codec.decodeFromJsonElement<SessionState>(obj) }.getOrElse {
            SessionState(
                model = obj["model"]?.let { parseModelInfo(it) },
                thinkingLevel = obj["thinkingLevel"]?.jsonPrimitive?.contentOrNull ?: "off",
                isStreaming = obj["isStreaming"]?.jsonPrimitive?.booleanOrNull == true,
                isCompacting = obj["isCompacting"]?.jsonPrimitive?.booleanOrNull == true,
                sessionFile = obj["sessionFile"]?.jsonPrimitive?.contentOrNull,
                sessionId = obj["sessionId"]?.jsonPrimitive?.contentOrNull,
                sessionName = obj["sessionName"]?.jsonPrimitive?.contentOrNull,
                messageCount = obj["messageCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                pendingMessageCount = obj["pendingMessageCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
            )
        }
    }

    suspend fun getMessages(): JsonArray {
        val resp = sendCommand("get_messages")
        if (!resp.success) throw PiRpcException(resp.error ?: "get_messages failed")
        return (resp.data as? JsonObject)?.get("messages") as? JsonArray ?: JsonArray(emptyList())
    }

    suspend fun getAvailableModels(): List<ModelInfo> {
        val resp = sendCommand("get_available_models")
        if (!resp.success) throw PiRpcException(resp.error ?: "get_available_models failed")
        val arr = (resp.data as? JsonObject)?.get("models") as? JsonArray ?: return emptyList()
        return arr.mapNotNull { elem -> parseModelInfo(elem) }
    }

    suspend fun setModel(provider: String, modelId: String): ModelInfo? {
        val resp = sendCommand("set_model") {
            put("provider", provider)
            put("modelId", modelId)
        }
        if (!resp.success) throw PiRpcException(resp.error ?: "set_model failed")
        return resp.data?.let { parseModelInfo(it) }
    }

    suspend fun getAvailableThinkingLevels(): List<String> {
        val resp = sendCommand("get_available_thinking_levels")
        if (!resp.success) return listOf("off")
        val arr = (resp.data as? JsonObject)?.get("levels") as? JsonArray ?: return listOf("off")
        return arr.mapNotNull { it.jsonPrimitive.contentOrNull }
    }

    suspend fun setThinkingLevel(level: String) {
        val resp = sendCommand("set_thinking_level") { put("level", level) }
        if (!resp.success) throw PiRpcException(resp.error ?: "set_thinking_level failed")
    }

    suspend fun compact(customInstructions: String? = null) {
        val resp = sendCommand("compact", timeoutMs = 120_000L) {
            if (!customInstructions.isNullOrBlank()) put("customInstructions", customInstructions)
        }
        if (!resp.success) throw PiRpcException(resp.error ?: "compact failed")
    }

    suspend fun runBash(command: String, excludeFromContext: Boolean = true): String {
        val resp = sendCommand("bash", timeoutMs = 60_000L) {
            put("command", command)
            put("excludeFromContext", excludeFromContext)
        }
        if (!resp.success) throw PiRpcException(resp.error ?: "bash failed")
        return (resp.data as? JsonObject)?.get("output")?.jsonPrimitive?.contentOrNull.orEmpty()
    }

    suspend fun getSessionStats(): SessionStats? {
        val resp = sendCommand("get_session_stats")
        if (!resp.success) return null
        return resp.data?.let {
            runCatching { RpcJson.codec.decodeFromJsonElement<SessionStats>(it) }.getOrNull()
        }
    }

    private fun failAllPending(cause: Throwable) {
        val iterator = pending.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            entry.value.completeExceptionally(cause)
            iterator.remove()
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        runCatching { stdin.close() }
        runCatching { stdout.close() }
        runCatching { stderr.close() }
        stdoutJob.cancel()
        stderrJob.cancel()
        failAllPending(PiRpcException("RPC client closed"))
        onClose()
        scope.cancel()
    }
}

internal fun parseModelInfo(elem: kotlinx.serialization.json.JsonElement): ModelInfo? {
    val obj = elem as? JsonObject ?: return null
    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
    if (id.isEmpty()) return null
    fun numInt(key: String): Int {
        val raw = obj[key]?.jsonPrimitive?.contentOrNull ?: return 0
        return raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt() ?: 0
    }
    fun numDouble(parent: JsonObject?, key: String): Double {
        val raw = parent?.get(key)?.jsonPrimitive?.contentOrNull ?: return 0.0
        return raw.toDoubleOrNull() ?: 0.0
    }
    val costObj = obj["cost"] as? JsonObject
    val inputArr = (obj["input"] as? JsonArray)?.mapNotNull {
        runCatching { it.jsonPrimitive.contentOrNull }.getOrNull()
    }.orEmpty()
    return ModelInfo(
        id = id,
        name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        provider = obj["provider"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        api = obj["api"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        baseUrl = obj["baseUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        reasoning = runCatching { obj["reasoning"]?.jsonPrimitive?.booleanOrNull }.getOrNull() == true,
        input = inputArr,
        contextWindow = numInt("contextWindow"),
        maxTokens = numInt("maxTokens"),
        cost = ModelCost(
            input = numDouble(costObj, "input"),
            output = numDouble(costObj, "output"),
            cacheRead = numDouble(costObj, "cacheRead"),
            cacheWrite = numDouble(costObj, "cacheWrite"),
        ),
    )
}

