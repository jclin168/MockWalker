package com.example.mockwalker

import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint

/**
 * The JSON file routes and landmarks are exported to and imported from. Profiles are not part of it:
 * whatever profiles were exported together come back as one, chosen at import.
 */
object Transfer {
    const val FORMAT = "mockwalker"
    const val VERSION = 1

    data class Bundle(val routes: List<SavedRoute>, val landmarks: List<SavedLandmark>)

    data class Parsed(val bundle: Bundle, val skipped: Int)

    class ImportException(message: String) : Exception(message)

    fun toJson(routes: List<SavedRoute>, landmarks: List<SavedLandmark>): String {
        val r = JSONArray()
        routes.forEach { route ->
            val pts = JSONArray()
            route.points.forEach { pts.put(JSONArray().put(it.latitude).put(it.longitude)) }
            val o = JSONObject()
                .put("name", route.name)
                .put("endMode", route.endMode.name) // by name: reordering EndMode must not change old files
                .put("points", pts)
            if (route.breaks.isNotEmpty()) o.put("breaks", JSONArray(route.breaks.sorted()))
            r.put(o)
        }
        val l = JSONArray()
        landmarks.forEach {
            val o = JSONObject().put("name", it.name).put("lat", it.lat).put("lon", it.lon)
            it.category?.let { c -> o.put("category", c.name) }
            l.put(o)
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("routes", r)
            .put("landmarks", l)
            .toString(2)
    }

    /** Reads a file written by [toJson]. Broken entries are skipped and counted; a wrong file throws. */
    fun parse(text: String): Parsed {
        val root = try {
            // a byte-order mark (Windows Notepad adds one) is not part of the JSON
            JSONObject(text.removePrefix("\uFEFF"))
        } catch (_: Exception) {
            throw ImportException("This is not a JSON file.")
        }
        if (root.optString("format") != FORMAT) throw ImportException("This is not a Mock Walker export.")
        val version = root.optInt("version", -1)
        if (version < 1 || version > VERSION) {
            throw ImportException("This file is from a newer version of Mock Walker (format $version).")
        }
        var skipped = 0
        val routes = mutableListOf<SavedRoute>()
        root.optJSONArray("routes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val route = runCatching { route(arr.getJSONObject(i)) }.getOrNull()
                if (route == null) skipped++ else routes += route
            }
        }
        val landmarks = mutableListOf<SavedLandmark>()
        root.optJSONArray("landmarks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val l = runCatching { landmark(arr.getJSONObject(i)) }.getOrNull()
                if (l == null) skipped++ else landmarks += l
            }
        }
        return Parsed(Bundle(routes, landmarks), skipped)
    }

    private fun route(o: JSONObject): SavedRoute? {
        val name = o.getString("name").trim().ifEmpty { return null }
        val arr = o.getJSONArray("points")
        val pts = List(arr.length()) { k -> arr.getJSONArray(k).let { point(it.getDouble(0), it.getDouble(1)) } }
        if (pts.isEmpty() || pts.any { it == null }) return null
        val end = EndMode.entries.firstOrNull { it.name == o.optString("endMode") } ?: EndMode.ONCE
        val br = o.optJSONArray("breaks")
        val breaks = if (br ==
            null
        ) {
            emptySet()
        } else {
            List(br.length()) { br.getInt(it) }.filter { it in 1 until pts.size }.toSet()
        }
        return SavedRoute(name, pts.filterNotNull(), end, breaks)
    }

    private fun landmark(o: JSONObject): SavedLandmark? {
        val name = o.getString("name").trim().ifEmpty { return null }
        val p = point(o.getDouble("lat"), o.getDouble("lon")) ?: return null
        val cat = FavCategory.entries.firstOrNull { it.name == o.optString("category") }
        return SavedLandmark(name, p.latitude, p.longitude, cat)
    }

    private fun point(lat: Double, lon: Double) =
        if (lat in -90.0..90.0 && lon in -180.0..180.0 && !lat.isNaN() && !lon.isNaN()) GeoPoint(lat, lon) else null
}
