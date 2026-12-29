package com.wardrobapp.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Changing one garment of an outfit and leaving the rest.
 *
 * What is held here is mostly what a swap must *not* do: undo a rule the engine
 * followed when it built the outfit. Everything about what makes one outfit
 * better than another is scoreOutfit's, and tested with it.
 */
class SwapGarmentTest {

    private fun garment(
        id: String,
        category: String,
        subcategory: String,
        tags: List<String> = emptyList(),
        color: String = "#000000",
    ) = Garment(id = id, category = category, subcategory = subcategory, tags = tags, colorPrimary = color)

    private val tee = garment("tee", "tops", "T-Shirt")
    private val shirt = garment("shirt", "tops", "Shirt")
    private val sweater = garment("sweater", "tops", "Sweater")
    private val hoodie = garment("hoodie", "tops", "Hoodie")
    private val jeans = garment("jeans", "bottoms", "Jeans")
    private val chinos = garment("chinos", "bottoms", "Chinos")
    private val sneakers = garment("sneakers", "shoes", "Sneakers")
    private val boots = garment("boots", "shoes", "Boots")
    private val loafers = garment("loafers", "shoes", "Loafers")

    private fun swap(
        wardrobe: List<Garment>,
        outfit: List<Garment>,
        replaced: Garment,
        season: Season = Season.SPRING,
        tried: Set<String> = emptySet(),
        pairScores: Map<String, Double> = emptyMap(),
        preferences: SuggestionPreferences? = null,
    ): List<String>? = swapGarment(
        SuggestionContext(
            garments = wardrobe,
            getPairScore = PairScoreLookup { a, b -> pairScores[pairKey(a, b)] ?: 0.0 },
            currentSeason = season,
            random = { error("a swap rolls no dice") },
        ),
        outfit = outfit,
        replacedId = replaced.id,
        preferences = preferences,
        tried = tried,
    )?.garments?.map { it.id }

    @Test
    fun `changes the one garment, in its own place, and keeps the rest`() {
        val outfit = listOf(sneakers, tee, jeans)

        assertEquals(listOf("boots", "tee", "jeans"), swap(outfit + boots, outfit, sneakers))
    }

    @Test
    fun `picks the best outfit, not the first pair of shoes`() {
        // Learned, and it is the same score that chose the outfit to begin with.
        val outfit = listOf(tee, jeans, sneakers)
        val liked = mapOf(pairKey("loafers", "jeans") to 1.0)

        assertEquals(listOf("tee", "jeans", "loafers"), swap(outfit + boots + loafers, outfit, sneakers, pairScores = liked))
    }

    @Test
    fun `moves past what has been tried, and comes round once everything has`() {
        val outfit = listOf(tee, jeans, sneakers)
        val wardrobe = outfit + boots + loafers

        val first = assertNotNull(swap(wardrobe, outfit, sneakers)).last()
        val second = assertNotNull(swap(wardrobe, outfit, sneakers, tried = setOf("sneakers", first))).last()
        assertEquals(setOf("boots", "loafers"), setOf(first, second))

        assertEquals(first, swap(wardrobe, outfit, sneakers, tried = setOf("sneakers", "boots", "loafers"))?.last())
    }

    @Test
    fun `says nothing rather than offering what is already on`() {
        val outfit = listOf(tee, jeans, sneakers)

        assertNull(swap(outfit, outfit, sneakers))
        assertNull(swap(outfit, outfit, boots), "boots are not in the outfit to be changed")
    }

    @Test
    fun `changes a sweater for something else worn over, and the shirt for something else worn under`() {
        val outfit = listOf(sweater, tee, jeans)
        val wardrobe = outfit + hoodie + shirt

        assertEquals(listOf("hoodie", "tee", "jeans"), swap(wardrobe, outfit, sweater))
        assertEquals(listOf("sweater", "shirt", "jeans"), swap(wardrobe, outfit, tee))
    }

    @Test
    fun `does not change a T-shirt for a sweater with nothing under it`() {
        val outfit = listOf(tee, jeans)

        assertNull(swap(outfit + sweater, outfit, tee))
        assertEquals(listOf("shirt", "jeans"), swap(outfit + sweater + shirt, outfit, tee))
        // A bare sweater is a wardrobe with nothing to go under one, so there is
        // no rule left to keep.
        assertEquals(listOf("shirt", "jeans"), swap(listOf(sweater, jeans, shirt), listOf(sweater, jeans), sweater))
    }

    @Test
    fun `keeps the rules a finishing piece was chosen by`() {
        val belt = garment("belt", "accessories", "Belt")
        val scarf = garment("scarf", "accessories", "Scarf")
        val wallet = garment("wallet", "accessories", "Wallet")
        val outfit = listOf(tee, jeans, sneakers, belt)
        val wardrobe = outfit + scarf + wallet

        assertNull(swap(wardrobe, outfit, belt, season = Season.SUMMER), "a scarf in July, or a wallet ever")
        assertEquals("scarf", swap(wardrobe, outfit, belt, season = Season.WINTER)?.last())
    }

    @Test
    fun `prefers what suits the season, and settles for what does not`() {
        val linen = garment("linen", "bottoms", "Pants", tags = listOf("summer"))
        val outfit = listOf(tee, jeans)

        assertEquals("chinos", swap(outfit + linen + chinos, outfit, jeans, season = Season.WINTER, tried = setOf("jeans"))?.last())
        assertEquals("linen", swap(outfit + linen, outfit, jeans, season = Season.WINTER)?.last())
    }

    @Test
    fun `names the outfit for what is in it now`() {
        val outfit = listOf(tee, jeans)
        val swapped = swapGarment(
            SuggestionContext(outfit + chinos, PairScoreLookup { _, _ -> 0.0 }, currentSeason = Season.SPRING, random = { 0.0 }),
            outfit,
            jeans.id,
        )

        assertEquals(outfitNameFrom(listOf("T-Shirt", "Chinos")), swapped?.name)
    }
}
