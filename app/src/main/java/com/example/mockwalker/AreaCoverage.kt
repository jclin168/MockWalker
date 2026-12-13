package com.example.mockwalker

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import org.osmdroid.util.GeoPoint

/**
 * A single-stroke walk that sweeps the whole inside of a polygon in passes [SWEEP_M] apart, never
 * crossing or repeating itself, and ends where it began (walked as a loop it starts over).
 *
 * Spanning-tree coverage: the area is cut into squares twice the sweep width, a spanning tree joins
 * the squares that fit inside, and the walk goes round that tree with the tree on one side, which
 * visits each quarter square (one sweep wide) exactly once. The tree prefers going straight, so the
 * walk is mostly long back-and-forth passes. The grid is lined up with the polygon's longest side and
 * shifted to fit as many squares as it can. Parts joined only by a strip too narrow for a square are
 * swept one after another, with a straight leg between them.
 */
object AreaCoverage {
    const val SWEEP_M = 10.0

    /** Grids with more squares than this are refused (an area of tens of square kilometers). */
    private const val MAX_CELLS = 400_000

    /** Waypoints of the sweep, or an empty list when no square fits (or the area is far too big). */
    fun path(area: List<GeoPoint>, sweepM: Double = SWEEP_M): List<GeoPoint> {
        if (area.size < 3) return emptyList()
        val frame = Frame(area)
        val best = listOf(0.0, 0.5).flatMap { ox -> listOf(0.0, 0.5).map { oy -> ox to oy } }
            .mapNotNull { (ox, oy) -> Grid.fit(frame, sweepM, ox, oy) }
            .maxByOrNull { it.cells.size } ?: return emptyList()
        val start = frame.toLocal(area.first())
        return best.walk(start).map { frame.toGeo(it.first, it.second) }
    }

    /** Enclosed area in square meters (shoelace; a self-crossing outline counts its loops signed). */
    fun areaM2(points: List<GeoPoint>): Double {
        if (points.size < 3) return 0.0
        val f = Frame(points)
        var sum = 0.0
        for (i in f.xs.indices) {
            val j = (i + 1) % f.xs.size
            sum += f.xs[i] * f.ys[j] - f.xs[j] * f.ys[i]
        }
        return kotlin.math.abs(sum) / 2
    }

    /** Whether [p] is inside the polygon [area] (even-odd rule). */
    fun inside(area: List<GeoPoint>, p: GeoPoint): Boolean {
        val f = Frame(area)
        val (x, y) = f.toLocal(p)
        return f.inside(x, y)
    }

    /** Local meters around the area's center, turned so the longest side runs along x. */
    private class Frame(area: List<GeoPoint>) {
        val origin = PathTransform.center(area)
        private val kLat = 111_320.0
        private val kLon = 111_320.0 * cos(Math.toRadians(origin.latitude))
        private val angle: Double
        val xs: DoubleArray
        val ys: DoubleArray

        init {
            val ex = area.map { (it.longitude - origin.longitude) * kLon }
            val ny = area.map { (it.latitude - origin.latitude) * kLat }
            val longest = area.indices.maxBy { i ->
                val j = (i + 1) % area.size
                hypot(ex[j] - ex[i], ny[j] - ny[i])
            }
            val j = (longest + 1) % area.size
            angle = atan2(ny[j] - ny[longest], ex[j] - ex[longest])
            xs = DoubleArray(area.size) { rotX(ex[it], ny[it]) }
            ys = DoubleArray(area.size) { rotY(ex[it], ny[it]) }
        }

        private fun rotX(e: Double, n: Double) = e * cos(-angle) - n * sin(-angle)

        private fun rotY(e: Double, n: Double) = e * sin(-angle) + n * cos(-angle)

        fun toLocal(p: GeoPoint): Pair<Double, Double> {
            val e = (p.longitude - origin.longitude) * kLon
            val n = (p.latitude - origin.latitude) * kLat
            return rotX(e, n) to rotY(e, n)
        }

        fun toGeo(x: Double, y: Double): GeoPoint {
            val e = x * cos(angle) - y * sin(angle)
            val n = x * sin(angle) + y * cos(angle)
            return GeoPoint(origin.latitude + n / kLat, origin.longitude + e / kLon)
        }

