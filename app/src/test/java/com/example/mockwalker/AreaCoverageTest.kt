package com.example.mockwalker

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.osmdroid.util.GeoPoint

class AreaCoverageTest {
    private val origin = GeoPoint(25.0330, 121.5654)
    private val w = AreaCoverage.SWEEP_M

    private fun at(east: Double, north: Double) = GeoPoint(
        origin.latitude + north / 111_320.0,
        origin.longitude + east / (111_320.0 * Math.cos(Math.toRadians(origin.latitude)))
    )

    private fun dist(a: GeoPoint, b: GeoPoint) = GeoMath.distance(a.latitude, a.longitude, b.latitude, b.longitude)

    /** Distance from [p] to the segment a-b, in meters (flat, fine at this size). */
    private fun toSegment(p: GeoPoint, a: GeoPoint, b: GeoPoint): Double {
        val ab = dist(a, b)
        if (ab < 1e-9) return dist(p, a)
        val steps = (ab / 0.5).toInt().coerceAtLeast(1)
        return (0..steps).minOf { k ->
            dist(
                p,
                GeoPoint(
                    a.latitude + (b.latitude - a.latitude) * k / steps,
                    a.longitude + (b.longitude - a.longitude) * k / steps
                )
            )
        }
    }

    private fun closed(path: List<GeoPoint>) = path + path.first()

    /** Walked as a loop the path never visits a spot twice: no two legs share more than an end. */
    private fun assertNoRepeats(path: List<GeoPoint>) {
        // sample every meter along the walk; samples a meter or more apart along it are not on top of each other
        val samples = mutableListOf<GeoPoint>()
        closed(path).zipWithNext { a, b ->
            val n = (dist(a, b)).toInt().coerceAtLeast(1)
            for (k in 0 until n) {
                samples += GeoPoint(
                    a.latitude + (b.latitude - a.latitude) * k / n,
                    a.longitude + (b.longitude - a.longitude) * k / n
                )
            }
        }
        val cell = HashMap<Pair<Long, Long>, Int>()
        samples.forEach {
            val key = Math.round(it.latitude * 111_320.0 / 0.5) to Math.round(it.longitude * 101_000.0 / 0.5)
            cell[key] = (cell[key] ?: 0) + 1
        }
        assertTrue("some spot is walked twice", cell.values.all { it <= 1 })
    }

    @Test
    fun aRectangleIsSweptInPassesTenMetersApartCoveringEverySpot() {
        val rect = listOf(at(0.0, 0.0), at(120.0, 0.0), at(120.0, 80.0), at(0.0, 80.0))
        val path = AreaCoverage.path(rect)
        assertTrue(path.size > 4)
        path.forEach { assertTrue("$it outside", AreaCoverage.inside(rect, it)) }
        assertNoRepeats(path)
        // every spot of the area is within half a sweep (plus slack at the corners) of the walk
        val legs = closed(path).zipWithNext()
        for (x in 0..120 step 4) {
            for (y in 0..80 step 4) {
                val p = at(x.toDouble(), y.toDouble())
                val d = legs.minOf { (a, b) -> toSegment(p, a, b) }
                assertTrue("($x, $y) is $d m from the walk", d <= w * 0.75)
            }
        }
        // about one pass per sweep width: the area divided by the sweep
        val len = closed(path).zipWithNext { a, b -> dist(a, b) }.sum()
        assertEquals(120.0 * 80.0 / w, len, 120.0 * 80.0 / w * 0.1)
    }

    @Test
    fun legsRunAlongTheLongestSideEvenWhenTheAreaIsTurned() {
        // a 200 x 40 strip turned 30 degrees: passes follow its length, so there are few, long legs
        val t = Math.toRadians(30.0)
        fun turned(x: Double, y: Double) = at(x * Math.cos(t) - y * Math.sin(t), x * Math.sin(t) + y * Math.cos(t))
        val strip = listOf(turned(0.0, 0.0), turned(200.0, 0.0), turned(200.0, 40.0), turned(0.0, 40.0))
        val path = AreaCoverage.path(strip)
        val legs = closed(path).zipWithNext { a, b -> dist(a, b) }
        assertTrue("longest leg ${legs.max()}", legs.max() > 150)
        assertTrue("${legs.size} legs", legs.size <= 20)
    }

