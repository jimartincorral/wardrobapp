package com.wardrobapp.data

import com.wardrobapp.domain.Garment
import com.wardrobapp.domain.GenerateSuggestionsOptions
import com.wardrobapp.domain.OutfitReason
import com.wardrobapp.domain.PhantomGarment
import com.wardrobapp.domain.Season
import com.wardrobapp.domain.RatedExample
import com.wardrobapp.domain.RatedOutfit
import com.wardrobapp.domain.StyleLookup
import com.wardrobapp.domain.SuggestionContext
import com.wardrobapp.domain.SuggestionPreferences
import com.wardrobapp.domain.TasteModel
import com.wardrobapp.domain.fitTasteModel
import com.wardrobapp.domain.outfitFeatures
import com.wardrobapp.domain.swapGarment
import com.wardrobapp.domain.tasteVector
import com.wardrobapp.domain.buildSuggestions
import kotlinx.serialization.Serializable

/**
 * Loading what the suggestion engine needs, then running it.
 *
 * The algorithm is in :domain and knows nothing about a database or a clock.
 * This is the only part that does -- and it is deliberately the whole of that
 * part, so the engine stays reproducible from its arguments alone.
 */

/**
 * A suggested outfit as a screen needs it.
 *
 * The engine works on the domain's narrow [com.wardrobapp.domain.Garment],
 * which has no idea where a photo lives -- correctly, since none of the scoring
 * depends on that. A screen needs the photos, so the ids come back out of the
 * result and are matched to the records they were built from.
 */
@Serializable
data class SuggestedOutfit(
    val name: String,
    val score: Double,
    val garments: List<GarmentRecord>,
    /**
     * Why the engine picked it, most telling first.
     *
     * Carried as the domain's own enum rather than as text: the words belong on
     * the screen, where the reader's language is known.
     */
    val reasons: List<OutfitReason> = emptyList(),
)

