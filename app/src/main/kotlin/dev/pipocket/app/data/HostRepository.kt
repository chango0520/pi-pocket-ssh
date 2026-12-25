package dev.pipocket.app.data

import android.content.Context
import dev.pipocket.ssh.HostProfile
import dev.pipocket.ssh.ProjectDir
import dev.pipocket.ssh.SshCredentials
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class StoredHost(
    val id: String,
    val label: String,
    val host: String,
    val port: Int = 22,
    val username: String = "dev",
    val workspaceRoot: String = "~/code",
    val hasPassphrase: Boolean = false,
)

class HostRepository(context: Context) {
    private val prefs = context.getSharedPreferences("pi_pocket_hosts", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    val knownHostsFile = File(context.filesDir, "known_hosts")

    fun loadHost(): Pair<HostProfile, SshCredentials>? {
        val raw = prefs.getString(KEY_PROFILE, null) ?: return null
        val encKey = prefs.getString(KEY_PRIVATE_KEY, null) ?: return null
        val encPass = prefs.getString(KEY_PASSPHRASE, null)
        return runCatching {
            val stored = json.decodeFromString<StoredHost>(raw)
            val profile = HostProfile(
                id = stored.id,
                label = stored.label,
                host = stored.host,
                port = stored.port,
                username = stored.username,
                workspaceRoot = stored.workspaceRoot,
                hasPassphrase = stored.hasPassphrase,
            )
            val keyPem = KeystoreCipher.decrypt(encKey)
            val passphrase = encPass?.let { KeystoreCipher.decrypt(it) }
            profile to SshCredentials(keyPem, passphrase)
        }.getOrNull()
    }

    fun saveHost(profile: HostProfile, credentials: SshCredentials) {
        val stored = StoredHost(
            id = profile.id,
            label = profile.label,
            host = profile.host,
            port = profile.port,
            username = profile.username,
            workspaceRoot = profile.workspaceRoot,
            hasPassphrase = !credentials.passphrase.isNullOrEmpty(),
        )
        val editor = prefs.edit()
            .putString(KEY_PROFILE, json.encodeToString(stored))
            .putString(KEY_PRIVATE_KEY, KeystoreCipher.encrypt(credentials.privateKeyPem))
        if (!credentials.passphrase.isNullOrEmpty()) {
            editor.putString(KEY_PASSPHRASE, KeystoreCipher.encrypt(credentials.passphrase!!))
        } else {
            editor.remove(KEY_PASSPHRASE)
        }
        editor.apply()
    }

    fun saveLastProject(project: ProjectDir) {
        prefs.edit()
            .putString(KEY_LAST_PROJECT_PATH, project.fullPath)
            .putString(KEY_LAST_PROJECT_NAME, project.name)
            .putBoolean(KEY_LAST_PROJECT_GIT, project.isGitRepo)
            .apply()
    }

    fun loadLastProject(): ProjectDir? {
        val path = prefs.getString(KEY_LAST_PROJECT_PATH, null)?.takeIf { it.isNotBlank() } ?: return null
        val name = prefs.getString(KEY_LAST_PROJECT_NAME, null)?.takeIf { it.isNotBlank() }
            ?: path.substringAfterLast('/')
        return ProjectDir(name = name, fullPath = path, isGitRepo = prefs.getBoolean(KEY_LAST_PROJECT_GIT, false))
    }

    fun clearLastProject() {
        prefs.edit()
            .remove(KEY_LAST_PROJECT_PATH)
            .remove(KEY_LAST_PROJECT_NAME)
            .remove(KEY_LAST_PROJECT_GIT)
            .apply()
    }

    fun clearHost() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_PROFILE = "host_profile_json"
        private const val KEY_PRIVATE_KEY = "ssh_private_key_enc"
        private const val KEY_PASSPHRASE = "ssh_passphrase_enc"
        private const val KEY_LAST_PROJECT_PATH = "last_project_path"
        private const val KEY_LAST_PROJECT_NAME = "last_project_name"
        private const val KEY_LAST_PROJECT_GIT = "last_project_git"
    }
}
