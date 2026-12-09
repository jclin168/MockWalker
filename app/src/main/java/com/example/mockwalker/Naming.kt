package com.example.mockwalker

object Naming {
    /** "$prefix N" with N one past the highest number already used, so deletions never cause a reuse. */
    fun next(prefix: String, existing: Collection<String>): String {
        val re = Regex("^" + Regex.escape(prefix) + " (\\d+)$")
        val max = existing.mapNotNull { re.find(it.trim())?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0
        return "$prefix ${max + 1}"
    }
}
