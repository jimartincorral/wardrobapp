package com.wardrobapp.presentation

import com.wardrobapp.domain.Temperature
import kotlinx.coroutines.CoroutineScope

/**
 * Home's "Today": a few outfits for the day it is, and what it is like out.
 *
 * An outfits model of Home's own, plus the two things that make it about today.
 * It suggests without being asked, because the question a wardrobe app is opened
 * with in the morning is always the same one; and it starts the day over when
 * the day does. A phone keeps an app in memory for days, and yesterday's cold
 * and yesterday's outfits under the word "Today" would be the one thing this
 * must not say.
 *
 * What was tapped is not written down anywhere, for the same reason: it is only
 * true until midnight, and it is one tap.
 */
class TodayScreenModel(
    scope: CoroutineScope,
    outfits: OutfitsSource,
    /**
     * Which day it is where the reader is: any number that is the same all day
     * and different tomorrow. Handed in, as the season is to the engine, since
     * common code has no clock with a place attached.
     */
    private val day: () -> Int,
    undo: UndoHost? = null,
) {
    /**
     * The suggestions themselves, and everything that can be done to one: saved,
     * rated, a garment swapped. The weather is in its filters, which is the one
     * place it is kept.
     */
    val ideas = OutfitsScreenModel(scope, outfits, undo)

    private var showing = day()

    init {
        ideas.generate()
    }

    /** Tapping the one that is on turns it off, back to dressing for the time of year. */
    fun onTemperatureTapped(temperature: Temperature) = dress(ideas.state.value.filters.withTemperatureSelected(temperature))

    fun onRainTapped() = dress(ideas.state.value.filters.withRainToggled())

    /**
     * Home is in front again. The outfits stay as they were left, unless they
     * are yesterday's, or there were none: the garment that was missing may be
     * what somebody went away to add.
     */
    fun refresh() {
        val state = ideas.state.value
        when {
            day() != showing -> {
                showing = day()
                dress(state.filters.copy(weather = null))
            }
            state.suggestions.isEmpty() && !state.generating -> ideas.generate()
        }
    }

    private fun dress(filters: OutfitFilters) = ideas.onWeatherChanged(filters.weather)
}
