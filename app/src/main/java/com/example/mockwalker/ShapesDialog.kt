package com.example.mockwalker

import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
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

    /** Concentric circles around circle centers placed by hand, joined into the shortest loop. */
    CIRCLE_TOUR("Circle tour");

    /** Polygons and the circle tour close on themselves; spiral and text read best walked once. */
    val endMode get() = when (this) {
        TRIANGLE, PENTAGON, HEXAGON, CIRCLE_TOUR -> EndMode.LOOP
        SPIRAL, TEXT -> EndMode.ONCE
    }

    /** Whether the size and rotation fields apply (the circle tour has its own ring fields and no orientation). */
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
        tourCenters: List<GeoPoint> = emptyList(),
        rings: CircleTour.Rings = CircleTour.Rings.DEFAULT
    ) = when (this) {
        SPIRAL -> ShapeGen.spiral(center, sizeM, rotationDeg)
        TRIANGLE -> ShapeGen.polygon(center, 3, sizeM, rotationDeg)
        PENTAGON -> ShapeGen.polygon(center, 5, sizeM, rotationDeg)
        HEXAGON -> ShapeGen.polygon(center, 6, sizeM, rotationDeg)
        TEXT -> ShapeGen.text(center, text, sizeM, rotationDeg, pitchM)
        CIRCLE_TOUR -> CircleTour.build(tourCenters, rings).takeIf { it.isNotEmpty() }?.let { ShapeGen.Result(it) }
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
        val sizeLabel = TextView(activity)
        val rotationLabel = TextView(activity).apply {
            text = "Rotation (degrees, clockwise)"
        }
        val tourNote = TextView(activity).apply {
            text = "Next, tap the map to place circle centers (tap one again to remove it), then tap " +
                "Create tour. Each center in view gets these circles, walked outermost first; all are " +
                "joined by the shortest connections into one loop."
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
        val pitchLabel = TextView(activity)
        val etPitch = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine()
        }

        fun number(value: String, decimal: Boolean = true) = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
            setSingleLine()
            setText(value)
        }
        val tourInnerLabel = TextView(activity).apply { text = "Innermost circle radius (m)" }
        val etTourInner = number(prefs.tourInnerM)
        val tourCountLabel = TextView(activity).apply { text = "Number of circles, spreading outward" }
        val etTourCount = number(prefs.tourRingCount, decimal = false)
        val tourSpacingLabel = TextView(activity).apply { text = "Spacing between circles (m)" }
        val etTourSpacing = number(prefs.tourSpacingM)
        val tourViews = listOf(
            tourInnerLabel,
            etTourInner,
            tourCountLabel,
            etTourCount,
            tourSpacingLabel,
            etTourSpacing,
            tourNote
        )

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
            tourViews.forEach { it.visibility = if (picked.sized) View.GONE else View.VISIBLE }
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

        val message = TextView(activity).apply {
            text = "Centered on the middle of the map, or around the points in view. Replaces the current waypoints."
            setPadding(0, 0, 0, dp(6))
        }
        pitchLabel.text = "Letter pitch (m), start of one letter to the next"
        val btnCancel = MaterialButton(activity, null, com.google.android.material.R.attr.borderlessButtonStyle)
            .apply { text = "Cancel" }
        val btnCreate = MaterialButton(activity).apply { text = "Create" }
        val buttons = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(8), 0, dp(8))
            addView(btnCancel)
            addView(btnCreate, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(8) })
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), 0)
            addView(message)
            addView(grid)
            addView(sizeLabel)
            addView(etSize)
            addView(rotationLabel)
            addView(etRotation)
            tourViews.forEach { addView(it) }
            addView(etText)
            addView(pitchLabel)
            addView(etPitch)
            // under the choices and inside the scroll, so a short screen can always reach them
            addView(buttons)
        }
        // a smaller font so more fits; labels and notes smaller still
        radios.values.forEach { it.textSize = 13f }
        val labels =
            listOf(sizeLabel, rotationLabel, tourInnerLabel, tourCountLabel, tourSpacingLabel, tourNote, pitchLabel)
        listOf(etSize, etRotation, etText, etPitch, etTourInner, etTourCount, etTourSpacing).forEach {
            it.textSize = 14f
        }
        (labels + message).forEach { it.textSize = 12f }
        labels.forEach { it.setPadding(0, dp(6), 0, 0) }
        updatePitchHint()
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            addView(content)
        }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle("Shapes & text")
            .setView(scroll)
            .create()
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnCreate.setOnClickListener {
            val shape = picked
            stashSize()
            prefs.shape = shape
            prefs.rotationDeg = etRotation.text.toString().trim()
            prefs.text = etText.text.toString().trim()
            prefs.pitchM = etPitch.text.toString().trim()
            prefs.tourInnerM = etTourInner.text.toString().trim()
            prefs.tourRingCount = etTourCount.text.toString().trim()
            prefs.tourSpacingM = etTourSpacing.text.toString().trim()
            if (shape == Shape.CIRCLE_TOUR) {
                ringsError(prefs)?.let {
                    toast(it)
                    return@setOnClickListener
                }
            }
            // the circle tour sizes itself from its ring fields
            val size = if (shape.sized) etSize.text.toString().toDoubleOrNull() else prefs.tourRings.outerM
            if (size == null || (shape.sized && size !in 5.0..5000.0)) {
                toast("Size must be between 5 and 5000 m")
                return@setOnClickListener
            }
            val rotation = etRotation.text.toString().toDoubleOrNull() ?: 0.0
            val pitchText = etPitch.text.toString().trim()
            val pitch = if (shape == Shape.TEXT && pitchText.isNotEmpty()) {
                val p = pitchText.toDoubleOrNull()
                if (p == null || p !in 1.0..10000.0) {
                    toast("Pitch must be between 1 and 10000 m, or blank for the default")
                    return@setOnClickListener
                }
                p
            } else {
                null
            }
            // a bad value keeps the dialog open to fix it; a good one closes it
            dialog.dismiss()
            onApply(shape, size, rotation, etText.text.toString().trim(), pitch)
        }
        dialog.show()
    }

    private companion object {
        const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

        /** Why the ring fields in [prefs] can't be used, or null when they can. */
        fun ringsError(prefs: Prefs): String? {
            val r = CircleTour.Rings
            val inner = prefs.tourInnerM.toDoubleOrNull()
            val count = prefs.tourRingCount.toIntOrNull()
            val spacing = prefs.tourSpacingM.toDoubleOrNull()
            return when {
                inner == null || inner !in r.INNER_RANGE -> "Innermost radius must be between 1 and 1000 m"
                count == null || count !in 1..r.MAX_COUNT -> "Number of circles must be between 1 and ${r.MAX_COUNT}"
                count > 1 && (spacing == null || spacing !in r.SPACING_RANGE) ->
                    "Spacing must be between 1 and 1000 m"
                else -> null
            }
        }
    }
}
