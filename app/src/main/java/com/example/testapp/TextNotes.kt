package com.example.testapp

import java.util.Calendar

const val NOTES_PREFS_NAME = "aosp_notepad"
const val NOTES_PREFS_KEY = "notes_v1"

/**
 * One plain-text note. [scale] is the editor text zoom factor
 * (1.0 = 100%), remembered per note like in stock notes apps.
 */
data class TextNote(
    val id: String,
    val title: String,
    val body: String,
    val updatedAt: Long,
    val scale: Float
)

/** Newest first; title breaks ties deterministically. */
fun sortedNotes(notes: List<TextNote>): List<TextNote> =
    notes.sortedWith(
        compareByDescending<TextNote> { it.updatedAt }
            .thenBy { it.title.lowercase() }
            .thenBy { it.id }
    )

val SECTION_TITLES = listOf("За эту неделю", "В этом месяце", "Ранее")

/** Russian plural for the notes counter, e.g. "1 заметка", "5 заметок". */
fun notesCountLabel(count: Int): String {
    val mod10 = count % 10
    val mod100 = count % 100
    val word = when {
        mod10 == 1 && mod100 != 11 -> "заметка"
        mod10 in 2..4 && mod100 !in 12..14 -> "заметки"
        else -> "заметок"
    }
    return "$count $word"
}

/** 0 = this week, 1 = this month, 2 = earlier (list section index). */
fun sectionFor(updatedAt: Long, now: Long): Int {
    if (now - updatedAt < 7L * 24 * 60 * 60 * 1000) return 0
    val calNow = Calendar.getInstance().apply { timeInMillis = now }
    val calUpdated = Calendar.getInstance().apply { timeInMillis = updatedAt }
    val sameMonth = calNow.get(Calendar.YEAR) == calUpdated.get(Calendar.YEAR) &&
        calNow.get(Calendar.MONTH) == calUpdated.get(Calendar.MONTH)
    return if (sameMonth) 1 else 2
}

fun displayTitle(note: TextNote): String {
    val title = note.title.trim()
    if (title.isNotEmpty()) return title
    return note.body.lines().firstOrNull { it.isNotBlank() }?.trim() ?: "Untitled"
}

/**
 * Serialises notes into one plain string for SharedPreferences:
 * one record per line, fields separated by tabs, with backslash
 * escaping for tabs/newlines inside fields. Pure Kotlin.
 */
object TextNotesCodec {

    fun encode(notes: List<TextNote>): String =
        notes.joinToString("\n") { note ->
            listOf(
                note.id,
                note.title,
                note.body,
                note.updatedAt.toString(),
                note.scale.toString()
            ).joinToString("\t") { escape(it) }
        }

    fun decode(data: String?): List<TextNote> {
        if (data.isNullOrEmpty()) return emptyList()
        return data.lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size != 5) {
                null
            } else {
                TextNote(
                    id = unescape(p[0]),
                    title = unescape(p[1]),
                    body = unescape(p[2]),
                    updatedAt = p[3].toLongOrNull() ?: 0L,
                    scale = p[4].toFloatOrNull() ?: 1.0f
                )
            }
        }
    }

    private fun escape(value: String): String =
        value.replace("\\", "\\\\")
            .replace("\t", "\\t")
            .replace("\n", "\\n")
            .replace("\r", "\\r")

    private fun unescape(value: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    't' -> sb.append('\t')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    '\\' -> sb.append('\\')
                    else -> sb.append(value[i + 1])
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}
