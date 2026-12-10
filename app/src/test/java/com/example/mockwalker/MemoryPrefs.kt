package com.example.mockwalker

import android.content.SharedPreferences

/** In-memory SharedPreferences for JVM unit tests. */
class MemoryPrefs : SharedPreferences {
    val map = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = map
    override fun getString(key: String, def: String?) = map[key] as String? ?: def
    override fun getStringSet(key: String, def: MutableSet<String>?) =
        @Suppress("UNCHECKED_CAST")
        (map[key] as MutableSet<String>? ?: def)
    override fun getInt(key: String, def: Int) = map[key] as Int? ?: def
    override fun getLong(key: String, def: Long) = map[key] as Long? ?: def
    override fun getFloat(key: String, def: Float) = map[key] as Float? ?: def
    override fun getBoolean(key: String, def: Boolean) = map[key] as Boolean? ?: def
    override fun contains(key: String) = key in map
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(
        l: SharedPreferences.OnSharedPreferenceChangeListener?
    ) {}

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        val pending = mutableMapOf<String, Any?>()
        var clear = false
        override fun putString(key: String, v: String?) = apply { pending[key] = v }
        override fun putStringSet(key: String, v: MutableSet<String>?) = apply { pending[key] = v }
        override fun putInt(key: String, v: Int) = apply { pending[key] = v }
        override fun putLong(key: String, v: Long) = apply { pending[key] = v }
        override fun putFloat(key: String, v: Float) = apply { pending[key] = v }
        override fun putBoolean(key: String, v: Boolean) = apply { pending[key] = v }
        override fun remove(key: String) = apply { pending[key] = null }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            if (clear) map.clear()
            pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
            return true
        }
        override fun apply() {
            commit()
        }
    }
}
