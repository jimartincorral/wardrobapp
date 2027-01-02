package com.wardrobapp.domain

import kotlinx.serialization.Serializable

/**
 * Which garments could go, and what each of them has against it.
 *
 * The other half of WardrobeGaps.kt: that asks what a wardrobe is missing, this
 * asks what it would not miss. Three things can be said against a garment without
 * any data the app does not already hold:
 *
 *  - the outfits it is in get rated low,
 *  - it makes next to no outfits with everything else there is,
 *  - there is another one of it.
 *
 * What is *not* here is "you never wear it", which is the first thing anybody
 * would reach for and the one thing this app does not know: there is no wear log,
 * on purpose (see TODO.md). Nothing below should be worded as if there were.
 *
 * None of this decides anything. It is a list of candidates with the case for
 * each, and the garment with all three against it may be the one somebody was
 * married in.
 *
 * ## Counting outfits, and three ways of not doing it
 *
 * The second claim is a count of real outfits, because the ways of asking that
 * came first all gave an answer nobody could use:
 *
 *  - *Seeding each garment into the suggestion engine* and seeing how well it did
 *    costs an engine run per garment, and what comes back is a score, which is
 *    only low compared with something. "This scored 0.61" is not a reason.
 *  - *Counting what it goes with, one garment at a time*, never fires. Black,
 *    white and grey go with everything, and most of what is left is a contrast or
 *    a neighbour, so on wardrobes made up from the app's own palette everything
 *    went with at least half of everything. The clashes only add up over a whole
 *    outfit.
 *  - *Comparing outfits made with what is usual for the slot* fires far too
 *    much, and at the wrong things: three work blouses in a casual wardrobe make
 *    a fraction of what the T-shirts do, and are what somebody wears to work.
 *
 * So the bar is making *almost none*, where others of its kind make plenty. On
 * the same made-up wardrobes that is one garment in every sixty to a hundred and
 * fifty, and the claim it leaves is one the reader can check by trying.
 */

/**
 * How many times a garment has to have been rated before the ratings are held
 * for or against it.
 *
 * One bad outfit says something about five garments and not which of them it was
 * about. Three is where that starts to come apart: the same shirt in three
 * outfits somebody did not like is a pattern, and it is still few enough to reach
 * in an evening.
 */
private const val RATINGS_TO_JUDGE_BY = 3

/**
 * How far from indifferent a garment's ratings have to be to count as an opinion,
 * on the scale where 3 stars is 0 and each star is a half.
 *
 * Two threes and a one come to just past this by themselves, and are kept under
 * it by what the rest of each outfit answers for. Over made-up readers whose
 * dislikes were known, twenty ratings find between two and four in five of those,
 * depending on how they rate, and accuse at worst one garment in forty wrongly.
 * 0.45 accuses hardly anything, and finds a good deal less.
 */
private const val OPINION = 0.32

/**
 * Whether a garment is why the outfits it was in got rated low.
 *
 * All three, because all three are in the sentence the list puts beside it. Its
 * outfits were rated low, or "you tend to rate outfits with it low" is not true;
 * a garment can drag three-star outfits down from five and still not be in any
 * low ones. It is what was low about them, and not the jacket it was always
 * under. And the ratings can say so: where two garments have only ever been rated
 * together it is one of them, or both, and saying nothing until they have been
 * apart beats accusing the wrong one.
 */
private fun GarmentOpinion.isWhatWasDisliked(): Boolean =
    count >= RATINGS_TO_JUDGE_BY && average <= -OPINION && own <= -OPINION && toldApart

/**
 * Whether the outfits a garment is in get rated well.
 *
 * By their ratings as given and not by its own share of them, unlike the above.
 * Nobody is being accused of anything: somebody who rates everything they wear
 * five stars likes all of it, and five garments with a fifth of the credit each
 * would come out as five garments nobody had an opinion on.
 */
private fun GarmentOpinion.isWorthKeeping(): Boolean = count >= RATINGS_TO_JUDGE_BY && average >= OPINION

/** How many outfits is next to none, in a wardrobe of any size. */
private const val HARDLY_ANY = 2

/**
 * And in a large one: a fiftieth of what is usual for its slot.
 *
 * A cape that makes five outfits in a wardrobe whose coats make two thousand is
 * the same cape as one that makes none in a wardrobe of forty.
 */
private const val HARDLY_ANY_SHARE = 50

/**
 * How many outfits has to be usual for a slot before making none is odd.
 *
 * Below this the wardrobe is what is small, and the honest thing to tell somebody
 * with two pairs of trousers is what they are missing. The gaps do.
 */
private const val PLENTY = 10

/**
 * The slots a garment is judged in by the outfits it makes.
 *
 * Not accessories. What a necklace is *for* is the roughest guess in
 * Occasions.kt, harmless where it only nudges a suggestion and not something to
 * throw a necklace out over. Nor the sets, which are an outfit by themselves.
 */
