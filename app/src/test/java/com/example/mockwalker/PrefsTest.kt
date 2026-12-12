package com.example.mockwalker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PrefsTest {

    @Test
    fun freshInstallUsesDefaults() {
        val p = Prefs(MemoryPrefs())
        assertEquals(15f, p.speedKph)
        assertEquals(30f, p.radiusM)
        assertEquals(false, p.speedRandom)
        assertEquals(true, p.gpsDrift)
        assertEquals(Shape.SPIRAL, p.shape)
        assertEquals("50", p.shapeRadiusM)
        assertEquals("40", p.letterHeightM)
        assertEquals("0", p.rotationDeg)
        assertEquals("", p.text)
        assertEquals("", p.pitchM)
        assertEquals(MapType.MAP, p.mapType)
        assertEquals(1000L, p.updateIntervalMs)
    }

    @Test
    fun updateIntervalSurvivesANewInstance() {
        val sp = MemoryPrefs()
        Prefs(sp).updateIntervalMs = 2000L
        assertEquals(2000L, Prefs(sp).updateIntervalMs)
    }

    @Test
    fun mapTypeSurvivesAndReadsValuesWrittenAsStrings() {
        val sp = MemoryPrefs()
        Prefs(sp).mapType = MapType.HYBRID
        assertEquals(MapType.HYBRID, Prefs(sp).mapType)
        // the previous release stored the same names as plain strings
        sp.edit().putString("map_type", "SATELLITE").apply()
        assertEquals(MapType.SATELLITE, Prefs(sp).mapType)
        sp.edit().putString("map_type", "TERRAIN").apply()
        assertEquals(MapType.MAP, Prefs(sp).mapType)
    }

    @Test
    fun valuesSurviveANewInstance() {
        val sp = MemoryPrefs()
        Prefs(sp).apply {
            speedKph = 22.5f
            radiusM = 250f
            speedRandom = false
            gpsDrift = false
            shape = Shape.TEXT
            shapeRadiusM = "120"
            letterHeightM = "75"
            rotationDeg = "-30"
            text = "HELLO"
            pitchM = "90"
        }
        val p = Prefs(sp) // as on the next launch
        assertEquals(22.5f, p.speedKph)
        assertEquals(250f, p.radiusM)
        assertFalse(p.speedRandom)
        assertFalse(p.gpsDrift)
        assertEquals(Shape.TEXT, p.shape)
        assertEquals("120", p.shapeRadiusM)
        assertEquals("75", p.letterHeightM)
        assertEquals("-30", p.rotationDeg)
        assertEquals("HELLO", p.text)
        assertEquals("90", p.pitchM)
    }

    @Test
    fun snapKeepsValuesAlreadyOnTheGrid() {
        assertEquals(15f, Prefs.snapToSlider(15f, 0.5f, 1f, 30f))
        assertEquals(7.5f, Prefs.snapToSlider(7.5f, 0.5f, 1f, 30f))
        assertEquals(1000f, Prefs.snapToSlider(1000f, 1f, 1f, 1000f))
    }

    @Test
    fun snapRoundsToStepAndClampsToRange() {
        assertEquals(7.5f, Prefs.snapToSlider(7.4f, 0.5f, 1f, 30f))
        assertEquals(42f, Prefs.snapToSlider(41.6f, 1f, 1f, 1000f))
        assertEquals(30f, Prefs.snapToSlider(99f, 0.5f, 1f, 30f))
        assertEquals(1f, Prefs.snapToSlider(0f, 1f, 1f, 1000f))
        assertEquals(1f, Prefs.snapToSlider(Float.NaN, 0.5f, 1f, 30f))
    }
}
