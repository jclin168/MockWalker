package com.example.mockwalker

/** How often the mocked position is sent. Motion uses real elapsed time, so this changes step size, not speed. */
object UpdateInterval {
    val OPTIONS_MS = listOf(500L, 1000L, 1500L, 2000L, 3000L, 5000L)
    const val DEFAULT_MS = 1000L

    /** [requested] if it is one of the options, otherwise [fallback]. */
    fun sanitize(requested: Long, fallback: Long = DEFAULT_MS) = if (requested in OPTIONS_MS) requested else fallback
}
