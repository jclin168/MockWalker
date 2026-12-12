package com.example.mockwalker

import android.content.Context
import android.widget.ListView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Launches the real activity: it starts, draws saved routes and places, and the settings dialog saves. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w443dp-h986dp-390dpi")
class MainActivitySmokeTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun launch() = Robolectric.buildActivity(MainActivity::class.java).setup().get()

    @Test
    fun startsAndDrawsSavedRoutesAndPlaces() {
        val store = Store(ctx)
        store.saveRoutes(listOf(SavedRoute("R", listOf(GeoPoint(25.0, 121.5), GeoPoint(25.001, 121.5)), EndMode.ONCE)))
        store.savePlaces(listOf(SavedPlace("P", 25.002, 121.5, 40)))
        val map = launch().findViewById<MapView>(R.id.map)
        val saved = map.overlays.filter { (it as? Polyline)?.isEnabled == true && it.actualPoints.size == 2 }
        assertEquals("the saved route's line", 1, saved.size)
        assertTrue(
            "the saved place's circle",
            map.overlays.any {
                it is Polygon &&
                    it.isEnabled &&
                    it.actualPoints.size >= 90
            }
        )
    }

    @Test
    fun settingsPickAnIntervalAndRememberIt() {
        val act = launch()
        act.findViewById<android.view.View>(R.id.btnSettings).performClick()
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        val list: ListView = assertNotNullAnd(dlg.listView)
        val i = UpdateInterval.OPTIONS_MS.indexOf(2000L)
        list.performItemClick(list.adapter.getView(i, null, list), i, list.adapter.getItemId(i))
        assertEquals(2000L, Prefs(ctx).updateIntervalMs)
    }

    private fun at(from: GeoPoint, bearingDeg: Double, m: Double) =
        GeoMath.destination(from.latitude, from.longitude, Math.toRadians(bearingDeg), m).let {
            GeoPoint(it.first, it.second)
        }

    private fun header(act: MainActivity) = act.findViewById<android.widget.TextView>(R.id.tvCenter).text.toString()

    /** Centers the map on [p] at street zoom and lets layout settle so taps map to screen pixels. */
    private fun showAt(act: MainActivity, p: GeoPoint) {
        val map = act.findViewById<MapView>(R.id.map)
        map.controller.setZoom(18.0)
        map.controller.setCenter(p)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun tappingASavedRouteSelectsItAndNearbyTapsAddPointsThatSave() {
        val a = GeoPoint(25.0, 121.5)
        val b = at(a, 90.0, 100.0)
        Store(ctx).saveRoutes(listOf(SavedRoute("R", listOf(a, b), EndMode.ONCE)))
        val act = launch()
        showAt(act, a)
        act.onMapTap(at(a, 90.0, 50.0)) // on the line, between the two points
        assertEquals("\"R\": 2 waypoints", header(act))

        act.onMapTap(at(at(a, 90.0, 20.0), 0.0, 8.0)) // beside the first leg, within 30 m of a
        assertEquals("\"R\": 3 waypoints", header(act))
        val saved = Store(ctx).routes().single()
        assertEquals(3, saved.points.size)
        assertEquals("inserted between the two ends", a, saved.points.first())
        assertEquals(b, saved.points.last())

        act.onMapTap(at(a, 180.0, 300.0)) // far from every point: lets go
        assertEquals("Route: 0 waypoints", header(act))
        assertEquals("the saved route stays", 3, Store(ctx).routes().single().points.size)
    }

    @Test
    fun circleTourPlacesCentersByHandAndCreatesALoop() {
        val c1 = GeoPoint(25.0, 121.5)
        val c2 = at(c1, 90.0, 150.0)
        val act = launch()
        showAt(act, at(c1, 90.0, 75.0))
        act.findViewById<android.view.View>(R.id.btnModeRoute).performClick()
        act.findViewById<android.view.View>(R.id.btnShapes).performClick()
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        val tour = findRadio(dlg.window!!.decorView, Shape.CIRCLE_TOUR.label)
        tour.isChecked = true
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() // dialog buttons post their click
        assertEquals(android.view.View.VISIBLE, act.findViewById<android.view.View>(R.id.tourBar).visibility)

        act.onMapTap(c1)
        act.onMapTap(c2)
        assertEquals(2, Store(ctx).tourCenters().size)
        act.onMapTap(c2) // tapping a center again removes it
        assertEquals(1, Store(ctx).tourCenters().size)
        act.onMapTap(c2)

        act.findViewById<android.view.View>(R.id.btnTourCreate).performClick()
        assertEquals(android.view.View.GONE, act.findViewById<android.view.View>(R.id.tourBar).visibility)
        val n = Regex("""Route: (\d+) waypoints""").find(header(act))!!.groupValues[1].toInt()
        assertTrue("$n waypoints", n > 100)
        assertTrue(act.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnEndLoop).isChecked)
    }

    @Test
    fun shapeChoicesSitInThreeRowsWithCircleTourAndSpiralFirstAndOnlyOnePicked() {
        val act = launch()
        act.findViewById<android.view.View>(R.id.btnModeRoute).performClick()
        act.findViewById<android.view.View>(R.id.btnShapes).performClick()
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        val tour = findRadio(dlg.window!!.decorView, Shape.CIRCLE_TOUR.label)
        val grid = tour.parent.parent as android.view.ViewGroup
        val rows = (0 until grid.childCount).map { r ->
            val row = grid.getChildAt(r) as android.view.ViewGroup
            (0 until row.childCount).map { (row.getChildAt(it) as android.widget.RadioButton).text.toString() }
        }
        assertEquals(3, rows.size)
        assertEquals(listOf(Shape.CIRCLE_TOUR.label, Shape.SPIRAL.label), rows.first())
        assertEquals(Shape.entries.map { it.label }.toSet(), rows.flatten().toSet())

        val all = Shape.entries.map { findRadio(dlg.window!!.decorView, it.label) }
        val spiral = findRadio(dlg.window!!.decorView, Shape.SPIRAL.label)
        spiral.isChecked = true
        assertEquals(listOf(spiral), all.filter { it.isChecked })
        tour.isChecked = true
        assertEquals(listOf(tour), all.filter { it.isChecked })

        // the pick is what gets created
        spiral.isChecked = true
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(Shape.SPIRAL, Prefs(ctx).shape)
        assertTrue(header(act), header(act).startsWith("Route: ") && !header(act).startsWith("Route: 0 "))
    }

    private fun findRadio(v: android.view.View, label: String): android.widget.RadioButton {
        if (v is android.widget.RadioButton && v.text == label) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) runCatching { return findRadio(v.getChildAt(i), label) }
        }
        throw NoSuchElementException(label)
    }

    private fun <T> assertNotNullAnd(v: T?): T {
        assertNotNull(v)
        return v!!
    }
}
