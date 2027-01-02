package com.wardrobapp.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Which garments could go.
 *
 * The cost of the two mistakes here is not the same. A garment missed is a list
 * one shorter; a garment named wrongly is the app telling somebody to get rid of
 * the shirt they wear to work. So most of these are about who is *not* on it.
 */
class LettingGoTest {

    private fun garment(
        id: String,
        category: String,
        type: String,
        color: String = "#000000",
        tags: List<String> = emptyList(),
        available: Boolean = true,
    ) = Garment(
        id = id,
        category = category,
        subcategory = type,
        subcategories = listOf(type),
        tags = tags,
        colorPrimary = color,
        isAvailable = available,
    )

    /**
     * Five tops, four pairs of trousers and three of shoes, no two alike, and all
     * for the same sort of day. A top makes 12 outfits here.
     */
    private val wardrobe = listOf("#000000", "#FFFFFF", "#808080", "#C0C0C0", "#404040").mapIndexed { i, c ->
        garment("top$i", "tops", "T-Shirt", c)
    } + listOf("#000000", "#FFFFFF", "#808080", "#404040").mapIndexed { i, c ->
        garment("bottom$i", "bottoms", "Jeans", c)
    } + listOf("#000000", "#FFFFFF", "#808080").mapIndexed { i, c ->
        garment("shoes$i", "shoes", "Boots", c)
    }

    private fun rated(vararg opinions: Pair<String, GarmentOpinion>) =
        LearnedPreferences(garment = { id -> opinions.toMap()[id] })

    /**
     * What the ratings of the outfits a garment was in come to, when none of it
     * was down to anything else in them.
     */
    private fun ratings(vararg stars: Int): GarmentOpinion {
        val average = stars.map { normalizeRating(it) }.average()
        return GarmentOpinion(average = average, own = average, count = stars.size, toldApart = true)
    }

    private fun letGo(
        garments: List<Garment>,
        learned: LearnedPreferences = LearnedPreferences.NONE,
        pairs: PairScoreLookup = PairScoreLookup { _, _ -> 0.0 },
    ) = couldLetGo(garments, pairs, learned)

    @Test
    fun `a wardrobe with nothing wrong in it has nothing to let go`() {
        assertEquals(emptyList(), letGo(wardrobe))
        assertEquals(emptyList(), letGo(emptyList()))
    }

    // ---- rated low ----------------------------------------------------------

    @Test
    fun `a garment rated low three times over could go`() {
        val found = letGo(wardrobe, rated("top1" to ratings(2, 2, 2))).single()

        assertEquals("top1", found.garment.id)
        assertEquals(3, found.ratedLowOver)
        assertNull(found.hardlyAnyOutfits)
        assertNull(found.sameAs)
    }

    @Test
    fun `one bad evening is not a verdict`() {
        // What most of a wardrobe looks like after somebody has rated a handful
        // of outfits.
        assertEquals(emptyList(), letGo(wardrobe, rated("top1" to ratings(1))))
        assertEquals(emptyList(), letGo(wardrobe, rated("top1" to ratings(1, 1))))
        assertEquals(emptyList(), letGo(wardrobe, rated("top1" to ratings(3, 3, 3, 1))))
    }

    @Test
    fun `a garment is not blamed for the company it keeps`() {
        // Low ratings, and most of them somebody else's doing.
        val excused = ratings(1, 1, 2).copy(own = -0.2)
        assertEquals(emptyList(), letGo(wardrobe, rated("top1" to excused)))

        // Every outfit it was in was also the other one's, so one of the two is
        // disliked and nothing says which.
        val inseparable = ratings(1, 1, 1).copy(own = -0.6, toldApart = false)
        assertEquals(emptyList(), letGo(wardrobe, rated("top1" to inseparable, "bottom1" to inseparable)))
    }

    @Test
    fun `nothing is said to be rated low that was not`() {
        // It brought five-star outfits down to three. That is worth knowing when
        // suggesting one, and is not what the list would be saying.
        val dragging = ratings(3, 3, 3).copy(own = -0.5)

        assertEquals(emptyList(), letGo(wardrobe, rated("top1" to dragging)))
    }

    // ---- hardly any outfits -------------------------------------------------

    @Test
    fun `a garment nothing goes with could go, and says how odd that is`() {
        // Formal, in a wardrobe of jeans and boots: no day to wear any two on.
        val heels = garment("heels", "shoes", "Heels")

        val found = letGo(wardrobe + heels).single()

        assertEquals("heels", found.garment.id)
        assertEquals(OutfitsMade(count = 0, usual = 20), found.hardlyAnyOutfits)
    }

    @Test
    fun `a clash counts against an outfit, and what the reader said about it wins`() {
        // Pink with brown is a near miss, and all the trousers here are brown. Of
        // four types, so that they are not each other's duplicates, and all for
        // the same day and the same weather, so that it is the colours alone.
        val types = listOf("Jeans", "Chinos", "Shorts", "Skirt")
        val brown = wardrobe.filter { it.category != "bottoms" } +
            types.map { garment(it, "bottoms", it, "#8B4513") }
        val pink = garment("pink", "tops", "Shirt", "#FF69B4")
        assertEquals(ColorRelationship.NEAR_MISS, colorRelationship("#FF69B4", "#8B4513"))

        assertEquals(listOf("pink"), letGo(brown + pink).map { it.garment.id })
        assertEquals(
            emptyList(),
            letGo(brown + pink, pairs = { a, b -> if ("pink" in listOf(a, b)) 0.3 else 0.0 }),
            "somebody who rates it well is right about it",
        )
    }

