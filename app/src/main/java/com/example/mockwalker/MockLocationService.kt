package com.example.mockwalker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import java.util.Locale
import kotlin.math.PI
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import org.osmdroid.util.GeoPoint

/** What the service is walking right now; drawn by the UI separately from the editor. */
sealed class ActiveWalk {
    data class Circle(val center: GeoPoint, val radiusM: Double) : ActiveWalk()
    data class Route(val path: RoutePath) : ActiveWalk()
}

/** Shared state observed by the UI. */
object MockState {
    val running = MutableStateFlow(false)
    val walk = MutableStateFlow<ActiveWalk?>(null)
    val position = MutableStateFlow<GeoPoint?>(null)
    val headingDeg = MutableStateFlow(0f)
    val currentSpeedKph = MutableStateFlow(0.0)
    val arrived = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
}

/**
 * Pushes a moving position to the system as a mock GPS/network location.
 *  - circle mode: angle += (speed_mps / radius_m) * dt
 *  - route mode : traveled += speed_mps * dt, then position = point on the polyline at that distance
 *  - random walk: wander inside the area the route encloses, new direction about every 5 s (AreaWalker)
 *  - GPS drift  : on a route, the position sits up to GPS_DRIFT_MAX_M to either side of the line,
 *                 the offset changes about every 5 s
 * With random speed on, speed_mps drifts within +/- 5 km/h of the chosen speed. The reported
 * bearing follows the direction of travel and turns smoothly at corners.
 */
class MockLocationService : Service() {

    companion object {
        const val ACTION_START = "com.example.mockwalker.START"
        const val ACTION_UPDATE = "com.example.mockwalker.UPDATE"
        const val ACTION_STOP = "com.example.mockwalker.STOP"
        const val EXTRA_MODE = "mode" // "circle" or "route"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LON = "lon"
        const val EXTRA_RADIUS_M = "radius_m"
        const val EXTRA_SPEED_KPH = "speed_kph"
        const val EXTRA_SPEED_RANDOM = "speed_random"
        const val EXTRA_GPS_DRIFT = "gps_drift"
        const val EXTRA_INTERVAL_MS = "interval_ms"
        const val EXTRA_PATH_LATS = "path_lats"
        const val EXTRA_PATH_LONS = "path_lons"
        const val EXTRA_END_MODE = "end_mode"
        const val EXTRA_PATH_BREAKS = "path_breaks"

        private const val CHANNEL_ID = "mock_walk"
        private const val NOTIF_ID = 1

        /** Allowed GPS update intervals. */
        val INTERVALS_MS = listOf(500L, 1000L, 1500L, 2000L, 3000L, 5000L)
        const val DEFAULT_INTERVAL_MS = 1000L
        private const val MIN_SPEED_KPH = 1.0 // random speed never drops below this
        private const val HEADING_LOOKAHEAD_M = 3.0
        const val GPS_DRIFT_MAX_M = 2.0 // a route walk stays within this distance either side of the line
    }

    private lateinit var lm: LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null

    private var routeMode = false
    private var route: RoutePath? = null
    private var areaWalker: AreaWalker? = null // set when the route's end mode is RANDOM
    private var centerLat = 0.0
    private var centerLon = 0.0
    private var radiusM = 30.0
    private var speedKph = 15.0
    private var intervalMs = DEFAULT_INTERVAL_MS // between position updates; motion uses real elapsed time
    private var speedRandom = false
    private val speedJitter = RandomDrift(maxOffset = 5.0, ratePerSec = 0.8)
    private var gpsDrift = false

    // sideways GPS wander, positive = right of the direction of travel; a new offset about every 5 s
    private val lateralDrift =
        RandomDrift(maxOffset = GPS_DRIFT_MAX_M, ratePerSec = 0.0, minHoldSec = 4.0, maxHoldSec = 6.0, jump = true)
    private val headingSmoother = HeadingSmoother()
    private var lastLat = Double.NaN
    private var lastLon = Double.NaN
    private var angleRad = 0.0
    private var traveledM = 0.0
    private var lastTickMs = 0L
    private var active = false
    private val activeProviders = mutableListOf<String>()

