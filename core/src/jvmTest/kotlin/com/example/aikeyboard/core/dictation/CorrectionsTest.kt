package com.example.aikeyboard.core.dictation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CorrectionsTest {
    private fun learn(a: String, b: String) = Corrections.learn(a, b)

    @Test fun theExampleFromTheBrief() {
        // said "Claude", heard "cloud", the user changed it back
        assertEquals(
            listOf(Correction("cloud", "Claude")),
            learn("I asked cloud to draft the email.", "I asked Claude to draft the email."),
        )
    }

    @Test fun aSpokenNameSplitIntoSeveralWordsBecomesOne() {
        assertEquals(listOf(Correction("type a saurus", "Typosaurus")), learn("I love type a saurus a lot", "I love Typosaurus a lot"))
    }

    @Test fun severalFixesInOneEdit() {
        val got = learn("send it to jon at acme tomorow", "send it to John at ACME tomorrow")
        assertEquals(setOf(Correction("jon", "John"), Correction("acme", "ACME"), Correction("tomorow", "tomorrow")), got.toSet())
    }

    @Test fun punctuationOnlyChangesAreNotLearned() {
        assertTrue(learn("hello world how are you", "Hello world, how are you?").none { !it.caseOnly })
        assertEquals(emptyList(), learn("hello world.", "hello world!"))
    }

    @Test fun caseOnlyChangesAreRememberedAsSpellingsNotRules() {
        val c = learn("ask claude about it", "ask Claude about it").single()
        assertTrue(c.caseOnly)
        assertEquals("Claude", Corrections.line(c))
    }

    @Test fun rewordingIsNotAMishearing() {
        assertEquals(emptyList(), learn("that was a good result", "that was an excellent result"))
        assertEquals(emptyList(), learn("see you on monday", "see you next week sometime later"))
    }

    @Test fun deletingOrAddingWordsLearnsNothing() {
        assertEquals(emptyList(), learn("this is really very good", "this is really good"))
        assertEquals(emptyList(), learn("this is good", "this is really good"))
        assertEquals(emptyList(), learn("same text", "same text"))
    }

    @Test fun longRewritesAreIgnored() {
        assertEquals(emptyList(), learn("the quick brown fox jumps over it", "a slow red dog walks under it"))
    }

    @Test fun mergeAddsRulesAndSpellings() {
        val lines = listOf("Kubernetes")
        val out = Corrections.merge(lines, Correction("cloud", "Claude"))
        assertEquals(listOf("Kubernetes", "cloud => Claude"), out)
        // the parsed dictionary then fixes future transcripts
        assertEquals("ask Claude", PersonalDictionary.applyReplacements("ask cloud", PersonalDictionary.parse(out)))
        assertEquals(listOf("Claude"), Corrections.merge(emptyList(), Correction("claude", "Claude")))
    }

    @Test fun mergeIsIdempotentAndReplacesAnOlderRule() {
        val once = Corrections.merge(emptyList(), Correction("cloud", "Claude"))
        assertTrue(once === Corrections.merge(once, Correction("cloud", "Claude")) || once == Corrections.merge(once, Correction("cloud", "Claude")))
        assertEquals(listOf("Cloud => Claude 2"), Corrections.merge(once, Correction("Cloud", "Claude 2")))
    }

    @Test fun removeIsTheUndo() {
        val c = Correction("cloud", "Claude")
        assertEquals(listOf("Kubernetes"), Corrections.remove(Corrections.merge(listOf("Kubernetes"), c), c))
    }

    // ---- finding the text again ------------------------------------------------------------------------------------

    @Test fun theRegionIsFoundAgainAfterAnEditInsideIt() {
        val typed = "I asked cloud to draft the email."
        val field = "Hi team,\n$typed\nThanks"
        val region = assertNotNull(InsertedRegion.anchor(field, typed))
        assertEquals(typed, region.locate(field))
        assertEquals("I asked Claude to draft the email.", region.locate("Hi team,\nI asked Claude to draft the email.\nThanks"))
    }

    @Test fun textTypedAfterwardsAtTheEndJoinsTheRegionButIsAnAddition() {
        val typed = "ask cloud"
        val region = assertNotNull(InsertedRegion.anchor("Note: $typed", typed))
        val now = region.locate("Note: ask Claude and then more words")
        assertEquals("ask Claude and then more words", now)
        assertEquals(listOf(Correction("cloud", "Claude")), Corrections.learn(typed, now!!))
    }

    @Test fun theRegionIsLostWhenTheSurroundingsAreGone() {
        val typed = "hello there"
        val region = assertNotNull(InsertedRegion.anchor("Dear Sam, $typed, thanks", typed))
        assertNull(region.locate("a completely different document"))
    }

    @Test fun anchoringFailsWhenTheFieldDoesNotHoldTheText() {
        assertNull(InsertedRegion.anchor("nothing here", "hello there"))
        assertNull(InsertedRegion.anchor("x", ""))
    }

    @Test fun aSuffixThatMatchesFarAwayDoesNotSwallowTheDocument() {
        val typed = "short text"
        val field = "A $typed B"
        val region = assertNotNull(InsertedRegion.anchor(field, typed, context = 2))
        val farAway = "A ${"filler ".repeat(300)} B"
        assertNull(region.locate(farAway))
    }

    @Test fun caseOnlyFlagIsFalseForRealReplacements() {
        assertFalse(Correction("cloud", "Claude").caseOnly)
        assertFalse(Correction("same", "same").caseOnly)
    }
}
