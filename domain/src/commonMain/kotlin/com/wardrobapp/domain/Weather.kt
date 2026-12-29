package com.wardrobapp.domain

import kotlinx.serialization.Serializable

/**
 * How warm it is out, in as many words as change what somebody puts on.
 *
 * Three rather than a number of degrees, because it is asked of a person as
 * often as of a forecast: "cold" is a tap and an answer everybody has, and 11°
 * is neither. It is also all the wardrobe can answer to -- a garment is light,
 * medium or heavy (see [Weight]), and an engine told the difference between 11°
 * and 13° would have nothing to do with it.
 */
enum class Temperature { COLD, MILD, HOT }

/** What an outfit has to be right for today, as opposed to for the time of year. */
@Serializable
data class Weather(val temperature: Temperature, val rain: Boolean = false) {

    /**
     * The seasons this is weather for.
     *
     * What a season tag on a garment means to somebody who set one: a jumper
     * tagged winter is a jumper for the cold, and a cold day in May is a day for
     * it. So the weather stands in for the calendar wherever the engine would
     * have read the calendar, and the tags keep their say.
     */
    val seasons: List<Season>
        get() = when (temperature) {
            Temperature.COLD -> listOf(Season.WINTER)
            Temperature.MILD -> listOf(Season.SPRING, Season.FALL)
            Temperature.HOT -> listOf(Season.SUMMER)
        }
}

/** Shoes that let the rain in, or are spoiled by it. */
private val OPEN_SHOES = setOf("Sandals", "Heels", "Flats")

/** What there is to reach for when it rains. */
private val KEEPS_DRY = setOf("Windbreaker", "Parka", "Boots")

/** Garments the weather has nothing to say about: an accessory has rules of its own, and nobody sees a vest. */
private val WEATHERLESS = setOf("accessories", "underwear")

/** What a layer or a shoe that is not made for rain is worth in it, at most. */
private const val NOT_FOR_RAIN = 0.25

/**
 * Whether this is a mistake to wear in [weather], not merely a worse choice:
 * shorts in the cold, a jumper in the heat, sandals in the rain.
 *
 * A yes takes the garment out of the running wherever the wardrobe has anything
 * else for the job, which a score could not promise. The engine picks at random
 * one time in five to keep things varied, and shorts in January is not variety.
 * Where there *is* nothing else it is still offered, because the weather is one
 * reason among several and an outfit somebody can change one piece of beats an
 * empty screen.
 *
 * A light top is not a mistake in the cold. A T-shirt is what goes under the
 * jumper, and a shirt under a coat is how half of an office dresses all winter;
 * [weatherFit] prefers the jumper, and that is enough.
 */
internal fun Garment.isWrongFor(weather: Weather): Boolean {
    if (category in WEATHERLESS) return false

    val weight = attributes.weight
    val temperature = when (weather.temperature) {
        Temperature.COLD -> weight == Weight.LIGHT && !isWornUnderneath()
        // A heavy coat, and not a heavy jumper: on a mild day the jumper is
        // what somebody wears instead of a coat.
        Temperature.MILD -> weight == Weight.HEAVY && category == "outerwear"
        // And no layer but a light one, which only the rain asks for.
        Temperature.HOT -> weight == Weight.HEAVY || (category == "outerwear" && weight != Weight.LIGHT)
    }
    if (temperature) return true

    // A blazer or a cardigan fills the same slot as a coat and is no use as one
    // in the rain; and suede is spoiled by it whatever it was made into.
    return weather.rain && (
        category == "midlayer" ||
            isType(OPEN_SHOES) ||
            tags.any { it.equals("suede", ignoreCase = true) }
        )
}

/**
 * How right a garment is for [weather]: -1 for a mistake, 1 for exactly it, and
 * 0 where the weather has no opinion.
 */
internal fun weatherFit(garment: Garment, weather: Weather): Double {
    if (garment.category in WEATHERLESS) return 0.0
    if (garment.isWrongFor(weather)) return -1.0

    val weight = garment.attributes.weight
    val warmth = when (weather.temperature) {
        Temperature.COLD -> when (weight) {
            Weight.HEAVY -> 1.0
            Weight.MID -> 0.5
            // Only a top gets here light; see isWrongFor. Wearable, and the
            // coat over it is doing all the work.
            else -> -0.5
        }
        Temperature.MILD -> if (weight == Weight.MID) 1.0 else 0.5
        Temperature.HOT -> if (weight == Weight.LIGHT) 1.0 else 0.0
    }

    // Rain is about what is outermost, at either end: a dry pair of jeans is
    // the coat's doing.
    val outermost = garment.category == "outerwear" || garment.category == "shoes"
    if (!weather.rain || !outermost) return warmth
    return if (garment.isType(KEEPS_DRY)) 1.0 else minOf(warmth, NOT_FOR_RAIN)
}

/**
 * How right a whole outfit is for [weather], -1 to 1: the average of the
 * garments it has an opinion about.
 *
 * Without the top under a jumper, which would otherwise be counted as a light
 * garment in the cold and mark the jumper down for being worn properly.
 */
internal fun weatherFit(garments: List<Garment>, weather: Weather): Double {
    val layered = garments.any { it.isWornOverAnother() }
    val judged = garments.filterNot { it.category in WEATHERLESS || (layered && it.isWornUnderneath()) }
    return if (judged.isEmpty()) 0.0 else judged.sumOf { weatherFit(it, weather) } / judged.size
}
