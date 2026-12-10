package com.example.mockwalker

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale
import org.osmdroid.util.GeoPoint

/**
 * Landmark editing that lives in dialogs: favorite categories, deletion and the landmark list.
 * [landmarks] is the list currently on the map; [onChanged] reloads it after an edit.
 */
class LandmarksDialog(
    private val activity: AppCompatActivity,
    private val store: Store,
    private val landmarks: () -> List<SavedLandmark>,
    private val onChanged: () -> Unit,
    private val onJump: (GeoPoint) -> Unit
) {
    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    fun setFavorite(names: Set<String>, category: FavCategory?) {
        store.saveLandmarks(store.landmarks().map { if (it.name in names) it.copy(category = category) else it })
        onChanged()
    }

    /** Picks a favorite category for a landmark, or takes it off the favorites. */
    fun pickCategory(l: SavedLandmark, onDone: () -> Unit = {}) {
        val cats = FavCategory.entries
        val labels = cats.map { "${it.symbol}  ${it.label}" } +
            if (l.favorite) listOf("Remove from favorites") else emptyList()
        MaterialAlertDialogBuilder(activity)
            .setTitle("Favorite: ${l.name}")
            .setSingleChoiceItems(labels.toTypedArray(), cats.indexOf(l.category)) { d, i ->
                setFavorite(setOf(l.name), cats.getOrNull(i))
                d.dismiss()
                onDone()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun delete(names: Set<String>) {
        store.saveLandmarks(store.landmarks().filterNot { it.name in names })
        onChanged()
    }

    /** Landmarks by favorite category: tap a name to jump there, the symbol to set a category, check to delete. */
    fun show() {
        var filter: (SavedLandmark) -> Boolean = { true }
        val selected = mutableSetOf<String>()
        val shown = mutableListOf<SavedLandmark>()
        var dlg: AlertDialog? = null

        val empty = TextView(activity).apply { setPadding(dp(24), dp(16), dp(24), dp(16)) }
        val list = ListView(activity)
        val adapter = object : ArrayAdapter<SavedLandmark>(activity, R.layout.item_landmark, shown) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: activity.layoutInflater.inflate(R.layout.item_landmark, parent, false)
                val l = shown[position]
                val rows = this
                v.findViewById<TextView>(R.id.tvName).text = l.name
                v.findViewById<TextView>(R.id.tvSub).text =
                    String.format(Locale.US, "%.5f, %.5f", l.lat, l.lon)
                v.findViewById<CheckBox>(R.id.cbSelect).apply {
                    setOnCheckedChangeListener(null) // recycled row, drop the old listener first
                    isChecked = l.name in selected
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selected.add(l.name) else selected.remove(l.name)
                        updateDeleteButton(dlg, selected.size)
                    }
                }
                v.findViewById<TextView>(R.id.btnFavorite).apply {
                    text = l.category?.symbol ?: "☆"
                    setTextColor(l.category?.color ?: Color.GRAY)
                    setOnClickListener {
                        pickCategory(l) {
                            refill(shown, filter, selected, rows, empty)
                            updateDeleteButton(dlg, selected.size)
                        }
                    }
                }
                v.findViewById<View>(R.id.textArea).setOnClickListener {
                    dlg?.dismiss()
                    onJump(GeoPoint(l.lat, l.lon))
                }
                return v
            }
        }
        list.adapter = adapter

        // All, all favorites, then one choice per category that has landmarks
        val choices = mutableListOf<Pair<String, (SavedLandmark) -> Boolean>>(
            "All" to { _ -> true },
            "Favorites" to { l -> l.favorite }
        )
        FavCategory.entries.filter { c -> landmarks().any { it.category == c } }
            .forEach { c -> choices.add(c.symbol to { l -> l.category == c }) }
        val filterGroup = RadioGroup(activity).apply {
            orientation = RadioGroup.HORIZONTAL
            setPadding(dp(20), 0, dp(20), 0)
            val ids = choices.map { (label, _) ->
                RadioButton(context).apply {
                    id = View.generateViewId()
                    text = label
                }.also { addView(it) }.id
            }
            check(ids[0])
            setOnCheckedChangeListener { _, id ->
                filter = choices[ids.indexOf(id)].second
                refill(shown, filter, selected, adapter, empty)
                updateDeleteButton(dlg, selected.size)
            }
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(HorizontalScrollView(context).apply { addView(filterGroup) })
            addView(empty)
            addView(list)
        }
        refill(shown, filter, selected, adapter, empty)

        dlg = MaterialAlertDialogBuilder(activity)
            .setTitle("Landmarks")
            .setView(content)
            .setPositiveButton("Delete selected", null) // wired below so the dialog stays open
            .setNegativeButton("Close", null)
            .create()
        dlg.setOnShowListener {
            updateDeleteButton(dlg, selected.size)
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val names = selected.toSet()
                MaterialAlertDialogBuilder(activity)
                    .setMessage("Delete ${names.size} landmark${if (names.size == 1) "" else "s"}?")
                    .setPositiveButton("Delete") { _, _ ->
                        delete(names)
                        refill(shown, filter, selected, adapter, empty)
                        updateDeleteButton(dlg, selected.size)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
        dlg.show()
    }

    /** Reloads the rows (favorites first, grouped by category) and drops selections no longer listed. */
    private fun refill(
        shown: MutableList<SavedLandmark>,
        filter: (SavedLandmark) -> Boolean,
        selected: MutableSet<String>,
        adapter: ArrayAdapter<SavedLandmark>,
        empty: TextView
    ) {
        shown.clear()
        shown.addAll(landmarks().filter(filter).sortedBy { it.category?.ordinal ?: Int.MAX_VALUE })
        selected.retainAll(shown.map { it.name }.toSet())
        adapter.notifyDataSetChanged()
        empty.text = if (landmarks().isNotEmpty()) {
            "No favorites yet. Tap ☆ on a landmark to pick a category."
        } else {
            "No landmarks yet. Tap the map in Landmark mode to add one."
        }
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun updateDeleteButton(dlg: AlertDialog?, count: Int) {
        dlg?.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            isEnabled = count > 0
            text = if (count > 0) "Delete selected ($count)" else "Delete selected"
        }
    }
}
