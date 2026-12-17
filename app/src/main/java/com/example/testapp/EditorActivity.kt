package com.example.testapp

import android.app.AlertDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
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
    private lateinit var scaleDetector: ScaleGestureDetector

    private var currentScale: Float = 1.0f
    private var deleted: Boolean = false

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

        val existing = loadTextNotes(prefs).firstOrNull { it.id == noteId }
        titleInput.setText(existing?.title ?: "")
        bodyInput.setText(existing?.body ?: "")
        currentScale = (existing?.scale ?: 1.0f).coerceIn(MIN_SCALE, MAX_SCALE)
        applyScale()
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

    private fun setScale(value: Float) {
        currentScale = value.coerceIn(MIN_SCALE, MAX_SCALE)
        titleInput.textSize = TITLE_BASE_SP * currentScale
        bodyInput.textSize = BODY_BASE_SP * currentScale
        zoomLabel.text = "${(currentScale * 100).roundToInt()}%"
    }

    private fun applyScale() {
        setScale(currentScale)
    }

    private fun saveCurrent() {
        if (deleted) return
        val title = titleInput.text.toString().trim()
        val body = bodyInput.text.toString()
        val remaining = loadTextNotes(prefs)
            .filterNot { it.id == noteId }
            .toMutableList()
        if (title.isNotBlank() || body.isNotBlank()) {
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
