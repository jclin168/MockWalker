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
        tool(act, "GPS update interval…")
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        val list: ListView = assertNotNullAnd(dlg.listView)
        val i = UpdateInterval.OPTIONS_MS.indexOf(2000L)
        list.performItemClick(list.adapter.getView(i, null, list), i, list.adapter.getItemId(i))
        assertEquals(2000L, Prefs(ctx).updateIntervalMs)
    }

    private fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

    /** Opens the tools menu and picks the item labeled [label]. */
    private fun tool(act: MainActivity, label: String) {
        act.findViewById<android.view.View>(R.id.btnSettings).performClick()
        pick(label)
    }

    /** Picks an item of the dialog's list by its label. */
    private fun pick(label: String) {
        val list = (ShadowDialog.getLatestDialog() as AlertDialog).listView
        val i = (0 until list.adapter.count).first { list.adapter.getItem(it).toString() == label }
        list.performItemClick(list.adapter.getView(i, null, list), i, list.adapter.getItemId(i))
        idle()
    }

    /** Fills the latest name prompt and confirms it. */
    private fun answerPrompt(text: String) {
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        val et = findAll(dlg.window!!.decorView).filterIsInstance<android.widget.EditText>().single()
        et.setText(text)
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
    }

    private fun findAll(v: android.view.View): List<android.view.View> =
        listOf(v) +
            if (v is android.view.ViewGroup) {
                (0 until v.childCount).flatMap {
                    findAll(v.getChildAt(it))
                }
            } else {
                emptyList()
            }

    private fun map(act: MainActivity) = act.findViewById<MapView>(R.id.map)

    /** Lines of saved routes drawn on the map (by point count, which the test data keeps distinct). */
    private fun drawnRouteSizes(act: MainActivity) =
        map(act).overlays.filterIsInstance<Polyline>().filter { it.isEnabled }.map { it.actualPoints.size }

    private val a0 = GeoPoint(25.0, 121.5)

    private fun line(n: Int) = List(n) { at(a0, 90.0, it * 20.0) }

    @Test
    fun speedLivesInADialogFromTheToolsMenuAndThePanelLine() {
        val act = launch()
        val speedLine = act.findViewById<android.widget.TextView>(R.id.tvSpeed)
        assertTrue(speedLine.text.toString(), speedLine.text.startsWith("Speed 15.0 km/h"))
        tool(act, "Speed…")
        var dlg = ShadowDialog.getLatestDialog() as AlertDialog
        val slider = findAll(
            dlg.window!!.decorView
        ).filterIsInstance<com.google.android.material.slider.Slider>().single()
        slider.value = 22.5f
        assertEquals(22.5f, Prefs(ctx).speedKph)
        assertTrue(speedLine.text.toString(), speedLine.text.startsWith("Speed 22.5 km/h"))
        val random = findAll(
            dlg.window!!.decorView
        ).filterIsInstance<com.google.android.material.materialswitch.MaterialSwitch>()
            .single { it.text.startsWith("Random") }
        random.isChecked = true
        assertTrue(Prefs(ctx).speedRandom)
        dlg.dismiss()
        // tapping the panel line opens the same dialog
        speedLine.performClick()
        dlg = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dlg.isShowing)
        assertEquals(
            22.5f,
            findAll(dlg.window!!.decorView).filterIsInstance<com.google.android.material.slider.Slider>().single().value
        )
    }

    @Test
    fun onlyRoutesAndLandmarksOfShownProfilesAreDrawn() {
        val store = Store(ctx)
        store.saveProfiles(listOf(Profile(DEFAULT_PROFILE), Profile("Trip", visible = false)))
        store.saveRoutes(
            listOf(
                SavedRoute("Home loop", line(3), EndMode.ONCE),
                SavedRoute("Trip walk", line(5), EndMode.ONCE, profile = "Trip")
            )
        )
        val act = launch()
        assertEquals(listOf(3), drawnRouteSizes(act))
        tool(act, "Profiles…")
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        findAll(dlg.window!!.decorView).filterIsInstance<android.widget.CheckBox>().single {
            it.text.startsWith("Trip")
        }.isChecked =
            true
        assertEquals(listOf(3, 5), drawnRouteSizes(act).sorted())
        assertTrue(Store(ctx).profiles().single { it.name == "Trip" }.visible)
    }

    @Test
    fun importingIntoANewProfileKeepsDefaultAndShowsBoth() {
        Store(ctx).saveRoutes(listOf(SavedRoute("Route 1", line(3), EndMode.ONCE)))
        val file = Transfer.toJson(
            listOf(SavedRoute("Route 1", line(4), EndMode.LOOP)),
            listOf(SavedLandmark("Station", 25.001, 121.5, FavCategory.FLAG))
        )
        val act = launch()
        act.importText(file, "taipei.json")
        idle()
        pick("Into a new profile…")
        answerPrompt("taipei")
        val store = Store(ctx)
        assertEquals(listOf(DEFAULT_PROFILE, "taipei"), store.profiles().map { it.name })
        assertEquals(
            "the user's own route is untouched",
            line(3).size,
            store.routes().single {
                it.profile ==
                    DEFAULT_PROFILE
            }.points.size
        )
        assertEquals(EndMode.LOOP, store.routes().single { it.profile == "taipei" }.endMode)
        assertEquals(setOf("taipei"), store.landmarks().single().profiles)
        // the imported 4-point loop is drawn closed, back to its start: 5 points
        assertEquals(listOf(3, 5), drawnRouteSizes(act).sorted())
    }

    @Test
    fun importingIntoAnExistingProfileRenamesClashesAndABadFileSaysWhy() {
        Store(ctx).saveRoutes(listOf(SavedRoute("Route 1", line(3), EndMode.ONCE)))
        val act = launch()
        act.importText(Transfer.toJson(listOf(SavedRoute("Route 1", line(4), EndMode.ONCE)), emptyList()), "x.json")
        idle()
        pick("Into an existing profile…")
        pick(DEFAULT_PROFILE)
        assertEquals(listOf("Route 1", "Route 1 (2)"), Store(ctx).routes().map { it.name })

        act.importText("""{"hello":1}""", "x.json")
        idle()
        val err = ShadowDialog.getLatestDialog() as AlertDialog
        val msg = findAll(err.window!!.decorView).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
        assertTrue(msg.toString(), msg.any { it.contains("not a Mock Walker export") })
    }

    @Test
    fun exportHoldsTheChosenProfilesOnly() {
        val store = Store(ctx)
        store.saveProfiles(listOf(Profile(DEFAULT_PROFILE), Profile("Trip"), Profile("Work")))
        store.saveRoutes(
            listOf(
                SavedRoute("A", line(2), EndMode.ONCE),
                SavedRoute("B", line(2), EndMode.ONCE, profile = "Trip"),
                SavedRoute("C", line(2), EndMode.ONCE, profile = "Work")
            )
        )
        store.saveLandmarks(
            listOf(
                SavedLandmark("Both", 25.0, 121.5, null, setOf("Trip", "Work")),
                SavedLandmark("Mine", 25.0, 121.6, null, setOf(DEFAULT_PROFILE))
            )
        )
        val parsed = Transfer.parse(launch().exportJson(setOf("Trip", "Work")))
        assertEquals(listOf("B", "C"), parsed.bundle.routes.map { it.name })
        assertEquals(listOf("Both"), parsed.bundle.landmarks.map { it.name })
    }

    @Test
    fun newLandmarksGoIntoTheActiveProfile() {
        val store = Store(ctx)
        store.saveProfiles(listOf(Profile(DEFAULT_PROFILE), Profile("Trip")))
        Prefs(ctx).activeProfile = "Trip"
        val act = launch()
        showAt(act, a0)
        act.findViewById<android.view.View>(R.id.btnModeLandmark).performClick()
        act.onMapTap(a0)
        answerPrompt("Cafe")
        assertEquals(setOf("Trip"), Store(ctx).landmarks().single { it.name == "Cafe" }.profiles)
    }

    @Test
    fun aLandmarkCanBeInSeveralProfiles() {
        val store = Store(ctx)
        store.saveProfiles(listOf(Profile(DEFAULT_PROFILE), Profile("Trip"), Profile("Work")))
        store.saveLandmarks(listOf(SavedLandmark("Cafe", a0.latitude, a0.longitude)))
        val act = launch()
        showAt(act, a0)
        act.onMapTap(a0) // opens the landmark's menu
        pick("Profiles… ($DEFAULT_PROFILE)")
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        val list = dlg.listView
        fun tap(name: String) {
            val i = (0 until list.adapter.count).first { list.adapter.getItem(it).toString() == name }
            list.performItemClick(
                list.getChildAt(i) ?: list.adapter.getView(i, null, list),
                i,
                list.adapter.getItemId(i)
            )
        }
        tap("Trip")
        tap("Work")
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(setOf(DEFAULT_PROFILE, "Trip", "Work"), Store(ctx).landmarks().single().profiles)
    }

    @Test
    fun deletingAProfileFromTheProfilesDialog() {
        val store = Store(ctx)
        store.saveProfiles(listOf(Profile(DEFAULT_PROFILE), Profile("Trip")))
        store.saveRoutes(
            listOf(
                SavedRoute("Keep", line(3), EndMode.ONCE),
                SavedRoute("Gone", line(5), EndMode.ONCE, profile = "Trip")
            )
        )
        val act = launch()
        tool(act, "Profiles…")
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        val deletes = findAll(dlg.window!!.decorView).filterIsInstance<android.widget.Button>().filter {
            it.text ==
                "Delete"
        }
        assertEquals("Default cannot be deleted", listOf(false, true), deletes.map { it.isEnabled })
        deletes[1].performClick()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(listOf(DEFAULT_PROFILE), Store(ctx).profiles().map { it.name })
        assertEquals(listOf("Keep"), Store(ctx).routes().map { it.name })
        assertEquals(listOf(3), drawnRouteSizes(act))
    }

    @Test
    fun hidingTheActiveProfileHandsActiveToAShownOneSoNewItemsStayVisible() {
        val store = Store(ctx)
        store.saveProfiles(listOf(Profile(DEFAULT_PROFILE), Profile("taipei")))
        val act = launch()
        tool(act, "Profiles…")
        var dlg = ShadowDialog.getLatestDialog() as AlertDialog
        fun box(
            name: String
        ) = findAll(dlg.window!!.decorView).filterIsInstance<android.widget.CheckBox>().single {
            it.text.startsWith(name)
        }
        box(DEFAULT_PROFILE).isChecked = false
        idle()
        assertEquals("taipei", Prefs(ctx).activeProfile)
        // the last shown profile cannot be hidden
        box("taipei").isChecked = false
        idle()
        assertTrue(box("taipei").isChecked)
        assertTrue(Store(ctx).profiles().single { it.name == "taipei" }.visible)
        dlg.dismiss()

        showAt(act, a0)
        act.findViewById<android.view.View>(R.id.btnModeLandmark).performClick()
        act.onMapTap(a0)
        answerPrompt("Cafe")
        assertEquals(setOf("taipei"), Store(ctx).landmarks().single().profiles)
        assertEquals("Landmarks: 1", header(act))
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
        button(dlg, "Create").performClick()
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
        button(dlg, "Create").performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(Shape.SPIRAL, Prefs(ctx).shape)
        assertTrue(header(act), header(act).startsWith("Route: ") && !header(act).startsWith("Route: 0 "))
    }

    @Test
    fun circleTourRingFieldsAreSavedAndUsedAndBadOnesKeepTheDialogOpen() {
        val c = GeoPoint(25.0, 121.5)
        val act = launch()
        showAt(act, c)
        act.findViewById<android.view.View>(R.id.btnModeRoute).performClick()
        act.findViewById<android.view.View>(R.id.btnShapes).performClick()
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        findRadio(dlg.window!!.decorView, Shape.CIRCLE_TOUR.label).isChecked = true
        val fields = findAll(dlg.window!!.decorView).filterIsInstance<android.widget.EditText>().filter { it.isShown }
        assertEquals("inner, count, spacing", listOf("15", "2", "20"), fields.map { it.text.toString() })
        fields[1].setText("0")
        button(dlg, "Create").performClick()
        idle()
        assertTrue("0 circles is refused", dlg.isShowing)
        fields[0].setText("10")
        fields[1].setText("3")
        fields[2].setText("5")
        button(dlg, "Create").performClick()
        idle()
        assertTrue(!dlg.isShowing)
        assertEquals(CircleTour.Rings(10.0, 3, 5.0), Prefs(ctx).tourRings)

        act.onMapTap(c)
        act.findViewById<android.view.View>(R.id.btnTourCreate).performClick()
        val n = Regex("""Route: (\d+) waypoints""").find(header(act))!!.groupValues[1].toInt()
        assertEquals(CircleTour.build(listOf(c), CircleTour.Rings(10.0, 3, 5.0)).size, n)
    }

    private fun button(dlg: AlertDialog, label: String) = findAll(dlg.window!!.decorView)
        .filterIsInstance<android.widget.Button>().single { it.text == label }

    @Test
    fun shapesDialogScrollsWithItsButtonsUnderTheChoicesAndABadSizeKeepsItOpen() {
        val act = launch()
        act.findViewById<android.view.View>(R.id.btnModeRoute).performClick()
        act.findViewById<android.view.View>(R.id.btnShapes).performClick()
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue("no stock buttons below the scroll", dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.isShown != true)
        val create = button(dlg, "Create")
        val cancel = button(dlg, "Cancel")
        var p: android.view.ViewParent? = create.parent
        while (p != null && p !is android.widget.ScrollView) p = p.parent
        assertTrue("Create is inside the scroll", p is android.widget.ScrollView)
        assertTrue(
            findRadio(dlg.window!!.decorView, Shape.SPIRAL.label).textSize <
                android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_SP,
                    14f,
                    act.resources.displayMetrics
                )
        )

        findRadio(dlg.window!!.decorView, Shape.SPIRAL.label).isChecked = true
        val size = findAll(dlg.window!!.decorView).filterIsInstance<android.widget.EditText>().first { it.isShown }
        size.setText("1")
        create.performClick()
        idle()
        assertTrue("a bad size keeps the dialog open", dlg.isShowing)
        cancel.performClick()
        idle()
        assertTrue(!dlg.isShowing)
        assertEquals("Route: 0 waypoints", header(act))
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
