package com.example.testapp

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.content.Intent
import android.content.SharedPreferences
import android.text.Editable
import android.text.TextWatcher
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
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.DynamicColors
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.search.SearchBar
import com.google.android.material.search.SearchView
import com.google.android.material.snackbar.Snackbar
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
class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var inflater: LayoutInflater
    private val notes = mutableListOf<TextNote>()
    private val displayNotes = mutableListOf<TextNote>()
    private val selectedIds = mutableSetOf<String>()

    private lateinit var toolbar: MaterialToolbar
    private lateinit var searchBar: SearchBar
    private lateinit var searchView: SearchView
    private lateinit var selectionBar: View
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
        DynamicColors.applyToActivityIfAvailable(this)
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(NOTES_PREFS_NAME, MODE_PRIVATE)
        inflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater
        reloadAll()

        setContentView(R.layout.activity_main)
        applySystemBarInsets(findViewById(R.id.contentLayout))

        toolbar = findViewById(R.id.toolbar)
        searchBar = findViewById(R.id.searchBar)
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

        findViewById<FloatingActionButton>(R.id.btnAdd).setOnClickListener {
            clearSelectionState()
            openEditor(UUID.randomUUID().toString())
        }
        toolbar.setNavigationOnClickListener {
            gridMode = !gridMode
            animateCards = true
            updateViewToggleIcon()
            refreshDisplay()
        }
        searchView.setupWithSearchBar(searchBar)
        searchView.addTransitionListener { _, _, newState ->
            searchVisible = newState == SearchView.TransitionState.SHOWN
            if (newState == SearchView.TransitionState.HIDDEN) {
                currentQuery = ""
                refreshDisplay()
            }
        }
        searchView.editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                currentQuery = s?.toString() ?: ""
                refreshDisplay()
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
        if (searchVisible) {
            searchView.hide()
        } else {
            searchView.show()
        }
    }

    private fun reloadAll() {
        notes.clear()
        notes.addAll(loadTextNotes(prefs))
    }

    private fun updateViewToggleIcon() {
        toolbar.setNavigationIcon(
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
        val snapshotNotes = notes.toList()
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(resources.getQuantityString(R.plurals.selected_count, snapshot.size, snapshot.size))
            .setPositiveButton(R.string.delete) { _, _ ->
                val remaining = notes.filterNot { it.id in snapshot }
                notes.clear()
                notes.addAll(remaining)
                saveTextNotes(prefs, remaining)
                clearSelectionState()
                refreshDisplay()
                Snackbar.make(
                    findViewById<View>(R.id.contentLayout),
                    R.string.note_deleted,
                    Snackbar.LENGTH_LONG
                ).setAction(R.string.undo_action) { _ ->
                    notes.clear()
                    notes.addAll(snapshotNotes)
                    saveTextNotes(prefs, snapshotNotes)
                    refreshDisplay()
                }.show()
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
                    plainText(it.body).contains(query, ignoreCase = true)
            }
        }
        displayNotes.clear()
        displayNotes.addAll(filtered)
        toolbar.subtitle = notesCountLabel(filtered.size)
        adapter.notifyDataSetChanged()

        selectionBar.visibility = if (selectionMode) View.VISIBLE else View.GONE
        selectedCountText.text = resources.getQuantityString(
            R.plurals.selected_count,
            selectedIds.size,
            selectedIds.size
        )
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
        val attrs = theme.obtainStyledAttributes(
            intArrayOf(com.google.android.material.R.attr.colorPrimary)
        )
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
                textSize = 16f
                setPadding(dp(2), dp(10), dp(2), dp(4))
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
                    cellParams.setMargins(dp(3), dp(3), dp(3), dp(3))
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

        // MaterialCardView stroke is the selection outline (a border
        // around the card edge), never a filled background.
        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(120)
            )
            radius = dp(12).toFloat()
            cardElevation = dp(2).toFloat()
            setStrokeWidth(if (selected) dp(3) else 0)
            setStrokeColor(
                ColorStateList.valueOf(if (selected) accentColor() else Color.TRANSPARENT)
            )
        }
        val preview = TextView(this).apply {
            text = plainText(note.body)
            textSize = 16f * note.scale
            maxLines = 5
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        card.addView(preview)

        val badge = android.widget.ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(28), dp(28)).apply {
                gravity = Gravity.END or Gravity.TOP
                setMargins(0, dp(6), dp(6), 0)
            }
            setImageBitmap(checkBadgeBitmap())
            visibility = if (selected) View.VISIBLE else View.GONE
        }
        card.addView(badge)
        cell.addView(card)

        val title = TextView(this).apply {
            text = displayTitle(note)
            setTypeface(Typeface.DEFAULT_BOLD)
            textSize = 16f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(2), dp(4), dp(2), 0)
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
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.performClick()
                    v.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
                }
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

            val noteCard = row.findViewById<MaterialCardView>(R.id.noteCard)
            noteCard.setStrokeColor(
                ColorStateList.valueOf(if (selected) accentColor() else Color.TRANSPARENT)
            )
            noteCard.strokeWidth = if (selected) dp(3) else 0
            val badge = row.findViewById<android.widget.ImageView>(R.id.noteBadge)
            if (selected) {
                badge.setImageBitmap(checkBadgeBitmap())
                badge.visibility = View.VISIBLE
            } else {
                badge.visibility = View.GONE
            }

            row.findViewById<TextView>(R.id.noteName).text = displayTitle(note)
            row.findViewById<TextView>(R.id.noteMeta).text = plainText(note.body)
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
