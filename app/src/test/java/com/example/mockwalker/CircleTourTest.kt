package com.example.mockwalker

import kotlin.math.PI
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.osmdroid.util.GeoPoint

class CircleTourTest {
    private val origin = GeoPoint(25.0330, 121.5654)
    private val rings = CircleTour.Rings.DEFAULT
    private val outer = rings.outerM
    private val inner = rings.innerM

    private fun dist(a: GeoPoint, b: GeoPoint) = GeoMath.distance(a.latitude, a.longitude, b.latitude, b.longitude)

    private fun offset(from: GeoPoint, bearingDeg: Double, m: Double) =
        GeoMath.destination(from.latitude, from.longitude, Math.toRadians(bearingDeg), m).let {
            GeoPoint(it.first, it.second)
        }

    private fun pathLength(pts: List<GeoPoint>) = pts.zipWithNext { a, b -> dist(a, b) }.sum()

    /** Largest gap, in degrees, between the bearings of [pts] seen from [c]. */
    private fun largestGapDeg(c: GeoPoint, pts: List<GeoPoint>): Double {
        val angles = pts.map {
            (Math.toDegrees(GeoMath.bearing(c.latitude, c.longitude, it.latitude, it.longitude)) + 360) % 360
        }.sorted()
        if (angles.isEmpty()) return 360.0
        return (angles.zipWithNext { a, b -> b - a } + (angles.first() + 360 - angles.last())).max()
    }

    /** Every circle of [radii] around [c] is walked all the way round. */
    private fun assertCirclesCovered(c: GeoPoint, path: List<GeoPoint>, radii: List<Double> = rings.radii) {
        for (r in radii) {
            val on = path.filter { kotlin.math.abs(dist(c, it) - r) < 0.05 }
            // at 5 m spacing a 15 m circle has a point about every 19°
            assertTrue("circle $r m around $c: gap ${largestGapDeg(c, on)}°", largestGapDeg(c, on) < 25.0)
        }
    }

    @Test
    fun aLoneCenterStartsOnTheInnerCircleAndWalksBoth() {
        val path = CircleTour.build(listOf(origin))
        assertCirclesCovered(origin, path)
        assertEquals(inner, dist(origin, path.first()), 0.01)
        assertEquals(outer, dist(origin, path.last()), 0.01)
        // the loop's closing leg steps straight back in
        assertEquals(outer - inner, dist(path.first(), path.last()), 0.01)
        // inner and outer circle plus the step out, polygon chords a little shorter than arcs
        val ideal =
            2 * PI * outer + 2 * PI * inner + (outer - inner)
        assertEquals(ideal, pathLength(path), ideal * 0.01)
        path.forEach { assertTrue(dist(origin, it) <= outer + 1e-6) }
    }

    @Test
    fun legsBetweenCentersAreTheShortestStraightLines() {
        // two centers 200 m apart: each leg between them leaves one outer circle for the other's inner one
        val other = offset(origin, 60.0, 200.0)
        val path = CircleTour.build(listOf(origin, other))
        assertCirclesCovered(origin, path)
        assertCirclesCovered(other, path)
        // longer than the step between the circles: only the leg from one center to the other
        val legs = path.zipWithNext { a, b -> dist(a, b) }.filter { it > outer - inner + 1 }
        assertEquals(1, legs.size) // the second leg back is the LOOP closing segment
        assertEquals(200.0 - outer - inner, legs.single(), 0.01)
        assertEquals(200.0 - outer - inner, dist(path.last(), path.first()), 0.01)
    }

    @Test
    fun centersAreVisitedInTheShortestOrder() {
        // corners of a 300 m square, given in a crossing order
        val sq = listOf(0.0, 180.0, 90.0, 270.0).map { offset(origin, it + 45, 300 / Math.sqrt(2.0)) }
        val order = CircleTour.shortestLoop(sq)
        assertEquals(1200.0, CircleTour.loopLength(order, sq), 0.5)
    }

