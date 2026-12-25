package dev.pipocket.ssh

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import dev.pipocket.rpc.PiRpcClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Properties

/**
 * Manages a single SSH2 session via `com.github.mwiede:jsch` (supports OpenSSH & Ed25519 keys).
 */
class SshConnection(
    private val knownHostsFile: File,
    private val onConfirmNewHost: ((host: String, fingerprint: String) -> Boolean)? = null,
) : Closeable {

    @Volatile
    private var session: Session? = null

    val isConnected: Boolean
        get() = session?.isConnected == true

    suspend fun connect(profile: HostProfile, credentials: SshCredentials, timeoutMs: Int = 15_000) {
        withContext(Dispatchers.IO) {
            close()
            knownHostsFile.parentFile?.mkdirs()
            if (!knownHostsFile.exists()) {
                knownHostsFile.createNewFile()
            }

            val jsch = JSch()
            jsch.setKnownHosts(knownHostsFile.absolutePath)

            val keyBytes = credentials.privateKeyPem
                .replace("\r\n", "\n")
                .trim()
                .plus("\n")
                .toByteArray(StandardCharsets.UTF_8)
            val passBytes = credentials.passphrase
                ?.takeIf { it.isNotEmpty() }
                ?.toByteArray(StandardCharsets.UTF_8)
            jsch.addIdentity("pi-pocket-${profile.id}", keyBytes, null, passBytes)

            val newSession = jsch.getSession(profile.username.trim(), profile.host.trim(), profile.port)
            val config = Properties()
            config["StrictHostKeyChecking"] = "ask"
            config["PreferredAuthentications"] = "publickey"
            config["Compression"] = "no"
            newSession.setConfig(config)
            newSession.serverAliveInterval = 15_000
            newSession.serverAliveCountMax = 3
            newSession.userInfo = object : UserInfo {
                override fun getPassphrase(): String? = credentials.passphrase
                override fun getPassword(): String? = null
                override fun promptPassword(message: String?): Boolean = false
                override fun promptPassphrase(message: String?): Boolean = credentials.passphrase != null
                override fun promptYesNo(message: String?): Boolean {
                    val fp = message.orEmpty()
                    return onConfirmNewHost?.invoke("${profile.host}:${profile.port}", fp) ?: true
                }
                override fun showMessage(message: String?) {}
            }

            try {
                newSession.connect(timeoutMs)
            } catch (e: com.jcraft.jsch.JSchException) {
                val msg = e.message.orEmpty()
                if (msg.contains("Auth fail", ignoreCase = true)) {
                    val loadedAlgs = runCatching {
                        jsch.identityRepository.identities
                            .mapNotNull { (it as? com.jcraft.jsch.Identity)?.algName }
                            .joinToString(",")
                    }.getOrNull().orEmpty().ifBlank { "未知" }
                    throw com.jcraft.jsch.JSchException(
                        "$msg（已加载密钥: $loadedAlgs；请确认服务端 ~/.ssh/authorized_keys 包含对应公钥且权限为 700/600）",
                        e,
                    )
                }
                throw e
            }
            session = newSession
        }
    }

    private fun requireSession(): Session {
        val s = session
        if (s == null || !s.isConnected) {
            throw IllegalStateException("SSH 未连接")
        }
        return s
    }

    suspend fun exec(command: String, timeoutMs: Long = 20_000L): ExecResult =
        withContext(Dispatchers.IO) {
            val s = requireSession()
            val channel = s.openChannel("exec") as ChannelExec
            channel.setCommand(command)
            channel.inputStream = null
            val outStream = ByteArrayOutputStream()
            val errStream = ByteArrayOutputStream()
            val errInput = channel.errStream
            channel.connect(timeoutMs.toInt().coerceAtMost(30_000))

            val errThread = Thread {
                runCatching {
                    val buf = ByteArray(2048)
                    while (true) {
                        val n = errInput.read(buf)
                        if (n < 0) break
                        errStream.write(buf, 0, n)
                    }
                }
            }.apply { isDaemon = true; start() }

            val stdout = channel.inputStream
            val outThread = Thread {
                runCatching {
                    val buf = ByteArray(4096)
                    while (true) {
                        val n = stdout.read(buf)
                        if (n < 0) break
                        outStream.write(buf, 0, n)
                    }
                }
            }.apply { isDaemon = true; start() }

            val deadline = System.currentTimeMillis() + timeoutMs
            while (!channel.isClosed && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(1_000L).coerceAtMost(3_000L)
            outThread.join(remaining)
            errThread.join(1_000L)
            val exitCode = channel.exitStatus
            channel.disconnect()

            ExecResult(
                exitCode = exitCode,
                stdout = outStream.toString(StandardCharsets.UTF_8.name()),
                stderr = errStream.toString(StandardCharsets.UTF_8.name()),
            )
        }

    /**
     * Launches `pi --mode rpc` in [workingDir] over a dedicated SSH Exec channel.
     *
     * Prepends `~/.pi/agent/bin` and `~/.local/bin` to PATH because non-interactive SSH exec
     * does not source `~/.bashrc`.
     */
    suspend fun openPiRpc(
        workingDir: String,
        resumeSessionPath: String? = null,
        continueLast: Boolean = false,
        extraNodeMaxOldSpaceMb: Int = 384,
    ): PiRpcClient = withContext(Dispatchers.IO) {
        val s = requireSession()
        val channel = s.openChannel("exec") as ChannelExec
        val cmd = buildString {
            append("export PATH=\"\$HOME/.pi/agent/bin:\$HOME/.local/bin:\$PATH\"; ")
            append("export NODE_OPTIONS=\"--max-old-space-size=$extraNodeMaxOldSpaceMb\"; ")
            append("cd ${expandTildeForShell(workingDir)} && ")
            append("exec pi --mode rpc")
            when {
                !resumeSessionPath.isNullOrBlank() ->
                    append(" --session ${expandTildeForShell(resumeSessionPath)}")
                continueLast ->
                    append(" --continue")
            }
        }
        channel.setCommand(cmd)
        channel.setPty(false)

        val stdout: InputStream = channel.inputStream
        val stderr: InputStream = channel.errStream
        val stdin: OutputStream = channel.outputStream
        channel.connect(15_000)

        PiRpcClient(
            stdout = stdout,
            stderr = stderr,
            stdin = stdin,
            onClose = { runCatching { channel.disconnect() } },
        )
    }

    suspend fun openInteractiveShell(cols: Int = 80, rows: Int = 24): InteractiveShellHandle =
        withContext(Dispatchers.IO) {
            val s = requireSession()
            val channel = s.openChannel("shell") as ChannelShell
            channel.setPtyType("xterm-256color", cols, rows, 0, 0)
            val input = channel.inputStream
            val output = channel.outputStream
            channel.connect(15_000)
            InteractiveShellHandle(channel, input, output)
        }

    override fun close() {
        runCatching { session?.disconnect() }
        session = null
    }
}

class InteractiveShellHandle(
    private val channel: ChannelShell,
    val stdout: InputStream,
    val stdin: OutputStream,
) : Closeable {
    val isConnected: Boolean get() = channel.isConnected

    fun resize(cols: Int, rows: Int) {
        runCatching { channel.setPtySize(cols, rows, 0, 0) }
    }

    override fun close() {
        runCatching { channel.disconnect() }
    }
}

fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

fun expandTildeForShell(path: String): String {
    val trimmed = path.trim()
    return when {
        trimmed == "~" -> "\"\$HOME\""
        trimmed.startsWith("~/") -> "\"\$HOME\"/" + shellQuote(trimmed.removePrefix("~/"))
        else -> shellQuote(trimmed)
    }
}
