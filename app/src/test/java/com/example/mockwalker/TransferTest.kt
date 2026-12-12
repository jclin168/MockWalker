package com.example.mockwalker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.osmdroid.util.GeoPoint

class TransferTest {
    private val pts = listOf(GeoPoint(25.0, 121.5), GeoPoint(25.001, 121.5), GeoPoint(25.001, 121.501))

    private fun parseError(text: String) =
        runCatching { Transfer.parse(text) }.exceptionOrNull()?.message.orEmpty()

    @Test
    fun exportThenImportGivesTheSameRoutesAndLandmarks() {
        val routes = EndMode.entries.map { SavedRoute("R ${it.name}", pts, it, setOf(2), profile = "Trip") }
        val marks = listOf(
            SavedLandmark("Home", 25.0, 121.5, FavCategory.HEART),
            SavedLandmark("Corner", -33.9, 151.2, null)
        )
        val parsed = Transfer.parse(Transfer.toJson(routes, marks))
        assertEquals(0, parsed.skipped)
        // profiles are not in the file: what comes back is decided at import
        assertEquals(
            routes.map { it.copy(profile = DEFAULT_PROFILE) }.map { listOf(it.name, it.endMode, it.breaks) },
            parsed.bundle.routes.map { listOf(it.name, it.endMode, it.breaks) }
        )
        parsed.bundle.routes.forEach { r ->
            assertEquals(pts.map { it.latitude to it.longitude }, r.points.map { it.latitude to it.longitude })
        }
        assertEquals(marks, parsed.bundle.landmarks)
    }

    @Test
    fun aByteOrderMarkIsIgnored() {
        val text = "\uFEFF" + Transfer.toJson(emptyList(), listOf(SavedLandmark("A", 1.0, 2.0)))
        assertEquals(1, Transfer.parse(text).bundle.landmarks.size)
    }

    @Test
    fun wrongFilesSayWhy() {
        assertTrue(parseError("not json").contains("not a JSON"))
        assertTrue(parseError("""{"routes":[]}""").contains("not a Mock Walker"))
        assertTrue(parseError("""{"format":"mockwalker","version":99}""").contains("newer version"))
    }

    @Test
    fun brokenEntriesAreSkippedAndCounted() {
        val text = """
            {"format":"mockwalker","version":1,
             "routes":[
               {"name":"ok","points":[[25,121.5],[25.001,121.5]],"endMode":"LOOP"},
               {"name":"no points","points":[]},
               {"name":"bad lat","points":[[95,121.5]]},
               {"points":[[25,121.5]]},
               {"name":"odd end mode","points":[[25,121.5],[25.001,121.5]],"endMode":"SIDEWAYS","breaks":[0,1,9]}
             ],
             "landmarks":[
               {"name":"ok","lat":25,"lon":121.5,"category":"SPADE"},
               {"name":"","lat":25,"lon":121.5},
               {"name":"far","lat":25,"lon":200}
             ]}
        """.trimIndent()
        val p = Transfer.parse(text)
        assertEquals(listOf("ok", "odd end mode"), p.bundle.routes.map { it.name })
        assertEquals(EndMode.ONCE, p.bundle.routes[1].endMode)
        assertEquals(setOf(1), p.bundle.routes[1].breaks)
        assertEquals(FavCategory.SPADE, p.bundle.landmarks.single().category)
        assertEquals(5, p.skipped)
    }
}
