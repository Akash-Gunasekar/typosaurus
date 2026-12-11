package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.dictation.AppCategory
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue

private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))

private val onWindows = System.getProperty("os.name").lowercase().contains("windows")

class WindowsShellTest {
    /** Only on a real Windows machine (CI): the real PowerShell answers through the same protocol. */
    @Test fun realPowerShellAnswersThroughTheProtocol() = runBlocking {
        assumeTrue(onWindows)
        val shell = PowerShellSession(setup = "Write-Output 'ready'", timeoutMs = 60_000)
        assertEquals("hello", shell.run("Write-Output 'hello'"))
        shell.stop()
    }

    /** A bash script that behaves like the shell protocol: it answers a few commands and prints the end marker on MARK. */
    private val fakeShell = listOf(
        "bash", "-c",
        """
        while IFS= read -r line; do
          case "${'$'}line" in
            MARK) echo "<<TYPOSAURUS-END>>" ;;
            PING*) echo "pong:${'$'}{line#PING }" ;;
            NOISY) echo "PS C:\> "; echo ""; echo "the answer"; echo "" ;;
            HANG) sleep 30 ;;
            DIE) exit 0 ;;
          esac
        done
        """.trimIndent(),
    )

    private fun session(timeoutMs: Long = 20_000) =
        PowerShellSession(command = fakeShell, setup = "SETUP", wrap = { it }, markerCommand = { "MARK" }, timeoutMs = timeoutMs)

    @Test fun requestsAreAnsweredByTheSameShell() = runBlocking {
        assumeFalse(onWindows) // the fake shell is bash
        val shell = session()
        assertEquals("pong:one", shell.run("PING one"))
        assertEquals("pong:two", shell.run("PING two"))
        shell.stop()
    }

    @Test fun onlyTheLastNonBlankLineIsTheAnswerSoPromptsAndBlankLinesAreHarmless() = runBlocking {
        assumeFalse(onWindows) // the fake shell is bash
        val shell = session()
        assertEquals("the answer", shell.run("NOISY"))
        shell.stop()
    }

    @Test fun aDeadShellIsReplacedOnTheNextRequest() = runBlocking {
        assumeFalse(onWindows) // the fake shell is bash
        val shell = session()
        assertEquals("pong:a", shell.run("PING a"))
        assertNull(shell.run("DIE"))
        assertEquals("pong:again", shell.run("PING again"))
        shell.stop()
    }

    @Test fun aStuckShellTimesOutAndIsReplaced() = runBlocking {
        assumeFalse(onWindows) // the fake shell is bash
        val shell = session(timeoutMs = 400)
        assertNull(shell.run("HANG"))
        assertEquals("pong:ok", shell.run("PING ok"))
        shell.stop()
    }

    @Test fun aMissingShellProgramJustGivesNull() = runBlocking {
        val shell = PowerShellSession(command = listOf("definitely-not-a-program-typosaurus"))
        assertNull(shell.run("anything"))
    }

    @Test fun scriptsAreSentAsOneLineWhateverTheyContain() {
        val script = "line one\nline 'two' \"quoted\"\n\$x = 1"
        val wrapped = powerShellEncoded(script)
        assertFalse('\n' in wrapped)
        val encoded = wrapped.substringAfter("FromBase64String('").substringBefore("'")
        assertEquals(script, String(Base64.getDecoder().decode(encoded), Charsets.UTF_8))
    }

    @Test fun theSetupDefinesEverythingTheAppCalls() {
        for (name in listOf("TypoProtect", "TypoUnprotect", "TypoFront", "TypoField", "TypoB64")) {
            assertTrue("function $name" in WindowsScripts.setup, "$name is not defined")
        }
        assertTrue("DataProtectionScope]::CurrentUser" in WindowsScripts.setup) // keys are tied to the Windows account
        assertTrue("IsPassword" in WindowsScripts.setup) // password boxes are never read
    }
}

