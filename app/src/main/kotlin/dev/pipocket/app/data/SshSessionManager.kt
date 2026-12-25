package dev.pipocket.app.data

import dev.pipocket.ssh.HostProfile
import dev.pipocket.ssh.SshConnection
import dev.pipocket.ssh.SshCredentials
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Owns the active SSH connection lifecycle and serialized reconnects.
 */
class SshSessionManager(
    private val knownHostsFile: File,
    private val onConfirmNewHost: (host: String, message: String) -> Boolean,
    private val onConnectionStateChanged: (connected: Boolean, label: String?) -> Unit,
) {
    private val mutex = Mutex()

    @Volatile
    private var connection: SshConnection? = null

    val isConnected: Boolean
        get() = connection?.isConnected == true

    suspend fun connect(profile: HostProfile, credentials: SshCredentials): SshConnection = mutex.withLock {
        closeLocked()
        val conn = SshConnection(
            knownHostsFile = knownHostsFile,
            onConfirmNewHost = onConfirmNewHost,
        )
        conn.connect(profile, credentials)
        connection = conn
        onConnectionStateChanged(true, "${profile.username}@${profile.host}")
        conn
    }

    suspend fun ensureConnected(profile: HostProfile?, credentials: SshCredentials?): SshConnection = mutex.withLock {
        val current = connection
        if (current != null && current.isConnected) return current
        if (profile == null || credentials == null) error("尚未配置服务器")
        val conn = SshConnection(
            knownHostsFile = knownHostsFile,
            onConfirmNewHost = onConfirmNewHost,
        )
        conn.connect(profile, credentials)
        connection = conn
        onConnectionStateChanged(true, "${profile.username}@${profile.host}")
        conn
    }

    fun close() {
        val old = connection
        connection = null
        if (old != null) {
            Thread { runCatching { old.close() } }.apply { isDaemon = true; start() }
        }
        onConnectionStateChanged(false, null)
    }

    private fun closeLocked() {
        val old = connection
        connection = null
        if (old != null) {
            Thread { runCatching { old.close() } }.apply { isDaemon = true; start() }
        }
    }
}
