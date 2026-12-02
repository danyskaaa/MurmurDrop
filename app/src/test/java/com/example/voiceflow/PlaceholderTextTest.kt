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

    @Test fun realTextIsKept() {
        assertEquals("Привет", TextMerge.realText("Привет", "Сообщение", showingHint = false))
    }

    @Test fun emptyPlaceholderFieldGetsExactlyTheDictation() {
        val existing = TextMerge.realText("Сообщение", "Сообщение", showingHint = false)
        assertEquals("Hello there", TextMerge.merge(existing, -1, -1, "Hello there").text)
    }
}
