package com.example.testapp

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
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
 * Notepad home modelled on stock notes apps, pure AOSP widgets:
 * big centred title with a notes counter, a toolbar row (view
 * toggle / search / add), then either a two-column card grid
 * grouped by date sections or a plain list. Tap opens the editor.
 */
class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var inflater: LayoutInflater
    private val notes = mutableListOf<TextNote>()
    private val displayNotes = mutableListOf<TextNote>()

    private lateinit var countText: TextView
    private lateinit var btnViewToggle: ImageButton
    private lateinit var searchInput: EditText
    private lateinit var emptyText: TextView
    private lateinit var gridScroll: ScrollView
    private lateinit var sectionsLayout: LinearLayout
    private lateinit var notesList: ListView
    private lateinit var adapter: TextNotesAdapter

    private var gridMode: Boolean = true
    private var searchVisible: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(NOTES_PREFS_NAME, MODE_PRIVATE)
        inflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater
        reloadAll()

        setContentView(R.layout.activity_main)
        applySystemBarInsets(findViewById(R.id.contentLayout))

        countText = findViewById(R.id.countText)
        btnViewToggle = findViewById(R.id.btnViewToggle)
        searchInput = findViewById(R.id.searchInput)
        emptyText = findViewById(R.id.emptyText)
        gridScroll = findViewById(R.id.gridScroll)
        sectionsLayout = findViewById(R.id.sectionsLayout)
        notesList = findViewById(R.id.notesList)

        adapter = TextNotesAdapter()
        notesList.adapter = adapter
        notesList.setOnItemClickListener { _, _, position, _ ->
            openEditor(displayNotes[position].id)
        }

        findViewById<Button>(R.id.btnAdd).setOnClickListener {
            openEditor(UUID.randomUUID().toString())
        }
        btnViewToggle.setOnClickListener {
            gridMode = !gridMode
            updateViewToggleIcon()
            refreshDisplay()
        }
        findViewById<ImageButton>(R.id.btnSearchToggle).setOnClickListener {
            searchVisible = !searchVisible
            searchInput.visibility = if (searchVisible) View.VISIBLE else View.GONE
            if (searchVisible) {
                searchInput.requestFocus()
            } else if (searchInput.text.isNotEmpty()) {
                searchInput.setText("")
            }
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                refreshDisplay()
            }
        })

        updateViewToggleIcon()
        refreshDisplay()
    }

    override fun onResume() {
        super.onResume()
        reloadAll()
        refreshDisplay()
    }

    private fun reloadAll() {
        notes.clear()
        notes.addAll(loadTextNotes(prefs))
    }

    private fun updateViewToggleIcon() {
        btnViewToggle.setImageResource(
            if (gridMode) android.R.drawable.ic_menu_sort_by_size
            else android.R.drawable.ic_menu_gallery
        )
    }

    private fun refreshDisplay() {
        val query = searchInput.text.toString().trim()
        val filtered = if (query.isEmpty()) {
            notes.toList()
        } else {
            notes.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.body.contains(query, ignoreCase = true)
            }
        }
        displayNotes.clear()
        displayNotes.addAll(filtered)
        countText.text = notesCountLabel(filtered.size)
        adapter.notifyDataSetChanged()

        val empty = filtered.isEmpty()
        emptyText.visibility = if (empty) View.VISIBLE else View.GONE
        gridScroll.visibility = if (!empty && gridMode) View.VISIBLE else View.GONE
        notesList.visibility = if (!empty && !gridMode) View.VISIBLE else View.GONE
        if (!empty && gridMode) {
            buildSections(filtered)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun buildSections(sectionNotes: List<TextNote>) {
        sectionsLayout.removeAllViews()
        val now = System.currentTimeMillis()
        val grouped = sectionNotes.groupBy { sectionFor(it.updatedAt, now) }
        for (sectionIndex in SECTION_TITLES.indices) {
            val notesInSection = grouped[sectionIndex] ?: continue
            val header = TextView(this).apply {
                text = SECTION_TITLES[sectionIndex]
                setTypeface(Typeface.DEFAULT_BOLD)
                setTextAppearance(android.R.style.TextAppearance_Medium)
                setPadding(dp(4), dp(16), dp(4), dp(8))
            }
            sectionsLayout.addView(header)

            for (pair in notesInSection.chunked(2)) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                for (note in pair) {
                    val cellParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    cellParams.setMargins(dp(4), dp(4), dp(4), dp(4))
                    row.addView(buildCardCell(note), cellParams)
                }
                if (pair.size == 1) {
                    row.addView(
                        View(this),
                        LinearLayout.LayoutParams(0, 1, 1f)
                    )
                }
                sectionsLayout.addView(row)
            }
        }
    }

    private fun buildCardCell(note: TextNote): View {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val card = android.widget.FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(168)
            )
            val attrs = theme.obtainStyledAttributes(
                intArrayOf(android.R.attr.selectableItemBackground)
            )
            background = try {
                attrs.getDrawable(0)
            } finally {
                attrs.recycle()
            }
        }
        val preview = TextView(this).apply {
            text = note.body.ifBlank { note.title }
            textSize = 16f * note.scale
            maxLines = 9
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        card.addView(preview)
        cell.addView(card)

        val title = TextView(this).apply {
            text = displayTitle(note)
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextAppearance(android.R.style.TextAppearance_Medium)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(4), dp(8), dp(4), 0)
        }
        cell.addView(title)

        val date = TextView(this).apply {
            text = if (note.updatedAt > 0) {
                SimpleDateFormat("d MMM", Locale("ru", "RU")).format(Date(note.updatedAt))
            } else {
                ""
            }
            textSize = 12f
            setPadding(dp(4), dp(2), dp(4), 0)
        }
        cell.addView(date)

        cell.setOnClickListener { openEditor(note.id) }
        return cell
    }

    private fun openEditor(noteId: String) {
        startActivity(
            Intent(this, EditorActivity::class.java)
                .putExtra(EditorActivity.EXTRA_ID, noteId)
        )
    }

    private inner class TextNotesAdapter : BaseAdapter() {

        override fun getCount(): Int = displayNotes.size

        override fun getItem(position: Int): Any = displayNotes[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: inflater.inflate(R.layout.item_text_note, parent, false)
            val note = displayNotes[position]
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
