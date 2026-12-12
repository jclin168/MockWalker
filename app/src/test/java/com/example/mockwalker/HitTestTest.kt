package com.example.mockwalker

import com.example.mockwalker.HitTest.Px
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HitTestTest {
    @Test
    fun segmentDistanceIsPerpendicularInsideAndToTheEndOutside() {
        val a = Px(0.0, 0.0)
        val b = Px(100.0, 0.0)
        assertEquals(10.0, HitTest.toSegment(Px(50.0, 10.0), a, b), 1e-9)
        assertEquals(5.0, HitTest.toSegment(Px(-3.0, 4.0), a, b), 1e-9)
        assertEquals(5.0, HitTest.toSegment(Px(103.0, -4.0), a, b), 1e-9)
        // a zero-length segment is a point
        assertEquals(5.0, HitTest.toSegment(Px(3.0, 4.0), a, a), 1e-9)
    }

    @Test
    fun polylineDistanceIsTheNearestSegment() {
        val l = listOf(Px(0.0, 0.0), Px(100.0, 0.0), Px(100.0, 100.0))
        assertEquals(7.0, HitTest.toPolyline(Px(93.0, 50.0), l)!!, 1e-9)
        assertEquals(5.0, HitTest.toPolyline(Px(3.0, 4.0), listOf(Px(0.0, 0.0)))!!, 1e-9)
        assertNull(HitTest.toPolyline(Px(0.0, 0.0), emptyList()))
    }

    @Test
    fun circleIsHitOnItsOutlineOrAtItsCenterButNotInBetween() {
        val c = Px(0.0, 0.0)
        assertEquals(2.0, HitTest.toCircle(Px(52.0, 0.0), c, 50.0), 1e-9)
        assertEquals(3.0, HitTest.toCircle(Px(0.0, 3.0), c, 50.0), 1e-9)
        // halfway out is far from both the outline and the center
        assertEquals(25.0, HitTest.toCircle(Px(25.0, 0.0), c, 50.0), 1e-9)
    }

    @Test
    fun nearestPicksTheClosestWithinTolerance() {
        val pts = listOf(Px(0.0, 0.0), Px(10.0, 0.0), Px(100.0, 0.0))
        assertEquals(1, HitTest.nearest(Px(7.0, 0.0), pts, 20.0))
        assertEquals(0, HitTest.nearest(Px(4.0, 0.0), pts, 20.0))
        assertNull(HitTest.nearest(Px(50.0, 30.0), pts, 20.0))
        assertNull(HitTest.nearest(Px(0.0, 0.0), emptyList(), 20.0))
    }
}
