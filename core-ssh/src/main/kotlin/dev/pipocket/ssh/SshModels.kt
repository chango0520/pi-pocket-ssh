package dev.pipocket.ssh

data class HostProfile(
    val id: String,
    val label: String,
    val host: String,
    val port: Int = 22,
    val username: String = "dev",
    val workspaceRoot: String = "~/code",
    val hasPassphrase: Boolean = false,
)

data class SshCredentials(
    val privateKeyPem: String,
    val passphrase: String? = null,
)

data class ExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
)

data class MemorySnapshot(
    val ramUsedMb: Int,
    val ramTotalMb: Int,
    val swapUsedMb: Int,
    val swapTotalMb: Int,
) {
    val ramFraction: Float
        get() = if (ramTotalMb > 0) (ramUsedMb.toFloat() / ramTotalMb).coerceIn(0f, 1f) else 0f
}

data class HostProbe(
    val whoami: String,
    val piVersion: String?,
    val hasTmux: Boolean,
    val memory: MemorySnapshot?,
    val diskSummary: String,
)

data class ProjectDir(
    val name: String,
    val fullPath: String,
    val isGitRepo: Boolean,
)

data class RemoteSessionFile(
    val path: String,
    val name: String,
    val modifiedEpochSec: Long,
    val projectHint: String = "",
    val cwd: String = "",
    val title: String = "",
)
