package com.wardrobapp.presentation

import com.wardrobapp.data.GarmentRecord
import com.wardrobapp.data.SuggestedOutfit
import com.wardrobapp.domain.Temperature
import com.wardrobapp.domain.Weather
import com.wardrobapp.presentation.OutfitsScreenState.Suggestion
import java.util.Calendar
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

class TodayScreenModelTest {

    /** Answers with one outfit named for the weather it was asked about. */
    private class FakeSource : OutfitsSource {
        val asked = mutableListOf<Weather?>()
        var empty = false
        /** How long an answer takes, by what it is about. */
        var slow: (Weather?) -> Long = { 0 }

        override suspend fun suggest(request: SuggestionRequest): List<Suggestion> {
            val weather = request.filters.weather
            asked += weather
            delay(slow(weather))
            if (empty) return emptyList()
            val outfit = SuggestedOutfit(name = "$weather", score = 1.0, garments = listOf(testGarment("g1")), reasons = emptyList())
            return listOf(Suggestion(id = "s${asked.size}", outfit = outfit))
        }

        override suspend fun garment(id: String): GarmentRecord? = null
        override suspend fun swap(request: SwapRequest): Suggestion? = null
        override suspend fun saved(includeArchived: Boolean) = SavedOutfits(emptyList(), 0)
        override suspend fun keep(suggestion: Suggestion) = Unit
        override suspend fun rate(suggestion: Suggestion, rating: Int) = Unit
        override suspend fun unarchive(outfitId: String) = Unit
        override suspend fun setPinned(outfitId: String, pinned: Boolean) = Unit
        override suspend fun delete(outfitId: String) = Unit
    }

    private val cold = Weather(Temperature.COLD)

    @Test
    fun `there are outfits without anybody asking, for the time of year`() = runTest {
        val source = FakeSource()
        val model = TodayScreenModel(this, source, day = { 1 })
        advanceUntilIdle()

        assertEquals(listOf<Weather?>(null), source.asked)
        assertEquals(1, model.ideas.state.value.suggestions.size)
    }

    @Test
    fun `saying what it is like out dresses for it at once`() = runTest {
        val source = FakeSource()
        val model = TodayScreenModel(this, source, day = { 1 })
        advanceUntilIdle()

        model.onTemperatureTapped(Temperature.COLD)
        advanceUntilIdle()
        model.onRainTapped()
        advanceUntilIdle()
        assertEquals(listOf(null, cold, cold.copy(rain = true)), source.asked)

        // And taking it back is the time of year again.
        model.onTemperatureTapped(Temperature.COLD)
        advanceUntilIdle()
        assertNull(source.asked.last())
    }

    @Test
    fun `an answer about weather no longer selected is not shown`() = runTest {
        val source = FakeSource()
        val model = TodayScreenModel(this, source, day = { 1 })
        advanceUntilIdle()

        // The first question is the slower to answer.
        source.slow = { if (it == cold) 1_000 else 10 }
        model.onTemperatureTapped(Temperature.COLD)
        model.onTemperatureTapped(Temperature.HOT)
        advanceUntilIdle()

        val state = model.ideas.state.value
        assertEquals("${Weather(Temperature.HOT)}", state.suggestions.single().outfit.name)
        assertEquals(false, state.generating)
    }

    @Test
    fun `coming back leaves the outfits as they were`() = runTest {
        val source = FakeSource()
        val model = TodayScreenModel(this, source, day = { 1 })
        model.onTemperatureTapped(Temperature.COLD)
        advanceUntilIdle()
        val before = model.ideas.state.value

        model.refresh()
        advanceUntilIdle()
        assertEquals(before, model.ideas.state.value)
    }

    @Test
    fun `tomorrow is not dressed for today's cold`() = runTest {
        val source = FakeSource()
        var day = 1
        val model = TodayScreenModel(this, source, day = { day })
        model.onTemperatureTapped(Temperature.COLD)
        advanceUntilIdle()

        day = 2
        model.refresh()
        advanceUntilIdle()
        assertNull(model.ideas.state.value.filters.weather)
        assertNull(source.asked.last())

        // Once: the second visit of the day is a visit like any other.
        val asked = source.asked.size
        model.refresh()
        advanceUntilIdle()
        assertEquals(asked, source.asked.size)
    }

    @Test
    fun `a wardrobe that made no outfits is asked again on the way back`() = runTest {
        val source = FakeSource().apply { empty = true }
        val model = TodayScreenModel(this, source, day = { 1 })
        advanceUntilIdle()
        assertEquals(emptyList(), model.ideas.state.value.suggestions)

        // Somebody went and added the trousers.
        source.empty = false
        model.refresh()
        advanceUntilIdle()
        assertEquals(1, model.ideas.state.value.suggestions.size)
    }

    @Test
    fun `a day is the same until midnight, and not the same next year`() {
        fun at(year: Int, month: Int, date: Int, hour: Int) = dayNow(
            Calendar.getInstance(TimeZone.getTimeZone("Europe/Madrid")).apply { clear(); set(year, month, date, hour, 0) },
        )

        assertEquals(at(2026, Calendar.MARCH, 3, 0), at(2026, Calendar.MARCH, 3, 23))
        assertNotEquals(at(2026, Calendar.MARCH, 3, 23), at(2026, Calendar.MARCH, 4, 0))
        assertNotEquals(at(2026, Calendar.MARCH, 3, 12), at(2027, Calendar.MARCH, 3, 12))
    }
}