private val JUDGED_BY_OUTFITS =
    setOf(OutfitSlot.TOPS, OutfitSlot.BOTTOMS, OutfitSlot.DRESSES, OutfitSlot.SHOES, OutfitSlot.OUTERWEAR)

/** What somebody wears to do something in, rather than to be seen in. */
private val KIT = setOf(Occasion.SPORT, Occasion.LOUNGE)

/** How few outfits a garment makes, beside what is usual for its kind. */
@Serializable
data class OutfitsMade(val count: Int, val usual: Int)

/**
 * A garment that could go. At least one of the three is always there.
 *
 * The evidence itself rather than a list of reasons with the numbers beside it:
 * a reason that arrives without its number, or a number nobody gave as a reason,
 * is then not something that can be written down.
 */
data class LetGoCandidate(
    val garment: Garment,
    /** How many ratings it was rated low over, or null when it was not. */
    val ratedLowOver: Int? = null,
    /** How few outfits it makes, or null when it makes enough. */
    val hardlyAnyOutfits: OutfitsMade? = null,
    /** The other one of it, the one worth keeping, or null when there is none. */
    val sameAs: Garment? = null,
) {
    internal val against: Int get() = listOfNotNull(ratedLowOver, hardlyAnyOutfits, sameAs).size
}

/** The seasons a garment is tagged for, or null when it is for any. */
private fun Garment.seasonsWorn(): Set<Season>? {
    val seasons = tags.mapNotNull { Season.fromTag(it) }.toSet()
    return seasons.takeIf { it.isNotEmpty() && Season.ALL_SEASON !in it }
}

/**
 * Whether two garments go together, as far as this reader is concerned.
 *
 * What they said about the pair settles it where they have said anything, in
 * either direction: somebody who gives five stars to pink with orange is right
 * about it, and sandals with a winter coat may be how they dress. Otherwise the
 * two have to be for the same kind of day, the same time of year, and not in
 * colours near enough to look like an attempt at each other.
 *
 * That last one is a [ColorRelationship] and not a [colorHarmonyScore], which was
 * tried. The score moves with how outfits in that kind of pairing get rated, and
 * the engine only ever compares it with another score. Held against a fixed line
 * it says something else: black with anything is the commonest pairing there is,
 * so it takes the blame for every outfit somebody did not like, and four bad
 * ratings were enough to put it under the line and tell them nothing goes with
 * their black trousers. So the ratings can excuse a clash here, for somebody who
 * likes those, and never make one.
 */
private fun goTogether(a: Garment, b: Garment, getPairScore: PairScoreLookup, learned: LearnedPreferences): Boolean {
    val rated = getPairScore.score(a.id, b.id)
    if (rated != 0.0) return rated > 0

    if (!canShareADay(a, b)) return false

    val seasonsA = a.seasonsWorn()
    val seasonsB = b.seasonsWorn()
    if (seasonsA != null && seasonsB != null && seasonsA.none { it in seasonsB }) return false

    val relationship = colorRelationship(a.primaryColor, b.primaryColor)
    return relationship != ColorRelationship.NEAR_MISS ||
        (learned.colorRelationship(relationship)?.trusted ?: 0.0) > 0
}

/**
 * How many good outfits each garment makes with the rest, by id.
 *
 * An outfit here is what covers the body and a pair of shoes -- or what covers
 * the body and a layer, when it is the layer being counted. Not every combination
 * of every slot: a coat multiplies the count of every top under it by the number
 * of coats, which says how many coats there are. Good is every two of them going
 * together (see [goTogether]) and no more loud colours than an outfit can carry
 * ([LOUD_COLOUR_ALLOWANCE]).
 *
 * With no shoes in the wardrobe at all, an outfit is what covers the body. Not
 * every reader adds their shoes, and to say of all their clothes that none of
 * them makes an outfit would be a claim about the shoes.
 */
private fun goodOutfits(
    worn: List<Garment>,
    getPairScore: PairScoreLookup,
    learned: LearnedPreferences,
): Map<String, Int> {
    // By position rather than by id from here down. This is every pair of
    // trousers with every top with every pair of shoes, a million of them in a
    // large wardrobe, and looking each up by a key made of two ids took two
    // seconds where this takes a fifth of one -- on a computer, not a phone.
    val slots = worn.map { garmentSlots(it).first() }
    fun of(slot: OutfitSlot) = worn.indices.filter { slots[it] == slot }

    val loud = worn.map { isLoudColor(it.primaryColor) }
    fun carries(garments: IntArray, one: Int) =
        garments.count { loud[it] } + (if (loud[one]) 1 else 0) <= LOUD_COLOUR_ALLOWANCE

    // Filled in as they are asked for and never asked twice: a top meets the
    // same shoes once per pair of trousers, and reading two colours is by far the
    // slow part of the answer.
    val answers = arrayOfNulls<Boolean>(worn.size * worn.size)
    fun go(a: Int, b: Int): Boolean {
        val at = if (a < b) a * worn.size + b else b * worn.size + a
        return answers[at] ?: goTogether(worn[a], worn[b], getPairScore, learned).also { answers[at] = it }
    }

    val bases = of(OutfitSlot.DRESSES).map { intArrayOf(it) } +
        of(OutfitSlot.TOPS).flatMap { top ->
            of(OutfitSlot.BOTTOMS).filter { go(top, it) }.map { intArrayOf(top, it) }
        }
    val shoes = of(OutfitSlot.SHOES)
    val layers = of(OutfitSlot.OUTERWEAR)

    val made = IntArray(worn.size)
    for (base in bases) {
        fun finishedBy(one: Int) = base.all { go(it, one) } && carries(base, one)

        if (shoes.isEmpty()) for (garment in base) made[garment]++
        for (pair in shoes) {
            if (!finishedBy(pair)) continue
            made[pair]++
            for (garment in base) made[garment]++
        }
        for (layer in layers) if (finishedBy(layer)) made[layer]++
    }

    return worn.indices.associate { worn[it].id to made[it] }
}

