package com.example.testapp

import android.app.AlertDialog
import android.content.SharedPreferences
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.Html
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.AbsoluteSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.DynamicColors
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Note editor: title + body with autosave on pause, delete from
 * the overflow menu, and text scaling like stock notes apps —
 * A-/A+ buttons and pinch-to-zoom via ScaleGestureDetector.
 * The per-note scale factor is persisted with the note.
 */
class EditorActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var noteId: String
    private lateinit var titleInput: EditText
    private lateinit var bodyInput: EditText
    private lateinit var zoomLabel: TextView
    private lateinit var btnFontSize: Button
    private lateinit var btnUndo: Button
    private lateinit var btnRedo: Button
    private lateinit var wordCountText: TextView
    private lateinit var scaleDetector: ScaleGestureDetector

    private var currentScale: Float = 1.0f
    private var currentFontSizeSp: Int = 15
    private var deleted: Boolean = false
    private var restoring: Boolean = false
    private var lastSnapshotHtml: String = ""
    private var lastUndoPushAt: Long = 0L
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(NOTES_PREFS_NAME, MODE_PRIVATE)
        noteId = intent.getStringExtra(EXTRA_ID) ?: UUID.randomUUID().toString()

        setContentView(R.layout.activity_editor)
        applySystemBarInsets(findViewById(R.id.contentLayout))

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        toolbar.setNavigationOnClickListener { onBackPressed() }

        titleInput = findViewById(R.id.titleInput)
        bodyInput = findViewById(R.id.bodyInput)
        zoomLabel = findViewById(R.id.zoomLabel)
        btnFontSize = findViewById(R.id.btnFontSize)
        btnUndo = findViewById(R.id.btnUndo)
        btnRedo = findViewById(R.id.btnRedo)
        wordCountText = findViewById(R.id.wordCountText)

        val existing = loadTextNotes(prefs).firstOrNull { it.id == noteId }
        titleInput.setText(existing?.title ?: "")
        bodyInput.setText(bodyToSpanned(existing?.body ?: ""))
        currentScale = (existing?.scale ?: 1.0f).coerceIn(MIN_SCALE, MAX_SCALE)
        applyScale()
        lastSnapshotHtml = bodyToHtml()
        updateWordCount()
        updateUndoButtons()
        btnFontSize.text = getString(
            R.string.font_size_value,
            (BODY_BASE_SP * currentScale).roundToInt()
        )
        findViewById<Button>(R.id.btnUnderline).apply {
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
        }
        findViewById<Button>(R.id.btnStrike).apply {
            paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        }
        bodyInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (!restoring) {
                    pushUndo(false)
                    updateWordCount()
                }
            }
        })
        toolbar.title = titleInput.text.toString().trim()
            .ifEmpty { getString(R.string.app_name) }
        titleInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                toolbar.title = s?.toString()?.trim()?.ifEmpty { getString(R.string.app_name) }
                    ?: getString(R.string.app_name)
            }
        })

        findViewById<Button>(R.id.btnZoomOut).setOnClickListener {
            setScale(currentScale - 0.1f)
        }
        findViewById<Button>(R.id.btnZoomIn).setOnClickListener {
            setScale(currentScale + 0.1f)
        }
        findViewById<Button>(R.id.btnChecklist).setOnClickListener {
            toggleChecklistLine()
        }
        findViewById<Button>(R.id.btnBold).setOnClickListener {
            toggleStyle(Typeface.BOLD)
        }
        findViewById<Button>(R.id.btnItalic).setOnClickListener {
            toggleStyle(Typeface.ITALIC)
        }
        findViewById<Button>(R.id.btnUnderline).setOnClickListener {
            toggleUnderline()
        }
        findViewById<Button>(R.id.btnStrike).setOnClickListener {
            toggleStrike()
        }
        btnFontSize.setOnClickListener { showFontSizeDialog() }
        btnUndo.setOnClickListener { undo() }
        btnRedo.setOnClickListener { redo() }

        scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    setScale(currentScale * detector.scaleFactor)
                    return true
                }
            }
        )
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        return super.dispatchTouchEvent(event)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, MENU_DELETE, Menu.NONE, R.string.delete)
            ?.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == MENU_DELETE) {
            confirmDelete()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onPause() {
        super.onPause()
        saveCurrent()
    }

    // -- rich text -------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun bodyToSpanned(body: String): Spanned =
        if (!body.contains('<')) {
            SpannableString(body)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(body, Html.FROM_HTML_MODE_LEGACY)
        } else {
            Html.fromHtml(body)
        }

    @Suppress("DEPRECATION")
    private fun bodyToHtml(): String = Html.toHtml(bodyInput.text)

    private fun selectionRange(): Pair<Int, Int> =
        expandSelectionToWord(
            bodyInput.text.toString(),
            bodyInput.selectionStart,
            bodyInput.selectionEnd
        )

    private fun pushUndo(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastUndoPushAt < 800L) return
        val html = bodyToHtml()
        if (html == lastSnapshotHtml) return
        undoStack.addLast(lastSnapshotHtml)
        while (undoStack.size > 50) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        lastSnapshotHtml = html
        lastUndoPushAt = now
        updateUndoButtons()
    }

    private fun restoreSnapshot(html: String) {
        restoring = true
        bodyInput.setText(bodyToSpanned(html))
        bodyInput.setSelection(bodyInput.text.length)
        lastSnapshotHtml = html
        restoring = false
        updateUndoButtons()
        updateWordCount()
    }

    private fun undo() {
        if (undoStack.isEmpty()) return
        redoStack.addLast(lastSnapshotHtml)
        restoreSnapshot(undoStack.removeLast())
    }

    private fun redo() {
        if (redoStack.isEmpty()) return
        undoStack.addLast(lastSnapshotHtml)
        restoreSnapshot(redoStack.removeLast())
    }

    private fun updateUndoButtons() {
        btnUndo.isEnabled = undoStack.isNotEmpty()
        btnRedo.isEnabled = redoStack.isNotEmpty()
    }

    private fun updateWordCount() {
        wordCountText.text = wordCountLabel(bodyInput.text.toString())
    }

    private fun toggleStyle(style: Int) {
        pushUndo(force = true)
        val text = bodyInput.text
        val (start, end) = selectionRange()
        if (start >= end) return
        val existing = text.getSpans(start, end, StyleSpan::class.java)
            .filter { it.style == style }
        if (existing.isNotEmpty()) {
            existing.forEach { text.removeSpan(it) }
        } else {
            text.setSpan(StyleSpan(style), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun toggleUnderline() {
        pushUndo(force = true)
        val text = bodyInput.text
        val (start, end) = selectionRange()
        if (start >= end) return
        val existing = text.getSpans(start, end, UnderlineSpan::class.java)
        if (existing.isNotEmpty()) {
            existing.forEach { text.removeSpan(it) }
        } else {
            text.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun toggleStrike() {
        pushUndo(force = true)
        val text = bodyInput.text
        val (start, end) = selectionRange()
        if (start >= end) return
        val existing = text.getSpans(start, end, StrikethroughSpan::class.java)
        if (existing.isNotEmpty()) {
            existing.forEach { text.removeSpan(it) }
        } else {
            text.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun toggleChecklistLine() {
        pushUndo(force = true)
        val text = bodyInput.text
        val cursor = bodyInput.selectionStart.coerceAtLeast(0)
        val start = lineStart(text.toString(), cursor)
        val end = text.indexOf('\n', start).let { if (it == -1) text.length else it }
        val line = text.subSequence(start, end)
        if (line.startsWith("☐ ")) {
            text.delete(start, start + 2)
            bodyInput.setSelection(start)
        } else {
            text.insert(start, "☐ ")
            bodyInput.setSelection(start + 2)
        }
    }

    private fun showFontSizeDialog() {
        val sizes = intArrayOf(12, 15, 18, 22, 28, 36)
        val labels = sizes.map { "$it sp" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.font_size)
            .setItems(labels) { _, which -> applyFontSize(sizes[which]) }
            .show()
    }

    private fun applyFontSize(sizeSp: Int) {
        pushUndo(force = true)
        val text = bodyInput.text
        val (start, end) = selectionRange()
        if (start >= end) return
        text.getSpans(start, end, AbsoluteSizeSpan::class.java)
            .forEach { text.removeSpan(it) }
        text.setSpan(AbsoluteSizeSpan(sizeSp, true), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        currentFontSizeSp = sizeSp
        btnFontSize.text = getString(R.string.font_size_value, sizeSp)
    }

    private fun setScale(value: Float) {
        currentScale = value.coerceIn(MIN_SCALE, MAX_SCALE)
        titleInput.textSize = TITLE_BASE_SP * currentScale
        bodyInput.textSize = BODY_BASE_SP * currentScale
        zoomLabel.text = getString(R.string.percent_value, (currentScale * 100).roundToInt())
    }

    private fun applyScale() {
        setScale(currentScale)
    }

    private fun saveCurrent() {
        if (deleted) return
        val title = titleInput.text.toString().trim()
        val body = bodyToHtml()
        val remaining = loadTextNotes(prefs)
            .filterNot { it.id == noteId }
            .toMutableList()
        if (title.isNotBlank() || plainText(body).isNotBlank()) {
            remaining.add(
                TextNote(
                    id = noteId,
                    title = title,
                    body = body,
                    updatedAt = System.currentTimeMillis(),
                    scale = currentScale
                )
            )
        }
        saveTextNotes(prefs, remaining)
    }

    private fun confirmDelete() {
        val current = TextNote(
            id = noteId,
            title = titleInput.text.toString(),
            body = bodyInput.text.toString(),
            updatedAt = 0L,
            scale = currentScale
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(displayTitle(current))
            .setPositiveButton(R.string.delete) { _, _ -> deleteCurrent() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun deleteCurrent() {
        deleted = true
        val remaining = loadTextNotes(prefs).filterNot { it.id == noteId }
        saveTextNotes(prefs, remaining)
        Toast.makeText(this, R.string.note_deleted, Toast.LENGTH_SHORT).show()
        finish()
    }

    companion object {
        const val EXTRA_ID = "note_id"
        private const val MENU_DELETE = 1
        private const val MIN_SCALE = 0.7f
        private const val MAX_SCALE = 2.5f
        private const val TITLE_BASE_SP = 22f
        private const val BODY_BASE_SP = 18f
    }
}
