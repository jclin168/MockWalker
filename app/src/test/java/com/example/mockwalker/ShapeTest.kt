package com.example.mockwalker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.osmdroid.util.GeoPoint

class ShapeTest {
    private val c = GeoPoint(25.0, 121.5)

    @Test
    fun polygonsLoopAndTheRestWalkOnce() {
        assertEquals(
            mapOf(
                Shape.SPIRAL to EndMode.ONCE,
                Shape.TRIANGLE to EndMode.LOOP,
                Shape.PENTAGON to EndMode.LOOP,
                Shape.HEXAGON to EndMode.LOOP,
                Shape.TEXT to EndMode.ONCE,
                Shape.CIRCLE_TOUR to EndMode.LOOP
            ),
            Shape.entries.associateWith { it.endMode }
        )
    }

    @Test
    fun everyShapeGeneratesAWalkablePath() {
        Shape.entries.forEach { s ->
            val pts = s.generate(c, 50.0, 0.0, "HI", null, listOf(c))?.points.orEmpty()
            assert(pts.size >= 2) { "$s gave ${pts.size} points" }
        }
        assertEquals(3, Shape.TRIANGLE.generate(c, 50.0, 0.0, "", null)?.points?.size)
        assertEquals(6, Shape.HEXAGON.generate(c, 50.0, 0.0, "", null)?.points?.size)
    }

    @Test
    fun textWithoutSupportedCharactersGivesNothing() = assertNull(Shape.TEXT.generate(c, 40.0, 0.0, "!? ", null))

    @Test
    fun circleTourNeedsCenters() = assertNull(Shape.CIRCLE_TOUR.generate(c, 30.0, 0.0, "", null, emptyList()))

    @Test
    fun namesForSave() {
        assertEquals("Text HELLO", Shape.TEXT.routeName("HELLO"))
        assertEquals("Spiral", Shape.SPIRAL.routeName("ignored"))
    }
}