        fun inside(px: Double, py: Double): Boolean {
            var c = false
            var j = xs.size - 1
            for (i in xs.indices) {
                if ((ys[i] > py) != (ys[j] > py) &&
                    px < (xs[j] - xs[i]) * (py - ys[i]) / (ys[j] - ys[i]) + xs[i]
                ) {
                    c = !c
                }
                j = i
            }
            return c
        }
    }

    /**
     * Squares of side 2 * [w] whose four quarter-square centers are all inside, on a grid whose
     * corner sits at ([x0], [y0]); cell (i, j) packed as i * [ny] + j.
     */
    private class Grid(val w: Double, val x0: Double, val y0: Double, val nx: Int, val ny: Int, val cells: Set<Int>) {
        companion object {
            fun fit(f: Frame, w: Double, offX: Double, offY: Double): Grid? {
                val d = 2 * w
                val x0 = f.xs.min() - offX * d
                val y0 = f.ys.min() - offY * d
                val nx = floor((f.xs.max() - x0) / d).toInt() + 1
                val ny = floor((f.ys.max() - y0) / d).toInt() + 1
                if (nx.toLong() * ny > MAX_CELLS) return null
                val cells = HashSet<Int>()
                for (i in 0 until nx) {
                    for (j in 0 until ny) {
                        val ok = (0..1).all { dx ->
                            (0..1).all { dy -> f.inside(x0 + (2 * i + dx + 0.5) * w, y0 + (2 * j + dy + 0.5) * w) }
                        }
                        if (ok) cells.add(i * ny + j)
                    }
                }
                return if (cells.isEmpty()) null else Grid(w, x0, y0, nx, ny, cells)
            }

            /** East, north, west, south. */
            private val DIRS = arrayOf(intArrayOf(1, 0), intArrayOf(0, 1), intArrayOf(-1, 0), intArrayOf(0, -1))
        }

        private fun neighbor(c: Int, dir: Int): Int? {
            val i = c / ny + DIRS[dir][0]
            val j = c % ny + DIRS[dir][1]
            if (i !in 0 until nx || j !in 0 until ny) return null
            return (i * ny + j).takeIf { it in cells }
        }

        /** Quarter-square center in local meters; quarter squares are indexed on a grid twice as fine. */
        private fun sub(sx: Int, sy: Int) = (x0 + (sx + 0.5) * w) to (y0 + (sy + 0.5) * w)

        /** Every part's closed sweep, one after another, the first starting nearest [start]. */
        fun walk(start: Pair<Double, Double>): List<Pair<Double, Double>> {
            val loops = components().map { loopOf(it) }
            val out = mutableListOf<Pair<Double, Double>>()
            val left = loops.toMutableList()
            var at = start
            while (left.isNotEmpty()) {
                // the part with the point nearest to where the walk is now, entered at that point
                val (k, idx) = left.indices.map { k ->
                    k to left[k].indices.minBy { dist(left[k][it], at) }
                }.minBy { (k, idx) -> dist(left[k][idx], at) }
                val loop = left.removeAt(k)
                val turned = loop.drop(idx) + loop.take(idx)
                out += turned
                out += turned.first() // back round to where the part was entered
                at = turned.first()
            }
            if (loops.size == 1) out.removeAt(out.lastIndex) // the walk's own loop closes it
            return dropStraights(out)
        }

        private fun dist(a: Pair<Double, Double>, b: Pair<Double, Double>) = hypot(
            a.first - b.first,
            a.second - b.second
        )

