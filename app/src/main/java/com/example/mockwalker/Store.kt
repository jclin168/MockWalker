package com.example.mockwalker

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint

data class SavedPlace(val name: String, val lat: Double, val lon: Double, val radiusM: Int)
data class SavedLandmark(
    val name: String,
    val lat: Double,
    val lon: Double,
    // null: not a favorite
    val category: FavCategory? = null
) {
    val favorite get() = category != null
}
data class SavedRoute(
    val name: String,
    val points: List<GeoPoint>,
    val endMode: EndMode,
    // pen-up jumps, see RoutePath
    val breaks: Set<Int> = emptySet()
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
                        FavCategory.fromStored(o.optString("cat").ifEmpty { null }, o.optBoolean("fav", false))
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
                out.add(SavedRoute(o.getString("name"), list, end, breaks))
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
            if (r.breaks.isNotEmpty()) o.put("breaks", JSONArray(r.breaks.sorted()))
            arr.put(o)
        }
        sp.edit().putString("routes", arr.toString()).apply()
    }

    fun upsertRoute(r: SavedRoute) {
        val l = routes()
        val idx = l.indexOfFirst { it.name == r.name }
        if (idx >= 0) l[idx] = r else l.add(r)
        saveRoutes(l)
    }
}
