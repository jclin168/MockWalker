package com.example.mockwalker

import org.osmdroid.util.GeoPoint

/**
 * The route being edited: waypoints, the pen-up breaks between strokes, the name Save offers,
 * and the cut/paste clipboard. Keeps its own invariants so the UI cannot get them wrong:
 * every break is a valid waypoint index, and moving is only pending while there is a path to move.
 */
class RouteDraft {

    /** A path lifted off the editor, kept until it is pasted again (it can be pasted many times). */
    data class Clip(val points: List<GeoPoint>, val breaks: Set<Int>, val endMode: EndMode, val name: String?)

    /** What the next map tap or search places: the drawn path itself, or the clipboard. */
    enum class Placing { MOVE, PASTE }

    /** Result of [placeAt]; [endMode] is set when a paste brings its own end mode along. */
    data class Placed(val endMode: EndMode?)

    private val pts = mutableListOf<GeoPoint>()
    private val brk = mutableSetOf<Int>()

    val points: List<GeoPoint> get() = pts

    /** Indices that start a new stroke (pen-up jump), see [RoutePath]. */
    val breaks: Set<Int> get() = brk

    /** Default name offered by Save, e.g. after generating a shape. */
    var suggestedName: String? = null
        private set

    var clipboard: Clip? = null
        private set

    var placing: Placing? = null
        private set

    fun toPath(endMode: EndMode) = RoutePath(pts, endMode, brk)

    fun add(p: GeoPoint) {
        pts.add(p)
    }

    fun undo() {
        pts.removeLastOrNull()
        brk.removeAll { it >= pts.size }
        settle()
    }

    /** Empties the path; the clipboard stays. */
    fun clear() = replace(emptyList())

    fun replace(points: List<GeoPoint>, breaks: Set<Int> = emptySet(), name: String? = null) {
        pts.clear()
        pts.addAll(points)
        brk.clear()
        brk.addAll(breaks.filter { it in 1 until points.size })
        suggestedName = name
        settle()
    }

    /** Puts waypoint [i] at [p] (dragging a point). */
    fun movePoint(i: Int, p: GeoPoint) {
        pts[i] = p
    }

    /** Deletes waypoint [i]; a stroke that started there now starts at the point after it. */
    fun removeAt(i: Int) {
        pts.removeAt(i)
        val shifted = brk.map { if (it > i) it - 1 else it }.filter { it in 1 until pts.size }
        brk.clear()
        brk.addAll(shifted)
        settle()
    }

    /** Inserts [p] so it becomes waypoint [i]; later stroke starts move along with their points. */
    fun insertAt(i: Int, p: GeoPoint) {
        pts.add(i, p)
        val shifted = brk.map { if (it >= i) it + 1 else it }
        brk.clear()
        brk.addAll(shifted)
    }

    /**
     * Where a point tapped at [p] belongs: inside the walked leg closest to it, or before the first or
     * after the last waypoint when it lies beyond that end. Null if [p] is more than [maxM] from every
     * waypoint. Pen-up jumps are not legs; a LOOP or RANDOM closing leg is, and inserting there appends.
     */
    fun insertionIndex(p: GeoPoint, endMode: EndMode, maxM: Double): Int? {
        val n = pts.size
        if (n == 0 || pts.none { GeoMath.distance(it.latitude, it.longitude, p.latitude, p.longitude) <= maxM }) {
            return null
        }
        // flat meters around the tap are plenty at this scale
        val kx = 111_320.0 * kotlin.math.cos(Math.toRadians(p.latitude))
        val ky = 110_574.0
        fun xy(q: GeoPoint) = (q.longitude - p.longitude) * kx to (q.latitude - p.latitude) * ky
        val closes = (endMode == EndMode.LOOP || endMode == EndMode.RANDOM) && n >= 3 && brk.isEmpty()
        val legs =
            (1 until n).filter { it !in brk }.map { it - 1 to it } + if (closes) listOf(n - 1 to 0) else emptyList()
        if (legs.isEmpty()) return n
        var best = legs.first()
        var bestD = Double.MAX_VALUE
        var bestT = 0.0
        for (leg in legs) {
            val (ax, ay) = xy(pts[leg.first])
            val (bx, by) = xy(pts[leg.second])
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            // the tap is the origin
            val t = if (len2 == 0.0) 0.0 else -(ax * dx + ay * dy) / len2
            val ct = t.coerceIn(0.0, 1.0)
            val d = kotlin.math.hypot(ax + ct * dx, ay + ct * dy)
            if (d < bestD - 1e-9) {
                best = leg
                bestD = d
                bestT = t
            }
        }
        return when {
            best.second == 0 -> n // the closing leg: the new point goes last, just before the walk returns
            !closes && best.first == 0 && bestT < 0 -> 0
            !closes && best.second == n - 1 && bestT > 1 -> n
            else -> best.second
        }
    }

    /** Swaps the points for a same-length version of the path (rotation preview); breaks and name stay. */
    fun reshape(points: List<GeoPoint>) {
        require(points.size == pts.size) { "reshape keeps the waypoint count" }
        pts.clear()
        pts.addAll(points)
    }

    /** Starts waiting for a placement target; asking for the same again cancels. */
    fun togglePlacing(what: Placing) {
        placing = if (placing == what) null else what
        settle()
    }

    fun cancelPlacing() {
        placing = null
    }

    /** Moves the path to the clipboard. False if there was nothing to cut. */
    fun cut(endMode: EndMode): Boolean {
        if (pts.isEmpty()) return false
        clipboard = Clip(pts.toList(), brk.toSet(), endMode, suggestedName)
        replace(emptyList())
        placing = null
        return true
    }

    /** Completes a pending move or paste with the path centered on [target]; null if none was pending. */
    fun placeAt(target: GeoPoint): Placed? {
        val result = when (placing) {
            Placing.MOVE -> {
                reshape(PathTransform.moveTo(pts, target))
                Placed(null)
            }
            Placing.PASTE -> {
                val c = clipboard ?: return null
                // pasting replaces the draft
                replace(PathTransform.moveTo(c.points, target), c.breaks, c.name)
                Placed(c.endMode)
            }
            null -> return null
        }
        placing = null
        return result
    }

    private fun settle() {
        if (placing == Placing.MOVE && pts.isEmpty()) placing = null
        if (placing == Placing.PASTE && clipboard == null) placing = null
    }
}
