package com.wardrobapp.presentation

import com.wardrobapp.domain.Season
import java.util.Calendar
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

/** The season is read off a calendar's month and its place together. */
class SeasonNowTest {

    private fun christmasIn(zone: String): Calendar = Calendar.getInstance(TimeZone.getTimeZone(zone)).apply {
        clear()
        set(2026, Calendar.DECEMBER, 25, 12, 0)
    }

    @Test
    fun `is winter at Christmas in Madrid and summer in Buenos Aires`() {
        assertEquals(Season.WINTER, seasonNow(christmasIn("Europe/Madrid")))
        assertEquals(Season.SUMMER, seasonNow(christmasIn("America/Argentina/Buenos_Aires")))
    }
}
