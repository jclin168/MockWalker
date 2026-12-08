package com.example.mockwalker

import org.junit.Assert.assertEquals
import org.junit.Test

class NamingTest {
    @Test
    fun startsAtOne() = assertEquals("Route 1", Naming.next("Route", emptyList()))

    @Test
    fun followsHighestNumber() =
        assertEquals("Route 4", Naming.next("Route", listOf("Route 1", "Route 3", "Home", "Route x")))

    @Test
    fun ignoresOtherPrefixes() =
        assertEquals("Place 1", Naming.next("Place", listOf("Route 7", "Places 2")))
}
