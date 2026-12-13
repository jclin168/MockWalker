package com.example.mockwalker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.osmdroid.util.GeoPoint

class ProfileTest {
    private val a = GeoPoint(25.0, 121.5)
    private val b = GeoPoint(25.001, 121.5)
    private fun route(
        name: String,
        profile: String = DEFAULT_PROFILE
    ) = SavedRoute(name, listOf(a, b), EndMode.LOOP, profile = profile)
    private fun mark(name: String, vararg profiles: String, at: GeoPoint = a) =
        SavedLandmark(name, at.latitude, at.longitude, null, profiles.toSet())

    @Test
    fun dataSavedBeforeProfilesLandsInDefault() {
        val sp = MemoryPrefs()
        sp.edit()
            .putString("routes", """[{"name":"Old","points":[[25,121.5],[25.001,121.5]],"end":2}]""")
            .putString("landmarks", """[{"name":"Shop","lat":25,"lon":121.5,"fav":true}]""")
            .apply()
        val store = Store(sp)
        assertEquals(DEFAULT_PROFILE, store.routes().single().profile)
        assertEquals(setOf(DEFAULT_PROFILE), store.landmarks().single().profiles)
        assertEquals(listOf(Profile(DEFAULT_PROFILE)), store.profiles())
    }

    @Test
    fun profilesRoundTripWithDefaultFirstAndMembershipsKept() {
        val sp = MemoryPrefs()
        val store = Store(sp)
        store.saveProfiles(listOf(Profile("Trip", visible = false), Profile(DEFAULT_PROFILE)))
        store.saveRoutes(listOf(route("R", "Trip")))
        store.saveLandmarks(listOf(mark("L", DEFAULT_PROFILE, "Trip")))
        val again = Store(sp)
        assertEquals(listOf(Profile(DEFAULT_PROFILE), Profile("Trip", visible = false)), again.profiles())
        assertEquals("Trip", again.routes().single().profile)
        assertEquals(setOf(DEFAULT_PROFILE, "Trip"), again.landmarks().single().profiles)
    }

    @Test
    fun aProfileUsedByDataButMissingFromTheListComesBack() {
        val store = Store(MemoryPrefs())
        store.saveRoutes(listOf(route("R", "Lost")))
        assertEquals(listOf(DEFAULT_PROFILE, "Lost"), store.profiles().map { it.name })
    }

    @Test
    fun sameRouteNameMayExistInTwoProfiles() {
        val store = Store(MemoryPrefs())
        store.upsertRoute(route("Route 1"))
        store.upsertRoute(route("Route 1", "Trip"))
        store.upsertRoute(route("Route 1", "Trip").copy(endMode = EndMode.ONCE))
        assertEquals(2, store.routes().size)
        assertEquals(EndMode.ONCE, store.routes().single { it.profile == "Trip" }.endMode)
    }

    @Test
    fun deletingAProfileTakesItsRoutesAndOnlyLandmarksThatHadNoOtherProfile() {
        val routes = listOf(route("Keep"), route("Gone", "Trip"))
        val marks = listOf(mark("Shared", DEFAULT_PROFILE, "Trip"), mark("Only", "Trip"), mark("Home", DEFAULT_PROFILE))
        val (r, l) = ProfileOps.deleteProfile("Trip", routes, marks)
        assertEquals(listOf("Keep"), r.map { it.name })
        assertEquals(listOf("Shared", "Home"), l.map { it.name })
        assertEquals(setOf(DEFAULT_PROFILE), l.first().profiles)
        assertTrue(runCatching { ProfileOps.deleteProfile(DEFAULT_PROFILE, routes, marks) }.isFailure)
    }

    @Test
    fun visibilityFollowsProfiles() {
        val marks = listOf(mark("A", DEFAULT_PROFILE), mark("B", "Trip"), mark("C", DEFAULT_PROFILE, "Trip"))
        assertEquals(listOf("B", "C"), ProfileOps.visibleLandmarks(marks, setOf("Trip")).map { it.name })
        assertEquals(
            listOf("Gone"),
            ProfileOps.visibleRoutes(listOf(route("Keep"), route("Gone", "Trip")), setOf("Trip")).map {
                it.name
            }
        )
    }

    @Test
    fun mergingNeverReplaces() {
        val existing = listOf(route("Route 1", "Trip"), route("Route 1"))
        val marks = listOf(mark("Shop", DEFAULT_PROFILE), mark("Park", DEFAULT_PROFILE))
        val far = GeoPoint(25.01, 121.5)
        val incoming = Transfer.Bundle(
            listOf(route("Route 1"), route("Route 1"), route("Walk")),
            listOf(mark("Shop", DEFAULT_PROFILE), mark("Park", DEFAULT_PROFILE, at = far), mark("New", DEFAULT_PROFILE))
        )
        val m = ProfileOps.merge(existing, marks, incoming, "Trip")
        assertEquals(
            listOf("Route 1", "Route 1 (2)", "Route 1 (3)", "Walk"),
            m.routes.filter { it.profile == "Trip" }.map { it.name }
        )
        assertEquals("Default's route is untouched", 1, m.routes.count { it.profile == DEFAULT_PROFILE })
        // same name and place: one landmark, now in both profiles
        assertEquals(setOf(DEFAULT_PROFILE, "Trip"), m.landmarks.single { it.name == "Shop" }.profiles)
        // same name elsewhere: a separate, renamed landmark
        assertEquals(setOf("Trip"), m.landmarks.single { it.name == "Park (2)" }.profiles)
        assertEquals(setOf(DEFAULT_PROFILE), m.landmarks.single { it.name == "Park" }.profiles)
        assertEquals(Triple(3, 2, 1), Triple(m.routesAdded, m.landmarksAdded, m.landmarksJoined))
    }

    @Test
    fun uniqueNames() {
        assertEquals("Trip", ProfileOps.uniqueName("Trip", listOf(DEFAULT_PROFILE)))
        assertEquals("Trip (3)", ProfileOps.uniqueName("Trip", listOf("Trip", "Trip (2)")))
        assertEquals("Imported", ProfileOps.uniqueName("  ", emptyList()))
        assertEquals("taipei", ProfileOps.profileNameFromFile("content/dl/taipei.json", emptyList()))
        assertEquals("Imported", ProfileOps.profileNameFromFile(null, emptyList()))
        assertFalse(ProfileOps.profileNameFromFile("Default.json", listOf(DEFAULT_PROFILE)) == DEFAULT_PROFILE)
    }
}
