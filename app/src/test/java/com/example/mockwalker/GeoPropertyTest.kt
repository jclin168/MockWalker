package com.example.mockwalker

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.osmdroid.util.GeoPoint

/**
 * Properties checked over many random inputs. The seed is fixed so a failure reproduces;
 * the failing case is printed in the assertion message.
 */
class GeoPropertyTest {
    private val runs = 500

    private fun forAll(seed: Int, body: (Random) -> Unit) {
        val rnd = Random(seed)
        repeat(runs) { body(rnd) }
    }

    // walking areas: away from the poles, anywhere in longitude, including across the antimeridian
    private fun Random.point() = GeoPoint(nextDouble(-75.0, 75.0), nextDouble(-180.0, 180.0))
    private fun Random.bearing() = nextDouble(-Math.PI, Math.PI)
    private fun dist(a: GeoPoint, b: GeoPoint) = GeoMath.distance(a.latitude, a.longitude, b.latitude, b.longitude)
    private fun angleDiffRad(a: Double, b: Double) = abs(Math.IEEEremainder(a - b, 2 * Math.PI))

    @Test
    fun destinationTravelsTheRequestedDistanceAndBearing() = forAll(1) { r ->
        val p = r.point()
        val br = r.bearing()
        val d = r.nextDouble(1.0, 20_000.0)
        val (lat, lon) = GeoMath.destination(p.latitude, p.longitude, br, d)
        val case = "from $p bearing $br distance $d"
        assertTrue("longitude $lon out of range, $case", lon >= -180.0 && lon < 180.0)
        assertEquals(case, d, GeoMath.distance(p.latitude, p.longitude, lat, lon), d * 1e-9 + 1e-6)
        assertEquals(case, 0.0, angleDiffRad(br, GeoMath.bearing(p.latitude, p.longitude, lat, lon)), 1e-6)
    }

    @Test
    fun distanceIsAMetric() = forAll(2) { r ->
        val a = r.point()
        val b = GeoMath.destination(a.latitude, a.longitude, r.bearing(), r.nextDouble(0.0, 5_000.0))
            .let { GeoPoint(it.first, it.second) }
        val c = GeoMath.destination(b.latitude, b.longitude, r.bearing(), r.nextDouble(0.0, 5_000.0))
            .let { GeoPoint(it.first, it.second) }
        val case = "$a $b $c"
        assertEquals(case, 0.0, dist(a, a), 1e-9)
        assertEquals(case, dist(a, b), dist(b, a), 1e-6)
        assertTrue(case, dist(a, c) <= dist(a, b) + dist(b, c) + 1e-6)
    }

    private fun Random.shape(): List<GeoPoint> {
        val c = point()
        return List(nextInt(2, 30)) {
            val (lat, lon) = GeoMath.destination(c.latitude, c.longitude, bearing(), nextDouble(0.0, 1_000.0))
            GeoPoint(lat, lon)
        }
    }

    @Test
    fun rotatingAndRotatingBackIsTheIdentity() = forAll(3) { r ->
        val pts = r.shape()
        val pivot = PathTransform.center(pts)
        val deg = r.nextDouble(-720.0, 720.0)
        val back = PathTransform.rotate(PathTransform.rotate(pts, deg, pivot), -deg, pivot)
        pts.indices.forEach { i -> assertEquals("rotate $deg of $pts", 0.0, dist(pts[i], back[i]), 1e-3) }
    }

    @Test
    fun rotationTurnsEveryPointByTheAngleAndKeepsItsDistance() = forAll(4) { r ->
        val pts = r.shape()
        val pivot = PathTransform.center(pts)
        val deg = r.nextDouble(-360.0, 360.0)
        val turned = PathTransform.rotate(pts, deg, pivot)
        pts.indices.forEach { i ->
            val d = dist(pivot, pts[i])
            assertEquals(d, dist(pivot, turned[i]), 1e-3)
            if (d > 1.0) {
                val before = GeoMath.bearing(pivot.latitude, pivot.longitude, pts[i].latitude, pts[i].longitude)
                val after = GeoMath.bearing(pivot.latitude, pivot.longitude, turned[i].latitude, turned[i].longitude)
                assertEquals("rotate $deg", 0.0, angleDiffRad(before + Math.toRadians(deg), after), 1e-6)
            }
        }
    }

    @Test
    fun movingKeepsTheShapesSizeWithinAFractionOfAPercent() = forAll(5) { r ->
        val pts = r.shape()
        val moved = PathTransform.moveTo(pts, r.point())
        for (i in pts.indices) {
            for (j in i + 1 until pts.size) {
                val before = dist(pts[i], pts[j])
                // a rigid move on a sphere is only approximate for a 2 km shape: allow 0.5% + 1 m
                assertEquals("move of $pts", before, dist(moved[i], moved[j]), before * 0.005 + 1.0)
            }
        }
    }

    @Test
    fun routeSamplesStayOnTheRouteAndEndsAreExact() = forAll(6) { r ->
        val pts = r.shape()
        val mode = EndMode.entries[r.nextInt(EndMode.entries.size)]
        val path = RoutePath(pts, mode)
        if (path.totalM <= 0.0) return@forAll
        val legSum = path.nodes.zipWithNext { a, b -> dist(a, b) }.sum()
        assertEquals(legSum, path.totalM, 1e-6)

        val start = path.sampleAt(0.0)
        assertEquals(0.0, dist(GeoPoint(start.lat, start.lon), pts.first()), 1e-6)
        val t = r.nextDouble(0.0, path.totalM * 3)
        val s = path.sampleAt(t)
        assertTrue("heading ${s.headingDeg}", s.headingDeg >= 0.0 && s.headingDeg < 360.0)
        // a sampled point is never further from the start than the walked distance along the path
        assertTrue(dist(GeoPoint(s.lat, s.lon), pts.first()) <= path.totalM + 1e-3)
        if (mode == EndMode.ONCE) {
            val end = path.sampleAt(path.totalM + r.nextDouble(0.0, 100.0))
            assertTrue(end.finished)
            assertEquals(0.0, dist(GeoPoint(end.lat, end.lon), pts.last()), 1e-3)
        } else {
            assertTrue("$mode never finishes", !s.finished)
        }
    }

    @Test
    fun textBreaksAlwaysStartALetterInsideThePath() = forAll(7) { r ->
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 "
        val text = String(CharArray(r.nextInt(1, 12)) { alphabet[r.nextInt(alphabet.length)] })
        val res = ShapeGen.text(r.point(), text, r.nextDouble(5.0, 200.0), r.nextDouble(-180.0, 180.0))
        if (text.isBlank()) {
            assertEquals(null, res)
            return@forAll
        }
        requireNotNull(res) { "no path for \"$text\"" }
        assertEquals("\"$text\"", text.count { it != ' ' } - 1, res.breaks.size)
        assertTrue("\"$text\" ${res.breaks}", res.breaks.all { it in 1 until res.points.size })
    }

    @Test
    fun polygonVerticesSitOnTheCircle() = forAll(8) { r ->
        val c = r.point()
        val radius = r.nextDouble(1.0, 1_000.0)
        val sides = r.nextInt(3, 40)
        val poly = ShapeGen.polygon(c, sides, radius, r.nextDouble(-360.0, 360.0)).points
        assertEquals(sides, poly.size)
        poly.forEach { assertEquals(radius, dist(c, it), radius * 1e-9 + 1e-6) }
    }
}
