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
    fun notesCountLabelUsesRussianPlurals() {
        assertEquals("1 заметка", notesCountLabel(1))
        assertEquals("2 заметки", notesCountLabel(2))
        assertEquals("4 заметки", notesCountLabel(4))
        assertEquals("5 заметок", notesCountLabel(5))
        assertEquals("11 заметок", notesCountLabel(11))
        assertEquals("21 заметка", notesCountLabel(21))
        assertEquals("32 заметки", notesCountLabel(32))
        assertEquals("0 заметок", notesCountLabel(0))
    }

    @Test
    fun sectionForGroupsByWeekAndMonth() {
        val now = 1734307200000L // 2025-12-16T00:00:00Z-ish fixed point
        assertEquals(0, sectionFor(now - 86400000L, now))
        assertEquals(0, sectionFor(now - 6L * 86400000L, now))
        assertEquals(1, sectionFor(now - 10L * 86400000L, now))
        assertEquals(2, sectionFor(now - 60L * 86400000L, now))
    }

    @Test
    fun plainTextStripsTagsAndEntities() {
        assertEquals(
            "Hello bold & world",
            plainText("<p>Hello <b>bold</b> &amp; world</p>")
        )
        assertEquals("a < b", plainText("a &lt; b"))
        assertEquals("plain", plainText("plain"))
    }

    @Test
    fun wordCountLabelUsesRussianPlurals() {
        assertEquals("0 слов", wordCountLabel(""))
        assertEquals("1 слово", wordCountLabel("one"))
        assertEquals("2 слова", wordCountLabel("one two"))
        assertEquals("5 слов", wordCountLabel("a b c d e"))
        assertEquals("3 слова", wordCountLabel("<p>one <b>two</b> three</p>"))
    }

    @Test
    fun expandSelectionToWordAndLineStart() {
        assertEquals(Pair(6, 11), expandSelectionToWord("hello world", 7, 7))
        assertEquals(Pair(0, 5), expandSelectionToWord("hello world", 2, 2))
        assertEquals(Pair(2, 4), expandSelectionToWord("hello world", 2, 4))
        assertEquals(6, lineStart("hello\nworld", 8))
        assertEquals(0, lineStart("hello\nworld", 3))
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