    // Google Play services fused location (what most apps read) blends real Wi-Fi/cell
    // positions with the GPS test provider unless it is put in mock mode as well
    private var gmsFused: FusedLocationProviderClient? = null

    private val ticker = object : Runnable {
        override fun run() {
            if (!active) return
            tick()
            handler.postDelayed(this, intervalMs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val channel = NotificationChannel(CHANNEL_ID, "Mock walking", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // must go foreground quickly after startForegroundService
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIF_ID,
                        buildNotification(),
                        // the type only exists from Android 10, earlier versions take none
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                        } else {
                            0
                        }
                    )
                } catch (e: Exception) {
                    MockState.error.value = "Cannot start foreground service: ${e.message}"
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!readParams(intent, includeSetup = true)) {
                    MockState.error.value = "A route needs at least 2 waypoints, a random-walk area at least 3."
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!active) {
                    start()
                } else {
                    // a new walk while walking (e.g. a new circle center): jump there now, not at the next update
                    MockState.arrived.value = false
                    handler.removeCallbacks(ticker)
                    handler.post(ticker)
                }
                publishWalk()
                updateNotification()
            }
            ACTION_UPDATE -> if (active) {
                readParams(intent, includeSetup = false)
                publishWalk()
                updateNotification()
            } else {
                stopSelf()
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun readParams(intent: Intent, includeSetup: Boolean): Boolean {
        if (includeSetup) {
            routeMode = intent.getStringExtra(EXTRA_MODE) == "route"
            if (routeMode) {
                val lats = intent.getDoubleArrayExtra(EXTRA_PATH_LATS)
                val lons = intent.getDoubleArrayExtra(EXTRA_PATH_LONS)
                if (lats == null || lons == null || lats.size < 2 || lats.size != lons.size) return false
                val end = EndMode.values().getOrElse(intent.getIntExtra(EXTRA_END_MODE, 0)) { EndMode.ONCE }
                val breaks = intent.getIntArrayExtra(EXTRA_PATH_BREAKS)?.toSet() ?: emptySet()
                if (end == EndMode.RANDOM && lats.size < 3) return false
                val pts = lats.indices.map { GeoPoint(lats[it], lons[it]) }
                route = RoutePath(pts, end, breaks)
                areaWalker = if (end == EndMode.RANDOM) AreaWalker(pts) else null
            } else {
                route = null
                areaWalker = null
                centerLat = intent.getDoubleExtra(EXTRA_LAT, centerLat)
                centerLon = intent.getDoubleExtra(EXTRA_LON, centerLon)
            }
        }
        radiusM = intent.getDoubleExtra(EXTRA_RADIUS_M, radiusM).coerceAtLeast(1.0)
        speedKph = intent.getDoubleExtra(EXTRA_SPEED_KPH, speedKph).coerceAtLeast(0.0)
        speedRandom = intent.getBooleanExtra(EXTRA_SPEED_RANDOM, speedRandom)
        gpsDrift = intent.getBooleanExtra(EXTRA_GPS_DRIFT, gpsDrift)
        val interval = intent.getLongExtra(EXTRA_INTERVAL_MS, intervalMs).takeIf { it in INTERVALS_MS } ?: intervalMs
        if (interval != intervalMs) {
            intervalMs = interval
            // apply at once instead of after the update already scheduled at the old interval
            if (active) {
                handler.removeCallbacks(ticker)
                handler.postDelayed(ticker, intervalMs)
            }
        }
        return true
    }

    private fun publishWalk() {
        val r = route
        MockState.walk.value = when {
            !active -> null
            routeMode && r != null -> ActiveWalk.Route(r)
            else -> ActiveWalk.Circle(GeoPoint(centerLat, centerLon), radiusM)
        }
    }

    private fun start() {
        if (!setupProviders()) {
            stopSelf()
            return
        }
        active = true
        angleRad = 0.0 // circle starts at the north point
        traveledM = 0.0 // route starts at the first waypoint
        speedJitter.reset()
        lateralDrift.reset()
        headingSmoother.reset()
        lastLat = Double.NaN
        lastLon = Double.NaN
        lastTickMs = SystemClock.elapsedRealtime()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mockwalker:walk").apply {
            acquire(12 * 60 * 60 * 1000L)
        }
        MockState.arrived.value = false
        MockState.running.value = true
        handler.post(ticker)
    }

