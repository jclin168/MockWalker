package com.example.mockwalker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeocoderTest {
    private fun parsed(s: String) = Geocoder.parseLatLon(s)?.let { it.latitude to it.longitude }

    @Test
    fun acceptsCommaOrSpaceSeparatedPairs() {
        assertEquals(25.033 to 121.5654, parsed("25.033,121.5654"))
        assertEquals(25.033 to 121.5654, parsed("  25.033 ,  121.5654 "))
        assertEquals(-33.9 to -151.0, parsed("-33.9 -151"))
        assertEquals(90.0 to 180.0, parsed("90,180"))
    }

    @Test
    fun placeNamesAndOutOfRangeValuesAreNotCoordinates() {
        assertNull(parsed("Taipei 101"))
        assertNull(parsed("91,0"))
        assertNull(parsed("0,181"))
        assertNull(parsed("25.0"))
        assertNull(parsed("1,2,3"))
        assertNull(parsed(""))
    }
}
