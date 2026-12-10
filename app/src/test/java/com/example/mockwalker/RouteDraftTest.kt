package com.example.mockwalker

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.osmdroid.util.GeoPoint

class RouteDraftTest {
    private val a = GeoPoint(25.0, 121.0)
    private val b = GeoPoint(25.001, 121.0)
    private val c = GeoPoint(25.001, 121.001)
    private val there = GeoPoint(37.0, -122.0)

    private fun dist(p: GeoPoint, q: GeoPoint) = GeoMath.distance(p.latitude, p.longitude, q.latitude, q.longitude)

    @Test
    fun undoDropsBreaksPastTheEnd() {
        val d = RouteDraft()
        d.replace(listOf(a, b, c), setOf(2))
        d.undo()
        assertEquals(listOf(a, b), d.points)
        assertEquals(emptySet<Int>(), d.breaks)
    }

    @Test
    fun replaceKeepsOnlyValidBreaks() {
        val d = RouteDraft()
        d.replace(listOf(a, b, c), setOf(0, 1, 2, 3, -1), "Text AB")
        assertEquals(setOf(1, 2), d.breaks)
        assertEquals("Text AB", d.suggestedName)
    }

    @Test
    fun cutThenPasteTwiceReproducesThePathElsewhere() {
        val d = RouteDraft()
        d.replace(listOf(a, b, c), setOf(2), "Text AB")
        assertTrue(d.cut(EndMode.LOOP))
        assertTrue(d.points.isEmpty())
        assertNull(d.suggestedName)

        repeat(2) {
            d.togglePlacing(RouteDraft.Placing.PASTE)
            val placed = d.placeAt(there)
            assertEquals(RouteDraft.Placed(EndMode.LOOP), placed)
            assertEquals(3, d.points.size)
            assertEquals(setOf(2), d.breaks)
            assertEquals("Text AB", d.suggestedName)
            assertEquals(dist(a, b), dist(d.points[0], d.points[1]), 0.01)
            assertNull(d.placing)
        }
        assertNotNull("the clipboard survives pasting", d.clipboard)
    }

    @Test
    fun cuttingNothingKeepsTheClipboard() {
        val d = RouteDraft()
        d.replace(listOf(a, b))
        d.cut(EndMode.ONCE)
        val clip = d.clipboard
        assertFalse(d.cut(EndMode.LOOP))
        assertEquals(clip, d.clipboard)
    }

    @Test
    fun moveKeepsBreaksAndNameAndEndMode() {
        val d = RouteDraft()
        d.replace(listOf(a, b, c), setOf(2), "Square")
        d.togglePlacing(RouteDraft.Placing.MOVE)
        assertEquals(RouteDraft.Placed(null), d.placeAt(there))
        assertEquals(setOf(2), d.breaks)
        assertEquals("Square", d.suggestedName)
        assertEquals(0.0, dist(PathTransform.center(d.points), there), 1.0)
    }

    @Test
    fun placingIsOnlyPendingWhileItCanHappen() {
        val d = RouteDraft()
        d.togglePlacing(RouteDraft.Placing.MOVE)
        assertNull("nothing to move", d.placing)
        d.togglePlacing(RouteDraft.Placing.PASTE)
        assertNull("nothing to paste", d.placing)

        d.replace(listOf(a))
        d.togglePlacing(RouteDraft.Placing.MOVE)
        assertEquals(RouteDraft.Placing.MOVE, d.placing)
        d.undo()
        assertNull("the path to move is gone", d.placing)
        assertNull(d.placeAt(there))

        d.replace(listOf(a, b))
        d.togglePlacing(RouteDraft.Placing.MOVE)
        d.togglePlacing(RouteDraft.Placing.MOVE)
        assertNull("the same button again cancels", d.placing)
    }

    @Test
    fun reshapeMustKeepTheWaypointCount() {
        val d = RouteDraft()
        d.replace(listOf(a, b))
        d.reshape(listOf(b, a))
        assertEquals(listOf(b, a), d.points)
        val failed = runCatching { d.reshape(listOf(a)) }
        assertTrue(failed.isFailure)
    }

    /** Random edit sequences never break the invariants the UI relies on. */
    @Test
    fun invariantsHoldUnderRandomEdits() {
        val rnd = Random(42)
        val d = RouteDraft()
        repeat(5_000) {
            val p = GeoPoint(rnd.nextDouble(-60.0, 60.0), rnd.nextDouble(-179.0, 179.0))
            when (rnd.nextInt(8)) {
                0, 1 -> d.add(p)
                2 -> d.undo()
                3 -> d.replace(List(rnd.nextInt(0, 6)) { p }, List(rnd.nextInt(0, 4)) { rnd.nextInt(-1, 7) }.toSet())
                4 -> d.cut(EndMode.entries[rnd.nextInt(EndMode.entries.size)])
                5 -> d.togglePlacing(RouteDraft.Placing.entries[rnd.nextInt(2)])
                6 -> d.placeAt(p)
                7 -> d.clear()
            }
            assertTrue("breaks ${d.breaks} of ${d.points.size}", d.breaks.all { it in 1 until d.points.size })
            if (d.placing == RouteDraft.Placing.MOVE) assertTrue(d.points.isNotEmpty())
            if (d.placing == RouteDraft.Placing.PASTE) assertNotNull(d.clipboard)
        }
    }
}
