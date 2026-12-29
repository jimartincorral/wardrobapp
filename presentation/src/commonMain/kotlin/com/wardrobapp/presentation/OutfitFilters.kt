package com.wardrobapp.presentation

import com.wardrobapp.domain.Occasion
import com.wardrobapp.domain.Season
import com.wardrobapp.domain.SuggestionPreferences
import com.wardrobapp.domain.Temperature
import com.wardrobapp.domain.Weather
import kotlinx.serialization.Serializable

/**
 * The season and occasion chips on the outfits screen.
 *
 * Small, but worth having in one place: the React Native screen decided whether
 * a chip was active twice per chip -- once for its background and once for its
 * text -- and the two expressions had to agree. They are the sort of thing that
 * stays in step right up until one of them is edited.
 *
 * The two rows behave differently on purpose. Seasons are a set, because a
 * garment for spring is often a garment for fall; occasion is one choice,
 * because an outfit is for one thing at a time.
 */
@Serializable
data class OutfitFilters(
    val seasons: List<Season> = emptyList(),
    val occasion: Occasion? = null,
    /**
     * What it is like out. Asked on Home, about today, and not on the outfits
     * screen: that one is for any outfit for any day, and its season chips are
     * how it is told about the cold. See TodayScreenModel.
     */
    val weather: Weather? = null,
) {
    /** True when nothing is filtered, which is what the empty-state copy turns on. */
    val isUnfiltered: Boolean get() = seasons.isEmpty() && occasion == null && weather == null

    /** The same, as the engine is asked for it. */
    fun toPreferences() = SuggestionPreferences(seasons = seasons, occasion = occasion, weather = weather)
}

/**
 * One chip: what it stands for, and whether it is on.
 *
 * A null value is the "any" chip, which stands for the absence of a choice
 * rather than for a value. It is derived rather than stored, so there is only
 * one empty state to reach and the row always reads one way.
 */
data class FilterChip<T>(val value: T?, val active: Boolean)

fun OutfitFilters.seasonChips(): List<FilterChip<Season>> =
    listOf<FilterChip<Season>>(FilterChip(null, seasons.isEmpty())) +
        Season.entries.map { FilterChip(it, it in seasons) }

fun OutfitFilters.occasionChips(): List<FilterChip<Occasion>> =
    listOf<FilterChip<Occasion>>(FilterChip(null, occasion == null)) +
        Occasion.entries.map { FilterChip(it, it == occasion) }

/**
 * Tapping a season chip.
 *
 * "Any" clears the set rather than being a value in it. Tapping a season that is
 * already on takes it off, so the row can be emptied without reaching for "any"
 * -- and emptying it that way lands in the same state.
 */
fun OutfitFilters.withSeasonToggled(season: Season?): OutfitFilters {
    if (season == null) return copy(seasons = emptyList())

    val toggled = if (season in seasons) seasons - season else seasons + season

    // Kept in the app's own order rather than the order they were tapped, so the
    // same choice always reads the same -- and so it matches what the chips
    // show. The engine is indifferent: it tests membership.
    return copy(seasons = Season.entries.filter { it in toggled })
}

/**
 * Tapping an occasion chip.
 *
 * Tapping the active one clears it, which is the same as tapping "any" -- so
 * there is no state the user can reach and not get back out of.
 */
fun OutfitFilters.withOccasionSelected(occasion: Occasion?): OutfitFilters =
    if (occasion == null || occasion == this.occasion) copy(occasion = null) else copy(occasion = occasion)

/** The temperatures Home asks about, and which is on. */
fun OutfitFilters.temperatureChips(): List<FilterChip<Temperature>> =
    Temperature.entries.map { FilterChip(it, it == weather?.temperature) }

/**
 * Tapping a temperature. Changing it keeps the rain, which has not stopped; and
 * tapping the one that is on clears both, since an answer to "what is it like
 * out" with no temperature in it is not one the engine has a use for.
 */
fun OutfitFilters.withTemperatureSelected(temperature: Temperature): OutfitFilters =
    if (temperature == weather?.temperature) {
        copy(weather = null)
    } else {
        copy(weather = Weather(temperature, rain = weather?.rain == true))
    }

/** Tapping rain, which is offered once there is a temperature for it to go with. */
fun OutfitFilters.withRainToggled(): OutfitFilters = copy(weather = weather?.let { it.copy(rain = !it.rain) })