class DpapiKeyStoreTest {
    /** Stands in for DPAPI: "encrypting" reverses the bytes, which also undoes itself. */
    private class FakeDpapi : ShellRunner {
        var calls = 0
        var unavailable = false
        override suspend fun run(script: String): String? {
            if (unavailable) return null
            calls++
            val arg = script.substringAfter('\'').substringBeforeLast('\'')
            return when {
                script.startsWith("TypoProtect") || script.startsWith("TypoUnprotect") ->
                    Base64.getEncoder().encodeToString(Base64.getDecoder().decode(arg).reversedArray())
                else -> null
            }
        }
    }

    private fun dir(): File = Files.createTempDirectory("typosaurus-keys").toFile()

    @Test fun aSavedKeyComesBackAndIsNeverWrittenInPlainText() = runBlocking {
        val d = dir(); val shell = FakeDpapi()
        val store = DpapiKeyStore(shell, d)
        store.set("anthropic", "  sk-ant-secret-123  ")
        assertEquals("sk-ant-secret-123", store.get("anthropic"))
        val onDisk = d.listFiles().joinToString("\n") { it.readText() }
        assertFalse("sk-ant-secret-123" in onDisk, "the key must not be readable in the file")
        assertFalse("secret" in onDisk)
    }

    @Test fun decryptedKeysAreKeptInMemoryForTheLifeOfTheApp() = runBlocking {
        val d = dir(); val shell = FakeDpapi()
        DpapiKeyStore(shell, d).set("groq", "gsk_abc")
        val fresh = DpapiKeyStore(shell, d) // like restarting the app
        val before = shell.calls
        assertEquals("gsk_abc", fresh.get("groq"))
        assertEquals(before + 1, shell.calls) // decrypted once...
        assertEquals("gsk_abc", fresh.get("groq"))
        assertEquals(before + 1, shell.calls) // ...then served from memory
    }

    @Test fun keysAreKeptPerProviderAndCanBeRemoved() = runBlocking {
        val d = dir(); val store = DpapiKeyStore(FakeDpapi(), d)
        store.set("openai", "sk-1"); store.set("anthropic", "sk-2")
        assertEquals("sk-1", store.get("openai")); assertEquals("sk-2", store.get("anthropic"))
        store.delete("openai")
        assertNull(DpapiKeyStore(FakeDpapi(), d).get("openai"))
        assertEquals("sk-2", DpapiKeyStore(FakeDpapi(), d).get("anthropic"))
    }

    @Test fun savingABlankKeyRemovesIt() = runBlocking {
        val store = DpapiKeyStore(FakeDpapi(), dir())
        store.set("groq", "gsk_x")
        store.set("groq", "   ")
        assertNull(store.get("groq"))
    }

    @Test fun whenPowerShellIsMissingTheUserIsToldWhatToDoInstead() = runBlocking {
        val shell = FakeDpapi().also { it.unavailable = true }
        val e = assertFailsWith<KeyStoreException> { DpapiKeyStore(shell, dir()).set("anthropic", "sk-x") }
        assertTrue("ANTHROPIC_API_KEY" in e.message!!, e.message)
        Unit
    }

    @Test fun anUnreadableKeyFileIsJustNoKeys() = runBlocking {
        val d = dir(); File(d, "keys.dpapi.json").writeText("not json")
        assertNull(DpapiKeyStore(FakeDpapi(), d).get("openai"))
    }
}

class WindowsAppAndFieldTest {
    private fun shell(answer: String?) = ShellRunner { answer }

    @Test fun textBoxesAreReadThroughTheShell() = runBlocking {
        val text = "Hi Sam,\nI asked cloud — thanks!"
        assertEquals(FieldRead.Text(text), WindowsFieldReader(shell("T" + b64(text))).read())
        assertEquals(FieldRead.Text(""), WindowsFieldReader(shell("T")).read())
        assertEquals(FieldRead.Secure, WindowsFieldReader(shell("S")).read())
        assertEquals(FieldRead.Unsupported, WindowsFieldReader(shell("U")).read())
        assertEquals(FieldRead.Unsupported, WindowsFieldReader(shell(null)).read())
    }

