package com.example.mockwalker

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint

/** Every route and landmark belongs to a profile; this one always exists and cannot be deleted. */
const val DEFAULT_PROFILE = "Default"

/** A named collection of routes and landmarks; only visible profiles are drawn and listed. */
data class Profile(val name: String, val visible: Boolean = true)

data class SavedPlace(val name: String, val lat: Double, val lon: Double, val radiusM: Int)
data class SavedLandmark(
    val name: String,
    val lat: Double,
    val lon: Double,
    // null: not a favorite
    val category: FavCategory? = null,
    // one or more
    val profiles: Set<String> = setOf(DEFAULT_PROFILE)
) {
    val favorite get() = category != null
}
data class SavedRoute(
    val name: String,
    val points: List<GeoPoint>,
    val endMode: EndMode,
    // pen-up jumps, see RoutePath
    val breaks: Set<Int> = emptySet(),
    val profile: String = DEFAULT_PROFILE
)

/** Persists favorite places, landmarks and routes as JSON in SharedPreferences. */
class Store(private val sp: SharedPreferences) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences("mockwalker_store", Context.MODE_PRIVATE)
    )

    // ----- places -----

    fun places(): MutableList<SavedPlace> {
        val out = mutableListOf<SavedPlace>()
        try {
            val arr = JSONArray(sp.getString("places", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    SavedPlace(
                        o.getString("name"),
                        o.getDouble("lat"),
                        o.getDouble("lon"),
                        o.optInt("radius", 30)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun savePlaces(list: List<SavedPlace>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("name", it.name).put("lat", it.lat)
                    .put("lon", it.lon).put("radius", it.radiusM)
            )
        }
        sp.edit().putString("places", arr.toString()).apply()
    }

    fun upsertPlace(p: SavedPlace) {
        val l = places()
        val idx = l.indexOfFirst { it.name == p.name }
        if (idx >= 0) l[idx] = p else l.add(p)
        savePlaces(l)
    }

    // ----- landmarks -----

    fun landmarks(): MutableList<SavedLandmark> {
        val out = mutableListOf<SavedLandmark>()
        try {
            val arr = JSONArray(sp.getString("landmarks", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    SavedLandmark(
                        o.getString("name"),
                        o.getDouble("lat"),
                        o.getDouble("lon"),
                        FavCategory.fromStored(o.optString("cat").ifEmpty { null }, o.optBoolean("fav", false)),
                        // saved before profiles existed: Default
                        o.optJSONArray("profiles")?.let { a -> List(a.length()) { a.getString(it) }.toSet() }
                            ?.ifEmpty { null } ?: setOf(DEFAULT_PROFILE)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun saveLandmarks(list: List<SavedLandmark>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("name", it.name).put("lat", it.lat)
                    .put("lon", it.lon).put("fav", it.favorite)
                    .put("cat", it.category?.name ?: "")
                    .put("profiles", JSONArray(it.profiles.sorted()))
            )
        }
        sp.edit().putString("landmarks", arr.toString()).apply()
    }

    fun upsertLandmark(l: SavedLandmark) {
        val list = landmarks()
        val idx = list.indexOfFirst { it.name == l.name }
        if (idx >= 0) list[idx] = l else list.add(l)
        saveLandmarks(list)
    }

    // ----- circle tour centers -----

    /** Points placed by hand as Circle tour centers; separate from landmarks and waypoints. */
    fun tourCenters(): List<GeoPoint> = try {
        val arr = JSONArray(sp.getString("tour_centers", "[]"))
        List(arr.length()) { i -> arr.getJSONArray(i).let { GeoPoint(it.getDouble(0), it.getDouble(1)) } }
    } catch (_: Exception) {
        emptyList()
    }

    fun saveTourCenters(list: List<GeoPoint>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONArray().put(it.latitude).put(it.longitude)) }
        sp.edit().putString("tour_centers", arr.toString()).apply()
    }

    // ----- profiles -----

    /**
     * All profiles, Default first. Profiles named by a route or landmark but missing from the list
     * (shouldn't happen) are added back as visible, so nothing becomes unreachable.
     */
    fun profiles(): List<Profile> {
        val stored = mutableListOf<Profile>()
        try {
            val arr = JSONArray(sp.getString("profiles", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                stored.add(Profile(o.getString("name"), o.optBoolean("visible", true)))
            }
        } catch (_: Exception) {
        }
        val names = stored.map { it.name }.toMutableSet()
        val used = routes().map { it.profile } + landmarks().flatMap { it.profiles }
        val missing = (listOf(DEFAULT_PROFILE) + used).distinct().filter { it !in names }.map { Profile(it) }
        return (stored + missing).sortedBy { if (it.name == DEFAULT_PROFILE) 0 else 1 }
    }

    fun saveProfiles(list: List<Profile>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("name", it.name).put("visible", it.visible)) }
        sp.edit().putString("profiles", arr.toString()).apply()
    }

    // ----- routes -----

    fun routes(): MutableList<SavedRoute> {
        val out = mutableListOf<SavedRoute>()
        try {
            val arr = JSONArray(sp.getString("routes", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pts = o.getJSONArray("points")
                val list = List(pts.length()) { k ->
                    val p = pts.getJSONArray(k)
                    GeoPoint(p.getDouble(0), p.getDouble(1))
                }
                val end = EndMode.values().getOrElse(o.optInt("end", 0)) { EndMode.ONCE }
                val br = o.optJSONArray("breaks")
                val breaks = if (br == null) emptySet() else List(br.length()) { br.getInt(it) }.toSet()
                val profile = o.optString("profile").ifEmpty { DEFAULT_PROFILE }
                out.add(SavedRoute(o.getString("name"), list, end, breaks, profile))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun saveRoutes(list: List<SavedRoute>) {
        val arr = JSONArray()
        list.forEach { r ->
            val pts = JSONArray()
            r.points.forEach { pts.put(JSONArray().put(it.latitude).put(it.longitude)) }
            val o = JSONObject().put("name", r.name).put("points", pts).put("end", r.endMode.ordinal)
                .put("profile", r.profile)
            if (r.breaks.isNotEmpty()) o.put("breaks", JSONArray(r.breaks.sorted()))
            arr.put(o)
        }
        sp.edit().putString("routes", arr.toString()).apply()
    }

    /** Routes are identified by profile and name: two profiles may each have a "Route 1". */
    fun upsertRoute(r: SavedRoute) {
        val l = routes()
        val idx = l.indexOfFirst { it.name == r.name && it.profile == r.profile }
        if (idx >= 0) l[idx] = r else l.add(r)
        saveRoutes(l)
    }
}
