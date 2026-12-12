package com.example.mockwalker

import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale
import org.osmdroid.util.GeoPoint

/** Shapes the route editor can generate. Names are stored in Prefs. */
enum class Shape(val label: String) {
    SPIRAL("Spiral"),
    TRIANGLE("Triangle"),
    PENTAGON("Pentagon"),
    HEXAGON("Hexagon"),
    TEXT("Text"),

    /** 40 m and 20 m circles around circle centers placed by hand, joined into the shortest loop. */
    CIRCLE_TOUR("Circle tour");

    /** Polygons and the circle tour close on themselves; spiral and text read best walked once. */
    val endMode get() = when (this) {
        TRIANGLE, PENTAGON, HEXAGON, CIRCLE_TOUR -> EndMode.LOOP
        SPIRAL, TEXT -> EndMode.ONCE
    }

    /** Whether the size and rotation fields apply (the circle tour has fixed radii and no orientation). */
    val sized get() = this != CIRCLE_TOUR

    fun routeName(text: String) = if (this == TEXT) "Text $text" else label

    /**
     * Waypoints centered on [center], or around each of [tourCenters] for the circle tour;
     * null when there is nothing to draw (text without a supported character, a tour without centers).
     */
    fun generate(
        center: GeoPoint,
        sizeM: Double,
        rotationDeg: Double,
        text: String,
        pitchM: Double?,
        tourCenters: List<GeoPoint> = emptyList()
    ) = when (this) {
        SPIRAL -> ShapeGen.spiral(center, sizeM, rotationDeg)
        TRIANGLE -> ShapeGen.polygon(center, 3, sizeM, rotationDeg)
        PENTAGON -> ShapeGen.polygon(center, 5, sizeM, rotationDeg)
        HEXAGON -> ShapeGen.polygon(center, 6, sizeM, rotationDeg)
        TEXT -> ShapeGen.text(center, text, sizeM, rotationDeg, pitchM)
        CIRCLE_TOUR -> CircleTour.build(tourCenters).takeIf { it.isNotEmpty() }?.let { ShapeGen.Result(it) }
    }
}

