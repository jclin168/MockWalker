package com.example.mockwalker

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** The last-used walking and shape parameters, so a relaunch starts where the user left off. */
class Prefs(private val sp: SharedPreferences) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences("mockwalker_settings", Context.MODE_PRIVATE)
    )

    // ----- main panel -----

    var speedKph by FloatPref("speed_kph", 15f)
    var radiusM by FloatPref("radius_m", 30f)

    // new key: random speed now defaults to off, and the old key held the earlier default (on)
    var speedRandom by BoolPref("speed_random_v2", false)
    var gpsDrift by BoolPref("gps_drift", true)

    /** Profile new routes and landmarks go into. */
    var activeProfile by StringPref("active_profile", DEFAULT_PROFILE)

    /** Profiles picked for an export while the save-file picker is open (newline-separated). */
    var pendingExport by StringPref("pending_export", "")
    var updateIntervalMs by LongPref("update_interval_ms", UpdateInterval.DEFAULT_MS)
    var mapType by EnumPref("map_type", MapType.MAP)

    // ----- shapes & text dialog -----
    var shape by EnumPref("shape", Shape.SPIRAL)

    // the rest are kept as the raw text of each field: blank and half-typed input must come back as typed
    var shapeRadiusM by StringPref("shape_radius_m", "50")
    var letterHeightM by StringPref("letter_height_m", "40")
    var rotationDeg by StringPref("rotation_deg", "0")
    var text by StringPref("text", "")
    var pitchM by StringPref("pitch_m", "") // blank = ShapeGen default
    var tourInnerM by StringPref("tour_inner_m", "15")
    var tourRingCount by StringPref("tour_ring_count", "2")
    var tourSpacingM by StringPref("tour_spacing_m", "20")

    /** The circle tour's rings as last set in the Shapes dialog; anything unreadable falls back to the default. */
    val tourRings: CircleTour.Rings get() = runCatching {
        CircleTour.Rings(tourInnerM.toDouble(), tourRingCount.toInt(), tourSpacingM.toDoubleOrNull() ?: 0.0)
    }.getOrDefault(CircleTour.Rings.DEFAULT)

    companion object {
        /** Puts a stored value back on a slider's grid; Slider throws on anything off its step or range. */
        fun snapToSlider(v: Float, step: Float, from: Float, to: Float): Float {
            if (v.isNaN()) return from
            val snapped = from + Math.round((v - from) / step) * step
            return snapped.coerceIn(from, to)
        }
    }

    private inner class FloatPref(val key: String, val def: Float) {
        operator fun getValue(thisRef: Any?, p: Any?): Float = sp.getFloat(key, def)
        operator fun setValue(thisRef: Any?, p: Any?, v: Float) = sp.edit { putFloat(key, v) }
    }

    private inner class LongPref(val key: String, val def: Long) {
        operator fun getValue(thisRef: Any?, p: Any?): Long = sp.getLong(key, def)
        operator fun setValue(thisRef: Any?, p: Any?, v: Long) = sp.edit { putLong(key, v) }
    }

    private inner class BoolPref(val key: String, val def: Boolean) {
        operator fun getValue(thisRef: Any?, p: Any?): Boolean = sp.getBoolean(key, def)
        operator fun setValue(thisRef: Any?, p: Any?, v: Boolean) = sp.edit { putBoolean(key, v) }
    }

    /** Stored by name; an unknown or missing name reads as the default. */
    private inner class EnumPref<E : Enum<E>>(val key: String, val def: E) {
        operator fun getValue(thisRef: Any?, p: Any?): E =
            def.declaringJavaClass.enumConstants?.firstOrNull { it.name == sp.getString(key, null) } ?: def

        operator fun setValue(thisRef: Any?, p: Any?, v: E) = sp.edit { putString(key, v.name) }
    }

    private inner class StringPref(val key: String, val def: String) {
        operator fun getValue(thisRef: Any?, p: Any?): String = sp.getString(key, def) ?: def
        operator fun setValue(thisRef: Any?, p: Any?, v: String) = sp.edit { putString(key, v) }
    }
}
