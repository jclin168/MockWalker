package com.example.mockwalker

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.floor
import kotlin.math.max
import org.osmdroid.util.GeoPoint

/**
 * One closed, single-stroke path that walks a set of concentric circles ([Rings]) around each of
 * several centers.
 *
 * Centers are visited in the order with the shortest total length (exact for a few centers,
 * nearest neighbor plus 2-opt beyond that). At each center the walker arrives on the outer circle
 * at the point facing the previous center, walks the whole outer circle and on to the point facing
 * the next center, then steps straight in to each smaller circle in turn and walks it all the way
 * round, steps from the innermost back out to the outer one, and heads straight for the next center. Walked with [EndMode.LOOP], the closing leg from the
 * last center back to the first is the straight line RoutePath adds.
 */
object CircleTour {
    /**
     * [count] circles around each center: the innermost of radius [innerM], each next one [spacingM]
     * further out.
     */
    data class Rings(val innerM: Double = 15.0, val count: Int = 2, val spacingM: Double = 20.0) {
        init {
            require(innerM > 0 && count >= 1 && (count == 1 || spacingM > 0)) { "bad rings $this" }
        }

        val outerM get() = innerM + (count - 1) * spacingM

        /** Outermost first, the order they are walked in. */
        val radii get() = List(count) { innerM + (count - 1 - it) * spacingM }

        companion object {
            val DEFAULT = Rings()
            const val MAX_COUNT = 10
            val INNER_RANGE = 1.0..1000.0
            val SPACING_RANGE = 1.0..1000.0
        }
    }

    /** Consecutive waypoints on a circle are at least this far apart, in a straight line. */
    private const val SPACING_M = ShapeGen.MIN_SPACING_M

    /** Up to this many centers the order is found by trying every one. */
    private const val EXACT_LIMIT = 8

    fun build(centers: List<GeoPoint>, rings: Rings = Rings.DEFAULT): List<GeoPoint> {
        val unique = dedupe(centers)
        if (unique.isEmpty()) return emptyList()
        val order = shortestLoop(unique)
        val tour = order.map { unique[it] }
        val out = mutableListOf<GeoPoint>()
        tour.forEachIndexed { i, c ->
            val prev = tour[(i - 1 + tour.size) % tour.size]
            val next = tour[(i + 1) % tour.size]
            // facing the neighbors; a lone center enters and leaves due north
            val inAngle = if (prev == c) 0.0 else bearing(c, prev)
            val outAngle = if (next == c) 0.0 else bearing(c, next)
            visit(out, c, inAngle, outAngle, rings.radii)
        }
        return out
    }

    /** Indices of [points] in the order of the shortest closed loop through all of them. */
    fun shortestLoop(points: List<GeoPoint>): List<Int> {
        val n = points.size
        if (n <= 3) return List(n) { it }
        val d = Array(n) { i -> DoubleArray(n) { j -> dist(points[i], points[j]) } }
        return if (n <= EXACT_LIMIT) exact(d) else twoOpt(nearestNeighbor(d), d)
    }

    fun loopLength(order: List<Int>, points: List<GeoPoint>): Double =
        order.indices.sumOf { dist(points[order[it]], points[order[(it + 1) % order.size]]) }

    /** Walks every circle of [radii] (outermost first) around [c], entering at bearing [inA] and leaving at [outA] (radians). */
    private fun visit(out: MutableList<GeoPoint>, c: GeoPoint, inA: Double, outA: Double, radii: List<Double>) {
        val outerM = radii.first()
        // outer: from the arrival point, head the short way toward the departure point and keep
        // going for a full turn plus that short arc, so the whole circle is walked and it ends facing next
        val short = wrap(outA - inA)
        val dir = if (short >= 0) 1.0 else -1.0
        arc(out, c, outerM, inA, dir * (2 * PI + abs(short)))
        // in to each smaller circle, round it, and back out at the departure point
        radii.drop(1).forEach { r -> arc(out, c, r, outA, dir * 2 * PI) }
        if (radii.size > 1) out.add(at(c, outA, outerM))
    }

