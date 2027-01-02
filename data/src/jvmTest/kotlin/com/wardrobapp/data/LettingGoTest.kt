package com.wardrobapp.data

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * What the list of what could go is worked out from.
 *
 * What is a reason to let a garment go is :domain's LettingGoTest. This is the
 * part only this class decides: that ratings reach it, that what is archived does
 * not, and which of two identical garments comes first.
 */
class LettingGoTest {

    private val driver = JdbcSqlDriver.fresh()
    private val subject = LettingGo(
        GarmentQueries(driver, "file:///photos/"),
        OutfitQueries(driver),
    )

    @AfterTest
    fun close() = driver.close()

    private fun addGarment(
        id: String,
        added: String = "2026-01-01",
        available: Boolean = true,
        color: String = "#000000",
    ) {
        driver.execute(
            "INSERT INTO garments (id, image_uri, image_uris, category, subcategory, " +
                "subcategories, tags, color_primary, color_palette, is_available, " +
                "created_at, updated_at) VALUES (?, ?, ?, 'tops', 'Polo', '[\"Polo\"]', '[]', " +
                "?, ?, ?, ?, ?)",
            listOf(id, "$id.jpg", "[\"$id.jpg\"]", color, "[\"$color\"]", if (available) 1 else 0, added, added),
        )
    }

    private var outfits = 0

    /** Wear these together, and say how it went. */
    private fun rate(stars: Int, vararg garments: String) {
        val id = "outfit${outfits++}"
        val writes = OutfitWrites(driver)
        writes.insert(id = id, name = id, garmentIds = garments.toList(), now = "2026-06-01")
        writes.rate(ratingId = "rating of $id", outfitId = id, rating = stars, now = "2026-06-01")
    }

    @Test
    fun `of two the same the older one could go`() {
        addGarment("old", added = "2024-05-01")
        addGarment("new", added = "2026-05-01")

        val found = subject.candidates().single()

        assertEquals("old", found.garment.id)
        assertEquals("new", found.sameAs?.id)
        assertEquals("file:///photos/old.jpg", found.garment.displayImage, "with a photo to show it by")
    }

    @Test
    fun `an archived garment is not a second one`() {
        addGarment("kept")
        addGarment("archived", available = false)

        assertEquals(emptyList(), subject.candidates())
    }

    @Test
    fun `what the ratings taught is what it goes by`() {
        addGarment("disliked")
        repeat(3) { rate(1, "disliked") }

        val found = subject.candidates().single()

        assertEquals(3, found.ratedLowOver)
        assertNull(found.sameAs)
    }

    @Test
    fun `an archived garment still answers for what it did`() {
        // Worn together and disliked until the one at fault was archived. The
        // outfits it was in are still there with their ratings, and the other
        // garment must not inherit them.
        addGarment("fine", color = "#FFFFFF")
        addGarment("at fault", color = "#B22222")
        repeat(3) { rate(1, "fine", "at fault") }
        repeat(3) { rate(4, "fine") }
        repeat(2) { rate(1, "at fault") }
        assertEquals(listOf("at fault"), subject.candidates().map { it.garment.id })

        GarmentWrites(driver).markUnavailable("at fault", now = "2026-07-01")

        assertEquals(emptyList(), subject.candidates())
    }
}