    /** A low-power, fine-accuracy test provider that reports altitude, speed and bearing. */
    private fun addTestProvider(p: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val props = ProviderProperties.Builder()
                .setHasAltitudeSupport(true)
                .setHasSpeedSupport(true)
                .setHasBearingSupport(true)
                .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                .setAccuracy(ProviderProperties.ACCURACY_FINE)
                .build()
            lm.addTestProvider(p, props)
        } else {
            // before Android 12 this overload takes the Criteria constants, lint checks it against API 31's
            @Suppress("WrongConstant", "DEPRECATION")
            lm.addTestProvider(
                p, false, false, false, false, true, true, true,
                android.location.Criteria.POWER_LOW, android.location.Criteria.ACCURACY_FINE
            )
        }
    }

    private fun setupProviders(): Boolean {
        activeProviders.clear()
        val providers = mutableListOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        // Android 12+ has a platform fused provider that would otherwise mix in the real position
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) providers.add(LocationManager.FUSED_PROVIDER)
        for (p in providers) {
            try {
                try {
                    lm.removeTestProvider(p)
                } catch (_: Exception) {
                }
                addTestProvider(p)
                lm.setTestProviderEnabled(p, true)
                activeProviders.add(p)
            } catch (e: SecurityException) {
                MockState.error.value =
                    "Select Mock Walker as the mock location app in Developer options, then try again."
                return false
            } catch (e: Exception) {
                // provider not supported on this device, skip it
            }
        }
        if (activeProviders.isEmpty()) {
            MockState.error.value = "No mock provider could be created on this device."
            return false
        }
        setupGmsFused()
        return true
    }

    private fun setupGmsFused() {
        gmsFused = null
        val gms = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)
        if (gms != ConnectionResult.SUCCESS) return // no Play services, platform providers are enough
        try {
            val client = LocationServices.getFusedLocationProviderClient(this)
            client.setMockMode(true)
                .addOnSuccessListener {
                    // stopped before mock mode took effect, undo it so real location is not frozen
                    if (active) gmsFused = client else client.setMockMode(false)
                }
                .addOnFailureListener {
                    MockState.error.value =
                        "Google location could not enter mock mode, other apps may still see the real position."
                }
        } catch (_: SecurityException) {
        }
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        val dtSec = (now - lastTickMs) / 1000.0
        lastTickMs = now
        // the jitter keeps drifting even when off, so turning it on does not jump the pace
        val offsetKph = speedJitter.step(dtSec)
        val kph = if (speedRandom && speedKph > 0.0) {
            (speedKph + offsetKph).coerceAtLeast(min(MIN_SPEED_KPH, speedKph))
        } else {
            speedKph
        }
        val speedMps = kph / 3.6

        val lat: Double
        val lon: Double
        val targetHeading: Double
        var reportedSpeed = speedMps.toFloat()

        val r = route
        val area = areaWalker
        if (routeMode && area != null) {
            area.step(speedMps * dtSec, dtSec)
            val p = area.position
            lat = p.latitude
            lon = p.longitude
            targetHeading = area.headingDeg
            if (!area.moving) reportedSpeed = 0f
        } else if (routeMode && r != null) {
            traveledM += speedMps * dtSec
            val s = r.sampleAt(traveledM)
            targetHeading = r.headingAt(traveledM, HEADING_LOOKAHEAD_M)
            // like real GPS, wander a little to the side of the line but never outside the band
            val side = lateralDrift.step(dtSec)
            if (gpsDrift && side != 0.0) {
                val (la, lo) = GeoMath.destination(s.lat, s.lon, Math.toRadians(targetHeading + 90.0), side)
                lat = la
                lon = lo
            } else {
                lat = s.lat
                lon = s.lon
            }
            if (s.finished) {
                reportedSpeed = 0f
                if (!MockState.arrived.value) MockState.arrived.value = true
            }
        } else {
            angleRad = (angleRad + speedMps / radiusM * dtSec) % (2 * PI)
            val (la, lo) = GeoMath.destination(centerLat, centerLon, angleRad, radiusM)
            lat = la
            lon = lo
            // moving clockwise, heading is tangent to the circle
            targetHeading = Math.toDegrees(angleRad) + 90.0
        }
        // a pen-up jump teleports, so face the new direction at once instead of turning
        val moved = if (lastLat.isNaN()) 0.0 else GeoMath.distance(lastLat, lastLon, lat, lon)
        val jumped = moved > speedMps * dtSec + 5.0
        lastLat = lat
        lastLon = lon
        // the area walker already turns smoothly, its heading is the direction it actually moved
        val heading = (
            if (routeMode && area != null) {
                HeadingSmoother.normalize(targetHeading)
            } else {
                headingSmoother.step(targetHeading, dtSec, snap = jumped)
            }
            ).toFloat()

        fun makeLocation(provider: String) = Location(provider).apply {
            latitude = lat
            longitude = lon
            altitude = 0.0
            accuracy = 3f
            speed = reportedSpeed
            bearing = heading
            bearingAccuracyDegrees = 5f
            speedAccuracyMetersPerSecond = 0.5f
            verticalAccuracyMeters = 3f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }

        for (p in activeProviders) {
            try {
                lm.setTestProviderLocation(p, makeLocation(p))
            } catch (e: SecurityException) {
                MockState.error.value = "Mock location permission was revoked."
                stopSelf()
                return
            } catch (_: Exception) {
            }
        }
        try {
            gmsFused?.setMockLocation(makeLocation("fused"))
        } catch (_: SecurityException) {
        }
        MockState.currentSpeedKph.value = reportedSpeed * 3.6
        MockState.headingDeg.value = heading
        MockState.position.value = GeoPoint(lat, lon)
    }

    private fun buildNotification(): Notification {
        val stopPi = PendingIntent.getService(
            this,
            0,
            Intent(this, MockLocationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val speed = String.format(Locale.US, "%.1f km/h", speedKph) + if (speedRandom) " ±5" else ""
        val drift = if (gpsDrift && routeMode && areaWalker == null) ", GPS drift" else ""
        val text = if (routeMode && areaWalker != null) {
            "$speed, random walk in area"
        } else if (routeMode) {
            String.format(Locale.US, "%s, route %.0f m%s", speed, route?.totalM ?: 0.0, drift)
        } else {
            String.format(Locale.US, "%s, radius %.0f m", speed, radiusM)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Mock walking active")
            .setContentText(text)
            .setContentIntent(openPi)
            .setOngoing(true)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }

    override fun onDestroy() {
        active = false
        handler.removeCallbacksAndMessages(null)
        for (p in activeProviders) {
            try {
                lm.removeTestProvider(p)
            } catch (_: Exception) {
            }
        }
        activeProviders.clear()
        try {
            // hand Google fused location back to real sensors
            gmsFused?.setMockMode(false)
        } catch (_: SecurityException) {
        }
        gmsFused = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        MockState.running.value = false
        MockState.walk.value = null
        MockState.arrived.value = false
        MockState.position.value = null
        MockState.currentSpeedKph.value = 0.0
        super.onDestroy()
    }
}