    @Test
    fun `rating harshly does not turn black into a colour nothing goes with`() {
        // Black with anything is most of the pairings there are, so it is what
        // gets the blame when somebody rates a run of outfits low. The heels are
        // here to show the counting still works; nothing else may join them.
        val harsh = LearnedPreferences(colorRelationship = { LearnedScore(score = -0.9, count = 40) })
        val heels = garment("heels", "shoes", "Heels")

        assertEquals(listOf("heels"), letGo(wardrobe + heels, harsh).map { it.garment.id })
    }

    @Test
    fun `somebody who likes a clash is not told about it`() {
        val types = listOf("Jeans", "Chinos", "Shorts", "Skirt")
        val brown = wardrobe.filter { it.category != "bottoms" } +
            types.map { garment(it, "bottoms", it, "#8B4513") }
        val pink = garment("pink", "tops", "Shirt", "#FF69B4")
        val likesIt = LearnedPreferences(
            colorRelationship = { if (it == ColorRelationship.NEAR_MISS) LearnedScore(0.6, 6) else null },
        )

        assertEquals(emptyList(), letGo(brown + pink, likesIt))
    }

    @Test
    fun `work clothes in a casual wardrobe are not hardly any`() {
        // The mistake the first version of this made: a fraction of what the
        // T-shirts manage, and exactly what somebody wears to work.
        val work = listOf(
            garment("blouse", "tops", "Blouse", "#FFFFFF"),
            garment("trousers", "bottoms", "Pants", "#404040"),
            garment("loafers", "shoes", "Loafers", "#000000"),
            garment("flats", "shoes", "Flats", "#808080"),
            garment("skirt", "bottoms", "Skirt", "#C0C0C0"),
        )

        assertEquals(emptyList(), letGo(wardrobe + work))
    }

    @Test
    fun `nothing is odd about making no outfits in a wardrobe that makes few`() {
        val small = wardrobe.filter { it.id in setOf("top0", "top1", "bottom0", "shoes0") }

        assertEquals(emptyList(), letGo(small + garment("heels", "shoes", "Heels")))
    }

    @Test
    fun `kit is not judged by what it goes with, and nor is jewellery`() {
        val kept = listOf(
            garment("running", "shoes", "Athletic"),
            garment("gym", "activewear", "Workout Top"),
            garment("robe", "loungewear", "Robe"),
            garment("thermal", "underwear", "Thermal"),
            garment("brooch", "accessories", "Jewelry"),
        )

        assertEquals(emptyList(), letGo(wardrobe + kept))
    }

    @Test
    fun `a wardrobe without a single pair of shoes is judged on the clothes`() {
        val more = (0..5).map { garment("chinos$it", "bottoms", "Chinos", "#${it}0${it}0${it}0") }
        val shoeless = (wardrobe + more).filter { it.category != "shoes" }

        assertEquals(emptyList(), letGo(shoeless).filter { it.hardlyAnyOutfits != null })
    }

    // ---- another one of it --------------------------------------------------

    @Test
    fun `of two the same the newer is kept, and named`() {
        // The caller's order is newest first.
        val twins = listOf(garment("new", "tops", "Polo"), garment("old", "tops", "Polo"))

        val found = letGo(twins).single()

        assertEquals("old", found.garment.id)
        assertEquals("new", found.sameAs?.id)
    }

    @Test
    fun `of three the same the best rated is kept, whichever it is`() {
        val alike = listOf("a", "b", "c").map { garment(it, "tops", "Polo") }

        val found = letGo(alike, rated("c" to ratings(4)))

        assertEquals(listOf("a", "b"), found.map { it.garment.id })
        assertTrue(found.all { it.sameAs?.id == "c" })
    }

    @Test
    fun `a drawer of identical socks is a drawer of socks`() {
        assertEquals(emptyList(), letGo((1..6).map { garment("sock$it", "underwear", "Socks") }))
        assertEquals(emptyList(), letGo((1..2).map { garment("wallet$it", "accessories", "Wallet") }))
    }

    @Test
    fun `what has already been archived is neither on the list nor a reason for it`() {
        val twins = listOf(
            garment("archived", "tops", "Polo", available = false),
            garment("kept", "tops", "Polo"),
        )

        assertEquals(emptyList(), letGo(twins))
    }

    // ---- together -----------------------------------------------------------

    @Test
    fun `a garment somebody keeps rating well is never on it`() {
        val twins = listOf(garment("new", "tops", "Polo"), garment("old", "tops", "Polo"))
        val both = rated("new" to ratings(5, 5, 5), "old" to ratings(4, 4, 4))
        assertEquals(emptyList(), letGo(twins, both))

        // Nor is one with little of the credit, in a wardrobe where everything
        // does well: a fifth each is what five liked garments come to.
        val sharing = ratings(5, 5, 5).copy(own = 0.2)
        assertEquals(emptyList(), letGo(twins, rated("new" to sharing, "old" to sharing)))

        val heels = garment("heels", "shoes", "Heels")
        assertEquals(emptyList(), letGo(wardrobe + heels, rated("heels" to ratings(5, 4, 5))))
    }

    @Test
    fun `most against it comes first, then the reader's opinion before the app's`() {
        val garments = wardrobe + listOf(
            garment("twin", "tops", "T-Shirt", "#000000"),
            garment("heels", "shoes", "Heels"),
            garment("disliked twin", "bottoms", "Jeans", "#000000"),
        )
        val learned = rated(
            "disliked twin" to ratings(2, 2, 2),
            "top2" to ratings(2, 2, 2),
            "top3" to ratings(1, 1, 1),
        )

        val found = letGo(garments, learned)

        assertEquals(listOf("disliked twin", "top3", "top2", "heels", "twin"), found.map { it.garment.id })
        assertNotNull(found.first().ratedLowOver)
        assertEquals("bottom0", found.first().sameAs?.id)
    }
}