        /** Cells reachable from each other, each part as its spanning tree's edges (parent to child). */
        private fun components(): List<Pair<Int, List<Pair<Int, Int>>>> {
            val seen = HashSet<Int>()
            val parts = mutableListOf<Pair<Int, List<Pair<Int, Int>>>>()
            for (root in cells.sorted()) {
                if (root in seen) continue
                val edges = mutableListOf<Pair<Int, Int>>()
                // depth first, trying the way it was already heading first, for long straight passes
                val stack = ArrayDeque<IntArray>() // cell, parent, direction arrived in
                stack.addLast(intArrayOf(root, -1, 0))
                while (stack.isNotEmpty()) {
                    val (c, parent, dir) = stack.removeLast()
                    if (!seen.add(c)) continue
                    if (parent >= 0) edges += parent to c
                    for (k in 3 downTo 0) {
                        val nd = (dir + k) % 4
                        if (k == 2) continue // straight back where it came from
                        val n = neighbor(c, nd) ?: continue
                        if (n !in seen) stack.addLast(intArrayOf(n, c, nd))
                    }
                }
                parts += root to edges
            }
            return parts
        }

        /**
         * Round the tree: each square's four quarters form a ring; for each tree edge the two facing
         * sides of the joined rings are swapped for two links across, which merges them into one ring.
         */
        private fun loopOf(part: Pair<Int, List<Pair<Int, Int>>>): List<Pair<Double, Double>> {
            val (root, edges) = part
            val members = HashSet<Int>().apply {
                add(root)
                edges.forEach { add(it.second) }
            }
            val fineNy = 2 * ny
            fun key(sx: Int, sy: Int) = sx * fineNy + sy
            val adj = HashMap<Int, MutableSet<Int>>()
            fun link(a: Int, b: Int) {
                adj.getOrPut(a) { HashSet() }.add(b)
                adj.getOrPut(b) { HashSet() }.add(a)
            }
            fun unlink(a: Int, b: Int) {
                adj[a]?.remove(b)
                adj[b]?.remove(a)
            }
            for (c in members) {
                val i = c / ny
                val j = c % ny
                val bl = key(2 * i, 2 * j)
                val br = key(2 * i + 1, 2 * j)
                val tr = key(2 * i + 1, 2 * j + 1)
                val tl = key(2 * i, 2 * j + 1)
                link(bl, br)
                link(br, tr)
                link(tr, tl)
                link(tl, bl)
            }
            for ((p, q) in edges) {
                // name the pair so a is west or south of b
                val (a, b) = if (p / ny < q / ny || p % ny < q % ny) p to q else q to p
                val ai = a / ny
                val aj = a % ny
                if (b / ny > ai) { // b east of a
                    unlink(key(2 * ai + 1, 2 * aj), key(2 * ai + 1, 2 * aj + 1))
                    unlink(key(2 * ai + 2, 2 * aj), key(2 * ai + 2, 2 * aj + 1))
                    link(key(2 * ai + 1, 2 * aj), key(2 * ai + 2, 2 * aj))
                    link(key(2 * ai + 1, 2 * aj + 1), key(2 * ai + 2, 2 * aj + 1))
                } else { // b north of a
                    unlink(key(2 * ai, 2 * aj + 1), key(2 * ai + 1, 2 * aj + 1))
                    unlink(key(2 * ai, 2 * aj + 2), key(2 * ai + 1, 2 * aj + 2))
                    link(key(2 * ai, 2 * aj + 1), key(2 * ai, 2 * aj + 2))
                    link(key(2 * ai + 1, 2 * aj + 1), key(2 * ai + 1, 2 * aj + 2))
                }
            }
            // every quarter now has exactly two links: follow them once round
            val first = adj.keys.min()
            val order = mutableListOf(first)
            var prev = first
            var cur = adj.getValue(first).min()
            while (cur != first) {
                order += cur
                val next = adj.getValue(cur).first { it != prev }
                prev = cur
                cur = next
            }
            return order.map { sub(it / fineNy, it % fineNy) }
        }

        /** Keeps only the corners of runs along one straight line. */
        private fun dropStraights(pts: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
            if (pts.size < 3) return pts
            val out = mutableListOf(pts.first())
            for (k in 1 until pts.size - 1) {
                val a = out.last()
                val b = pts[k]
                val c = pts[k + 1]
                val cross = (b.first - a.first) * (c.second - b.second) - (b.second - a.second) * (c.first - b.first)
                val dot = (b.first - a.first) * (c.first - b.first) + (b.second - a.second) * (c.second - b.second)
                if (kotlin.math.abs(cross) > 1e-6 || dot <= 0) out += b
            }
            out += pts.last()
            return out
        }
    }
}
