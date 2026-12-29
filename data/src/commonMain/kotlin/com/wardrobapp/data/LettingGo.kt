package com.wardrobapp.data

import com.wardrobapp.domain.OutfitsMade
import com.wardrobapp.domain.couldLetGo
import kotlinx.serialization.Serializable

/**
 * Loading what the "what could go" list needs, then working it out.
 *
 * The same shape as [Gaps], whose other half this is: the rules are in :domain
 * and know nothing about a database, so this is the whole of the part that does.
 * Simpler than its sibling in both directions -- nothing here needs to know what
 * time of year it is, and nothing here rolls dice.
 */

/** A garment that could go, with the photos a list needs to show. */
@Serializable
data class GarmentToLetGo(
    val garment: GarmentRecord,
    /** See [com.wardrobapp.domain.LetGoCandidate], whose three claims these are. */
    val ratedLowOver: Int? = null,
    val hardlyAnyOutfits: OutfitsMade? = null,
    val sameAs: GarmentRecord? = null,
)

class LettingGo(
    private val garments: GarmentQueries,
    private val outfits: OutfitQueries,
) {

    /**
     * What could go, the garments with most against them first.
     *
     * In use only. The ones already archived have gone, and one of them being the
     * same as a garment still worn is not a reason to be rid of that one too.
     */
    fun candidates(): List<GarmentToLetGo> {
        val inUse = garments.allGarments(GarmentQueries.Filters(availableOnly = true))
        val byId = inUse.associateBy { it.id }

        return couldLetGo(
            garments = inUse.map { it.toDomain() },
            getPairScore = outfits.pairScores(),
            learned = outfits.learnedPreferences(),
        ).mapNotNull { candidate ->
            // Every id came from `inUse`, so a miss would be a bug rather than a
            // state; [Duplicates] skips one for the same reason.
            byId[candidate.garment.id]?.let { garment ->
                GarmentToLetGo(
                    garment = garment,
                    ratedLowOver = candidate.ratedLowOver,
                    hardlyAnyOutfits = candidate.hardlyAnyOutfits,
                    sameAs = candidate.sameAs?.let { byId[it.id] },
                )
            }
        }
    }
}
