package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.dictation.AppCategories
import com.example.aikeyboard.core.dictation.AppCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Runs a short script in a shell and returns its one-line answer, or null when the shell is unavailable or failed. */
fun interface ShellRunner {
    suspend fun run(script: String): String?
}

/**
 * The PowerShell snippets Windows needs. Each answer is a single line (Base64 where text could contain anything), so
 * the framing in [PowerShellSession] stays simple. They use only what ships with Windows 10 and 11.
 */
object WindowsScripts {
    val setup = """
        ${'$'}ErrorActionPreference = 'Stop'
        [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
        Add-Type -AssemblyName System.Security
        Add-Type -AssemblyName UIAutomationClient
        Add-Type -AssemblyName UIAutomationTypes
        Add-Type -Namespace TypoW -Name Native -MemberDefinition '[DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow(); [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid); [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, System.Text.StringBuilder s, int n);'
        function TypoB64([string]${'$'}s) { [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes(${'$'}s)) }
        # keys: encrypted for the signed-in Windows user (DPAPI); the secret travels as Base64 over stdin, never on a command line
        function TypoProtect([string]${'$'}plainB64) {
            ${'$'}b = [Convert]::FromBase64String(${'$'}plainB64)
            [Convert]::ToBase64String([Security.Cryptography.ProtectedData]::Protect(${'$'}b, ${'$'}null, [Security.Cryptography.DataProtectionScope]::CurrentUser))
        }
        function TypoUnprotect([string]${'$'}blobB64) {
            ${'$'}b = [Convert]::FromBase64String(${'$'}blobB64)
            [Convert]::ToBase64String([Security.Cryptography.ProtectedData]::Unprotect(${'$'}b, ${'$'}null, [Security.Cryptography.DataProtectionScope]::CurrentUser))
        }
        # the app in front: "process<TAB>window title"
        function TypoFront {
            try {
                ${'$'}h = [TypoW.Native]::GetForegroundWindow()
                ${'$'}p = [uint32]0
                [void][TypoW.Native]::GetWindowThreadProcessId(${'$'}h, [ref]${'$'}p)
                ${'$'}sb = New-Object System.Text.StringBuilder 256
                [void][TypoW.Native]::GetWindowText(${'$'}h, ${'$'}sb, 256)
                ${'$'}n = (Get-Process -Id ${'$'}p -ErrorAction SilentlyContinue).ProcessName
                TypoB64 ("${'$'}n`t${'$'}(${'$'}sb.ToString())")
            } catch { TypoB64 "" }
        }
        # the focused text box: U = can't read, S = password box, T<Base64 text>
        function TypoField {
            try {
                ${'$'}el = [System.Windows.Automation.AutomationElement]::FocusedElement
                if (${'$'}el -eq ${'$'}null) { return 'U' }
                if (${'$'}el.Current.IsPassword) { return 'S' }
                ${'$'}pat = ${'$'}null
                if (${'$'}el.TryGetCurrentPattern([System.Windows.Automation.TextPattern]::Pattern, [ref]${'$'}pat)) { return 'T' + (TypoB64 ${'$'}pat.DocumentRange.GetText(-1)) }
                if (${'$'}el.TryGetCurrentPattern([System.Windows.Automation.ValuePattern]::Pattern, [ref]${'$'}pat)) { return 'T' + (TypoB64 ${'$'}pat.Current.Value) }
                return 'U'
            } catch { return 'U' }
        }
    """.trimIndent()
}

/** Wraps a script in a single line that PowerShell can run whatever quotes and newlines it holds. */
fun powerShellEncoded(script: String): String =
    "Invoke-Expression ([Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('" +
        Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_8)) + "')))"

/**
 * One PowerShell that stays open, so each request costs milliseconds instead of a second of start-up. Requests are
 * written to its stdin and the answer is the last line before an end marker. A stuck or dead shell is replaced on
 * the next request.
 */
