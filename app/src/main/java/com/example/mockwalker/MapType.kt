package com.example.mockwalker

/** Base map. Names are stored in Prefs, so renaming an entry resets users to MAP. */
enum class MapType(val label: String, val satellite: Boolean, val labels: Boolean) {
    MAP("Map", satellite = false, labels = false),
    SATELLITE("Satellite", satellite = true, labels = false),
    HYBRID("Hybrid", satellite = true, labels = true)
}