/**
 * The garments that make next to no outfits where others of their kind make
 * plenty.
 *
 * Nothing that is only for sport or for lounging. Nobody keeps running shoes for
 * what they go with, and the clothes they are worn with are the ones least likely
 * to have been added here. (Which leaves out anything for no occasion at all too:
 * a thermal is not judged on its outfits either.)
 */
private fun makingHardlyAny(
    worn: List<Garment>,
    getPairScore: PairScoreLookup,
    learned: LearnedPreferences,
): Map<String, OutfitsMade> {
    val made = goodOutfits(worn, getPairScore, learned)

    return worn
        .filter { garment -> !garment.occasions().all { it in KIT } }
        .groupBy { garmentSlots(it).first() }
        .filterKeys { it in JUDGED_BY_OUTFITS }
        .values
        .flatMap { kind ->
            // The middle one, not the average: one black T-shirt that goes with
            // everything would otherwise set what is usual for the rest.
            val usual = kind.map { made[it.id] ?: 0 }.sorted()[kind.size / 2]
            if (usual < PLENTY) return@flatMap emptyList()

            kind.map { it.id to OutfitsMade(count = made[it.id] ?: 0, usual = usual) }
                .filter { (_, made) -> made.count <= maxOf(HARDLY_ANY, usual / HARDLY_ANY_SHARE) }
        }
        .toMap()
}

/**
 * The garments that could go, the ones with most against them first.
 *
 * Only what is in use, and only what is part of an outfit. Socks and underwear
 * are left out altogether, and it is the duplicates that make that necessary:
 * six identical pairs of black socks is how anybody would want to own socks.
 *
 * A garment whose outfits are rated *well* is never here, whatever else could be
 * said about it. Both of the other claims are the app's opinion, and somebody who
 * keeps giving four stars to their second navy jumper has answered it.
 *
 * Of a set of duplicates one is always left out, as the one to keep: the best
 * rated, or the first given when nothing tells them apart. [garments] comes
 * newest first, so that is the newest, on the reasoning that of two of the same
 * thing the older has had the more wear.
 */
fun couldLetGo(
    garments: List<Garment>,
    getPairScore: PairScoreLookup,
    learned: LearnedPreferences = LearnedPreferences.NONE,
): List<LetGoCandidate> {
    val worn = garments.filter { it.isAvailable && garmentSlots(it).isNotEmpty() && !it.isUnseen() }

    val hardlyAny = makingHardlyAny(worn, getPairScore, learned)

    val keptInstead = duplicateGroups(worn).flatMap { group ->
        // maxBy takes the first of equals, which is what the promise above
        // about the newest rests on.
        val keep = group.garments.maxBy { learned.garment(it.id)?.trusted ?: 0.0 }
        group.garments.filter { it.id != keep.id }.map { it.id to keep }
    }.toMap()

    return worn
        .filterNot { learned.garment(it.id)?.isWorthKeeping() == true }
        .map { garment ->
            LetGoCandidate(
                garment = garment,
                ratedLowOver = learned.garment(garment.id)?.takeIf { it.isWhatWasDisliked() }?.count,
                hardlyAnyOutfits = hardlyAny[garment.id],
                sameAs = keptInstead[garment.id],
            )
        }
        .filter { it.against > 0 }
        .sortedWith(
            // More against it first, and then in order of whose opinion it is.
            // The reader's own ratings, worst first, before anything the app
            // worked out; of what it worked out, a garment there is nothing to
            // wear with before one there are two of, which plenty of people have
            // on purpose. Stable after that, so the list does not reshuffle
            // itself between one visit and the next.
            compareByDescending<LetGoCandidate> { it.against }
                .thenBy { if (it.ratedLowOver != null) learned.garment(it.garment.id)?.own ?: 0.0 else 0.0 }
                .thenBy { it.hardlyAnyOutfits?.count ?: Int.MAX_VALUE },
        )
}
