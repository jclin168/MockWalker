package com.example.mockwalker

import kotlin.math.abs
import kotlin.math.hypot

/** What a tap at a screen point hits, measured in pixels so it matches what the finger covers. */
object HitTest {
    data class Px(val x: Double, val y: Double)

    fun distance(a: Px, b: Px) = hypot(a.x - b.x, a.y - b.y)

    /** Distance from [p] to the segment [a]–[b]. */
    fun toSegment(p: Px, a: Px, b: Px): Double {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(a.x + t * dx - p.x, a.y + t * dy - p.y)
    }

    /** Distance from [p] to a line through [pts] (one point counts as a dot); null for none. */
    fun toPolyline(p: Px, pts: List<Px>): Double? = when (pts.size) {
        0 -> null
        1 -> distance(p, pts[0])
        else -> pts.zipWithNext { a, b -> toSegment(p, a, b) }.min()
    }

    /** Distance from [p] to a circle's outline, or to its center if that is closer. */
    fun toCircle(p: Px, center: Px, radiusPx: Double): Double {
        val d = distance(p, center)
        return minOf(abs(d - radiusPx), d)
    }

    /** Index of the point in [pts] nearest to [p] and within [tolerance], or null. */
    fun nearest(p: Px, pts: List<Px>, tolerance: Double): Int? = pts.indices
        .map { it to distance(p, pts[it]) }
        .filter { it.second <= tolerance }
        .minByOrNull { it.second }
        ?.first
}