    @Test fun theAppInFrontDecidesTheCategory() = runBlocking {
        fun windows(answer: String?) = AppDetector(shell(answer), mac = false, windows = true)
        assertEquals(AppCategory.Email, windows(b64("chrome\tInbox (2) - me@gmail.com - Gmail - Google Chrome")).category())
        assertEquals(AppCategory.Work, windows(b64("slack\tgeneral - Acme - Slack")).category())
        assertEquals(AppCategory.Chat, windows(b64("WhatsApp\t")).category())
        assertEquals(AppCategory.Other, windows(b64("notepad\tnotes.txt - Notepad")).category())
        assertEquals(AppCategory.Other, windows(null).category())
        assertEquals(AppCategory.Other, AppDetector(null, mac = false, windows = false).category())
    }
}

class WindowsAutostartTest {
    private fun dir(): File = Files.createTempDirectory("typosaurus-startup").toFile()
    private val exe = "C:\\Users\\me\\AppData\\Local\\Typosaurus Voice\\Typosaurus Voice.exe"

    @Test fun turningItOnWritesALauncherAndOffRemovesIt() {
        val d = dir()
        val a = WindowsAutostart(d, jarPath = "C:\\Users\\me\\Apps\\typosaurus-voice.jar", javaw = "C:\\Java\\bin\\javaw.exe", exePath = null)
        assertTrue(a.available)
        assertFalse(a.isEnabled())
        assertTrue(a.enable())
        assertTrue(a.isEnabled())
        val script = File(d, "Typosaurus Voice.vbs").readText()
        // doubled quotes are how VBScript writes a quote inside a string
        assertTrue("\"\"C:\\Java\\bin\\javaw.exe\"\" -jar \"\"C:\\Users\\me\\Apps\\typosaurus-voice.jar\"\"" in script, script)
        assertTrue(", 0, False" in script) // hidden window, don't wait
        a.disable()
        assertFalse(a.isEnabled())
    }

    @Test fun anInstalledCopyStartsItsOwnExeNotJavaw() {
        val d = dir()
        // An installed copy also has a jar inside it; the exe must win so no system Java is needed.
        val a = WindowsAutostart(d, jarPath = "C:\\Users\\me\\AppData\\Local\\Typosaurus Voice\\app\\desktop-49d0a2.jar", exePath = exe)
        assertTrue(a.enable())
        val script = File(d, "Typosaurus Voice.vbs").readText()
        assertEquals("CreateObject(\"WScript.Shell\").Run \"\"\"$exe\"\"\", 1, False\r\n", script)
        assertFalse("javaw" in script, script)
        assertFalse(".jar" in script, script)
    }

    @Test fun refreshRepointsAStaleLauncherAndLeavesItOffWhenOff() {
        val d = dir()
        val stale = File(d, "Typosaurus Voice.vbs")
        val a = WindowsAutostart(d, jarPath = null, exePath = exe)
        assertFalse(a.refresh()) // off stays off
        assertFalse(stale.exists())

        // What 1.0.0 wrote: javaw against a jar inside an install that has since been removed.
        stale.writeText("CreateObject(\"WScript.Shell\").Run \"\"\"javaw\"\" -jar \"\"C:\\Program Files\\Typosaurus Voice\\app\\desktop-49d0a2.jar\"\"\", 0, False\r\n")
        assertTrue(a.refresh())
        assertTrue(exe in stale.readText(), stale.readText())
        assertFalse(a.refresh()) // already current: nothing to do
    }

    @Test fun itIsUnavailableWhenNotRunningFromAJarOrTheInstalledApp() {
        val a = WindowsAutostart(dir(), jarPath = null, exePath = null)
        assertFalse(a.available)
        assertFalse(a.enable())
    }

