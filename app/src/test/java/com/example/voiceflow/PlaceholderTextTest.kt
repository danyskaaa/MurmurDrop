package com.example.voiceflow

import com.example.voiceflow.domain.text.TextMerge
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceholderTextTest {
    @Test fun telegramHintReportedAsTextIsIgnored() {
        assertEquals("", TextMerge.realText("Сообщение", "Сообщение", showingHint = false))
    }

    @Test fun hintFlagIsHonoured() {
        assertEquals("", TextMerge.realText("Message", null, showingHint = true))
    }

    @Test fun placeholderOnlyInContentDescriptionIsIgnored() {
        assertEquals("", TextMerge.realText("Message", null, showingHint = false, description = "Message"))
    }

    @Test fun knownPlaceholdersAreIgnoredWithoutAnyHint() {
        for (p in listOf("Сообщение", "Message", "Написать...", "Введите текст…", "Type a message", "\u200BСообщение\u00A0"))
            assertEquals(p, "", TextMerge.realText(p, null, showingHint = false, selectionStart = 0))
    }

    @Test fun typedWordEqualToPlaceholderIsKeptWhenTheCursorIsInIt() {
        assertEquals("Message", TextMerge.realText("Message", null, showingHint = false, selectionStart = 7))
    }

    @Test fun sentenceStartingWithPlaceholderWordIsKept() {
        assertEquals("Сообщение для Анны", TextMerge.realText("Сообщение для Анны", null, showingHint = false))
        assertEquals("...", TextMerge.realText("...", null, showingHint = false))
    }

    @Test fun realTextIsKept() {
        assertEquals("Привет", TextMerge.realText("Привет", "Сообщение", showingHint = false))
    }

    @Test fun emptyPlaceholderFieldGetsExactlyTheDictation() {
        val existing = TextMerge.realText("Сообщение", "Сообщение", showingHint = false)
        assertEquals("Hello there", TextMerge.merge(existing, -1, -1, "Hello there").text)
    }
}
