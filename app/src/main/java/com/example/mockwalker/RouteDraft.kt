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
