package com.example.aikeyboard.core.dictation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DictionaryAndSnippetsTest {
    private val entries = PersonalDictionary.parse(
        listOf("Typosaurus", "type a saurus, typo saurus => Typosaurus", "  ", "Kubernetes", "k eights -> Kubernetes", "bad =>"),
    )

    @Test fun parsesTermsAndReplacements() {
        assertEquals(listOf("Typosaurus", "Typosaurus", "Kubernetes", "Kubernetes"), entries.map { it.written })
        assertEquals(listOf("type a saurus", "typo saurus"), entries[1].heard)
    }

    @Test fun replacesMisheardPhrasesWholeWordOnly() {
        assertEquals("I love Typosaurus a lot", PersonalDictionary.applyReplacements("I love Type A Saurus a lot", entries))
        assertEquals("Typosaurus, Typosaurus", PersonalDictionary.applyReplacements("typo saurus, type  a  saurus", entries))
        // "k eights" inside another word is left alone
        assertEquals("bk eightsx", PersonalDictionary.applyReplacements("bk eightsx", entries))
        assertEquals("run Kubernetes now", PersonalDictionary.applyReplacements("run k eights now", entries))
    }

    @Test fun replacementTextIsNotInterpretedAsRegex() {
        val e = PersonalDictionary.parse(listOf("c plus plus => C++", "cost => \$1 \\0"))
        assertEquals("I use C++ daily", PersonalDictionary.applyReplacements("I use c plus plus daily", e))
        assertEquals("\$1 \\0", PersonalDictionary.applyReplacements("cost", e))
    }

    @Test fun vocabularyPromptListsUniqueTermsWithinBudget() {
        assertEquals("Vocabulary: Typosaurus, Kubernetes.", PersonalDictionary.transcriptionPrompt(entries))
        assertNull(PersonalDictionary.transcriptionPrompt(emptyList()))
        val many = PersonalDictionary.parse((1..200).map { "Term$it" })
        val p = PersonalDictionary.transcriptionPrompt(many, maxChars = 100)!!
        assertTrue(p.length <= 100 && p.endsWith("."), p)
    }

    // ---- snippets ------------------------------------------------------------------------------

    private val snippets = listOf(
        Snippet("my email", "me@example.com"),
        Snippet("my work email", "me@corp.example"),
        Snippet("calendar link", "https://cal.example/me"),
        Snippet("", "ignored"),
    )

    @Test fun wholeUtteranceSnippetDropsTheRecognisersFullStop() {
        val p = Snippets.protect("My email.", snippets)
        assertEquals("[[S1]]", p.text)
        assertEquals("me@example.com", Snippets.restore(p.text, p.slots))
    }

    @Test fun snippetsInsideASentenceAreProtectedAndRestored() {
        val p = Snippets.protect("Send it to my work email and calendar link please", snippets)
        assertFalse("work email" in p.text)
        assertEquals(2, p.slots.size)
        assertEquals(
            "Send it to me@corp.example and https://cal.example/me please",
            Snippets.restore(p.text, p.slots),
        )
    }

    @Test fun longestTriggerWins() {
        val p = Snippets.protect("write to my work email now", snippets)
        assertEquals("write to [[S1]] now", p.text)
        assertEquals("me@corp.example", p.slots[1])
    }

    @Test fun expansionsNeverReachThePromptText() {
        val p = Snippets.protect("use my calendar link", snippets)
        assertFalse("cal.example" in p.text)
    }

    @Test fun detectsWhenTheAiDroppedOrDuplicatedAPlaceholder() {
        val slots = mapOf(1 to "a", 2 to "b")
        assertTrue(Snippets.intact("x [[S1]] y [[ S2 ]]", slots))
        assertFalse(Snippets.intact("x [[S1]] y", slots))
        assertFalse(Snippets.intact("x [[S1]] [[S1]] [[S2]]", slots))
    }

    @Test fun noSnippetsMeansNoChange() {
        val p = Snippets.protect("hello there", emptyList())
        assertEquals("hello there", p.text)
        assertTrue(p.slots.isEmpty())
    }
}

class RecogniserChoiceTest {
    @Test fun prefersTheGuessWithTheUsersOwnTerms() {
        val guesses = listOf("I love type a saurus", "I love Typosaurus", "I love dinosaurs")
        assertEquals("I love Typosaurus", PersonalDictionary.pickBest(guesses, listOf("Typosaurus")))
    }

    @Test fun keepsTheFirstGuessWhenNothingMatchesOrThereIsNoDictionary() {
        val guesses = listOf("hello world", "hollow world")
        assertEquals("hello world", PersonalDictionary.pickBest(guesses, listOf("Typosaurus")))
        assertEquals("hello world", PersonalDictionary.pickBest(guesses, emptyList()))
        assertNull(PersonalDictionary.pickBest(emptyList(), listOf("x")))
        assertEquals("only", PersonalDictionary.pickBest(listOf("", "only"), listOf("x")))
    }
}
