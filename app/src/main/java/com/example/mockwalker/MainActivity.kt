package com.example.mockwalker

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.mockwalker.databinding.ActivityMainBinding
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline

private val WALK_COLOR = Color.rgb(229, 57, 53) // the walker and whatever it is walking
private val DRAFT_COLOR = Color.rgb(30, 136, 229) // a route or circle being drawn
private val SAVED_COLOR = Color.argb(170, 0, 137, 123) // saved routes and places, always shown
private val SELECTED_COLOR = Color.rgb(255, 143, 0) // the saved route or place picked for editing and walking

/** Taps within this distance of a selected route's waypoints add a point; farther ones deselect it. */
private const val ADD_POINT_RADIUS_M = 30.0

class MainActivity : AppCompatActivity() {

    private enum class Mode { CIRCLE, ROUTE, LANDMARK }

    private data class LibItem(val title: String, val subtitle: String)

    private lateinit var b: ActivityMainBinding
    private lateinit var store: Store
    private lateinit var prefs: Prefs
    private lateinit var icons: MarkerIcons
    private lateinit var layers: MapLayers
    private lateinit var landmarkUi: LandmarksDialog
    private lateinit var circle: Polygon
    private lateinit var polyline: Polyline
    private lateinit var centerMarker: Marker
    private lateinit var walkerMarker: Marker
    private val waypointMarkers = mutableListOf<Marker>()

    // the walk running in the service, drawn apart from the editor so editing never touches it
    private lateinit var activeCircle: Polygon
    private lateinit var activeSlot: Polyline // only marks the z-order slot for activeLines
    private val activeLines = mutableListOf<Polyline>()
    private var activeWalk: ActiveWalk? = null
    private var handOffDraft = false // clear the editor once the started route is running

    private var landmarks = listOf<SavedLandmark>()
    private val landmarkMarkers = mutableListOf<Marker>()

    private var mode = Mode.CIRCLE
    private var center: GeoPoint? = null
    private val draft = RouteDraft()

    /** The saved route or place on the map that is being edited (and walked by Start); edits save to it. */
    private sealed interface Selection {
        val name: String

        data class Route(override val name: String) : Selection

        data class Place(override val name: String) : Selection
    }

    private var selection: Selection? = null

    /** Placing Circle tour centers: map taps add or remove centers until Create tour or Cancel. */
    private var pickingTour = false
    private val tourCenters = mutableListOf<GeoPoint>()
    private val tourOverlays = mutableListOf<org.osmdroid.views.overlay.Overlay>()
    private var savedRoutes = listOf<SavedRoute>()
    private var savedPlaces = listOf<SavedPlace>()
    private val savedOverlays = mutableListOf<org.osmdroid.views.overlay.Overlay>()
    private val routeLines = mutableListOf<Polyline>() // one per stroke, drawn where `polyline` sits

