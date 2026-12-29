package com.wardrobapp.domain

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Dressing for today rather than for the time of year.
 *
 * Over many seeds, because the engine picks at random one time in five and the
 * promise being made is "never while there is anything else", which one lucky
 * run would seem to keep.
 */
class WeatherTest {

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
    private val jeans = garment("jeans", "bottoms", "Jeans")
    private val shorts = garment("shorts", "bottoms", "Shorts")
    private val sneakers = garment("sneakers", "shoes", "Sneakers")
    private val boots = garment("boots", "shoes", "Boots")
    private val sandals = garment("sandals", "shoes", "Sandals")
    private val coat = garment("coat", "outerwear", "Coat")
    private val jacket = garment("jacket", "outerwear", "Jacket")
    private val windbreaker = garment("windbreaker", "outerwear", "Windbreaker")
    private val blazer = garment("blazer", "midlayer", "Blazer")
    private val scarf = garment("scarf", "accessories", "Scarf")
    private val belt = garment("belt", "accessories", "Belt")
    private val sunglasses = garment("sunglasses", "accessories", "Sunglasses")

    private val wardrobe = listOf(
        tee, shirt, sweater, jeans, shorts, sneakers, boots, sandals,
        coat, jacket, windbreaker, blazer, scarf, belt, sunglasses,
    )

    private val cold = Weather(Temperature.COLD)
    private val mild = Weather(Temperature.MILD)
    private val hot = Weather(Temperature.HOT)

    private fun suggest(
        weather: Weather?,
        garments: List<Garment> = wardrobe,
        season: Season = Season.SPRING,
        seeds: List<Garment> = emptyList(),
    ): List<ScoredOutfit> = (0 until 60).flatMap { seed ->
        val random = Random(seed)
        buildSuggestions(
            SuggestionContext(
                garments = garments,
                getPairScore = PairScoreLookup { _, _ -> 0.0 },
                currentSeason = season,
                random = { random.nextDouble() },
            ),
            GenerateSuggestionsOptions(preferences = SuggestionPreferences(weather = weather), seedGarments = seeds),
        )
    }

    private fun worn(outfits: List<ScoredOutfit>) = outfits.flatMap { it.garments }.map { it.id }.toSet()

    @Test
    fun `in the cold nobody is offered shorts or sandals, and everybody a coat`() {
        val outfits = suggest(cold)

        assertEquals(emptySet(), worn(outfits) intersect setOf("shorts", "sandals", "windbreaker"))
        assertTrue(outfits.all { outfit -> outfit.garments.any { it.id == "coat" || it.id == "jacket" || it.id == "blazer" } })
        assertTrue("sweater" in worn(outfits), "a jumper is what the cold is for")
    }

    @Test
    fun `a shirt is not ruled out by the cold, but the jumper is preferred`() {
        assertFalse(shirt.isWrongFor(cold))

        val inJumper = weatherFit(listOf(sweater, tee, jeans, boots, coat), cold)
        val inShirt = weatherFit(listOf(shirt, jeans, boots, coat), cold)
        assertTrue(inJumper > inShirt, "$inJumper in a jumper, $inShirt in a shirt")
        assertEquals(
            inJumper,
            weatherFit(listOf(sweater, jeans, boots, coat), cold),
            "the T-shirt under the jumper was held against it",
        )
    }

    @Test
    fun `in the heat there is no layer and nothing heavy`() {
        val worn = worn(suggest(hot))

        assertEquals(emptySet(), worn intersect setOf("coat", "jacket", "windbreaker", "blazer", "sweater", "boots", "scarf"))
        assertTrue("shorts" in worn && "sandals" in worn)
    }

    @Test
    fun `a mild day has a jacket and not a winter coat, and no scarf`() {
        val worn = worn(suggest(mild))

        assertEquals(emptySet(), worn intersect setOf("coat", "scarf"))
        assertTrue("jacket" in worn)
    }

    @Test
    fun `the weather decides, whatever month it is`() {
        // Which is what it is for: the calendar said coat in March and it is 26 degrees.
        assertEquals(emptySet(), worn(suggest(hot, season = Season.WINTER)) intersect setOf("coat", "sweater", "scarf"))
        assertTrue(suggest(cold, season = Season.SUMMER).all { outfit -> outfit.garments.any { it.category in setOf("outerwear", "midlayer") } })
    }

    @Test
    fun `a season tag speaks for the weather it is for`() {
        val summer = garment("summer-trousers", "bottoms", "Pants", tags = listOf("summer"))
        val winter = garment("winter-trousers", "bottoms", "Pants", tags = listOf("winter"))
        fun fits(trousers: Garment) = matchesSeason(trousers, Season.SUMMER, SuggestionPreferences(weather = cold).seasonsToDressFor)

        assertFalse(fits(summer))
        assertTrue(fits(winter))
    }