/** The Shapes & text dialog; remembers its fields in [prefs] and hands the choice to [onApply]. */
class ShapesDialog(
    private val activity: AppCompatActivity,
    private val prefs: Prefs,
    private val onApply: (shape: Shape, sizeM: Double, rotationDeg: Double, text: String, pitchM: Double?) -> Unit
) {
    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()

    /** Replaces the waypoints with a shape centered on the middle of the map; Save stores it as a route. */
    fun show() {
        // three rows of two so the choices fit small screens, the circle tour and spiral first
        val rows = listOf(
            listOf(Shape.CIRCLE_TOUR, Shape.SPIRAL),
            listOf(Shape.TRIANGLE, Shape.PENTAGON),
            listOf(Shape.HEXAGON, Shape.TEXT)
        )
        check(rows.flatten().toSet() == Shape.entries.toSet()) { "every shape needs a place in the rows" }
        val radios = LinkedHashMap<Shape, RadioButton>()
        val grid = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        rows.forEach { row ->
            val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { shape ->
                val rb = RadioButton(activity).apply {
                    id = View.generateViewId()
                    text = shape.label
                }
                radios[shape] = rb
                line.addView(rb, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            grid.addView(line)
        }
        var picked = prefs.shape
        val sizeLabel = TextView(activity).apply { setPadding(0, dp(12), 0, 0) }
        val rotationLabel = TextView(activity).apply {
            text = "Rotation (degrees, clockwise)"
            setPadding(0, dp(12), 0, 0)
        }
        val tourNote = TextView(activity).apply {
            text = "Next, tap the map to place circle centers (tap one again to remove it), then tap " +
                "Create tour. Each center in view gets a 40 m and a 20 m circle; all are joined by the " +
                "shortest connections into one loop."
            setPadding(0, dp(12), 0, 0)
        }
        val etSize = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine()
        }
        val etText = EditText(activity).apply {
            hint = "Letters A-Z and digits 0-9"
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        }
        val pitchLabel = TextView(activity).apply { setPadding(0, dp(12), 0, 0) }
        val etPitch = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine()
        }

        // the blank-field hint follows the letter height, so it always shows the real default
        fun updatePitchHint() {
            val h = etSize.text.toString().toDoubleOrNull()
            etPitch.hint = if (h != null && h > 0) {
                String.format(Locale.US, "Blank = %.0f m (default)", ShapeGen.defaultPitchM(h))
            } else {
                "Blank = default"
            }
        }
        etSize.doAfterTextChanged { updatePitchHint() }
        val etRotation = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or
                InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine()
            setText(prefs.rotationDeg)
        }
        etText.setText(prefs.text)
        etPitch.setText(prefs.pitchM)
        // each kind keeps its own last size; switching kinds stashes the one being left
        var sizeIsText: Boolean? = null
        fun stashSize() {
            when (sizeIsText) {
                true -> prefs.letterHeightM = etSize.text.toString().trim()
                false -> prefs.shapeRadiusM = etSize.text.toString().trim()
                null -> {}
            }
        }
        fun onPicked(picked: Shape) {
            val isText = picked == Shape.TEXT
            val sizedVis = if (picked.sized) View.VISIBLE else View.GONE
            listOf(sizeLabel, etSize, rotationLabel, etRotation).forEach { it.visibility = sizedVis }
            tourNote.visibility = if (picked.sized) View.GONE else View.VISIBLE
            if (isText != sizeIsText) {
                stashSize()
                sizeIsText = isText
                sizeLabel.text = if (isText) "Letter height (m)" else "Radius (m)"
                etSize.setText(if (isText) prefs.letterHeightM else prefs.shapeRadiusM)
            }
            etText.visibility = if (isText) View.VISIBLE else View.GONE
            pitchLabel.visibility = etText.visibility
            etPitch.visibility = etText.visibility
        }
        // the buttons sit in separate rows, so keeping just one checked is done here instead of by a RadioGroup
        radios.forEach { (shape, rb) ->
            rb.setOnCheckedChangeListener { _, checked ->
                if (!checked) return@setOnCheckedChangeListener
                picked = shape
                radios.values.filter { it !== rb }.forEach { it.isChecked = false }
                onPicked(shape)
            }
        }
        radios.getValue(prefs.shape).isChecked = true

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(grid)
            addView(sizeLabel)
            addView(etSize)
            addView(rotationLabel)
            addView(etRotation)
            addView(tourNote)
            addView(etText)
            pitchLabel.text = "Letter pitch (m), start of one letter to the next"
            addView(pitchLabel)
            addView(etPitch)
        }
        updatePitchHint()
        MaterialAlertDialogBuilder(activity)
            .setTitle("Shapes & text")
            .setMessage(
                "Centered on the middle of the map, or around the points in view. Replaces the current waypoints."
            )
            .setView(content)
            .setPositiveButton("Create") { _, _ ->
                val shape = picked
                stashSize()
                prefs.shape = shape
                prefs.rotationDeg = etRotation.text.toString().trim()
                prefs.text = etText.text.toString().trim()
                prefs.pitchM = etPitch.text.toString().trim()
                val size = if (shape.sized) etSize.text.toString().toDoubleOrNull() else CircleTour.OUTER_M
                if (size == null || size !in 5.0..5000.0) {
                    toast("Size must be between 5 and 5000 m")
                    return@setPositiveButton
                }
                val rotation = etRotation.text.toString().toDoubleOrNull() ?: 0.0
                val pitchText = etPitch.text.toString().trim()
                val pitch = if (shape == Shape.TEXT && pitchText.isNotEmpty()) {
                    val p = pitchText.toDoubleOrNull()
                    if (p == null || p !in 1.0..10000.0) {
                        toast("Pitch must be between 1 and 10000 m, or blank for the default")
                        return@setPositiveButton
                    }
                    p
                } else {
                    null
                }
                onApply(shape, size, rotation, etText.text.toString().trim(), pitch)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