class Suggestions(
    private val garments: GarmentQueries,
    private val outfits: OutfitQueries,
    /** What the style model has said, where it has; see StyleQueries. Null for an engine without it. */
    private val style: StyleQueries? = null,
) {

    /**
     * Suggest outfits from the available wardrobe.
     *
     * [currentSeason] and [random] are arguments rather than read here, so a run
     * can be reproduced exactly -- which is what the engine's own tests
     * depend on, and what makes a surprising suggestion investigable.
     */
    fun suggest(
        currentSeason: Season,
        random: () -> Double,
        options: GenerateSuggestionsOptions = GenerateSuggestionsOptions(),
        /**
         * A garment every suggestion must be built around, by id.
         *
         * Resolved here rather than passed in as a domain garment, because this
         * is the only layer that can turn an id into one -- and because the seed
         * has to come from the same available set as everything else, so
         * "build an outfit around this" cannot smuggle a retired garment into a
         * suggestion by the back door.
         */
        seedGarmentId: String? = null,
    ): List<SuggestedOutfit> {
        // Explicitly available-only rather than relying on the default's
        // meaning: which garments a suggestion may draw from is this class's
        // decision, and a retired garment must never appear in one.
        val available = garments.allGarments(GarmentQueries.Filters(availableOnly = true))

        // No early return for an empty wardrobe: buildSuggestions already
        // answers with nothing, and a guard here would be a branch no test could
        // tell apart from the engine doing its job.
        val byId = available.associateBy { it.id }

        // Nothing rather than an unseeded batch when the seed cannot be found:
        // somebody asked for outfits around one particular garment, and answering
        // with outfits around anything else is a different question. A retired or
        // deleted garment lands here, which is why it is not an error.
        val seed = seedGarmentId?.let { id -> available.firstOrNull { it.id == id } ?: return emptyList() }

        val scored = buildSuggestions(
            context(available.map { it.toDomain() }, currentSeason, random),
            if (seed == null) options else options.copy(seedGarments = listOf(seed.toDomain())),
        )

        return scored.map { outfit ->
            SuggestedOutfit(
                name = outfit.name,
                score = outfit.score,
                reasons = outfit.reasons,
                // Every id came from `available`, so nothing should be missing;
                // dropping a stray rather than throwing means a suggestion is
                // shown short rather than not at all.
                garments = outfit.garments.mapNotNull { byId[it.id] },
            )
        }
    }

    /**
     * Outfits built around a garment the reader does not own yet -- one they
     * are thinking of buying -- from what they do own; [wanted] itself is left
     * out of each, which is what the screen draws its own photo in place of.
     *
     * The gap analysis's trick (see outfitsAbove in :domain): the phantom goes
     * into the pool as well as the seed, since the engine reads which outfit
     * shapes it can fill from the pool, and the seed is what makes it appear
     * in every one. Unlike a gap, nothing is measured against a bar: the
     * question is not whether it beats the wardrobe but what it would be worn
     * with, and an empty answer is an answer -- nothing owned goes with it.
     */
    fun suggestAround(
        wanted: PhantomGarment,
        currentSeason: Season,
        random: () -> Double,
        count: Int,
    ): List<SuggestedOutfit> {
        val available = garments.allGarments(GarmentQueries.Filters(availableOnly = true))
        val byId = available.associateBy { it.id }
        val phantom = wanted.asGarment()
        return buildSuggestions(
            context(available.map { it.toDomain() } + phantom, currentSeason, random),
            GenerateSuggestionsOptions(count = count, seedGarments = listOf(phantom)),
        ).map { outfit ->
            SuggestedOutfit(
                name = outfit.name,
                score = outfit.score,
                reasons = outfit.reasons,
                garments = outfit.garments.mapNotNull { byId[it.id] },
            )
        }
    }

    /**
     * One garment of a suggested outfit changed for the next best thing in the
     * wardrobe; null when there is nothing else to wear there. See swapGarment
     * in :domain for what "next best" is and what [tried] is for.
     *
     * The outfit is looked up among everything, retired garments included, and
     * what could replace one only among what is in use. A suggestion can sit on
     * screen while one of its garments is archived, and that garment is still
     * what the rest of the outfit was chosen to go with; what may be offered
     * instead is the question the available set answers, as in [suggest]. One
     * deleted since is simply not in the outfit any more, and swapping *it* has
     * no answer, since nothing says what it was.
     */
    fun swap(
        garmentIds: List<String>,
        replacedId: String,
        currentSeason: Season,
        preferences: SuggestionPreferences?,
        tried: Set<String>,
    ): SuggestedOutfit? {
        val everything = garments.allGarments(GarmentQueries.Filters(availableOnly = false))
        val byId = everything.associateBy { it.id }
        val swapped = swapGarment(
            // A swap rolls no dice; see swapGarment.
            context(everything.filter { it.isAvailable }.map { it.toDomain() }, currentSeason, random = { 0.0 }),
            outfit = garmentIds.mapNotNull { byId[it]?.toDomain() },
            replacedId = replacedId,
            preferences = preferences,
            tried = tried,
        ) ?: return null
        return SuggestedOutfit(
            name = swapped.name,
            score = swapped.score,
            reasons = swapped.reasons,
            garments = swapped.garments.mapNotNull { byId[it.id] },
        )
    }

    /** What the engine is told about the reader, over [pool]. */
    private fun context(pool: List<Garment>, currentSeason: Season, random: () -> Double): SuggestionContext {
        val history = outfits.ratedHistory()
        val embeddings = style?.embeddings().orEmpty()
        return SuggestionContext(
            garments = pool,
            getPairScore = outfits.pairScores(),
            learned = outfits.learnedPreferences(history),
            currentSeason = currentSeason,
            random = random,
            taste = tasteModel(history),
            style = if (embeddings.isEmpty()) null else StyleLookup { embeddings[it] },
            styleTaste = styleTaste(history, embeddings),
        )
    }

    /**
     * The reader's taste, fitted from every rated outfit; null while there
     * are too few to mean anything.
     *
     * Rated outfits are judged on every garment in them, retired ones
     * included: a rating given to an outfit is a rating of that outfit, and
     * a garment retired since does not change what the reader thought. Only
     * a garment that is gone altogether is left out, and an outfit with
     * fewer than two garments left says nothing about combinations.
     */
    private fun tasteModel(history: List<RatedOutfit>): TasteModel? {
        val byId = garments.allGarments(GarmentQueries.Filters(availableOnly = false))
            .associate { it.id to it.toDomain() }
        val examples = history.mapNotNull { rated ->
            val present = rated.garmentIds.mapNotNull { byId[it] }
            if (present.size < 2) null else RatedExample(outfitFeatures(present), rated.rating)
        }
        return fitTasteModel(examples)
    }

    /**
     * The reader's taste in the style model's space, from the looks they
     * saved and the outfits they rated; null without a model's word on any of
     * it. See StyleTaste in :domain for the arithmetic.
     */
    private fun styleTaste(history: List<RatedOutfit>, embeddings: Map<String, FloatArray>): FloatArray? {
        if (style == null || embeddings.isEmpty()) return null
        val rated = history.mapNotNull { rated ->
            val vectors = rated.garmentIds.mapNotNull { embeddings[it] }
            if (vectors.isEmpty()) null else vectors to rated.rating
        }
        return tasteVector(style.inspirationVectors(), rated)
    }
}