    @Test
    fun `in the rain nobody goes out in sandals, a blazer or suede`() {
        val suede = garment("suede", "shoes", "Boots", tags = listOf("suede"))
        val worn = worn(suggest(mild.copy(rain = true), wardrobe + suede))

        assertEquals(emptySet(), worn intersect setOf("sandals", "blazer", "suede", "sunglasses"))
        assertTrue("windbreaker" in worn)
    }

    @Test
    fun `rain in the heat is a windbreaker or nothing`() {
        val rain = hot.copy(rain = true)

        assertTrue(suggest(rain).all { outfit -> outfit.garments.any { it.id == "windbreaker" } })
        // Wet through is better than a wool coat at thirty degrees.
        assertEquals(emptySet(), worn(suggest(rain, wardrobe - windbreaker)) intersect setOf("coat", "jacket", "blazer"))
    }

    @Test
    fun `a wardrobe with nothing right still gets outfits`() {
        val summerOnly = listOf(tee, shorts, sandals)
        assertEquals(setOf("tee", "shorts", "sandals"), worn(suggest(cold, summerOnly)))

        // And the one coat there is goes on in the rain, wool or not.
        assertTrue("coat" in worn(suggest(mild.copy(rain = true), listOf(tee, jeans, sneakers, coat))))
        assertFalse("coat" in worn(suggest(mild, listOf(tee, jeans, sneakers, coat))))
    }

    @Test
    fun `the only dress is a sundress, and it stays home in January`() {
        val sundress = garment("sundress", "dresses", "Sundress")

        assertFalse("sundress" in worn(suggest(cold, wardrobe + sundress)))
        assertTrue("sundress" in worn(suggest(hot, wardrobe + sundress)))
        assertTrue("sundress" in worn(suggest(cold, listOf(sundress, boots, coat))), "it is all there is")
    }

    @Test
    fun `a garment somebody started from is worn whatever the weather`() {
        assertTrue(suggest(cold, seeds = listOf(shorts)).all { outfit -> shorts in outfit.garments })
    }

    @Test
    fun `what somebody set about a garment beats what its type says`() {
        val lined = garment("lined", "bottoms", "Shorts", tags = listOf("weight:heavy"))
        assertFalse(lined.isWrongFor(cold))
        assertTrue(lined.isWrongFor(hot))
    }

    @Test
    fun `right for the weather is said instead of right for the season, and only when it is`() {
        fun reasons(weather: Weather?, vararg garments: Garment) = outfitReasons(
            scoreOutfit(garments.toList(), PairScoreLookup { _, _ -> 0.0 }, Season.WINTER, SuggestionPreferences(weather = weather)),
            limit = OutfitReason.entries.size,
        )

        val warm = reasons(cold, sweater, tee, jeans, boots, coat)
        assertTrue(OutfitReason.WEATHER in warm)
        assertFalse(OutfitReason.SEASON in warm)

        // Wearable, and not something to congratulate anybody on.
        assertFalse(OutfitReason.WEATHER in reasons(cold, tee, jeans, boots, coat))

        val thin = reasons(cold, tee, shorts, sandals)
        assertFalse(OutfitReason.WEATHER in thin)
        assertFalse(OutfitReason.SEASON in thin, "called right for the season it was marked down for")

        assertTrue(OutfitReason.SEASON in reasons(null, sweater, tee, jeans, boots, coat))
    }

    @Test
    fun `nothing said about the weather leaves the score as it was`() {
        val outfit = listOf(tee, shorts, sandals)
        val score = scoreOutfit(outfit, PairScoreLookup { _, _ -> 0.0 }, Season.WINTER, SuggestionPreferences())

        assertNull(score.weather)
        assertEquals(
            scoreOutfit(outfit, PairScoreLookup { _, _ -> 0.0 }, Season.WINTER, preferences = null).total,
            score.total,
        )
    }

    @Test
    fun `a swap answers to the weather too`() {
        fun swap(outfit: List<Garment>, replaced: Garment, weather: Weather, from: List<Garment> = wardrobe) = swapGarment(
            SuggestionContext(
                garments = from,
                getPairScore = PairScoreLookup { _, _ -> 0.0 },
                currentSeason = Season.SPRING,
                random = { error("a swap rolls no dice") },
            ),
            outfit = outfit,
            replacedId = replaced.id,
            preferences = SuggestionPreferences(weather = weather),
        )?.garments?.map { it.id }

        assertEquals(listOf("tee", "jeans", "boots"), swap(listOf(tee, jeans, sneakers), sneakers, cold))
        assertEquals(listOf("tee", "jeans", "sandals"), swap(listOf(tee, jeans, sneakers), sneakers, hot))
        // Shorts, since they are the only other thing there is to put on.
        assertEquals(listOf("tee", "shorts", "boots"), swap(listOf(tee, jeans, boots), jeans, cold))
    }
}
