package com.example.mockwalker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateIntervalTest {
    @Test
    fun offersTheAskedIntervalsWithOneSecondAsDefault() {
        assertTrue(UpdateInterval.OPTIONS_MS.containsAll(listOf(1000L, 1500L, 2000L)))
        assertEquals(1000L, UpdateInterval.DEFAULT_MS)
        assertEquals(UpdateInterval.OPTIONS_MS.sorted(), UpdateInterval.OPTIONS_MS)
    }

    @Test
    fun unknownValuesFallBack() {
        assertEquals(1500L, UpdateInterval.sanitize(1500L))
        assertEquals(1000L, UpdateInterval.sanitize(1234L))
        assertEquals(2000L, UpdateInterval.sanitize(-1L, fallback = 2000L))
        assertEquals(1000L, UpdateInterval.sanitize(0L))
    }
}