    @Test fun findsTheInstalledLauncherButNotJavaItself() {
        val yes: (String) -> Boolean = { true }
        assertEquals(exe, WindowsAutostart.installedExePath(appPath = exe, processCommand = null, exists = yes))
        assertEquals(exe, WindowsAutostart.installedExePath(appPath = null, processCommand = exe, exists = yes))
        assertNull(WindowsAutostart.installedExePath(appPath = null, processCommand = "C:\\Java\\bin\\java.exe", exists = yes))
        assertNull(WindowsAutostart.installedExePath(appPath = null, processCommand = "C:\\Java\\bin\\javaw.exe", exists = yes))
        assertNull(WindowsAutostart.installedExePath(appPath = null, processCommand = "/usr/lib/jvm/bin/java", exists = yes))
        assertNull(WindowsAutostart.installedExePath(appPath = exe, processCommand = null, exists = { false }))
    }
}

class ChordRecorderTest {
    private fun record(vararg events: Pair<Boolean, Key>): ChordRecorder.Result? {
        val r = ChordRecorder()
        var result: ChordRecorder.Result? = null
        for ((down, key) in events) result = (if (down) r.keyDown(key) else r.keyUp(key)) ?: result
        return result
    }

    @Test fun theKeysHeldTogetherBecomeTheChordWhenAllAreReleased() {
        val result = record(true to Key.Ctrl, true to Key.Shift, false to Key.Ctrl, false to Key.Shift)
        assertEquals(ChordRecorder.Result.Done(setOf(Key.Ctrl, Key.Shift)), result)
    }

    @Test fun threeKeysAndAnyOrderWork() {
        val result = record(true to Key.Cmd, true to Key.Ctrl, true to Key.Alt, false to Key.Alt, false to Key.Cmd, false to Key.Ctrl)
        assertEquals(ChordRecorder.Result.Done(setOf(Key.Cmd, Key.Ctrl, Key.Alt)), result)
    }

    @Test fun itWaitsUntilEverythingIsReleased() {
        val r = ChordRecorder()
        assertNull(r.keyDown(Key.Ctrl)); assertNull(r.keyDown(Key.Alt))
        assertNull(r.keyUp(Key.Alt)) // Ctrl is still down
        assertNotNull(r.keyUp(Key.Ctrl))
    }

    @Test fun aSingleKeyIsRefused() {
        assertEquals(ChordRecorder.Result.TooFewKeys, record(true to Key.Ctrl, false to Key.Ctrl))
    }

    @Test fun escCancels() {
        assertEquals(ChordRecorder.Result.Cancelled, ChordRecorder().keyDown(Key.Esc))
    }

    @Test fun ordinaryKeysAreIgnored() {
        val result = record(true to Key.Ctrl, true to Key.Other, true to Key.Alt, false to Key.Other, false to Key.Alt, false to Key.Ctrl)
        assertEquals(ChordRecorder.Result.Done(setOf(Key.Ctrl, Key.Alt)), result)
    }
}

class ChordWarningTest {
    @Test fun windowsClashesAreExplained() {
        assertTrue("AltGr" in chordWarning(setOf(Key.Ctrl, Key.Alt), windows = true)!!)
        assertTrue("keyboard layouts" in chordWarning(setOf(Key.Ctrl, Key.Shift), windows = true)!!)
        assertTrue("keyboard layouts" in chordWarning(setOf(Key.Alt, Key.Shift), windows = true)!!)
        assertNull(chordWarning(setOf(Key.Ctrl, Key.Cmd), windows = true))
        assertNull(chordWarning(setOf(Key.Ctrl, Key.Alt), windows = false)) // fine on a Mac
    }

    @Test fun oneKeyIsNotEnough() {
        assertTrue("two keys" in chordWarning(setOf(Key.Ctrl), windows = false)!!)
    }

    @Test fun keyLabelsFitTheComputer() {
        assertEquals("Win", Key.Cmd.label(mac = false))
        assertEquals("⌘", Key.Cmd.label(mac = true))
        assertEquals("Ctrl", Key.Ctrl.label(mac = false))
        assertEquals("Ctrl+Win", HotkeyMode("x", "X", setOf(Key.Cmd, Key.Ctrl)).chordLabel(mac = false))
    }
}
