package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.action.AppSettings
import com.example.aikeyboard.core.provider.ApiKeys
import com.example.aikeyboard.core.provider.ProviderCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit

/**
 * Everything the desktop app remembers. [app] is the same settings object the Android keyboard uses (providers,
 * models, dictionary, snippets, styles), so both share one format; the rest is desktop-only.
 */
@Serializable
data class DesktopConfig(
    val app: AppSettings = AppSettings(),
    val modes: List<HotkeyMode> = DefaultModes.forThisComputer(),
    /** Distance from the bottom of the screen to the overlay, in dp. */
    val overlayBottomMargin: Int = 72,
    /**
     * Light, dark, or follow the computer. Light is the default: the Typosaurus look from the Android keyboard in its
     * light version (cream background, slate-blue accent, charcoal text). This is the desktop's own setting; the
     * Android app keeps following the phone.
     */
    val mode: AppSettings.Theme = AppSettings.Theme.Light,
    /** Short sounds when listening starts and stops, when text is typed, and when a word is learned. */
    val sounds: Boolean = true,
    /** Watch the text box after typing; a word you fix is added to the dictionary. */
    val learnCorrections: Boolean = true,
    /**
     * Older setting: recognize speech with the built-in engine shipped in the installer. Still honoured when no model
     * has been picked in the speech page ([speechModel] null): on means the built-in engine.
     */
    val localSpeech: Boolean = true,
    /** The speech-to-text choice from [SpeechCatalog]; null until one is picked (then the built-in engine, a cloud key or Windows speech is used). */
    val speechModel: String? = null,
    /** The first-run setup has been finished or skipped. */
    val setupDone: Boolean = false,
)

object Platform {
    /** The operating system. TYPOSAURUS_FAKE_OS=windows (or mac) makes the app show that system's labels, for demos and screenshots. */
    val os: String = (System.getenv("TYPOSAURUS_FAKE_OS") ?: System.getProperty("os.name").orEmpty()).lowercase()
    val isMac = "mac" in os || "darwin" in os
    val isWindows = "win" in os

    /** The undo shortcut to show next to "Typed". */
    val undoShortcut: String get() = if (isMac) "⌘Z" else "Ctrl+Z"

    /** Where API keys are kept, in plain words, for the settings text. */
    val keyStorage: String get() = when {
        isMac -> "the macOS Keychain"
        isWindows -> "Windows, encrypted for your account (DPAPI)"
        else -> "a file only you can read"
    }

    fun configDir(): File {
        val home = System.getProperty("user.home")
        return when {
            isMac -> File(home, "Library/Application Support/Typosaurus")
            isWindows -> File(System.getenv("APPDATA") ?: "$home/AppData/Roaming", "Typosaurus")
            else -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "typosaurus")
        }
    }
}

/** Settings in one JSON file; an unreadable or older file simply falls back to defaults. */
class ConfigStore(private val dir: File = Platform.configDir()) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private val file = File(dir, "settings.json")
    private val _config = MutableStateFlow(load())
    val config: StateFlow<DesktopConfig> = _config

    private fun load(): DesktopConfig =
        runCatching { json.decodeFromString<DesktopConfig>(file.readText()) }.getOrDefault(DesktopConfig())

    fun update(change: (DesktopConfig) -> DesktopConfig) {
        val next = change(_config.value)
        _config.value = next
        runCatching {
            dir.mkdirs()
            file.writeText(json.encodeToString(next))
        }
    }

    fun updateApp(change: (AppSettings) -> AppSettings) = update { it.copy(app = change(it.app)) }
}

/** API keys: never in the settings file. */
interface KeyStore : ApiKeys {
    suspend fun set(providerId: String, key: String)
    suspend fun delete(providerId: String)
}

internal fun envKey(providerId: String): String? =
    System.getenv("${providerId.uppercase()}_API_KEY")?.takeIf { it.isNotBlank() }

/** macOS Keychain through the system `security` tool; an environment variable such as GROQ_API_KEY also works. */
class MacKeychain(private val service: String = "Typosaurus Voice") : KeyStore {
    private fun run(vararg args: String): Pair<Int, String> {
        val p = ProcessBuilder("/usr/bin/security", *args).redirectErrorStream(false).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        if (!p.waitFor(5, TimeUnit.SECONDS)) { p.destroyForcibly(); return -1 to "" }
        return p.exitValue() to out
    }

    override suspend fun get(providerId: String): String? = envKey(providerId) ?: withContext(Dispatchers.IO) {
        val (code, out) = runCatching { run("find-generic-password", "-s", service, "-a", providerId, "-w") }.getOrDefault(-1 to "")
        if (code == 0) out.takeIf { it.isNotBlank() } else null
    }

    override suspend fun set(providerId: String, key: String) {
        withContext(Dispatchers.IO) { run("add-generic-password", "-U", "-s", service, "-a", providerId, "-w", key.trim()) }
    }

    override suspend fun delete(providerId: String) {
        withContext(Dispatchers.IO) { run("delete-generic-password", "-s", service, "-a", providerId) }
    }
}

/** Other systems: a file only the current user can read. */
class FileKeyStore(private val dir: File = Platform.configDir()) : KeyStore {
    private val file = File(dir, "keys.json")
    private val json = Json { ignoreUnknownKeys = true }

    private fun read(): Map<String, String> =
        runCatching { json.decodeFromString<Map<String, String>>(file.readText()) }.getOrDefault(emptyMap())

    private fun write(keys: Map<String, String>) {
        dir.mkdirs()
        if (!file.exists()) {
            file.createNewFile()
            runCatching { Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------")) }
        }
        file.writeText(json.encodeToString(keys))
    }

    override suspend fun get(providerId: String): String? =
        envKey(providerId) ?: withContext(Dispatchers.IO) { read()[providerId]?.takeIf { it.isNotBlank() } }

    override suspend fun set(providerId: String, key: String) = withContext(Dispatchers.IO) { write(read() + (providerId to key.trim())) }

    override suspend fun delete(providerId: String) = withContext(Dispatchers.IO) { write(read() - providerId) }
}

fun defaultKeyStore(shell: ShellRunner? = null): KeyStore = when {
    Platform.isMac -> MacKeychain()
    Platform.isWindows && shell != null -> DpapiKeyStore(shell)
    else -> FileKeyStore()
}

/** Providers that currently have a key, for the settings screen. */
suspend fun KeyStore.configured(): Set<String> =
    ProviderCatalog.all.map { it.id }.filter { !get(it).isNullOrBlank() }.toSet()
