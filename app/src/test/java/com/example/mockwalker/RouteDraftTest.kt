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

class RouteDraftEditTest {
    private val o = GeoPoint(25.0, 121.0)

    /** A point [east] m east and [north] m north of [o]. */
    private fun at(east: Double, north: Double): GeoPoint {
        val (la, lo) = GeoMath.destination(o.latitude, o.longitude, Math.PI / 2, east)
        val (la2, lo2) = GeoMath.destination(la, lo, 0.0, north)
        return GeoPoint(la2, lo2)
    }

    private fun draft(vararg pts: GeoPoint, breaks: Set<Int> = emptySet()) =
        RouteDraft().apply { replace(pts.toList(), breaks) }

    // a straight line west to east: 0 m, 40 m, 80 m
    private val line = arrayOf(at(0.0, 0.0), at(40.0, 0.0), at(80.0, 0.0))

    @Test
    fun aTapBesideALegGoesInsideThatLeg() {
        assertEquals(1, draft(*line).insertionIndex(at(15.0, 5.0), EndMode.ONCE, 30.0))
        assertEquals(2, draft(*line).insertionIndex(at(60.0, -5.0), EndMode.ONCE, 30.0))
    }

    @Test
    fun aTapBeyondAnEndExtendsTheRoute() {
        assertEquals(0, draft(*line).insertionIndex(at(-20.0, 0.0), EndMode.ONCE, 30.0))
        assertEquals(3, draft(*line).insertionIndex(at(100.0, 3.0), EndMode.PING_PONG, 30.0))
    }

    @Test
    fun tapsFartherThanTheLimitFromEveryPointAreNotInsertions() {
        // 20 m off the middle of the 40 m leg is within 30 m of no waypoint
        assertEquals(null, draft(*line).insertionIndex(at(20.0, 25.0), EndMode.ONCE, 30.0))
        assertEquals(null, RouteDraft().insertionIndex(o, EndMode.ONCE, 30.0))
    }

    @Test
    fun theLoopsClosingLegAppends() {
        val tri = draft(at(0.0, 0.0), at(40.0, 0.0), at(20.0, 40.0))
        // beside the leg from the last point back to the first
        assertEquals(3, tri.insertionIndex(at(5.0, 22.0), EndMode.LOOP, 30.0))
        // an open route has no closing leg: the nearest walked leg is then b -> c (21.5 m vs 22 m to a -> b)
        assertEquals(2, tri.insertionIndex(at(5.0, 22.0), EndMode.ONCE, 30.0))
    }

    @Test
    fun penUpJumpsAreNotLegs() {
        // two strokes: 0-40 and 80-120, the jump 40 -> 80 is not walked
        val d = draft(at(0.0, 0.0), at(40.0, 0.0), at(80.0, 0.0), at(120.0, 0.0), breaks = setOf(2))
        assertEquals(1, d.insertionIndex(at(45.0, 1.0), EndMode.ONCE, 30.0))
        assertEquals(3, d.insertionIndex(at(78.0, 1.0), EndMode.ONCE, 30.0))
    }

    @Test
    fun insertingAndRemovingKeepStrokesWithTheirPoints() {
        val a = at(0.0, 0.0)
        val b = at(40.0, 0.0)
        val c = at(80.0, 0.0)
        val e = at(120.0, 0.0)
        val d = draft(a, b, c, e, breaks = setOf(2)) // strokes a-b, c-e
        val x = at(20.0, 0.0)
        d.insertAt(1, x)
        assertEquals(listOf(a, x, b, c, e), d.points)
        assertEquals(setOf(3), d.breaks)
        d.removeAt(3) // the stroke's first point: the next one starts it now
        assertEquals(listOf(a, x, b, e), d.points)
        assertEquals(setOf(3), d.breaks)
        d.removeAt(3) // the stroke is gone
        assertEquals(emptySet<Int>(), d.breaks)
        d.movePoint(0, c)
        assertEquals(listOf(c, x, b), d.points)
    }

    @Test
    fun removingTheLastPointCancelsAPendingMove() {
        val d = draft(o)
        d.togglePlacing(RouteDraft.Placing.MOVE)
        d.removeAt(0)
        assertEquals(null, d.placing)
    }
}
