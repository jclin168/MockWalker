package com.example.mockwalker

/** Profile bookkeeping on plain lists, kept apart from storage so it can be tested directly. */
object ProfileOps {

    /** [base], or "base (2)", "base (3)"… whichever is not in [taken]. */
    fun uniqueName(base: String, taken: Collection<String>): String {
        val name = base.trim().ifEmpty { "Imported" }
        if (name !in taken) return name
        var n = 2
        while ("$name ($n)" in taken) n++
        return "$name ($n)"
    }

    fun visibleRoutes(routes: List<SavedRoute>, visible: Set<String>) = routes.filter { it.profile in visible }

    fun visibleLandmarks(landmarks: List<SavedLandmark>, visible: Set<String>) =
        landmarks.filter { it.profiles.any { p -> p in visible } }

    /**
     * Removes profile [name]: its routes go; landmarks leave it and are deleted only when it was their
     * last profile. Default cannot be deleted.
     */
    fun deleteProfile(
        name: String,
        routes: List<SavedRoute>,
        landmarks: List<SavedLandmark>
    ): Pair<List<SavedRoute>, List<SavedLandmark>> {
        require(name != DEFAULT_PROFILE) { "the Default profile cannot be deleted" }
        val keptRoutes = routes.filter { it.profile != name }
        val keptLandmarks = landmarks.mapNotNull { l ->
            if (name !in
                l.profiles
            ) {
                l
            } else {
                (l.profiles - name).takeIf { it.isNotEmpty() }?.let { l.copy(profiles = it) }
            }
        }
        return keptRoutes to keptLandmarks
    }

    data class Merged(
        val routes: List<SavedRoute>,
        val landmarks: List<SavedLandmark>,
        val routesAdded: Int,
        val landmarksAdded: Int,
        // same name at the same spot: the existing landmark just joined the profile
        val landmarksJoined: Int
    )

    /**
     * Adds [incoming] routes and landmarks to profile [target] without replacing anything:
     * a route whose name is taken in that profile and a landmark whose name is taken elsewhere on the
     * map get a numbered name; a landmark with the same name within a meter of the existing one is the
     * same place, so the existing one simply joins [target].
     */
    fun merge(
        routes: List<SavedRoute>,
        landmarks: List<SavedLandmark>,
        incoming: Transfer.Bundle,
        target: String
    ): Merged {
        val outRoutes = routes.toMutableList()
        val takenRoutes = routes.filter { it.profile == target }.map { it.name }.toMutableSet()
        incoming.routes.forEach { r ->
            val name = uniqueName(r.name, takenRoutes)
            takenRoutes += name
            outRoutes += r.copy(name = name, profile = target)
        }
        val outLandmarks = landmarks.toMutableList()
        var added = 0
        var joined = 0
        incoming.landmarks.forEach { l ->
            val same = outLandmarks.indexOfFirst { it.name == l.name && near(it, l) }
            if (same >= 0) {
                val cur = outLandmarks[same]
                outLandmarks[same] = cur.copy(profiles = cur.profiles + target, category = cur.category ?: l.category)
                joined++
            } else {
                val name = uniqueName(l.name, outLandmarks.map { it.name })
                outLandmarks += l.copy(name = name, profiles = setOf(target))
                added++
            }
        }
        return Merged(outRoutes, outLandmarks, incoming.routes.size, added, joined)
    }

    private fun near(a: SavedLandmark, b: SavedLandmark) =
        GeoMath.distance(a.lat, a.lon, b.lat, b.lon) < 1.0

    /** Name for a profile made from a file called [fileName]. */
    fun profileNameFromFile(fileName: String?, taken: Collection<String>): String {
        val base = fileName?.substringAfterLast('/')?.substringBeforeLast('.')?.trim().orEmpty()
        return uniqueName(base.ifEmpty { "Imported" }, taken)
    }
}
