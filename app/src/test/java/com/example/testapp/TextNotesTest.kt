package com.example.testapp

import org.junit.Assert.assertEquals
import org.junit.Test

class TextNotesTest {

    @Test
    fun codecRoundTripsMultilineBodyWithTabsAndBackslashes() {
        val notes = listOf(
            TextNote(
                id = "id-1",
                title = "Shopping\ttab",
                body = "milk\\eggs\nbread\tsalt\r\nbutter",
                updatedAt = 1700000000000L,
                scale = 1.5f
            ),
            TextNote(
                id = "id-2",
                title = "",
                body = "",
                updatedAt = 0L,
                scale = 1.0f
            )
        )
        assertEquals(notes, TextNotesCodec.decode(TextNotesCodec.encode(notes)))
        assertEquals(0, TextNotesCodec.decode(null).size)
        assertEquals(0, TextNotesCodec.decode("").size)
    }

    @Test
    fun sortedNewestFirst() {
        val a = TextNote("a", "Alpha", "", 100L, 1f)
        val b = TextNote("b", "Beta", "", 300L, 1f)
        val c = TextNote("c", "Gamma", "", 200L, 1f)
        assertEquals(listOf(b, c, a), sortedNotes(listOf(a, b, c)))
    }

    @Test
    fun displayTitleFallsBackToBodyFirstLineThenUntitled() {
        assertEquals(
            "Hello",
            displayTitle(TextNote("x", "", "Hello\nworld", 0L, 1f))
        )
        assertEquals(
            "Untitled",
            displayTitle(TextNote("x", "  ", "  \n  ", 0L, 1f))
        )
        assertEquals(
            "Real title",
            displayTitle(TextNote("x", "Real title", "body", 0L, 1f))
        )
    }
}