    private var running = false

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result[Manifest.permission.ACCESS_FINE_LOCATION] != true) {
                toast("Location permission is required to run the mock service")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // osmdroid needs a user agent and a writable cache before the MapView is created
        Configuration.getInstance().apply {
            userAgentValue = Geocoder.USER_AGENT
            val base = File(cacheDir, "osmdroid").apply { mkdirs() }
            osmdroidBasePath = base
            osmdroidTileCache = File(base, "tiles").apply { mkdirs() }
        }

        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        store = Store(this)
        prefs = Prefs(this)
        icons = MarkerIcons(resources)
        landmarkUi = LandmarksDialog(this, store, { landmarks }, ::reloadLandmarks) { p ->
            b.map.controller.setZoom(18.0)
            b.map.controller.animateTo(p)
        }

        setupMap()
        setupControls()
        observeState()

        if (!hasLocationPermission()) requestPermissions()
    }

    // ---------- map ----------

    private fun setupMap() {
        layers = MapLayers(b.map, this)
        applyMapType(prefs.mapType)
        b.map.setMultiTouchControls(true)
        b.map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        b.map.controller.setZoom(18.0)
        b.map.controller.setCenter(initialPoint())

        activeCircle = Polygon().apply {
            fillPaint.color = Color.argb(35, 229, 57, 53)
            outlinePaint.color = WALK_COLOR
            outlinePaint.strokeWidth = 5f
            isEnabled = false
        }
        activeSlot = Polyline().apply { isEnabled = false }
        circle = Polygon().apply {
            fillPaint.color = Color.argb(45, 30, 136, 229)
            outlinePaint.color = Color.rgb(30, 136, 229)
            outlinePaint.strokeWidth = 4f
            isEnabled = false
        }
        polyline = Polyline().apply {
            outlinePaint.color = Color.rgb(30, 136, 229)
            outlinePaint.strokeWidth = 8f
            isEnabled = false
        }
        centerMarker = Marker(b.map).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            isEnabled = false
        }
        myLocationMarker = Marker(b.map).apply {
            icon = icons.dot(Color.rgb(25, 118, 210), 18)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            title = "My GPS location"
            isEnabled = false
        }
        walkerMarker = Marker(b.map).apply {
            icon = icons.walkerArrow(WALK_COLOR, 26)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            isFlat = true
            isEnabled = false
        }

        val events = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                onMapTap(p)
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean = false
        })

        // events overlay goes last so it is on top and receives taps first
        b.map.overlays.addAll(
            listOf(activeCircle, activeSlot, circle, polyline, centerMarker, myLocationMarker, walkerMarker, events)
        )
        reloadLandmarks()
        reloadSaved()
        tourCenters.addAll(store.tourCenters())
    }

    // ---------- circle tour centers ----------

    private fun startTourPicking() {
        pickingTour = true
        draft.cancelPlacing()
        showTourBar(true)
        refreshAll()
    }

    private fun stopTourPicking() {
        if (!pickingTour) return
        pickingTour = false
        showTourBar(false)
        refreshAll()
    }

    private fun showTourBar(on: Boolean) {
        val routeRows = if (on) View.GONE else View.VISIBLE
        b.endGroup.visibility = routeRows
        b.routeRowEdit.visibility = routeRows
        b.routeRowTransform.visibility = routeRows
        b.tourBar.visibility = if (on) View.VISIBLE else View.GONE
    }

    /** A tap on a center removes it; anywhere else adds one (on a landmark, exactly there). */
    private fun onTourTap(p: GeoPoint) {
        val proj = b.map.projection
        val tap = proj.toPixels(p, null)
        val hit = tourCenters.indices
            .map { i -> i to proj.toPixels(tourCenters[i], null) }
            .map { (i, pt) -> i to hypot((pt.x - tap.x).toDouble(), (pt.y - tap.y).toDouble()) }
            .filter { it.second <= dp(16) }
            .minByOrNull { it.second }
            ?.first
        if (hit != null) {
            tourCenters.removeAt(hit)
        } else {
            tourCenters.add(landmarkAt(p)?.let { GeoPoint(it.lat, it.lon) } ?: p)
        }
        store.saveTourCenters(tourCenters)
        refreshAll()
    }

    private fun tourCentersInView(): List<GeoPoint> {
        val box = b.map.boundingBox
        return tourCenters.filter { box.contains(it) }
    }

    private fun createTour() {
        val pts = CircleTour.build(tourCentersInView())
        if (pts.size < 2) {
            toast("Tap the map to place circle centers first, or pan and zoom so they show")
            return
        }
        detachRoute()
        checkEndMode(Shape.CIRCLE_TOUR.endMode)
        draft.replace(pts, emptySet(), Shape.CIRCLE_TOUR.label)
        stopTourPicking()
    }

    private fun clearTourCenters() {
        if (tourCenters.isEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setMessage("Remove all ${tourCenters.size} circle centers?")
            .setPositiveButton("Remove") { _, _ ->
                tourCenters.clear()
                store.saveTourCenters(tourCenters)
                refreshAll()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** While placing centers: each center as a dot with its 40 m and 20 m circles. */
    private fun redrawTourCenters() {
        tourOverlays.forEach { b.map.overlays.remove(it) }
        tourOverlays.clear()
        if (!pickingTour || mode != Mode.ROUTE) return
        val ringColor = Color.argb(200, 216, 27, 96)
        val rings = tourCenters.flatMap { c ->
            listOf(CircleTour.OUTER_M, CircleTour.INNER_M).map { r ->
                Polygon().apply {
                    fillPaint.color = Color.TRANSPARENT
                    outlinePaint.color = ringColor
                    outlinePaint.strokeWidth = 3f
                    points = GeoMath.circlePoints(c.latitude, c.longitude, r)
                }
            }
        }
        val dots = tourCenters.map { c ->
            Marker(b.map).apply {
                position = c
                icon = icons.dot(Color.rgb(216, 27, 96), 16)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                setInfoWindow(null)
            }
        }
        b.map.overlays.addAll(b.map.overlays.indexOf(polyline) + 1, rings)
        b.map.overlays.addAll(b.map.overlays.indexOf(walkerMarker), dots)
        tourOverlays += rings
        tourOverlays += dots
        b.map.invalidate()
    }

    // ---------- saved routes and places on the map ----------

    /** Draws every saved route and place except the selected one, which the editor shows highlighted. */
    private fun reloadSaved() {
        savedRoutes = store.routes()
        savedPlaces = store.places()
        savedOverlays.forEach { b.map.overlays.remove(it) }
        savedOverlays.clear()
        val sel = selection
        savedPlaces.filterNot { sel is Selection.Place && sel.name == it.name }.forEach { pl ->
            savedOverlays += Polygon().apply {
                fillPaint.color = Color.argb(20, 0, 137, 123)
                outlinePaint.color = SAVED_COLOR
                outlinePaint.strokeWidth = 4f
                points = GeoMath.circlePoints(pl.lat, pl.lon, pl.radiusM.toDouble())
            }
        }
        savedRoutes.filterNot { sel is Selection.Route && sel.name == it.name }.forEach { r ->
            RoutePath(r.points, r.endMode, r.breaks).strokes.forEach { stroke ->
                savedOverlays += Polyline().apply {
                    outlinePaint.color = SAVED_COLOR
                    outlinePaint.strokeWidth = 6f
                    setPoints(stroke)
                }
            }
        }
        // below everything else drawn, above the map tiles and hybrid labels
        b.map.overlays.addAll(b.map.overlays.indexOf(activeCircle), savedOverlays)
        b.map.invalidate()
    }

    /** The saved route or place drawn under [p] (within a finger's width of its line), nearest first. */
    private fun savedAt(p: GeoPoint): Any? {
        val proj = b.map.projection
        val tap = proj.toPixels(p, null)
        val tol = dp(16).toDouble()
        fun px(g: GeoPoint) = proj.toPixels(g, null).let { it.x.toDouble() to it.y.toDouble() }
        fun segDist(a: Pair<Double, Double>, c: Pair<Double, Double>): Double {
            val dx = c.first - a.first
            val dy = c.second - a.second
            val len2 = dx * dx + dy * dy
            val t = if (len2 ==
                0.0
            ) {
                0.0
            } else {
                (((tap.x - a.first) * dx + (tap.y - a.second) * dy) / len2).coerceIn(0.0, 1.0)
            }
            return hypot(a.first + t * dx - tap.x, a.second + t * dy - tap.y)
        }
        var best: Any? = null
        var bestD = tol
        val sel = selection
        for (r in savedRoutes) {
            if (sel is Selection.Route && sel.name == r.name) continue
            val strokes = RoutePath(r.points, r.endMode, r.breaks).strokes.ifEmpty { listOf(r.points) }
            for (stroke in strokes) {
                val pts = stroke.map(::px)
                val d = if (pts.size ==
                    1
                ) {
                    segDist(pts[0], pts[0])
                } else {
                    pts.zipWithNext(::segDist).minOrNull() ?: continue
                }
                if (d < bestD) {
                    best = r
                    bestD = d
                }
            }
        }
        for (pl in savedPlaces) {
            if (sel is Selection.Place && sel.name == pl.name) continue
            val c = px(GeoPoint(pl.lat, pl.lon))
            val edge = GeoMath.destination(pl.lat, pl.lon, PI / 2, pl.radiusM.toDouble()).let {
                px(GeoPoint(it.first, it.second))
            }
            val rPx = hypot(edge.first - c.first, edge.second - c.second)
            val fromCenter = hypot(tap.x - c.first, tap.y - c.second)
            val d = minOf(abs(fromCenter - rPx), fromCenter)
            if (d < bestD) {
                best = pl
                bestD = d
            }
        }
        return best
    }

    /** Picks a saved route or place: it is highlighted, edits save to it, and Start walks it. */
    private fun select(item: Any, zoom: Boolean) {
        // picking a route replaces the editor; don't drop a route that was drawn but never saved
        if (item is SavedRoute && selection !is Selection.Route && draft.points.isNotEmpty()) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Discard the unsaved route?")
                .setMessage(
                    "The route being drawn (${draft.points.size} waypoints) is not saved. Save it first to keep it."
                )
                .setPositiveButton("Discard") { _, _ ->
                    draft.clear()
                    select(item, zoom)
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        deselect()
        when (item) {
            is SavedRoute -> {
                b.modeGroup.check(R.id.btnModeRoute)
                checkEndMode(item.endMode)
                draft.replace(item.points, item.breaks, item.name)
                selection = Selection.Route(item.name)
                reloadSaved()
                refreshAll()
                if (zoom) zoomToPoints(item.points)
                toast(
                    "\"${item.name}\" selected. Drag a point to move it, tap it to delete, tap near the route to add one"
                )
            }
            is SavedPlace -> {
                b.modeGroup.check(R.id.btnModeCircle)
                val gp = GeoPoint(item.lat, item.lon)
                selectCenter(gp) // first, so the new radius does not resize a circle being walked
                b.sliderRadius.value = item.radiusM.toFloat().coerceIn(1f, 1000f)
                selection = Selection.Place(item.name)
                reloadSaved()
                refreshAll()
                if (zoom) {
                    b.map.controller.setZoom(18.0)
                    b.map.controller.animateTo(gp)
                }
            }
        }
    }

    /** Lets go of the selected route or place; the editor empties, the saved copy stays on the map. */
    private fun deselect() {
        when (selection) {
            is Selection.Route -> draft.clear()
            is Selection.Place -> center = null
            null -> return
        }
        selection = null
        reloadSaved()
        refreshAll()
    }

    /** Keeps the editor's copy but stops saving edits to the selected route (before replacing the draft). */
    private fun detachRoute() {
        if (selection !is Selection.Route) return
        selection = null
        reloadSaved()
    }

    /** Writes the editor's state back to the selected route or place. */
    private fun saveSelection() {
        when (val s = selection) {
            // an emptied route keeps its last points; deleting a route is done from the Routes list
            is Selection.Route -> if (draft.points.isNotEmpty()) {
                store.upsertRoute(SavedRoute(s.name, draft.points.toList(), endMode(), draft.breaks.toSet()))
            }
            is Selection.Place -> center?.let {
                store.upsertPlace(SavedPlace(s.name, it.latitude, it.longitude, radiusM().roundToInt()))
            }
            null -> return
        }
        savedRoutes = store.routes()
        savedPlaces = store.places()
    }

    /** The draft waypoint under [p], nearest first. */
    private fun waypointAt(p: GeoPoint): Int? {
        val proj = b.map.projection
        val tap = proj.toPixels(p, null)
        return draft.points.indices
            .map { i -> i to proj.toPixels(draft.points[i], null) }
            .map { (i, pt) -> i to hypot((pt.x - tap.x).toDouble(), (pt.y - tap.y).toDouble()) }
            // about the drawn dot (18 dp): wider would swallow the taps meant to add a point next to it
            .filter { it.second <= dp(10) }
            .minByOrNull { it.second }
            ?.first
    }

    private fun showWaypoint(i: Int) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Waypoint ${i + 1}")
            .setMessage("Long-press and drag a point to move it.")
            .setPositiveButton("Delete point") { _, _ ->
                draft.removeAt(i)
                saveSelection()
                refreshAll()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- map type ----------

    private fun applyMapType(type: MapType) {
        prefs.mapType = type
        layers.apply(type)
    }

    /** How often the mocked position is sent; a running walk switches at once. */
    private fun showSettings() {
        val options = MockLocationService.INTERVALS_MS
        val current = options.indexOf(prefs.updateIntervalMs).let {
            if (it >= 0) it else options.indexOf(MockLocationService.DEFAULT_INTERVAL_MS)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("GPS update interval")
            .setSingleChoiceItems(options.map { "$it ms" }.toTypedArray(), current) { d, i ->
                prefs.updateIntervalMs = options[i]
                if (running) {
                    startService(
                        Intent(this, MockLocationService::class.java)
                            .setAction(MockLocationService.ACTION_UPDATE)
                            .putExtra(MockLocationService.EXTRA_INTERVAL_MS, options[i])
                    )
                }
                d.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMapTypes() {
        val types = MapType.entries
        MaterialAlertDialogBuilder(this)
            .setTitle("Map type")
            .setSingleChoiceItems(types.map { it.label }.toTypedArray(), types.indexOf(prefs.mapType)) { d, i ->
                applyMapType(types[i])
                d.dismiss()
            }
            .show()
    }

    // ---------- my location ----------

    private lateinit var myLocationMarker: Marker

    /** Centers the map on the phone's current GPS fix (the mocked one while a walk is running). */
    @SuppressLint("MissingPermission")
    private fun goToMyLocation() {
        if (!hasLocationPermission()) {
            requestPermissions()
            return
        }
        val fused = LocationServices.getFusedLocationProviderClient(this)
        val cts = CancellationTokenSource()
        toast("Locating…")
        fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    showMyLocation(GeoPoint(loc.latitude, loc.longitude))
                } else {
                    lastKnownLocation()?.let { showMyLocation(it) } ?: toast("No GPS fix yet, try again outdoors")
                }
            }
            .addOnFailureListener {
                lastKnownLocation()?.let { showMyLocation(it) } ?: toast("Location unavailable: ${it.message}")
            }
    }

    private fun showMyLocation(p: GeoPoint) {
        myLocationMarker.position = p
        myLocationMarker.isEnabled = true
        if (b.map.zoomLevelDouble < 17.0) b.map.controller.setZoom(18.0)
        b.map.controller.animateTo(p)
    }

    private fun initialPoint(): GeoPoint =
        lastKnownLocation() ?: GeoPoint(25.0330, 121.5654) // fallback view until the user picks a spot

    private fun lastKnownLocation(): GeoPoint? {
        if (hasLocationPermission()) {
            try {
                val lm = getSystemService(LOCATION_SERVICE) as LocationManager
                for (p in listOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER
                )) {
                    lm.getLastKnownLocation(p)?.let { return GeoPoint(it.latitude, it.longitude) }
                }
            } catch (_: SecurityException) {
            }
        }
        return null
    }

    private fun onMapTap(p: GeoPoint) {
        if (pickingTour) {
            onTourTap(p)
            return
        }
        if (mode == Mode.ROUTE && draft.placing != null) {
            // a tapped landmark is a handy anchor, put the path's center on it
            placePath(landmarkAt(p)?.let { GeoPoint(it.lat, it.lon) } ?: p)
            return
        }
        landmarkAt(p)?.let {
            showLandmark(it)
            return
        }
        if (mode == Mode.ROUTE) {
            waypointAt(p)?.let {
                showWaypoint(it)
                return
            }
        }
        if (selection is Selection.Route) {
            // near the selected route adds a point to it, anywhere else lets it go
            val i = draft.insertionIndex(p, endMode(), ADD_POINT_RADIUS_M)
            if (i == null) {
                deselect()
            } else {
                draft.insertAt(i, p)
                saveSelection()
                refreshAll()
            }
            return
        }
        // a route being drawn keeps taking points even over saved ones
        val drawing = mode == Mode.ROUTE && draft.points.isNotEmpty()
        if (!drawing) {
            savedAt(p)?.let {
                select(it, zoom = false)
                return
            }
        }
        when (mode) {
            Mode.CIRCLE -> {
                deselect()
                selectCenter(p)
            }
            Mode.ROUTE -> {
                draft.add(p)
                refreshAll()
            }
            Mode.LANDMARK -> addLandmark(p, null)
        }
    }

    private fun selectCenter(p: GeoPoint) {
        center = p
        centerMarker.position = p
        refreshAll()
    }

    private fun refreshAll() {
        updatePathButtons()
        redrawCircle()
        redrawRoute()
        redrawTourCenters()
        updateHeader()
        updateStatus()
    }

    private fun redrawCircle() {
        val c = center
        // the running circle is drawn by renderWalk, skip the identical draft on top of it
        val show = mode == Mode.CIRCLE && c != null && (activeWalk as? ActiveWalk.Circle)?.center != c
        centerMarker.isEnabled = show
        circle.isEnabled = show
        if (show && c != null) {
            val picked = selection is Selection.Place
            circle.outlinePaint.color = if (picked) SELECTED_COLOR else DRAFT_COLOR
            circle.outlinePaint.strokeWidth = if (picked) 7f else 4f
            circle.setPoints(GeoMath.circlePoints(c.latitude, c.longitude, radiusM()))
        }
        b.map.invalidate()
    }

    private fun redrawRoute() {
        waypointMarkers.forEach { b.map.overlays.remove(it) }
        waypointMarkers.clear()
        routeLines.forEach { b.map.overlays.remove(it) }
        routeLines.clear()
        if (mode != Mode.ROUTE) b.map.invalidate()

        val show = mode == Mode.ROUTE
        polyline.isEnabled = false // only marks the z-order slot for routeLines
        if (show) {
            redrawRouteLines()
            val insertAt = b.map.overlays.indexOf(walkerMarker) // keep the walker on top
            draft.points.forEachIndexed { i, p ->
                val m = Marker(b.map).apply {
                    position = p
                    icon = icons.numberedDot(i + 1, if (i == 0) Color.rgb(67, 160, 71) else Color.rgb(251, 140, 0))
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    setInfoWindow(null)
                    // long-press and drag moves the point; the line follows while dragging
                    isDraggable = true
                    setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                        override fun onMarkerDragStart(marker: Marker) {}

                        override fun onMarkerDrag(marker: Marker) {
                            draft.movePoint(i, marker.position)
                            redrawRouteLines()
                        }

                        override fun onMarkerDragEnd(marker: Marker) {
                            draft.movePoint(i, marker.position)
                            saveSelection()
                            refreshAll()
                        }
                    })
                }
                b.map.overlays.add(insertAt + waypointMarkers.size, m)
                waypointMarkers.add(m)
            }
        }
        b.map.invalidate()
    }

    /** The draft's lines only, so a point being dragged keeps its marker. */
    private fun redrawRouteLines() {
        routeLines.forEach { b.map.overlays.remove(it) }
        routeLines.clear()
        val picked = selection is Selection.Route
        val lineAt = b.map.overlays.indexOf(polyline) + 1
        currentPath().strokes.forEach { stroke ->
            val line = Polyline().apply {
                outlinePaint.color = if (picked) SELECTED_COLOR else DRAFT_COLOR
                outlinePaint.strokeWidth = if (picked) 11f else 8f
                setPoints(stroke)
            }
            b.map.overlays.add(lineAt + routeLines.size, line)
            routeLines.add(line)
        }
        b.map.invalidate()
    }

    private fun currentPath() = draft.toPath(endMode())

    private fun endMode() = when (b.endGroup.checkedButtonId) {
        R.id.btnEndPingPong -> EndMode.PING_PONG
        R.id.btnEndLoop -> EndMode.LOOP
        R.id.btnEndRandom -> EndMode.RANDOM
        else -> EndMode.ONCE
    }

    // ---------- controls ----------

    private fun radiusM() = b.sliderRadius.value.toDouble()
    private fun speedKph() = b.sliderSpeed.value.toDouble()
    private fun speedRandom() = b.switchRandomSpeed.isChecked
    private fun gpsDrift() = b.switchGpsDrift.isChecked

    private fun setupControls() {
        b.modeGroup.check(R.id.btnModeCircle)
        b.endGroup.check(R.id.btnEndOnce)

        b.modeGroup.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                setMode(
                    when (id) {
                        R.id.btnModeRoute -> Mode.ROUTE
                        R.id.btnModeLandmark -> Mode.LANDMARK
                        else -> Mode.CIRCLE
                    }
                )
            }
        }
        b.endGroup.addOnButtonCheckedListener { _, _, checked ->
            if (checked) {
                saveSelection()
                redrawRoute()
                updateStatus()
            }
        }
        // last session's values; snapped onto each slider's grid
        for ((slider, v) in listOf(b.sliderSpeed to prefs.speedKph, b.sliderRadius to prefs.radiusM)) {
            slider.value = Prefs.snapToSlider(v, slider.stepSize, slider.valueFrom, slider.valueTo)
        }
        b.switchRandomSpeed.isChecked = prefs.speedRandom
        b.switchGpsDrift.isChecked = prefs.gpsDrift

        b.sliderRadius.addOnChangeListener { _, _, _ -> onParamsChanged() }
        b.sliderSpeed.addOnChangeListener { _, _, _ -> onParamsChanged() }
        b.switchRandomSpeed.setOnCheckedChangeListener { _, _ -> onParamsChanged() }
        b.switchGpsDrift.setOnCheckedChangeListener { _, _ -> onParamsChanged() }

        b.btnStart.setOnClickListener { if (running) stopMock() else startMock() }
        b.btnSearch.setOnClickListener { doSearch() }
        b.etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                doSearch()
                true
            } else {
                false
            }
        }
        b.btnCollapse.setOnClickListener {
            val open = b.panelBody.visibility == View.VISIBLE
            b.panelBody.visibility = if (open) View.GONE else View.VISIBLE
            b.btnCollapse.text = if (open) "▴" else "▾"
        }

        // library
        b.btnSavePlace.setOnClickListener { savePlace() }
        b.btnPlaces.setOnClickListener { showPlaces() }
        b.btnUndo.setOnClickListener {
            draft.undo()
            saveSelection()
            refreshAll()
        }
        b.btnClear.setOnClickListener {
            // clears the editor only; a selected route stays saved
            detachRoute()
            draft.clear()
            refreshAll()
        }
        b.btnSaveRoute.setOnClickListener { saveRoute() }
        b.btnRoutes.setOnClickListener { showRoutes() }
        b.btnShapes.setOnClickListener { ShapesDialog(this, prefs, ::applyShape).show() }
        b.btnMovePath.setOnClickListener { togglePlacing(RouteDraft.Placing.MOVE) }
        b.btnCutPath.setOnClickListener { cutPath() }
        b.btnPastePath.setOnClickListener { togglePlacing(RouteDraft.Placing.PASTE) }
        b.btnRotatePath.setOnClickListener { showRotate() }
        b.btnLandmarks.setOnClickListener { landmarkUi.show() }
        b.btnTourCreate.setOnClickListener { createTour() }
        b.btnTourCancel.setOnClickListener { stopTourPicking() }
        b.btnTourClear.setOnClickListener { clearTourCenters() }
        b.btnMyLocation.setOnClickListener { goToMyLocation() }
        b.btnMapType.setOnClickListener { showMapTypes() }
        b.btnSettings.setOnClickListener { showSettings() }

        setMode(Mode.CIRCLE)
        onParamsChanged()
    }

    private fun setMode(m: Mode) {
        if ((selection is Selection.Route && m != Mode.ROUTE) || (selection is Selection.Place && m != Mode.CIRCLE)) {
            mode = m
            deselect()
        }
        if (m != Mode.ROUTE && pickingTour) {
            pickingTour = false
            showTourBar(false)
        }
        mode = m
        draft.cancelPlacing()
        b.circleGroup.visibility = if (m == Mode.CIRCLE) View.VISIBLE else View.GONE
        b.routeGroup.visibility = if (m == Mode.ROUTE) View.VISIBLE else View.GONE
        b.landmarkGroup.visibility = if (m == Mode.LANDMARK) View.VISIBLE else View.GONE
        refreshAll()
    }

    private fun onParamsChanged() {
        val r = radiusM()
        val v = speedKph()
        prefs.radiusM = r.toFloat()
        prefs.speedKph = v.toFloat()
        prefs.speedRandom = speedRandom()
        prefs.gpsDrift = gpsDrift()
        b.tvRadius.text = String.format(Locale.US, "Radius: %.0f m", r)
        if (selection is Selection.Place) saveSelection()
        renderSpeed()
        redrawCircle()
        updateStatus()
        if (running) {
            val update = Intent(this, MockLocationService::class.java)
                .setAction(MockLocationService.ACTION_UPDATE)
                .putExtra(MockLocationService.EXTRA_SPEED_KPH, v)
                .putExtra(MockLocationService.EXTRA_SPEED_RANDOM, speedRandom())
                .putExtra(MockLocationService.EXTRA_GPS_DRIFT, gpsDrift())
            // radius edits the running circle only while the draft is still that circle
            val w = activeWalk
            if (w is ActiveWalk.Circle && center == w.center) {
                update.putExtra(MockLocationService.EXTRA_RADIUS_M, r)
            }
            startService(update)
        }
    }

    /** Chosen speed, plus the live one while a random-speed walk is running. */
    private fun renderSpeed() {
        var text = String.format(Locale.US, "%.1f km/h", speedKph())
        if (speedRandom()) text += " ±5"
        if (running && speedRandom()) {
            text += String.format(Locale.US, " (now %.1f)", MockState.currentSpeedKph.value)
        }
        b.tvSpeed.text = text
    }

    private fun updateHeader() {
        b.tvCenter.text = when (mode) {
            Mode.CIRCLE -> (selection as? Selection.Place)?.let { "Place \"${it.name}\"" }
                ?: center?.let { String.format(Locale.US, "Center: %.6f, %.6f", it.latitude, it.longitude) }
                ?: "Tap the map to choose a location"
            Mode.ROUTE -> when {
                pickingTour -> "Circle tour: ${tourCenters.size} centers"
                selection is Selection.Route -> "\"${selection?.name}\": ${draft.points.size} waypoints"
                else -> "Route: ${draft.points.size} waypoints"
            }
            Mode.LANDMARK -> "Landmarks: ${landmarks.size}"
        }
    }

    private fun updateStatus() {
        val v = speedKph()
        val walking = when (val w = activeWalk) {
            is ActiveWalk.Route ->
                if (w.path.endMode == EndMode.RANDOM) {
                    "Random walk inside the red area"
                } else if (MockState.arrived.value) {
                    "Arrived at route end. Location is held until you stop."
                } else {
                    String.format(Locale.US, "Walking the red route, %.0f m", w.path.totalM)
                }
            is ActiveWalk.Circle -> String.format(Locale.US, "Walking the red circle, radius %.0f m", w.radiusM)
            null -> null
        }
        val draft = when (mode) {
            Mode.CIRCLE -> {
                val circ = 2 * PI * radiusM()
                String.format(Locale.US, "Circumference %.0f m, one lap %s", circ, mmss(circ / (v / 3.6)))
            }
            Mode.ROUTE ->
                if (pickingTour) {
                    "Tap the map to add a circle center, tap one to remove it, then Create tour"
                } else if (draft.placing == RouteDraft.Placing.MOVE) {
                    "Tap the map or search a place to move the route's center there"
                } else if (draft.placing == RouteDraft.Placing.PASTE) {
                    "Tap the map or search a place to paste the route centered there"
                } else if (endMode() == EndMode.RANDOM) {
                    if (draft.points.size < 3) {
                        "Tap the map to outline an area with at least 3 waypoints"
                    } else {
                        String.format(
                            Locale.US,
                            "Area %.0f m², random walk, new direction about every 5 s",
                            AreaWalker.areaM2(draft.points)
                        )
                    }
                } else if (draft.points.size < 2) {
                    if (activeWalk != null) {
                        "Tap the map to draw another route"
                    } else {
                        "Tap the map to add at least 2 waypoints"
                    }
                } else {
                    val len = currentPath().totalM
                    String.format(Locale.US, "Length %.0f m, one pass %s", len, mmss(len / (v / 3.6)))
                }
            Mode.LANDMARK -> "Tap the map to add a landmark, tap a landmark for options"
        }
        b.tvStatus.text = if (walking == null) draft else "$walking\n$draft"
    }

    private fun mmss(sec: Double): String {
        val s = sec.roundToInt()
        return String.format(Locale.US, "%d min %02d s", s / 60, s % 60)
    }

    // ---------- start / stop ----------

    private fun startMock() {
        if (!hasLocationPermission()) {
            requestPermissions()
            toast("Grant location permission, then tap Start again")
            return
        }
        val intent = Intent(this, MockLocationService::class.java)
            .setAction(MockLocationService.ACTION_START)
            .putExtra(MockLocationService.EXTRA_SPEED_KPH, speedKph())
            .putExtra(MockLocationService.EXTRA_SPEED_RANDOM, speedRandom())
            .putExtra(MockLocationService.EXTRA_GPS_DRIFT, gpsDrift())
            .putExtra(MockLocationService.EXTRA_INTERVAL_MS, prefs.updateIntervalMs)

        when (mode) {
            Mode.CIRCLE -> {
                val c = center
                if (c == null) {
                    toast("Tap the map to choose a location first")
                    return
                }
                intent.putExtra(MockLocationService.EXTRA_MODE, "circle")
                    .putExtra(MockLocationService.EXTRA_LAT, c.latitude)
                    .putExtra(MockLocationService.EXTRA_LON, c.longitude)
                    .putExtra(MockLocationService.EXTRA_RADIUS_M, radiusM())
            }
            Mode.LANDMARK -> {
                toast("Switch to Circle or Route to start walking")
                return
            }
            Mode.ROUTE -> {
                if (draft.points.size < 2) {
                    toast("Add at least 2 waypoints")
                    return
                }
                if (endMode() == EndMode.RANDOM && draft.points.size < 3) {
                    toast("A random-walk area needs at least 3 waypoints")
                    return
                }
                handOffDraft = true
                intent.putExtra(MockLocationService.EXTRA_MODE, "route")
                    .putExtra(
                        MockLocationService.EXTRA_PATH_LATS,
                        DoubleArray(draft.points.size) { draft.points[it].latitude }
                    )
                    .putExtra(
                        MockLocationService.EXTRA_PATH_LONS,
                        DoubleArray(draft.points.size) { draft.points[it].longitude }
                    )
                    .putExtra(MockLocationService.EXTRA_END_MODE, endMode().ordinal)
                    .putExtra(MockLocationService.EXTRA_PATH_BREAKS, draft.breaks.toIntArray())
            }
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopMock() {
        stopService(Intent(this, MockLocationService::class.java))
    }

    // ---------- state from service ----------

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { MockState.running.collect { renderRunning(it) } }
                launch { MockState.position.collect { renderWalker(it) } }
                launch { MockState.currentSpeedKph.collect { renderSpeed() } }
                launch { MockState.walk.collect { renderWalk(it) } }
                launch { MockState.arrived.collect { updateStatus() } }
                launch {
                    MockState.error.collect { msg ->
                        if (msg != null) {
                            handOffDraft = false
                            showError(msg)
                            MockState.error.value = null
                        }
                    }
                }
            }
        }
    }

    private fun renderRunning(isRunning: Boolean) {
        running = isRunning
        b.btnStart.text = if (isRunning) "Stop" else "Start"
        if (!isRunning) {
            walkerMarker.isEnabled = false
            b.map.invalidate()
        }
        renderSpeed()
        updateStatus()
    }

    /** Draws the running walk in red; it stays until the service stops, whatever the editor does. */
    private fun renderWalk(w: ActiveWalk?) {
        activeWalk = w
        activeLines.forEach { b.map.overlays.remove(it) }
        activeLines.clear()
        activeCircle.isEnabled = w is ActiveWalk.Circle
        when (w) {
            is ActiveWalk.Circle ->
                activeCircle.setPoints(GeoMath.circlePoints(w.center.latitude, w.center.longitude, w.radiusM))
            is ActiveWalk.Route -> {
                val lineAt = b.map.overlays.indexOf(activeSlot) + 1
                w.path.strokes.forEach { stroke ->
                    val line = Polyline().apply {
                        outlinePaint.color = Color.argb(190, 229, 57, 53)
                        outlinePaint.strokeWidth = 12f
                        setPoints(stroke)
                    }
                    b.map.overlays.add(lineAt + activeLines.size, line)
                    activeLines.add(line)
                }
                if (handOffDraft) {
                    // the started route now lives in the service, free the editor for the next one
                    handOffDraft = false
                    selection = null
                    draft.clear()
                    reloadSaved()
                }
            }
            null -> {}
        }
        refreshAll()
    }

    private fun renderWalker(p: GeoPoint?) {
        if (p == null) {
            walkerMarker.isEnabled = false
        } else {
            walkerMarker.position = p
            // osmdroid rotates markers counter-clockwise, headings are clockwise from north
            walkerMarker.rotation = -MockState.headingDeg.value
            walkerMarker.isEnabled = true
        }
        b.map.invalidate()
    }

    private fun showError(msg: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Mock location unavailable")
            .setMessage(msg)
            .setPositiveButton("Developer options") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    toast("Open Settings > System > Developer options manually")
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    // ---------- saved places ----------

    private fun savePlace() {
        val c = center
        if (c == null) {
            toast("Choose a location first")
            return
        }
        val suggested = (selection as? Selection.Place)?.name ?: Naming.next("Place", store.places().map { it.name })
        promptName("Save place", suggested) { name ->
            store.upsertPlace(SavedPlace(name, c.latitude, c.longitude, radiusM().roundToInt()))
            toast("Saved \"$name\"")
            selection = Selection.Place(name)
            reloadSaved()
            refreshAll()
        }
    }

    private fun showPlaces() {
        val places = store.places()
        showLibrary(
            "Saved places",
            places.map {
                LibItem(it.name, String.format(Locale.US, "%.5f, %.5f  radius %d m", it.lat, it.lon, it.radiusM))
            }.toMutableList(),
            "No saved places yet. Choose a location and tap Save place.",
            onPick = { i -> select(places[i], zoom = true) },
            onDelete = { i ->
                val gone = places.removeAt(i)
                store.savePlaces(places)
                if ((selection as? Selection.Place)?.name == gone.name) deselect()
                reloadSaved()
            }
        )
    }

    // ---------- landmarks ----------

    private fun reloadLandmarks() {
        landmarks = store.landmarks()
        landmarkMarkers.forEach { b.map.overlays.remove(it) }
        landmarkMarkers.clear()
        val insertAt = b.map.overlays.indexOf(centerMarker) // above lines, below waypoints and walker
        landmarks.forEach { l ->
            val (icon, anchorY) = icons.landmarkIcon(l.name, l.category)
            val m = Marker(b.map).apply {
                position = GeoPoint(l.lat, l.lon)
                this.icon = icon
                setAnchor(Marker.ANCHOR_CENTER, anchorY)
                setInfoWindow(null)
            }
            b.map.overlays.add(insertAt + landmarkMarkers.size, m)
            landmarkMarkers.add(m)
        }
        b.map.invalidate()
        updateHeader()
    }

    /** The landmark whose badge or label is under the tap, nearest first. */
    private fun landmarkAt(p: GeoPoint): SavedLandmark? {
        val proj = b.map.projection
        val tap = proj.toPixels(p, null)
        return landmarks
            .map { l -> l to proj.toPixels(GeoPoint(l.lat, l.lon), null) }
            .filter { (_, pt) -> abs(pt.x - tap.x) <= dp(28) && tap.y - pt.y in -dp(20)..dp(40) }
            .minByOrNull { (_, pt) -> hypot((pt.x - tap.x).toDouble(), (pt.y - tap.y).toDouble()) }
            ?.first
    }

    private fun addLandmark(p: GeoPoint, suggested: String?) {
        promptName("New landmark", suggested ?: Naming.next("Landmark", landmarks.map { it.name })) { name ->
            // re-adding keeps the favorite category
            val category = landmarks.firstOrNull { it.name == name }?.category
            store.upsertLandmark(SavedLandmark(name, p.latitude, p.longitude, category))
            reloadLandmarks()
            toast("Added \"$name\"")
        }
    }

    private fun showLandmark(l: SavedLandmark) {
        val gp = GeoPoint(l.lat, l.lon)
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        when (mode) {
            Mode.CIRCLE -> actions.add(
                "Set as center" to {
                    deselect()
                    selectCenter(gp)
                    // while walking, move the walk there at once instead of needing Stop and Start
                    if (running) startMock()
                }
            )
            Mode.ROUTE -> actions.add(
                "Add waypoint" to {
                    // a selected route takes it where it fits best, however far
                    val i = if (selection is Selection.Route) {
                        draft.insertionIndex(
                            gp,
                            endMode(),
                            Double.MAX_VALUE
                        )
                    } else {
                        null
                    }
                    if (i == null) draft.add(gp) else draft.insertAt(i, gp)
                    saveSelection()
                    refreshAll()
                }
            )
            Mode.LANDMARK -> {}
        }
        actions.add(
            (if (l.favorite) "Change favorite category" else "Add to favorites") to { landmarkUi.pickCategory(l) }
        )
        if (l.favorite) actions.add("Remove from favorites" to { landmarkUi.setFavorite(setOf(l.name), null) })
        actions.add("Delete" to { landmarkUi.delete(setOf(l.name)) })
        MaterialAlertDialogBuilder(this)
            .setTitle((l.category?.let { it.symbol + " " } ?: "") + l.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .setNegativeButton("Close", null)
            .show()
    }

    // ---------- saved routes ----------

    private fun saveRoute() {
        if (draft.points.size < 2) {
            toast("Add at least 2 waypoints first")
            return
        }
        val pts = draft.points.toList()
        val end = endMode()
        val breaks = draft.breaks.toSet()
        promptName("Save route", draft.suggestedName ?: Naming.next("Route", store.routes().map { it.name })) { name ->
            store.upsertRoute(SavedRoute(name, pts, end, breaks))
            toast("Saved \"$name\"")
            selection = Selection.Route(name)
            reloadSaved()
            refreshAll()
        }
    }

    private fun showRoutes() {
        val routes = store.routes()
        showLibrary(
            "Saved routes",
            routes.map {
                val len = RoutePath(it.points, it.endMode, it.breaks).totalM
                LibItem(it.name, "${it.points.size} waypoints, ${len.roundToInt()} m, ${endLabel(it.endMode)}")
            }.toMutableList(),
            "No saved routes yet. Tap waypoints on the map and tap Save.",
            onPick = { i -> select(routes[i], zoom = true) },
            onDelete = { i ->
                val gone = routes.removeAt(i)
                store.saveRoutes(routes)
                if ((selection as? Selection.Route)?.name == gone.name) deselect()
                reloadSaved()
            }
        )
    }

    private fun endLabel(m: EndMode) = when (m) {
        EndMode.ONCE -> "once"
        EndMode.PING_PONG -> "back & forth"
        EndMode.LOOP -> "loop"
        EndMode.RANDOM -> "random walk"
    }

    private fun zoomToPoints(points: List<GeoPoint>) {
        if (points.isEmpty()) return
        val pad = 0.0005
        val box = BoundingBox(
            points.maxOf { it.latitude } + pad,
            points.maxOf { it.longitude } + pad,
            points.minOf { it.latitude } - pad,
            points.minOf { it.longitude } - pad
        )
        b.map.post { b.map.zoomToBoundingBox(box, true, dp(48)) }
    }

    // ---------- generated shapes and text ----------

    /** Replaces the waypoints with a shape centered on the middle of the map; Save stores it as a route. */
    private fun applyShape(shape: Shape, sizeM: Double, rotationDeg: Double, text: String, pitchM: Double? = null) {
        if (shape == Shape.CIRCLE_TOUR) {
            startTourPicking()
            return
        }
        val c = b.map.mapCenter.let { GeoPoint(it.latitude, it.longitude) }
        val result = shape.generate(c, sizeM, rotationDeg, text, pitchM)
        val pts = result?.points
        if (pts == null || pts.size < 2) {
            toast("Enter text using letters A-Z or digits 0-9")
            return
        }
        detachRoute()
        checkEndMode(shape.endMode)
        draft.replace(pts, result.breaks, shape.routeName(text))
        refreshAll()
        zoomToPoints(pts)
    }

    // ---------- move, cut / paste, rotate ----------

    private fun updatePathButtons() {
        val hasPath = draft.points.isNotEmpty()
        b.btnMovePath.isEnabled = hasPath
        b.btnCutPath.isEnabled = hasPath
        b.btnRotatePath.isEnabled = draft.points.size >= 2
        b.btnPastePath.isEnabled = draft.clipboard != null
        b.btnMovePath.text = if (draft.placing == RouteDraft.Placing.MOVE) "Cancel" else "Move"
        b.btnPastePath.text = if (draft.placing == RouteDraft.Placing.PASTE) "Cancel" else "Paste"
    }

    /** Waits for a tap or search to place the path; pressing the same button again cancels. */
    private fun togglePlacing(what: RouteDraft.Placing) {
        draft.togglePlacing(what)
        refreshAll()
    }

    private fun cutPath() {
        if (draft.points.isEmpty()) return
        // a selected route stays saved; Cut only lifts the editor's copy
        detachRoute()
        if (!draft.cut(endMode())) return
        refreshAll()
        toast("Route cut. Tap Paste, then tap the map or search where it goes")
    }

    private fun placePath(target: GeoPoint) {
        if (draft.placing == RouteDraft.Placing.PASTE) detachRoute()
        val placed = draft.placeAt(target) ?: return
        placed.endMode?.let { checkEndMode(it) }
        saveSelection()
        refreshAll()
        zoomToPoints(draft.points)
    }

    private fun checkEndMode(m: EndMode) = b.endGroup.check(
        when (m) {
            EndMode.ONCE -> R.id.btnEndOnce
            EndMode.PING_PONG -> R.id.btnEndPingPong
            EndMode.LOOP -> R.id.btnEndLoop
            EndMode.RANDOM -> R.id.btnEndRandom
        }
    )

    /** Turns the drawn path around its center with a live preview; Cancel puts it back. */
    private fun showRotate() {
        if (draft.points.size < 2) return
        val original = draft.points.toList()
        val pivot = PathTransform.center(original)

        // starting a walk hands the draft off and clears it; then there is nothing left to turn
        fun stillSame() = draft.points.size == original.size
        fun preview(deg: Double) {
            if (!stillSame()) return
            draft.reshape(PathTransform.rotate(original, deg, pivot))
            redrawRoute()
        }

        val slider = Slider(this).apply {
            valueFrom = -180f
            valueTo = 180f
            stepSize = 1f
            value = 0f
        }
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or
                InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine()
            setText("0")
        }
        var syncing = false
        slider.addOnChangeListener { _, v, fromUser ->
            if (!fromUser) return@addOnChangeListener
            syncing = true
            et.setText(v.roundToInt().toString())
            et.setSelection(et.text.length)
            syncing = false
            preview(v.toDouble())
        }
        et.doAfterTextChanged { text ->
            if (syncing) return@doAfterTextChanged
            val deg = text.toString().toDoubleOrNull() ?: return@doAfterTextChanged
            // any angle works, the slider shows its equivalent within -180..180
            val wrapped = ((deg % 360.0) + 540.0) % 360.0 - 180.0
            slider.value = wrapped.roundToInt().toFloat().coerceIn(-180f, 180f)
            preview(deg)
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(TextView(context).apply { text = "Degrees, clockwise (negative turns counter-clockwise)" })
            addView(et)
            addView(slider)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Rotate route")
            .setView(content)
            .setPositiveButton("OK") { _, _ ->
                saveSelection()
                refreshAll()
            }
            .setNegativeButton("Cancel") { _, _ ->
                if (stillSame()) draft.reshape(original)
                refreshAll()
            }
            .setOnCancelListener {
                if (stillSame()) draft.reshape(original)
                refreshAll()
            }
            .show()
    }

    // ---------- dialogs ----------

    private fun promptName(title: String, default: String, onOk: (String) -> Unit) {
        val et = EditText(this).apply {
            setText(default)
            setSelection(default.length)
            setSingleLine()
        }
        val container = FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(et)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotEmpty()) onOk(n)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showLibrary(
        title: String,
        items: MutableList<LibItem>,
        emptyHint: String,
        onPick: (Int) -> Unit,
        onDelete: (Int) -> Unit
    ) {
        if (items.isEmpty()) {
            MaterialAlertDialogBuilder(this).setTitle(title).setMessage(emptyHint)
                .setPositiveButton("OK", null).show()
            return
        }
        var dlg: AlertDialog? = null
        val adapter = object : ArrayAdapter<LibItem>(this, R.layout.item_saved, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: layoutInflater.inflate(R.layout.item_saved, parent, false)
                val item = items[position]
                v.findViewById<TextView>(R.id.tvName).text = item.title
                v.findViewById<TextView>(R.id.tvSub).text = item.subtitle
                v.findViewById<View>(R.id.btnDelete).setOnClickListener {
                    onDelete(position)
                    items.removeAt(position)
                    notifyDataSetChanged()
                    if (items.isEmpty()) dlg?.dismiss()
                }
                return v
            }
        }
        val list = ListView(this)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ ->
            dlg?.dismiss()
            onPick(pos)
        }
        dlg = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(list)
            .setNegativeButton("Close", null)
            .create()
        dlg.show()
    }

    // ---------- search (Nominatim / OpenStreetMap) ----------

    private fun doSearch() {
        val q = b.etSearch.text.toString().trim()
        if (q.isEmpty()) return
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(b.etSearch.windowToken, 0)

        Geocoder.parseLatLon(q)?.let {
            goTo(it)
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Geocoder.geocode(q) } }
            result.onSuccess { hit ->
                if (hit == null) toast("No result") else goTo(GeoPoint(hit.first, hit.second), q)
            }.onFailure { toast("Search failed") }
        }
    }

    private fun goTo(p: GeoPoint, label: String? = null) {
        b.map.controller.animateTo(p)
        when (mode) {
            Mode.CIRCLE -> {
                deselect()
                selectCenter(p)
            }
            Mode.LANDMARK -> addLandmark(p, label)
            Mode.ROUTE -> if (draft.placing != null) placePath(p)
        }
    }

    // ---------- helpers ----------

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        permLauncher.launch(perms.toTypedArray())
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onResume() {
        super.onResume()
        b.map.onResume()
    }

    override fun onPause() {
        b.map.onPause()
        super.onPause()
    }
}
