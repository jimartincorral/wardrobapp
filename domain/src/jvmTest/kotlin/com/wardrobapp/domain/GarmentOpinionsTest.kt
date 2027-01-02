package com.wardrobapp.domain

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Who a rating was about.
 *
 * The outfits are written out garment by garment, because what is being tested
 * is always the same question: given who else was there, whose fault was it?
 */
class GarmentOpinionsTest {

    private fun rated(stars: Int, vararg garments: String) = RatedOutfit(garments.toList(), stars)

    private fun List<RatedOutfit>.about(id: String) = garmentOpinions(this).getValue(id)

    @Test
    fun `a wardrobe nobody has rated has no opinions in it`() {
        assertEquals(emptyMap(), garmentOpinions(emptyList()))
    }

    @Test
    fun `a garment rated by itself is exactly what it was rated`() {
        val alone = listOf(rated(1, "dress"), rated(2, "dress")).about("dress")

        assertEquals(-0.75, alone.average, 1e-6)
        assertEquals(-0.75, alone.own, 1e-6)
        assertEquals(2, alone.count)
        assertTrue(alone.toldApart)
    }

    /** The case this exists for: one scarf, and one jacket nobody can stand. */
    private val scarfAndJacket = listOf(
        rated(1, "shirt", "jeans", "jacket", "scarf"),
        rated(1, "polo", "chinos", "jacket", "scarf"),
        rated(1, "blouse", "skirt", "jacket", "scarf"),
        rated(4, "shirt", "chinos", "coat", "scarf"),
        rated(4, "polo", "jeans", "coat", "scarf"),
        rated(4, "blouse", "jeans", "coat", "scarf"),
    )

    @Test
    fun `the jacket is blamed and the scarf under it is not`() {
        val jacket = scarfAndJacket.about("jacket")
        val scarf = scarfAndJacket.about("scarf")

        assertEquals(-1.0, jacket.average, 1e-9)
        assertTrue(jacket.own < -0.6, "the jacket got off: ${jacket.own}")
        assertEquals(-0.25, scarf.average, 1e-9, "its outfits did do badly")
        assertTrue(abs(scarf.own) < 0.15, "the scarf did not: ${scarf.own}")

        // And everything that was worn once with each of them.
        for (id in listOf("shirt", "polo", "blouse", "chinos", "jeans")) {
            assertTrue(scarfAndJacket.about(id).own > jacket.own / 2, id)
        }
    }

    @Test
    fun `the order the ratings came in does not matter`() {
        // Which a running average cannot say, and a sync makes true of every
        // wardrobe on two devices.
        val one = garmentOpinions(scarfAndJacket)
        val other = garmentOpinions(scarfAndJacket.shuffled(Random(3)))

        assertEquals(one.keys, other.keys)
        for ((id, opinion) in one) {
            assertEquals(opinion.own, other.getValue(id).own, 1e-6, id)
            assertEquals(opinion.toldApart, other.getValue(id).toldApart, id)
        }
    }

    @Test
    fun `two garments only ever rated together are not told apart`() {
        val together = listOf(
            rated(1, "shirt", "jacket", "scarf"),
            rated(1, "polo", "jacket", "scarf"),
            rated(2, "blouse", "jacket", "scarf"),
        )
        assertFalse(together.about("jacket").toldApart)
        assertFalse(together.about("scarf").toldApart)
        assertEquals(together.about("jacket").own, together.about("scarf").own, 1e-6, "half each")
        assertTrue(together.about("shirt").toldApart)

        // One outing apart is all it takes.
        val apart = together + rated(5, "shirt", "scarf")
        assertTrue(apart.about("jacket").toldApart)
        assertTrue(apart.about("scarf").toldApart)
        assertTrue(apart.about("jacket").own < apart.about("scarf").own)
    }

    @Test
    fun `a garment listed twice in an outfit was in it once`() {
        assertEquals(1, listOf(rated(5, "shirt", "shirt")).about("shirt").count)
    }

    @Test
    fun `one rating is acted on less than many`() {
        val once = listOf(rated(5, "dress")).about("dress")
        val often = List(20) { rated(5, "dress") }.about("dress")

        assertEquals(once.own, often.own, 1e-6)
        assertTrue(once.trusted * 3 < often.trusted)
    }

    /**
     * Readers whose dislikes are known, and who rate accordingly and not very
     * consistently. Nobody's real wardrobe, but the one test here that says the
     * whole idea works rather than that an example of it does.
     */
    @Test
    fun `it finds what somebody dislikes and leaves the rest alone`() {
        val slots = mapOf("top" to 10, "bottom" to 6, "shoes" to 4, "layer" to 4, "scarf" to 2)
        var found = 0
        var disliked = 0
        var accused = 0
        var accusedByAverage = 0

        for (reader in 1..40) {
            val random = Random(reader)
            val garments = slots.flatMap { (slot, count) -> List(count) { "$slot$it" } }
            val dislikes = garments.filter { random.nextDouble() < 0.12 }.toSet()
            val history = List(60) {
                val worn = slots.map { (slot, count) -> "$slot${random.nextInt(count)}" }
                val stars = (if (worn.any { it in dislikes }) 1.7 else 3.9) + random.nextDouble(-1.0, 1.0)
                RatedOutfit(worn, stars.toInt().coerceIn(1, 5))
            }

            for ((id, opinion) in garmentOpinions(history)) {
                if (opinion.count < 3) continue
                if (id in dislikes) disliked++
                if (opinion.own < -0.32) if (id in dislikes) found++ else accused++
                if (opinion.average < -0.32 && id !in dislikes) accusedByAverage++
            }
        }

        assertTrue(found > disliked * 0.6, "found $found of $disliked")
        assertTrue(accused < 40, "wrongly accused $accused, one a reader or more")
        assertTrue(accusedByAverage > accused * 4, "no better than averaging: $accused against $accusedByAverage")
    }
}
