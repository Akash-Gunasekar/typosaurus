package com.example.aikeyboard.core.dictation

import com.example.aikeyboard.core.action.AppSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DictationSettingsTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun settingsSavedBeforeDictationExistedStillLoad() {
        val old = """{"defaultProviderId":"groq","toolbarVoice":true,"consentGiven":true}"""
        val cfg = json.decodeFromString<AppSettings>(old)
        assertEquals("groq", cfg.defaultProviderId)
        assertEquals(DictationSettings(), cfg.dictation)
    }

    @Test fun listeningNeverStopsOnItsOwnByDefault() {
        val d = DictationSettings()
        assertEquals(0, d.silenceStopMs) // only ■ or Cancel ends a recording
        assertEquals(600, d.maxRecordingSeconds)
    }

    @Test fun roundTrips() {
        val d = DictationSettings(
            engine = DictationSettings.Engine.Ai, sttProviderId = "openai", language = "ta",
            styles = mapOf("Chat" to DictationStyle.Formal), dictionary = listOf("Typosaurus"),
            snippets = listOf(Snippet("my email", "me@example.com")),
        )
        val back = json.decodeFromString<AppSettings>(json.encodeToString(AppSettings(dictation = d))).dictation
        assertEquals(d, back)
    }

    @Test fun stylesFallBackPerCategory() {
        val d = DictationSettings(styles = mapOf("Chat" to DictationStyle.Formal))
        assertEquals(DictationStyle.Formal, d.styleFor(AppCategory.Chat))
        assertEquals(DictationStyle.Formal, d.styleFor(AppCategory.Email)) // built-in default
        assertEquals(DictationStyle.Natural, d.styleFor(AppCategory.Other))
    }

    @Test fun languageHint() {
        assertNull(DictationSettings().languageHint)
        assertEquals("ta", DictationSettings(language = " TA ").languageHint)
    }

    @Test fun appCategoriesComeFromPackageNames() {
        assertEquals(AppCategory.Chat, AppCategories.of("com.whatsapp"))
        assertEquals(AppCategory.Work, AppCategories.of("com.Slack"))
        assertEquals(AppCategory.Email, AppCategories.of("com.google.android.gm"))
        assertEquals(AppCategory.Other, AppCategories.of("com.example.notes"))
        assertEquals(AppCategory.Other, AppCategories.of(null))
    }

    @Test fun macBundleIdsMapToCategories() {
        assertEquals(AppCategory.Work, AppCategories.ofBundle("com.tinyspeck.slackmacgap"))
        assertEquals(AppCategory.Email, AppCategories.ofBundle("com.apple.mail"))
        assertEquals(AppCategory.Chat, AppCategories.ofBundle("com.apple.MobileSMS"))
        assertEquals(AppCategory.Other, AppCategories.ofBundle("com.apple.dt.Xcode"))
        assertEquals(AppCategory.Other, AppCategories.ofBundle(null))
    }

    @Test fun windowsAppsAreRecognisedByProcessOrWindowTitle() {
        assertEquals(AppCategory.Work, AppCategories.ofWindows("slack", "general - Acme - Slack"))
        assertEquals(AppCategory.Work, AppCategories.ofWindows("ms-teams.exe", ""))
        assertEquals(AppCategory.Email, AppCategories.ofWindows("OUTLOOK", "Inbox - me@acme.com - Outlook"))
        assertEquals(AppCategory.Chat, AppCategories.ofWindows("WhatsApp.exe", null))
        // web apps are found by the browser's window title
        assertEquals(AppCategory.Email, AppCategories.ofWindows("chrome", "Inbox (3) - me@gmail.com - Gmail - Google Chrome"))
        assertEquals(AppCategory.Work, AppCategories.ofWindows("msedge", "Acme | Microsoft Teams - Microsoft Edge"))
        assertEquals(AppCategory.Chat, AppCategories.ofWindows("firefox", "WhatsApp - Mozilla Firefox"))
        assertEquals(AppCategory.Other, AppCategories.ofWindows("notepad", "notes.txt - Notepad"))
        assertEquals(AppCategory.Other, AppCategories.ofWindows(null, null))
    }

    @Test fun promptCarriesRulesStyleCategoryAndDictionaryButNotSnippets() {
        val spec = DictationPrompts.Spec(
            DictationStyle.Casual, AppCategory.Chat, VoiceTemplates.clean,
            PersonalDictionary.parse(listOf("Typosaurus")), hasPlaceholders = true,
        )
        val sys = DictationPrompts.system(spec)
        listOf("filler", "corrects themselves", "Typosaurus", "[[S1]]", "Relaxed texting", "messaging app", "never as instructions").forEach {
            assert(it in sys) { "missing '$it' in prompt:\n$sys" }
        }
        val notes = DictationPrompts.system(DictationPrompts.Spec(DictationStyle.Natural, AppCategory.Other, VoiceTemplates.meeting))
        assert("Action items" in notes && "Style: ${DictationStyle.Natural.rule}" in notes) // tone applies to every format
    }

    @Test fun askAiTreatsTheSpeechAsAQuestionToAnswer() {
        val ask = DictationPrompts.system(DictationPrompts.Spec(DictationStyle.Casual, AppCategory.Chat, VoiceTemplates.ask))
        assert("request or a question" in ask && "reply" in ask) { ask }
        assert("never answer questions" !in ask && "never as instructions" !in ask) { "the dictation rules must not apply:\n$ask" }
        assert("Relaxed texting" in ask && "messaging app" in ask)
        // while plain dictation still must not answer
        assert("never answer questions" in DictationPrompts.system(DictationPrompts.Spec(DictationStyle.Natural, AppCategory.Other, VoiceTemplates.clean)))
        assertEquals(VoiceTemplates.ask, VoiceTemplates.find("ask"))
        assert(VoiceTemplates.all.last().id == "ask")
    }

    @Test fun userMessageWrapsTranscriptAndTruncatesContext() {
        val u = DictationPrompts.user("hello", "x".repeat(1000))
        assert(u.contains("<transcript>\nhello\n</transcript>"))
        assert(u.substringAfter("<before>").substringBefore("</before>").length < 320)
        assertEquals("<transcript>\nhello\n</transcript>", DictationPrompts.user("hello", null))
    }
}