class PowerShellSession(
    private val command: List<String> = listOf("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", "-"),
    private val setup: String = WindowsScripts.setup,
    private val wrap: (String) -> String = ::powerShellEncoded,
    private val markerCommand: (String) -> String = { "Write-Output '$it'" },
    private val timeoutMs: Long = 10_000,
) : ShellRunner {
    private val marker = "<<TYPOSAURUS-END>>"
    private val mutex = Mutex()
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    override suspend fun run(script: String): String? = mutex.withLock { withContext(Dispatchers.IO) { runLocked(script) } }

    private fun runLocked(script: String): String? {
        val (w, r) = ensureStarted() ?: return null
        return try {
            send(w, script)
            readAnswer(r)
        } catch (e: Exception) {
            stop()
            null
        }
    }

    private fun send(w: BufferedWriter, script: String) {
        w.write(wrap(script)); w.newLine()
        w.write(markerCommand(marker)); w.newLine()
        w.flush()
    }

    private fun ensureStarted(): Pair<BufferedWriter, BufferedReader>? {
        process?.takeIf { it.isAlive }?.let { return writer!! to reader!! }
        stop()
        val p = try {
            ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        } catch (e: Exception) {
            return null
        }
        process = p
        val w = p.outputStream.bufferedWriter(Charsets.UTF_8)
        val r = p.inputStream.bufferedReader(Charsets.UTF_8)
        writer = w; reader = r
        return try {
            send(w, setup) // the first answer only says "ready": it keeps start-up output out of real requests
            if (readAnswer(r) == null) { stop(); null } else w to r
        } catch (e: Exception) {
            stop(); null
        }
    }

    /** The last non-blank line before the end marker ("" when the shell answered nothing); null on timeout or closed pipe. */
    private fun readAnswer(r: BufferedReader): String? {
        val read = CompletableFuture.supplyAsync {
            var last = ""
            while (true) {
                val line = r.readLine() ?: return@supplyAsync null
                if (line.trim() == marker) return@supplyAsync last
                if (line.isNotBlank()) last = line.trim()
            }
            @Suppress("UNREACHABLE_CODE") null
        }
        return try {
            read.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            stop(); null
        } catch (e: Exception) {
            stop(); null
        }
    }

    fun stop() {
        runCatching { process?.destroyForcibly() }
        process = null; writer = null; reader = null
    }
}

class KeyStoreException(message: String) : Exception(message)

private fun b64(text: String) = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
private fun unb64(text: String?): String? = text?.takeIf { it.isNotBlank() }?.let { runCatching { String(Base64.getDecoder().decode(it), Charsets.UTF_8) }.getOrNull() }

/**
 * API keys on Windows: encrypted with DPAPI for the signed-in user (only that Windows account can decrypt them), and
 * kept in a file in the app's folder. An environment variable such as ANTHROPIC_API_KEY always wins. Decrypted keys are
 * held in memory only for the life of the app.
 */
