package com.wardrobapp.domain

import kotlin.math.abs

/**
 * Which garment a rating was about.
 *
 * Somebody rates an outfit, and an outfit is five garments. Until this existed
 * all five were taught the same thing, so one jacket somebody could not stand
 * took down the scarf it was always suggested with, the shoes under it, and in
 * the end most of the wardrobe: with made-up readers whose dislikes were known,
 * eighty ratings had around seven garments marked as disliked that were not.
 *
 * The ratings already hold the answer, because the same garments turn up in
 * different company. The scarf has been in outfits without the jacket, and those
 * did well. So every garment is credited with what its outfits were rated *less
 * what the rest of each outfit accounts for*, and since the rest is being worked
 * out the same way, it is all worked out together. The same readers and the same
 * ratings, and the seven come down to less than one.
 *
 * From the whole history each time, as [TasteModel] is and for its reasons: the
 * answer does not depend on the order ratings arrived in, which after a sync is
 * not the order they were given in. It also means nothing has to be unlearned.
 * Ratings given before this existed are shared out properly the first time it
 * runs.
 *
 * What it cannot see is a garment that is gone. An outfit keeps its rating when
 * one of its garments is deleted or swapped for another, and whatever that one
 * was to blame for falls on the rest, until they are rated in other company.
 * Archiving has no such cost: an archived garment is still in the outfits it was
 * in, and still takes what is its own.
 */

/** One outfit and what it was rated. */
data class RatedOutfit(val garmentIds: List<String>, val rating: Int)

/** What the ratings say about one garment. All on the scale where 3 stars is 0. */
data class GarmentOpinion(
    /** What the outfits it was in were rated, on average: -1 (one star) to +1 (five). */
    val average: Double,
    /**
     * The part of [average] that is down to this garment, once the company it
     * was in has been allowed for. This is the one to judge it by.
     */
    val own: Double,
    /** How many rated outfits it was in. */
    val count: Int,
    /**
     * Whether any rating tells it apart from every other garment.
     *
     * False when something else was in exactly the same outfits. Then [own] is
     * half each, or a third, which is the right thing for a ranking to lean on
     * and the wrong thing to say to somebody's face: the ratings are about one
     * of them, and nothing says which.
     */
    val toldApart: Boolean,
) {
    /** [own], damped by how little is known; see [LearnedScore.trusted]. */
    val trusted: Double get() = own * learningConfidence(count)
}

/**
 * How little a garment is held to account for on the strength of few ratings.
 *
 * The same pull towards nothing as [TasteModel.RIDGE_LAMBDA], and the same
 * number. What it decides here is how much of an outfit's rating the others in it
 * can answer for: with none, a garment rated once explains that rating entirely
 * and excuses everything it was with. Anything from 1 to 4 found the same
 * garments, give or take, on made-up readers; by 8 it was excusing too little.
 */
private const val BENEFIT_OF_THE_DOUBT = 2.0

/** Far finer than a star, and reached in a few dozen passes over any real history. */
private const val CLOSE_ENOUGH = 1e-9

/** So that a history this is somehow slow on gives a rough answer, not none. */
private const val MOST_PASSES = 500

/**
 * What [ratings] say about each garment in them, by id.
 *
 * Ridge regression with a column per garment, which is a [TasteModel] over
 * "which garments" in place of "what sort of outfit". Solved by going round the
 * garments, giving each what the others leave unexplained until nobody's share
 * moves, rather than by elimination: a wardrobe is hundreds of columns where the
 * taste model is fourteen, and an outfit touches five of them.
 *
 * No column for how generous the reader is, which was tried. It credits the
 * reader with what every outfit has in common, so for somebody who rates
 * everything four stars no garment is liked, and for somebody who rates
 * everything two none is disliked. What is said on a screen is "you rate outfits
 * with it low", and that is a claim about the stars they gave.
 */
fun garmentOpinions(ratings: List<RatedOutfit>): Map<String, GarmentOpinion> {
    val outfits = ratings.map { it.garmentIds.distinct() }
    val rated = DoubleArray(ratings.size) { normalizeRating(ratings[it].rating) }

    val seenIn = LinkedHashMap<String, MutableList<Int>>()
    outfits.forEachIndexed { at, garments ->
        for (id in garments) seenIn.getOrPut(id) { mutableListOf() } += at
    }

    val share = seenIn.keys.associateWithTo(HashMap()) { 0.0 }
    // What the shares so far come to, per outfit, kept up rather than added up:
    // every garment asks it of every outfit it is in, on every pass.
    val explained = DoubleArray(rated.size)
    for (pass in 0 until MOST_PASSES) {
        var moved = 0.0
        for ((id, within) in seenIn) {
            val before = share.getValue(id)
            val leftOver = within.sumOf { rated[it] - explained[it] + before }
            val after = leftOver / (within.size + BENEFIT_OF_THE_DOUBT)
            for (at in within) explained[at] += after - before
            share[id] = after
            moved = maxOf(moved, abs(after - before))
        }
        if (moved < CLOSE_ENOUGH) break
    }

    val sameCompany = seenIn.values.groupingBy { it }.eachCount()
    return seenIn.mapValues { (id, within) ->
        val own = share.getValue(id)
        GarmentOpinion(
            average = within.sumOf { rated[it] } / within.size,
            // The share before it was damped. Damping it is [trusted]'s job, and
            // doing it in both places would count the doubt twice.
            own = within.sumOf { rated[it] - explained[it] + own } / within.size,
            count = within.size,
            toldApart = sameCompany.getValue(within) == 1,
        )
    }
}
