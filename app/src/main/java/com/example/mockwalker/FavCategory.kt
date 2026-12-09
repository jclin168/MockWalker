package com.example.mockwalker

/** Kinds of favorite landmark; each gets its own symbol and badge color on the map. */
enum class FavCategory(val symbol: String, val label: String, val color: Int) {
    STAR("★", "Star", rgb(239, 108, 0)),
    FLOWER("🌸", "Flower", rgb(236, 64, 122)),
    MUSHROOM("🍄", "Mushroom", rgb(121, 85, 72)),
    HEART("♥", "Heart", rgb(229, 57, 53)),
    CLUB("♣", "Club", rgb(33, 33, 33)),
    DIAMOND("♦", "Diamond", rgb(211, 47, 47)),
    SPADE("♠", "Spade", rgb(55, 71, 79)),
    CLOVER("🍀", "Clover", rgb(56, 142, 60)),
    GEM("💎", "Gem", rgb(30, 136, 229)),
    FLAG("🚩", "Flag", rgb(94, 53, 177));

    companion object {
        /** Stored "cat" value, falling back to Star for landmarks saved as plain favorites. */
        fun fromStored(cat: String?, legacyFavorite: Boolean): FavCategory? =
            entries.firstOrNull { it.name == cat } ?: if (legacyFavorite) STAR else null
    }
}

private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