class DpapiKeyStore(private val shell: ShellRunner, private val dir: File = Platform.configDir()) : KeyStore {
    private val file = File(dir, "keys.dpapi.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, String>()

    private fun blobs(): Map<String, String> =
        runCatching { json.decodeFromString<Map<String, String>>(file.readText()) }.getOrDefault(emptyMap())

    private fun write(blobs: Map<String, String>) {
        dir.mkdirs()
        file.writeText(json.encodeToString(blobs))
    }

    override suspend fun get(providerId: String): String? {
        envKey(providerId)?.let { return it }
        cache[providerId]?.let { return it }
        val blob = withContext(Dispatchers.IO) { blobs()[providerId] } ?: return null
        val key = unb64(shell.run("TypoUnprotect '$blob'"))?.takeIf { it.isNotBlank() } ?: return null
        cache[providerId] = key
        return key
    }

    override suspend fun set(providerId: String, key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return delete(providerId)
        val blob = shell.run("TypoProtect '${b64(trimmed)}'")?.takeIf { it.isNotBlank() && it.all { c -> c.isLetterOrDigit() || c in "+/=" } }
            ?: throw KeyStoreException("Couldn't encrypt the key because PowerShell isn't available. Set the ${providerId.uppercase()}_API_KEY environment variable instead.")
        withContext(Dispatchers.IO) { write(blobs() + (providerId to blob)) }
        cache[providerId] = trimmed
    }

    override suspend fun delete(providerId: String) {
        cache.remove(providerId)
        withContext(Dispatchers.IO) { write(blobs() - providerId) }
    }
}

/** The text box in front, through Windows UI Automation. Password boxes are reported and never read. */
class WindowsFieldReader(private val shell: ShellRunner) : FieldReader {
    override suspend fun read(): FieldRead {
        val answer = shell.run("TypoField") ?: return FieldRead.Unsupported
        return when {
            answer == "S" -> FieldRead.Secure
            answer.startsWith("T") -> unb64(answer.drop(1))?.let { FieldRead.Text(it) } ?: FieldRead.Text("")
            else -> FieldRead.Unsupported
        }
    }
}

/** Which kind of app is in front, so the tone can follow it: macOS bundle id, or the Windows process and window title. */
class AppDetector(
    private val shell: ShellRunner? = null,
    private val mac: Boolean = Platform.isMac,
    private val windows: Boolean = Platform.isWindows,
) {
    suspend fun category(): AppCategory = when {
        mac -> AppCategories.ofBundle(FrontApp.bundleId())
        windows && shell != null -> {
            val text = unb64(shell.run("TypoFront")).orEmpty()
            val process = text.substringBefore('\t')
            val title = text.substringAfter('\t', "")
            AppCategories.ofWindows(process, title)
        }
        else -> AppCategory.Other
    }
}

/**
 * "Start when I sign in" on Windows: a tiny script in the Startup folder.
 *
 * Installed copies (from the .exe/.msi installer) start their own `Typosaurus Voice.exe`, which brings its own
 * Java runtime. Only the stand-alone jar falls back to `javaw -jar`, because the jar inside an installed copy has a
 * build-specific name and needs a system Java that most machines do not have.
 */
class WindowsAutostart(
    private val startupDir: File = File(System.getenv("APPDATA") ?: "${System.getProperty("user.home")}/AppData/Roaming", "Microsoft/Windows/Start Menu/Programs/Startup"),
    private val jarPath: String? = currentJarPath(),
    private val javaw: String = File(System.getProperty("java.home"), "bin/javaw.exe").takeIf { it.exists() }?.path ?: "javaw",
    private val exePath: String? = installedExePath(),
) {
    private val file get() = File(startupDir, "Typosaurus Voice.vbs")

    /** The installed app or a packaged jar can be started again; running from a build folder cannot. */
    val available: Boolean get() = exePath != null || jarPath != null

    fun isEnabled(): Boolean = file.exists()

    /** The script that would start this copy, or null when this copy cannot be started again. */
    internal fun script(): String? {
        // In VBScript a quote inside a string is written twice.
        val command = when {
            exePath != null -> "\"\"\"$exePath\"\"\", 1"            // a normal window: the app decides what to show
            jarPath != null -> "\"\"\"$javaw\"\" -jar \"\"$jarPath\"\"\", 0" // hidden: no console window for javaw
            else -> return null
        }
        return "CreateObject(\"WScript.Shell\").Run $command, False\r\n"
    }

    fun enable(): Boolean {
        val text = script() ?: return false
        return runCatching {
            startupDir.mkdirs()
            file.writeText(text)
        }.isSuccess
    }

    /**
     * Called at startup: if autostart is on but the script starts something else (an older copy, a moved jar,
     * a removed install), point it at this copy. Does nothing when autostart is off.
     */
    fun refresh(): Boolean {
        if (!isEnabled()) return false
        val text = script() ?: return false
        if (runCatching { file.readText() }.getOrNull() == text) return false
        return enable()
    }

    fun disable() { runCatching { file.delete() } }

    companion object {
        fun currentJarPath(): String? = runCatching {
            File(WindowsAutostart::class.java.protectionDomain.codeSource.location.toURI()).path
        }.getOrNull()?.takeIf { it.endsWith(".jar", ignoreCase = true) }

        /** The installer's launcher, e.g. `%LOCALAPPDATA%\Typosaurus Voice\Typosaurus Voice.exe`, or null when not installed. */
        fun installedExePath(
            appPath: String? = System.getProperty("jpackage.app-path"),
            processCommand: String? = runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull(),
            exists: (String) -> Boolean = { File(it).isFile },
        ): String? = listOfNotNull(appPath, processCommand).firstOrNull { path ->
            val name = File(path).name.lowercase()
            name.endsWith(".exe") && name != "java.exe" && name != "javaw.exe" && exists(path)
        }
    }
}
