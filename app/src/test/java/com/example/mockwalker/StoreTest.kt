package com.example.mockwalker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.osmdroid.util.GeoPoint

class StoreTest {
    private val sp = MemoryPrefs()
    private val store = Store(sp)

    @Test
    fun emptyStoreHasNothing() {
        assertTrue(store.places().isEmpty())
        assertTrue(store.landmarks().isEmpty())
        assertTrue(store.routes().isEmpty())
    }

    @Test
    fun placesRoundTrip() {
        val places = listOf(SavedPlace("Home", 25.03, 121.56, 30), SavedPlace("Park", -33.9, 151.2, 1000))
        store.savePlaces(places)
        assertEquals(places, Store(sp).places())
    }

    @Test
    fun landmarksRoundTripEveryCategory() {
        val marks = FavCategory.entries.mapIndexed { i, c -> SavedLandmark("L$i", i.toDouble(), -i.toDouble(), c) } +
            SavedLandmark("plain", 1.0, 2.0, null)
        store.saveLandmarks(marks)
        assertEquals(marks, Store(sp).landmarks())
    }

    @Test
    fun landmarksSavedBeforeCategoriesKeepTheirFavorite() {
        sp.edit().putString(
            "landmarks",
            """[{"name":"old fav","lat":1,"lon":2,"fav":true},{"name":"old","lat":3,"lon":4,"fav":false}]"""
        ).apply()
        val got = store.landmarks()
        assertEquals(listOf(FavCategory.STAR, null), got.map { it.category })
    }

    @Test
    fun routesRoundTripWithEndModeAndBreaks() {
        val pts = listOf(GeoPoint(1.0, 2.0), GeoPoint(1.001, 2.001), GeoPoint(1.002, 2.0))
        val routes = EndMode.entries.map { SavedRoute("R ${it.name}", pts, it, setOf(2)) } +
            SavedRoute("no breaks", pts, EndMode.ONCE)
        store.saveRoutes(routes)
        val got = Store(sp).routes()
        assertEquals(routes.map { it.name to it.endMode }, got.map { it.name to it.endMode })
        assertEquals(routes.map { it.breaks }, got.map { it.breaks })
        got.forEach { r ->
            assertEquals(pts.map { it.latitude to it.longitude }, r.points.map { it.latitude to it.longitude })
        }
    }

    @Test
    fun tourCentersRoundTrip() {
        val pts = listOf(GeoPoint(25.0, 121.5), GeoPoint(-33.9, 151.2))
        store.saveTourCenters(pts)
        val got = Store(sp).tourCenters()
        assertEquals(pts.map { it.latitude to it.longitude }, got.map { it.latitude to it.longitude })
        store.saveTourCenters(emptyList())
        assertTrue(Store(sp).tourCenters().isEmpty())
    }

    @Test
    fun upsertReplacesBySameName() {
        store.upsertPlace(SavedPlace("A", 1.0, 1.0, 10))
        store.upsertPlace(SavedPlace("B", 2.0, 2.0, 20))
        store.upsertPlace(SavedPlace("A", 3.0, 3.0, 30))
        assertEquals(listOf(SavedPlace("A", 3.0, 3.0, 30), SavedPlace("B", 2.0, 2.0, 20)), store.places())
    }

    @Test
    fun corruptDataReadsAsEmptyInsteadOfCrashing() {
        sp.edit().putString("routes", "not json").putString("places", "{}").apply()
        assertTrue(store.routes().isEmpty())
        assertTrue(store.places().isEmpty())
    }
}
