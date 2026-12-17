package com.example.testapp

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.SearchView
import android.widget.TextView
import android.widget.Toast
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
 * centred title with a notes counter, toolbar row (grid/list
 * toggle, real SearchView, add), date-sectioned two-column cards
 * or a plain list. Long-press enters multi-select mode: chosen
 * notes get an accent outline and a circular check badge, and the
 * selection bar offers quick Edit (single) / Delete (any count).
 * Card entrances and presses animate with framework animators.
 */
class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var inflater: LayoutInflater
    private val notes = mutableListOf<TextNote>()
    private val displayNotes = mutableListOf<TextNote>()
    private val selectedIds = mutableSetOf<String>()

    private lateinit var countText: TextView
    private lateinit var btnViewToggle: ImageButton
    private lateinit var searchView: SearchView
    private lateinit var selectionBar: LinearLayout
    private lateinit var selectedCountText: TextView
    private lateinit var btnEditSelected: Button
    private lateinit var emptyText: TextView
    private lateinit var gridScroll: ScrollView
    private lateinit var sectionsLayout: LinearLayout
    private lateinit var notesList: ListView
    private lateinit var adapter: TextNotesAdapter

    private var gridMode: Boolean = true
    private var searchVisible: Boolean = false
    private var selectionMode: Boolean = false
    private var currentQuery: String = ""
    private var animateCards: Boolean = true

    private var accentColorCache: Int? = null
    private var checkBadgeCache: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(NOTES_PREFS_NAME, MODE_PRIVATE)
        inflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater
        reloadAll()

        setContentView(R.layout.activity_main)
        applySystemBarInsets(findViewById(R.id.contentLayout))

        countText = findViewById(R.id.countText)
        btnViewToggle = findViewById(R.id.btnViewToggle)
        searchView = findViewById(R.id.searchView)
        selectionBar = findViewById(R.id.selectionBar)
        selectedCountText = findViewById(R.id.selectedCountText)
        btnEditSelected = findViewById(R.id.btnEditSelected)
        emptyText = findViewById(R.id.emptyText)
        gridScroll = findViewById(R.id.gridScroll)
        sectionsLayout = findViewById(R.id.sectionsLayout)
        notesList = findViewById(R.id.notesList)

        adapter = TextNotesAdapter()
        notesList.adapter = adapter
        notesList.setOnItemClickListener { _, _, position, _ ->
            handleTap(displayNotes[position].id)
        }
        notesList.setOnItemLongClickListener { _, _, position, _ ->
            enterSelection(displayNotes[position].id)
            true
        }

        findViewById<Button>(R.id.btnAdd).setOnClickListener {
            clearSelectionState()
            openEditor(UUID.randomUUID().toString())
        }
        btnViewToggle.setOnClickListener {
            gridMode = !gridMode
            animateCards = true
            updateViewToggleIcon()
            refreshDisplay()
        }
        findViewById<ImageButton>(R.id.btnSearchToggle).setOnClickListener {
            toggleSearch()
        }
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                currentQuery = query ?: ""
                refreshDisplay()
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                currentQuery = newText ?: ""
                refreshDisplay()
                return true
            }
        })
        btnEditSelected.setOnClickListener {
            val id = selectedIds.singleOrNull() ?: return@setOnClickListener
            clearSelectionState()
            openEditor(id)
        }
        findViewById<Button>(R.id.btnDeleteSelected).setOnClickListener {
            confirmDeleteSelected()
        }
        findViewById<Button>(R.id.btnCancelSelection).setOnClickListener {
            clearSelection()
        }

        updateViewToggleIcon()
        refreshDisplay()
    }

    override fun onResume() {
        super.onResume()
        reloadAll()
        refreshDisplay()
    }

    @Deprecated("Framework back handling without AndroidX")
    override fun onBackPressed() {
        when {
            selectionMode -> clearSelection()
            searchVisible -> toggleSearch()
            else -> super.onBackPressed()
        }
    }

    private fun toggleSearch() {
        searchVisible = !searchVisible
        searchView.visibility = if (searchVisible) View.VISIBLE else View.GONE
        if (searchVisible) {
            searchView.isIconified = false
            searchView.requestFocus()
        } else if (currentQuery.isNotEmpty()) {
            currentQuery = ""
            searchView.setQuery("", false)
            refreshDisplay()
        }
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

    // -- selection mode -------------------------------------------------

    private fun handleTap(noteId: String) {
        if (selectionMode) {
            toggleSelected(noteId)
        } else {
            openEditor(noteId)
        }
    }

    private fun enterSelection(noteId: String) {
        selectionMode = true
        selectedIds.add(noteId)
        refreshDisplay()
    }

    private fun toggleSelected(noteId: String) {
        if (!selectedIds.remove(noteId)) {
            selectedIds.add(noteId)
        }
        if (selectedIds.isEmpty()) {
            selectionMode = false
        }
        refreshDisplay()
    }

    private fun clearSelectionState() {
        selectedIds.clear()
        selectionMode = false
    }

    private fun clearSelection() {
        clearSelectionState()
        refreshDisplay()
    }

    private fun confirmDeleteSelected() {
        if (selectedIds.isEmpty()) return
        val snapshot = selectedIds.toSet()
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.selected_count, snapshot.size))
            .setPositiveButton(R.string.delete) { _, _ ->
                val remaining = notes.filterNot { it.id in snapshot }
                notes.clear()
                notes.addAll(remaining)
                saveTextNotes(prefs, remaining)
                clearSelectionState()
                refreshDisplay()
                Toast.makeText(this, R.string.note_deleted, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // -- display --------------------------------------------------------

    private fun refreshDisplay() {
        val query = currentQuery.trim()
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

        selectionBar.visibility = if (selectionMode) View.VISIBLE else View.GONE
        selectedCountText.text = getString(R.string.selected_count, selectedIds.size)
        btnEditSelected.isEnabled = selectedIds.size == 1

        val empty = filtered.isEmpty()
        emptyText.visibility = if (empty) View.VISIBLE else View.GONE
        gridScroll.visibility = if (!empty && gridMode) View.VISIBLE else View.GONE
        notesList.visibility = if (!empty && !gridMode) View.VISIBLE else View.GONE
        if (!empty && gridMode) {
            buildSections(filtered)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun accentColor(): Int {
        accentColorCache?.let { return it }
        val attrs = theme.obtainStyledAttributes(intArrayOf(android.R.attr.colorAccent))
        val color = try {
            attrs.getColor(0, Color.BLUE)
        } finally {
            attrs.recycle()
        }
        accentColorCache = color
        return color
    }

    /** Circular accent badge with a white check, drawn once and cached. */
    private fun checkBadgeBitmap(): Bitmap {
        checkBadgeCache?.let { return it }
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor() }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2f, circlePaint)
        val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 11f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val path = Path().apply {
            moveTo(28f, 50f)
            lineTo(43f, 66f)
            lineTo(70f, 33f)
        }
        canvas.drawPath(path, checkPaint)
        checkBadgeCache = bitmap
        return bitmap
    }

    private fun buildSections(sectionNotes: List<TextNote>) {
        sectionsLayout.removeAllViews()
        val now = System.currentTimeMillis()
        val grouped = sectionNotes.groupBy { sectionFor(it.updatedAt, now) }
        var cardIndex = 0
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
                    val cellParams =
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    cellParams.setMargins(dp(4), dp(4), dp(4), dp(4))
                    row.addView(buildCardCell(note, cardIndex), cellParams)
                    cardIndex++
                }
                if (pair.size == 1) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                }
                sectionsLayout.addView(row)
            }
        }
        animateCards = false
    }

    private fun buildCardCell(note: TextNote, index: Int): View {
        val selected = selectedIds.contains(note.id)
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Blue outline while selected: the accent-coloured frame
        // padding shows as a 3dp border around the card.
        val outer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(168)
            )
            setPadding(dp(3), dp(3), dp(3), dp(3))
            setBackgroundColor(if (selected) accentColor() else Color.TRANSPARENT)
        }
        val card = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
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
        outer.addView(card)

        val badge = android.widget.ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(28), dp(28)).apply {
                gravity = Gravity.END or Gravity.TOP
                setMargins(0, dp(6), dp(6), 0)
            }
            setImageBitmap(checkBadgeBitmap())
            visibility = if (selected) View.VISIBLE else View.GONE
        }
        outer.addView(badge)
        cell.addView(outer)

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

        cell.setOnClickListener { handleTap(note.id) }
        cell.setOnLongClickListener {
            enterSelection(note.id)
            true
        }
        cell.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f)
                    .setDuration(120L).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
            }
            false
        }
        if (animateCards) {
            cell.alpha = 0f
            cell.translationY = dp(12).toFloat()
            cell.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(250L)
                .setStartDelay(minOf(index * 30, 300).toLong())
                .start()
        }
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
            val row = convertView ?: inflater.inflate(R.layout.item_note, parent, false)
            val note = displayNotes[position]
            val selected = selectedIds.contains(note.id)

            row.findViewById<FrameLayout>(R.id.noteBorder)
                .setBackgroundColor(if (selected) accentColor() else Color.TRANSPARENT)
            val badge = row.findViewById<android.widget.ImageView>(R.id.noteBadge)
            if (selected) {
                badge.setImageBitmap(checkBadgeBitmap())
                badge.visibility = View.VISIBLE
            } else {
                badge.visibility = View.GONE
            }

            row.findViewById<TextView>(R.id.noteName).text = displayTitle(note)
            row.findViewById<TextView>(R.id.noteMeta).text = note.body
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
