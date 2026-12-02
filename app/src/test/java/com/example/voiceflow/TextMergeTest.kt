package com.example.voiceflow

import com.example.voiceflow.domain.text.TextMerge
import org.junit.Assert.assertEquals
import org.junit.Test

class TextMergeTest {

    private fun merge(existing: String, start: Int, end: Int, insertion: String) =
        TextMerge.merge(existing, start, end, insertion)

    @Test fun `empty field`() {
        assertEquals(TextMerge.Result("Hello there.", 12), merge("", -1, -1, "Hello there."))
    }

    @Test fun `appends with a space when cursor unknown`() {
        assertEquals(TextMerge.Result("First. Second.", 14), merge("First.", -1, -1, "Second."))
    }

    @Test fun `no double space after existing whitespace`() {
        assertEquals("First. Second.", merge("First. ", 7, 7, "Second.").text)
    }

    @Test fun `inserts mid-text and spaces both sides, cursor after insertion`() {
        val r = merge("Hello world", 5, 5, "big")
        assertEquals("Hello big world", r.text)
        assertEquals(9, r.cursor)
    }

    @Test fun `replaces selection`() {
        assertEquals("Meet at 4 pm", merge("Meet at 3 pm", 8, 9, "4").text)
    }

    @Test fun `no space before punctuation-leading insertion or after when next char is punctuation`() {
        assertEquals("Wait, really?", merge("Wait", 4, 4, ", really?").text)
        assertEquals("Call Anna.", merge("Call .", 5, 5, "Anna").text)
    }

    @Test fun `bullet list goes on its own line`() {
        assertEquals("Todo:\n- milk\n- eggs", merge("Todo:", -1, -1, "- milk\n- eggs").text)
    }

    @Test fun `blank insertion is a no-op`() {
        assertEquals(TextMerge.Result("abc", 1), merge("abc", 1, 1, "   "))
    }
}
