package com.example.aikeyboard.core.dictation

import kotlin.test.Test
import kotlin.test.assertEquals

class SpokenTextTest {
    private fun c(s: String) = SpokenText.clean(s)

    @Test fun removesFillerWords() {
        assertEquals("So I was thinking we could go.", c("Um, so I was thinking we could go."))
        assertEquals("I was thinking we should go", c("i was um thinking we should go"))
        assertEquals("Well, yes.", c("Well, um, yes."))
        assertEquals("Uh-huh, I agree.", c("Uh-huh, I agree."))
    }

    @Test fun collapsesStuttersOfShortWordsOnly() {
        assertEquals("The meeting is at three.", c("the the meeting is is at three."))
        assertEquals("It was very very good.", c("It was very very good."))
        assertEquals("The", c("the the the"))
    }

    @Test fun spokenFormattingCommands() {
        assertEquals("Hello.\nHow are you?", c("Hello. New line. How are you?"))
        assertEquals("Dear Sam,\n\nThanks for the update.", c("Dear Sam, new paragraph Thanks for the update."))
        assertEquals("Are you coming?", c("Are you coming question mark."))
        assertEquals("Great news!", c("great news exclamation mark"))
    }

    @Test fun capitalisesSentencesButNotAbbreviations() {
        assertEquals("It works. Then we ship. Right?", c("it works. then we ship. right?"))
        assertEquals("Call me at 5 p.m. tomorrow.", c("call me at 5 p.m. tomorrow."))
        assertEquals("See example.com for more.", c("see example.com for more."))
        assertEquals("One\nTwo", c("one\ntwo"))
    }

    @Test fun leavesOtherLanguagesAndEmptyInputAlone() {
        assertEquals("", c("   "))
        assertEquals("Café ça va", c("café ça va"))
    }
}
