package com.example.mockwalker

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.osmdroid.util.GeoPoint

/** Turns what the user typed in the search box into a point: "lat,lon" directly, anything else via Nominatim. */
object Geocoder {
    // OSM tile and Nominatim policies require a distinct, stable User-Agent naming the app;
    // the package name (com.example.*) or a library default gets blocked
    const val USER_AGENT = "MockWalker/${BuildConfig.VERSION_NAME} (Android)"

    /** "25.03, 121.56" or "25.03 121.56"; null if it isn't a coordinate pair in range. */
    fun parseLatLon(s: String): GeoPoint? {
        val m = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*[, ]\s*(-?\d+(?:\.\d+)?)\s*$""").find(s) ?: return null
        val lat = m.groupValues[1].toDouble()
        val lon = m.groupValues[2].toDouble()
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) GeoPoint(lat, lon) else null
    }

    /** First Nominatim hit for [query], or null. Blocking network call: run it off the main thread. */
    fun geocode(query: String): Pair<Double, Double>? {
        val url = URL(
            "https://nominatim.openstreetmap.org/search?format=json&limit=1&q=" +
                URLEncoder.encode(query, "UTF-8")
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", USER_AGENT)
            connectTimeout = 8000
            readTimeout = 8000
        }
        try {
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            if (arr.length() == 0) return null
            val o = arr.getJSONObject(0)
            return Pair(o.getString("lat").toDouble(), o.getString("lon").toDouble())
        } finally {
            conn.disconnect()
        }
    }
}
