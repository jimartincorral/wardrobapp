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

    private fun addGarment(id: String, added: String = "2026-01-01", available: Boolean = true) {
        driver.execute(
            "INSERT INTO garments (id, image_uri, image_uris, category, subcategory, " +
                "subcategories, tags, color_primary, color_palette, is_available, " +
                "created_at, updated_at) VALUES (?, ?, ?, 'tops', 'Polo', '[\"Polo\"]', '[]', " +
                "'#000000', '[\"#000000\"]', ?, ?, ?)",
            listOf(id, "$id.jpg", "[\"$id.jpg\"]", if (available) 1 else 0, added, added),
        )
    }

    private fun rate(id: String, score: Double, count: Int) {
        driver.execute(
            "INSERT INTO garment_scores (garment_id, score, rating_count) VALUES (?, ?, ?)",
            listOf(id, score, count),
        )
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
        rate("disliked", score = -0.6, count = 5)

        val found = subject.candidates().single()

        assertEquals(5, found.ratedLowOver)
        assertNull(found.sameAs)
    }
}