    /**
     * Waypoints along a circle from [startRad], sweeping [sweepRad] (positive = clockwise), both ends
     * included, as many as fit with each chord at least [SPACING_M] long.
     */
    private fun arc(out: MutableList<GeoPoint>, c: GeoPoint, r: Double, startRad: Double, sweepRad: Double) {
        val minStep = if (SPACING_M >= 2 * r) PI else 2 * asin(SPACING_M / (2 * r))
        val steps = max(1, floor(abs(sweepRad) / minStep).toInt())
        for (k in 0..steps) out.add(at(c, startRad + sweepRad * k / steps, r))
    }

    private fun at(c: GeoPoint, rad: Double, r: Double): GeoPoint {
        val (lat, lon) = GeoMath.destination(c.latitude, c.longitude, rad, r)
        return GeoPoint(lat, lon)
    }

    /** Angle folded into -PI..PI. */
    private fun wrap(a: Double) = Math.IEEEremainder(a, 2 * PI)

    private fun bearing(a: GeoPoint, b: GeoPoint) = GeoMath.bearing(a.latitude, a.longitude, b.latitude, b.longitude)

    private fun dist(a: GeoPoint, b: GeoPoint) = GeoMath.distance(a.latitude, a.longitude, b.latitude, b.longitude)

    /** A landmark used as a waypoint shows up twice; centers within a meter count once. */
    private fun dedupe(points: List<GeoPoint>): List<GeoPoint> {
        val out = mutableListOf<GeoPoint>()
        points.forEach { p -> if (out.none { dist(it, p) < 1.0 }) out.add(p) }
        return out
    }

    private fun length(order: IntArray, d: Array<DoubleArray>) = order.indices.sumOf {
        d[order[it]][
            order[
                (it + 1) %
                    order.size
            ]
        ]
    }

    /** Every order with the first point fixed (a loop has no start). */
    private fun exact(d: Array<DoubleArray>): List<Int> {
        val n = d.size
        val cur = IntArray(n) { it }
        var best = cur.copyOf()
        var bestLen = length(cur, d)
        fun permute(k: Int) {
            if (k == n) {
                val len = length(cur, d)
                if (len < bestLen - 1e-9) {
                    bestLen = len
                    best = cur.copyOf()
                }
                return
            }
            for (i in k until n) {
                cur[k] = cur[i].also { cur[i] = cur[k] }
                permute(k + 1)
                cur[k] = cur[i].also { cur[i] = cur[k] }
            }
        }
        permute(1)
        return best.toList()
    }

    private fun nearestNeighbor(d: Array<DoubleArray>): IntArray {
        val n = d.size
        val used = BooleanArray(n)
        val order = IntArray(n)
        used[0] = true
        for (k in 1 until n) {
            val last = order[k - 1]
            var pick = -1
            for (j in 0 until n) if (!used[j] && (pick < 0 || d[last][j] < d[last][pick])) pick = j
            order[k] = pick
            used[pick] = true
        }
        return order
    }

    /** Reverses segments while that shortens the loop. */
    private fun twoOpt(start: IntArray, d: Array<DoubleArray>): List<Int> {
        val o = start.copyOf()
        val n = o.size
        var improved = true
        while (improved) {
            improved = false
            for (i in 0 until n - 1) {
                for (j in i + 2 until n) {
                    val a = o[i]
                    val b = o[i + 1]
                    val c = o[j]
                    val e = o[(j + 1) % n]
                    if (a == e) continue
                    if (d[a][c] + d[b][e] < d[a][b] + d[c][e] - 1e-9) {
                        o.reverse(i + 1, j + 1)
                        improved = true
                    }
                }
            }
        }
        return o.toList()
    }
}
