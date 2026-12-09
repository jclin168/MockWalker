package com.example.mockwalker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FavCategoryTest {
    @Test
    fun readsStoredCategory() = assertEquals(FavCategory.SPADE, FavCategory.fromStored("SPADE", false))

    @Test
    fun oldFavoritesBecomeStars() = assertEquals(FavCategory.STAR, FavCategory.fromStored(null, true))

    @Test
    fun plainLandmarkHasNone() = assertNull(FavCategory.fromStored(null, false))

    @Test
    fun unknownCategoryOnOldFavoriteFallsBackToStar() =
        assertEquals(FavCategory.STAR, FavCategory.fromStored("NOPE", true))
}
