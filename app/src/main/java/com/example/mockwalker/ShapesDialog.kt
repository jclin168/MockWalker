package com.example.mockwalker

import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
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
    TEXT("Text");

    /** Polygons close on themselves; spiral and text read best walked once. */
    val endMode get() = if (this == TRIANGLE || this == PENTAGON || this == HEXAGON) EndMode.LOOP else EndMode.ONCE

    fun routeName(text: String) = if (this == TEXT) "Text $text" else label

    /** Waypoints centered on [center]; null when text has no supported character. */
    fun generate(center: GeoPoint, sizeM: Double, rotationDeg: Double, text: String, pitchM: Double?) = when (this) {
        SPIRAL -> ShapeGen.spiral(center, sizeM, rotationDeg)
        TRIANGLE -> ShapeGen.polygon(center, 3, sizeM, rotationDeg)
        PENTAGON -> ShapeGen.polygon(center, 5, sizeM, rotationDeg)
        HEXAGON -> ShapeGen.polygon(center, 6, sizeM, rotationDeg)
        TEXT -> ShapeGen.text(center, text, sizeM, rotationDeg, pitchM)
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
        val shapes = Shape.values()
        val group = RadioGroup(activity)
        shapes.forEachIndexed { i, s ->
            group.addView(
                RadioButton(activity).apply {
                    id = View.generateViewId()
                    text = s.label
                    tag = i
                }
            )
        }
        val sizeLabel = TextView(activity).apply { setPadding(0, dp(12), 0, 0) }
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
        group.setOnCheckedChangeListener { g, checkedId ->
            val isText = shapes[g.findViewById<View>(checkedId).tag as Int] == Shape.TEXT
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
        val lastShape = shapes.indexOfFirst { it.name == prefs.shape }.coerceAtLeast(0)
        group.check(group.getChildAt(lastShape).id)

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(group)
            addView(sizeLabel)
            addView(etSize)
            addView(
                TextView(context).apply {
                    text = "Rotation (degrees, clockwise)"
                    setPadding(0, dp(12), 0, 0)
                }
            )
            addView(etRotation)
            addView(etText)
            pitchLabel.text = "Letter pitch (m), start of one letter to the next"
            addView(pitchLabel)
            addView(etPitch)
        }
        updatePitchHint()
        MaterialAlertDialogBuilder(activity)
            .setTitle("Shapes & text")
            .setMessage("Centered on the middle of the map. Replaces the current waypoints.")
            .setView(content)
            .setPositiveButton("Create") { _, _ ->
                val shape = shapes[group.findViewById<View>(group.checkedRadioButtonId).tag as Int]
                stashSize()
                prefs.shape = shape.name
                prefs.rotationDeg = etRotation.text.toString().trim()
                prefs.text = etText.text.toString().trim()
                prefs.pitchM = etPitch.text.toString().trim()
                val size = etSize.text.toString().toDoubleOrNull()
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
