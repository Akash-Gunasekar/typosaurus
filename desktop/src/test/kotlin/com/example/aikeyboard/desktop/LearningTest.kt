package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.dictation.Correction
import com.example.aikeyboard.core.dictation.DictationPipeline
import com.example.aikeyboard.core.dictation.PersonalDictionary
import com.example.aikeyboard.core.provider.ResilientStreamer
import com.example.aikeyboard.core.action.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LearningTest {
    private class FakeField(@Volatile var now: FieldRead) : FieldReader {
        override suspend fun read(): FieldRead = now
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun tearDown() { scope.cancel() }

    private val learned = CopyOnWriteArrayList<Correction>()

    private fun watcher(field: FieldReader, watchMs: Long = 3_000) = CorrectionWatcher(
        scope, field, pollMs = 20, settleMs = 80, watchMs = watchMs, startDelayMs = 10,
    ) { learned += it }

    private fun waitUntil(what: String, check: () -> Boolean) = runBlocking {
        withTimeout(5_000) { while (!check()) delay(10) }
    }

    private val typed = "I asked cloud to draft the email."

    @Test fun aWordTheUserFixesIsLearned() = runBlocking {
        val field = FakeField(FieldRead.Text("Hi team,\n$typed\nThanks"))
        watcher(field).watch(typed)
        delay(120)
        field.now = FieldRead.Text("Hi team,\nI asked Claude to draft the email.\nThanks")
        waitUntil("learned") { learned.isNotEmpty() }
        assertEquals(listOf(Correction("cloud", "Claude")), learned.toList())
    }

    @Test fun nothingIsLearnedUntilTheEditingSettles() = runBlocking {
        val field = FakeField(FieldRead.Text(typed))
        watcher(field).watch(typed)
        delay(100)
        // the user is mid-edit: the word is gone, half-typed
        field.now = FieldRead.Text("I asked Cl to draft the email.")
        delay(40)
        assertTrue(learned.isEmpty())
        field.now = FieldRead.Text("I asked Claude to draft the email.")
        waitUntil("learned") { learned.isNotEmpty() }
        assertEquals("Claude", learned.single().written)
    }

    @Test fun aSecondFixLaterIsLearnedToo() = runBlocking {
        val field = FakeField(FieldRead.Text("see jon tomorow please"))
        watcher(field).watch("see jon tomorow please")
        delay(80)
        field.now = FieldRead.Text("see John tomorow please")
        waitUntil("first") { learned.size == 1 }
        field.now = FieldRead.Text("see John tomorrow please")
        waitUntil("second") { learned.size == 2 }
        assertEquals(listOf(Correction("jon", "John"), Correction("tomorow", "tomorrow")), learned.toList())
    }

    @Test fun editsThatAreNotMishearingsAreIgnored() = runBlocking {
        val field = FakeField(FieldRead.Text("that was a good result"))
        watcher(field, watchMs = 600).watch("that was a good result")
        delay(60)
        field.now = FieldRead.Text("that was an excellent result")
        delay(500)
        assertTrue(learned.isEmpty())
    }

    @Test fun passwordBoxesAndUnreadableAppsAreNeverWatched() = runBlocking {
        val secure = FakeField(FieldRead.Secure)
        watcher(secure, watchMs = 400).watch(typed)
        val unsupported = FakeField(FieldRead.Unsupported)
        watcher(unsupported, watchMs = 400).watch(typed)
        delay(500)
        assertTrue(learned.isEmpty())
    }

    @Test fun watchingStopsWhenTheUserMovesToAnotherDocument() = runBlocking {
        val field = FakeField(FieldRead.Text("Dear Sam, $typed Thanks"))
        watcher(field, watchMs = 600).watch(typed)
        delay(60)
        field.now = FieldRead.Text("a completely different document with Claude in it")
        delay(400)
        assertTrue(learned.isEmpty())
    }

    @Test fun textThatTheAppChangedOnPasteCannotBeTracked() = runBlocking {
        val field = FakeField(FieldRead.Text("the app turned it into something else"))
        watcher(field, watchMs = 300).watch(typed)
        delay(350)
        assertTrue(learned.isEmpty())
    }

    // ---- the popup and the dictionary ------------------------------------------------------------------------------

    private fun coordinator(): Triple<LearningCoordinator, ConfigStore, DictationSession> {
        val store = ConfigStore(Files.createTempDirectory("typosaurus-test").toFile())
        val session = DictationSession(
            scope, DictationPipeline({ _, _ -> error("unused") }, ResilientStreamer({ error("unused") }), { AppSettings() }),
            { store.config.value }, object : MicSource { override fun start(onFrame: (ShortArray, Int) -> Unit) = true; override fun stop() {} },
            object : TextOutput { override suspend fun paste(text: String) {}; override suspend fun copySelection(): String? = null },
            learnedVisibleMs = 300,
        )
        val cues = mutableListOf<Cue>()
        val c = LearningCoordinator(store, session, { cues += it }, learningMs = 30)
        coordinatorCues = cues
        return Triple(c, store, session)
    }

    private var coordinatorCues: List<Cue> = emptyList()

    @Test fun aCorrectionBecomesADictionaryEntryWithAPopupAndASparkle() = runBlocking {
        val (c, store, session) = coordinator()
        c.learned(Correction("cloud", "Claude"))
        assertEquals(listOf("cloud => Claude"), store.config.value.app.dictation.dictionary)
        assertEquals(Phase.Learned, session.ui.value.phase)
        assertEquals(Correction("cloud", "Claude"), session.ui.value.learned)
        assertEquals(listOf(Cue.Learned), coordinatorCues)
        // and it works on the next dictation
        val entries = PersonalDictionary.parse(store.config.value.app.dictation.dictionary)
        assertEquals("ask Claude", PersonalDictionary.applyReplacements("ask cloud", entries))
        // the popup goes away by itself
        waitUntil("popup gone") { session.ui.value.phase == Phase.Idle }
    }

    @Test fun undoRemovesTheEntryAndClosesThePopup() = runBlocking {
        val (c, store, session) = coordinator()
        c.learned(Correction("cloud", "Claude"))
        c.undo(Correction("cloud", "Claude"))
        assertEquals(emptyList(), store.config.value.app.dictation.dictionary)
        assertEquals(Phase.Idle, session.ui.value.phase)
    }

    @Test fun aKnownCorrectionIsNotAnnouncedAgain() = runBlocking {
        val (c, store, session) = coordinator()
        store.updateApp { it.copy(dictation = it.dictation.copy(dictionary = listOf("cloud => Claude"))) }
        c.learned(Correction("cloud", "Claude"))
        assertEquals(Phase.Idle, session.ui.value.phase)
        assertTrue(coordinatorCues.isEmpty())
    }

    @Test fun aCaseOnlyFixIsKeptAsASpelling() = runBlocking {
        val (c, store, session) = coordinator()
        c.learned(Correction("claude", "Claude"))
        assertEquals(listOf("Claude"), store.config.value.app.dictation.dictionary)
        assertEquals(Phase.Learned, session.ui.value.phase)
    }

    @Test fun theDictionaryIsSavedToDisk() = runBlocking {
        val dir = Files.createTempDirectory("typosaurus-test").toFile()
        val store = ConfigStore(dir)
        store.updateApp { it.copy(dictation = it.dictation.copy(dictionary = listOf("cloud => Claude"))) }
        assertEquals(listOf("cloud => Claude"), ConfigStore(dir).config.value.app.dictation.dictionary)
    }
}
