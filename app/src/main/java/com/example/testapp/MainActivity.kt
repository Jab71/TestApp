package com.example.testapp

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Shared storage helpers (framework SharedPreferences + codec). */
internal fun loadTextNotes(prefs: SharedPreferences): List<TextNote> =
    sortedNotes(TextNotesCodec.decode(prefs.getString(NOTES_PREFS_KEY, null)))

internal fun saveTextNotes(prefs: SharedPreferences, notes: List<TextNote>) {
    prefs.edit()
        .putString(NOTES_PREFS_KEY, TextNotesCodec.encode(sortedNotes(notes)))
        .apply()
}

/**
 * Notepad list screen: pure framework activity and widgets.
 * Tap a note to edit it, press + to create a new one. Notes are
 * reloaded and re-sorted on every resume.
 */
class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var inflater: LayoutInflater
    private val notes = mutableListOf<TextNote>()

    private lateinit var notesList: ListView
    private lateinit var emptyText: TextView
    private lateinit var adapter: TextNotesAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(NOTES_PREFS_NAME, MODE_PRIVATE)
        inflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater
        reloadNotes()

        setContentView(R.layout.activity_main)
        applySystemBarInsets(findViewById(R.id.contentLayout))

        notesList = findViewById(R.id.notesList)
        emptyText = findViewById(R.id.emptyText)

        adapter = TextNotesAdapter()
        notesList.adapter = adapter
        notesList.setOnItemClickListener { _, _, position, _ ->
            openEditor(notes[position].id)
        }
        findViewById<Button>(R.id.btnAdd).setOnClickListener {
            openEditor(UUID.randomUUID().toString())
        }
        refreshList()
    }

    override fun onResume() {
        super.onResume()
        reloadNotes()
        refreshList()
    }

    private fun reloadNotes() {
        notes.clear()
        notes.addAll(loadTextNotes(prefs))
    }

    private fun refreshList() {
        adapter.notifyDataSetChanged()
        val empty = notes.isEmpty()
        emptyText.visibility = if (empty) View.VISIBLE else View.GONE
        notesList.visibility = if (empty) View.GONE else View.VISIBLE
    }

    private fun openEditor(noteId: String) {
        startActivity(
            Intent(this, EditorActivity::class.java)
                .putExtra(EditorActivity.EXTRA_ID, noteId)
        )
    }

    private inner class TextNotesAdapter : BaseAdapter() {

        override fun getCount(): Int = notes.size

        override fun getItem(position: Int): Any = notes[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: inflater.inflate(R.layout.item_text_note, parent, false)
            val note = notes[position]
            row.findViewById<TextView>(R.id.noteTitle).text = displayTitle(note)
            row.findViewById<TextView>(R.id.noteBody).text = note.body
            row.findViewById<TextView>(R.id.noteDate).text =
                if (note.updatedAt > 0) {
                    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
                        .format(Date(note.updatedAt))
                } else {
                    ""
                }
            return row
        }
    }
}