    @Test
    fun duplicateCentersCountOnce() {
        val twice = CircleTour.build(listOf(origin, GeoPoint(origin.latitude, origin.longitude)))
        assertEquals(CircleTour.build(listOf(origin)).size, twice.size)
    }

    @Test
    fun noCentersNoPath() = assertTrue(CircleTour.build(emptyList()).isEmpty())

    @Test
    fun randomCenterSetsAlwaysGiveAClosedWalkCoveringEveryCircle() {
        val rnd = Random(11)
        repeat(60) {
            val n = rnd.nextInt(1, 12)
            val centers = List(n) { offset(origin, rnd.nextDouble(0.0, 360.0), rnd.nextDouble(0.0, 800.0)) }
            val path = CircleTour.build(centers)
            centers.forEach { assertCirclesCovered(it, path) }
            // consecutive waypoints on a circle stay close; only legs between centers are long
            val longSteps = path.zipWithNext { a, b -> dist(a, b) }.count {
                it >
                    outer - inner + 0.01
            }
            assertTrue("$longSteps long steps for $n centers", longSteps <= n - 1)
        }
    }

    @Test
    fun theOrderIsAPermutationAndNeverWorseThanTheGivenOne() {
        val rnd = Random(12)
        repeat(40) {
            val n = rnd.nextInt(2, 16)
            val pts = List(n) { offset(origin, rnd.nextDouble(0.0, 360.0), rnd.nextDouble(0.0, 2_000.0)) }
            val order = CircleTour.shortestLoop(pts)
            assertEquals((0 until n).toSet(), order.toSet())
            assertEquals(n, order.size)
            assertTrue(CircleTour.loopLength(order, pts) <= CircleTour.loopLength(List(n) { it }, pts) + 1e-6)
        }
    }

    @Test
    fun exactOrderMatchesBruteForceOnSmallSets() {
        val rnd = Random(13)
        fun permutations(xs: List<Int>): List<List<Int>> =
            if (xs.size <= 1) listOf(xs) else xs.flatMap { x -> permutations(xs - x).map { listOf(x) + it } }
        repeat(20) {
            val n = rnd.nextInt(4, 8)
            val pts = List(n) { offset(origin, rnd.nextDouble(0.0, 360.0), rnd.nextDouble(0.0, 1_000.0)) }
            val best = permutations((1 until n).toList()).minOf { CircleTour.loopLength(listOf(0) + it, pts) }
            assertEquals(best, CircleTour.loopLength(CircleTour.shortestLoop(pts), pts), 1e-6)
        }
    }

    @Test
    fun defaultIsTwoCirclesFrom15MOut20MApart() {
        assertEquals(listOf(35.0, 15.0), CircleTour.Rings.DEFAULT.radii)
    }

    @Test
    fun threeRingsAreAllWalkedInnermostFirst() {
        val r3 = CircleTour.Rings(innerM = 15.0, count = 3, spacingM = 15.0)
        assertEquals(listOf(45.0, 30.0, 15.0), r3.radii)
        val path = CircleTour.build(listOf(origin), r3)
        assertCirclesCovered(origin, path, r3.radii)
        assertEquals(15.0, dist(origin, path.first()), 0.01)
        assertEquals(45.0, dist(origin, path.last()), 0.01)
        // three circles and two 15 m steps out
        val ideal = 2 * PI * (45.0 + 30.0 + 15.0) + 15.0 + 15.0
        assertEquals(ideal, pathLength(path), ideal * 0.01)
        path.forEach { assertTrue(dist(origin, it) <= 45.0 + 1e-6) }
    }

    @Test
    fun oneRingIsJustThatCircle() {
        val one = CircleTour.Rings(innerM = 25.0, count = 1, spacingM = 0.0)
        val path = CircleTour.build(listOf(origin), one)
        path.forEach { assertEquals(25.0, dist(origin, it), 0.05) }
        assertCirclesCovered(origin, path, listOf(25.0))
        assertEquals(0.0, dist(path.first(), path.last()), 0.01)
    }
}