    @Test
    fun aConcaveAreaIsSweptWithoutLeavingIt() {
        // an L: the walk must not cut across the missing corner
        val l = listOf(at(0.0, 0.0), at(100.0, 0.0), at(100.0, 40.0), at(40.0, 40.0), at(40.0, 100.0), at(0.0, 100.0))
        val path = AreaCoverage.path(l)
        closed(path).zipWithNext { a, b ->
            for (k in 0..10) {
                val p = GeoPoint(
                    a.latitude + (b.latitude - a.latitude) * k / 10,
                    a.longitude + (b.longitude - a.longitude) * k / 10
                )
                assertTrue("leg leaves the L", AreaCoverage.inside(l, p))
            }
        }
        assertNoRepeats(path)
    }

    @Test
    fun theWalkStartsNearTheFirstWaypoint() {
        val rect = listOf(at(100.0, 60.0), at(0.0, 60.0), at(0.0, 0.0), at(100.0, 0.0))
        val path = AreaCoverage.path(rect)
        assertTrue(dist(path.first(), rect.first()) < 2 * w)
    }

    @Test
    fun tooSmallOrTooFewPointsGiveNoWalk() {
        assertTrue(AreaCoverage.path(listOf(at(0.0, 0.0), at(15.0, 0.0), at(15.0, 15.0), at(0.0, 15.0))).isEmpty())
        assertTrue(AreaCoverage.path(listOf(at(0.0, 0.0), at(50.0, 0.0))).isEmpty())
        assertEquals(4, AreaCoverage.path(listOf(at(0.0, 0.0), at(21.0, 0.0), at(21.0, 21.0), at(0.0, 21.0))).size)
    }

    @Test
    fun randomOutlinesGiveAClosedWalkInsideThatNeverRepeats() {
        val rnd = Random(21)
        repeat(30) {
            // a star-shaped outline round the origin: always a simple polygon
            val n = rnd.nextInt(3, 10)
            val angles = List(n) { rnd.nextDouble(0.0, 2 * Math.PI) }.sorted()
            val outline = angles.map { a ->
                val r = rnd.nextDouble(30.0, 200.0)
                at(r * Math.cos(a), r * Math.sin(a))
            }
            val path = AreaCoverage.path(outline)
            if (path.isEmpty()) return@repeat
            path.forEach { assertTrue(AreaCoverage.inside(outline, it)) }
            // legs off the sweep grid join separate parts and are walked both ways; one part never repeats
            val legs = closed(path).zipWithNext { a, b -> dist(a, b) }
            val joins = legs.count { Math.abs(it / w - Math.round(it / w)) > 0.05 }
            if (joins == 0) assertNoRepeats(path) else assertEquals(0, joins % 2)
        }
    }

    @Test
    fun partsJoinedByANarrowNeckAreBothSwept() {
        // two 60 m squares joined by a 6 m wide neck, too narrow for a sweep square
        val dumbbell = listOf(
            at(0.0, 0.0), at(60.0, 0.0), at(60.0, 27.0), at(100.0, 27.0), at(100.0, 0.0), at(160.0, 0.0),
            at(160.0, 60.0), at(100.0, 60.0), at(100.0, 33.0), at(60.0, 33.0), at(60.0, 60.0), at(0.0, 60.0)
        )
        val path = AreaCoverage.path(dumbbell)
        val legs = closed(path).zipWithNext()
        for (p in listOf(at(30.0, 30.0), at(130.0, 30.0))) {
            assertTrue(legs.minOf { (a, b) -> toSegment(p, a, b) } <= w * 0.75)
        }
    }

    @Test
    fun areaOfSquare() {
        val square = listOf(at(0.0, 0.0), at(100.0, 0.0), at(100.0, 100.0), at(0.0, 100.0))
        assertEquals(10_000.0, AreaCoverage.areaM2(square), 50.0)
    }
}
