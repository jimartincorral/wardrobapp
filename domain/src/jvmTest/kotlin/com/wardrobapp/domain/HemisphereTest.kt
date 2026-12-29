package com.wardrobapp.domain

import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Which half of the world a time zone is in.
 *
 * The list in Hemisphere.kt is a transcription, and a city missing from it is
 * wrong in silence: its wardrobe is dressed for winter in January, which looks
 * like a bad suggestion rather than like a bug. So it is held to two things that
 * know better -- the JVM's own daylight-saving rules, which are always there, and
 * the tz database's coordinates, on a machine that has them.
 */
class HemisphereTest {

    @Test
    fun `tells the two halves of the world apart`() {
        for (id in listOf("America/Argentina/Buenos_Aires", "America/Santiago", "Australia/Sydney", "Africa/Johannesburg")) {
            assertEquals(Hemisphere.SOUTHERN, hemisphereOfTimeZone(id), id)
        }
        for (id in listOf("Europe/Madrid", "America/Mexico_City", "America/Bogota", "Asia/Tokyo", "Africa/Cairo")) {
            assertEquals(Hemisphere.NORTHERN, hemisphereOfTimeZone(id), id)
        }
    }

    @Test
    fun `knows the older names a phone may still answer with`() {
        for (id in listOf("America/Buenos_Aires", "NZ", "Brazil/East", "Chile/Continental", "Australia/NSW")) {
            assertEquals(Hemisphere.SOUTHERN, hemisphereOfTimeZone(id), id)
        }
    }

    @Test
    fun `takes a zone that names no place as northern, as everybody was before`() {
        for (id in listOf("UTC", "GMT-03:00", "Etc/GMT+3", "", "America/Somewhere_New")) {
            assertEquals(Hemisphere.NORTHERN, hemisphereOfTimeZone(id), id)
        }
    }

    @Test
    fun `agrees with every zone whose clocks give its hemisphere away`() {
        // Summer time is in the summer, so clocks that are forward in January and
        // not in July are southern, and the other way round is northern.
        val january = Instant.parse("2026-01-15T12:00:00Z")
        val july = Instant.parse("2026-07-15T12:00:00Z")

        // Except Troll, a Norwegian base in Antarctica that keeps Norway's clocks.
        for (id in ZoneId.getAvailableZoneIds() - "Antarctica/Troll") {
            val rules = ZoneId.of(id).rules
            val expected = when (rules.isDaylightSavings(january) to rules.isDaylightSavings(july)) {
                true to false -> Hemisphere.SOUTHERN
                false to true -> Hemisphere.NORTHERN
                else -> continue
            }
            assertEquals(expected, hemisphereOfTimeZone(id), id)
        }
    }

    @Test
    fun `agrees with the tz database's own coordinates, where there is one`() {
        // Not on every machine -- Windows has none -- and the test above still
        // runs there. Lines are "country, ISO 6709 coordinates, zone id, comment".
        val table = File("/usr/share/zoneinfo/zone.tab").takeIf { it.isFile } ?: return

        val wrong = table.readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split("\t") }
            .filter { (_, coordinates, id) ->
                val expected = if (coordinates.startsWith("-")) Hemisphere.SOUTHERN else Hemisphere.NORTHERN
                hemisphereOfTimeZone(id) != expected
            }
            .map { (_, _, id) -> id }

        assertEquals(emptyList(), wrong)
    }
}
