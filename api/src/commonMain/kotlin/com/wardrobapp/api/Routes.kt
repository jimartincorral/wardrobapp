package com.wardrobapp.api

import io.ktor.http.encodeURLPathPart

/**
 * Every address the server answers, written once for both sides.
 *
 * The constants are the templates :server registers, with `{id}` and `{name}`
 * where a value goes; the functions fill them in for the client, encoding the
 * value. A route renamed here is renamed on both sides, and one that exists on
 * only one side does not compile.
 *
 * Relative, with no leading slash, on purpose. Home Assistant serves an app
 * through ingress, under a path it chooses per installation
 * (`/api/hassio_ingress/<token>/`), so the browser resolves these against the
 * page it was loaded from rather than against the root of the host. The server
 * itself sees them from its own root, ingress having stripped the prefix, and
 * puts a slash in front when it registers them.
 *
 * Grouped by what they are about rather than by screen: several screens read a
 * garment, and they all read it from the same place.
 */
object Routes {
    const val HOME_COUNTS = "api/home/counts"

    /** GET: the garments in use. POST [SavedGarment]: a new one from the form. */
    const val GARMENTS = "api/garments"

    /** GET, PUT [SavedGarment], DELETE. */
    const val GARMENT = "api/garments/{id}"

    /** PUT [Flag]: in use, or retired. */
    const val GARMENT_IN_USE = "api/garments/{id}/in-use"

    /** POST: put a garment deleted a moment ago back; answers a Flag saying whether it could. */
    const val GARMENT_UNDELETE = "api/garments/{id}/undelete"

    /** POST: the chance to undo a garment's delete has passed; its photos go. */
    const val GARMENT_DISCARD = "api/garments/{id}/discard"

    /** PUT [SavedPhotos]. */
    const val GARMENT_PHOTOS = "api/garments/{id}/photos"

    /** POST a WardrobeQuery: the wardrobe list, filtered and ordered. */
    const val GARMENT_SEARCH = "api/garments/search"

    /** POST a DuplicateCandidate: the garments it looks like. */
    const val GARMENT_DUPLICATES = "api/garments/duplicates"

    const val BRANDS = "api/brands"

    /** GET, with `archived=true` to include archived ones. POST an OutfitDraft. */
    const val OUTFITS = "api/outfits"

    /** GET, PUT an OutfitDraft, DELETE. */
    const val OUTFIT = "api/outfits/{id}"

    /** GET: the outfit with its garments and its rating. */
    const val OUTFIT_DETAIL = "api/outfits/{id}/detail"

    /** POST: put an outfit deleted a moment ago back; answers a Flag saying whether it could. */
    const val OUTFIT_UNDELETE = "api/outfits/{id}/undelete"

    /** PUT [Rating]. */
    const val OUTFIT_RATING = "api/outfits/{id}/rating"

    /** PUT [Flag]. */
    const val OUTFIT_PINNED = "api/outfits/{id}/pinned"

    /** POST, no body. Only ever this way round: archiving is done by rating. */
    const val OUTFIT_UNARCHIVE = "api/outfits/{id}/unarchive"

    /** POST a SuggestionRequest. */
    const val SUGGESTIONS = "api/suggestions"

    /** POST a SwapRequest: the suggestion with one garment changed, or 404 when there is nothing else to wear there. */
    const val SUGGESTION_SWAP = "api/suggestions/swap"

    /** POST a Suggestion: keep it as an outfit. */
    const val SUGGESTION_KEPT = "api/suggestions/kept"

    /** POST [SuggestionRating]. */
    const val SUGGESTION_RATING = "api/suggestions/rating"

    const val STATISTICS = "api/statistics"
    const val STATISTICS_DUPLICATES = "api/statistics/duplicates"
    const val STATISTICS_GAPS = "api/statistics/gaps"
    const val STATISTICS_LET_GO = "api/statistics/let-go"

    const val STORAGE = "api/storage"

    /**
     * GET: the [Profiles] there are, and which is the asking person's own.
     * POST a [NewProfile]: make one; answers its [Profile].
     *
     * These are answered at the page's root. Everything else is answered under
     * a profile's own path, [profileBase], which the browser makes its base
     * once it knows which profile it is showing -- so every route below, the
     * photos included, reaches that profile's wardrobe without naming it.
     */
    const val PROFILES = "api/profiles"

    /** PUT a [ProfileName]: rename the profile. DELETE: delete it, and its wardrobe with it. */
    const val PROFILE = "api/profiles/{id}"

    /** POST: make the profile the one the asking Home Assistant user opens by default. */
    const val PROFILE_YOURS = "api/profiles/{id}/yours"

    fun profile(id: String) = PROFILE.replace("{id}", id.encodeURLPathPart())
    fun profileYours(id: String) = PROFILE_YOURS.replace("{id}", id.encodeURLPathPart())

    /** Where a profile's wardrobe is answered, relative to the page: every other route, under this. */
    fun profileBase(id: String) = "p/${id.encodeURLPathPart()}/"

    /** GET: the server's [ServerVersion]. */
    const val VERSION = "api/version"

    /** GET: what this server can do that another might not; [ServerFeatures]. */
    const val FEATURES = "api/features"

    /**
     * GET: what each version of the Home Assistant app changed for the
     * browser, as scripts/release-notes.py's `--web-history` wrote it into the
     * image; read with :data's parseWebReleases. An empty list from a server
     * that was not built with any.
     */
    const val WHATS_NEW = "api/whats-new"

    /** GET: the [SyncPairing] a phone needs, for Settings to show. */
    const val SYNC_PAIRING = "api/sync/pairing"

    /** POST: a new pairing code, unpairing every phone; answers the new [SyncPairing]. */
    const val SYNC_PAIRING_RESET = "api/sync/pairing/reset"

    /** GET: the [AgentAccess] an AI agent needs, for Settings to show; 404 when the agents' port is off. */
    const val AGENT_ACCESS = "api/agents"

    /** POST: a new agent token, disconnecting every agent that had the old one; answers the new [AgentAccess]. */
    const val AGENT_ACCESS_RESET = "api/agents/reset"

    /** POST [ImportRequest]. */
    const val IMPORT = "api/import"

    /** POST the photo's bytes, typed by Content-Type; answers [StoredPhoto]. */
    const val PHOTOS = "api/photos"

    /**
     * GET: the looks the reader likes, as [com.wardrobapp.data.InspirationRecord]s.
     * POST [StoredPhoto]: a photo already uploaded, kept as a look; answers the
     * record. Only where [ServerFeatures] says the server learns style.
     */
    const val INSPIRATIONS = "api/inspirations"

    /** DELETE. */
    const val INSPIRATION = "api/inspirations/{id}"

    /** DELETE. */
    const val PHOTO = "api/photos/{name}"

    /**
     * POST, no body: cut the stored photo out of its background; answers the
     * cut-out's [StoredPhoto]. The original stays. Only where [ServerFeatures]
     * says the server can; elsewhere, 501.
     */
    const val PHOTO_CUT_OUT = "api/photos/{name}/cut-out"

    /**
     * POST, no body: what the style model reads off the stored photo -- its
     * type and attributes -- as a [PhotoReading]. Only where [ServerFeatures]
     * says the server learns style; elsewhere, 501.
     */
    const val PHOTO_READING = "api/photos/{name}/reading"

    /**
     * GET: the photo itself. Outside `api/` because it is what an image's `src`
     * points at, and the references the garment rows hold become this once the
     * server reads them -- see the server's image directory.
     */
    const val PHOTO_FILE = "photos/{name}"

    /** The prefix every garment row's photo reference has, as the server reads them. */
    const val PHOTO_FILES = "photos/"

    fun inspiration(id: String) = INSPIRATION.with("id", id)
    fun garment(id: String) = GARMENT.with("id", id)
    fun garmentInUse(id: String) = GARMENT_IN_USE.with("id", id)
    fun garmentUndelete(id: String) = GARMENT_UNDELETE.with("id", id)
    fun garmentDiscard(id: String) = GARMENT_DISCARD.with("id", id)
    fun outfitUndelete(id: String) = OUTFIT_UNDELETE.with("id", id)
    fun garmentPhotos(id: String) = GARMENT_PHOTOS.with("id", id)
    fun outfit(id: String) = OUTFIT.with("id", id)
    fun outfitDetail(id: String) = OUTFIT_DETAIL.with("id", id)
    fun outfitRating(id: String) = OUTFIT_RATING.with("id", id)
    fun outfitPinned(id: String) = OUTFIT_PINNED.with("id", id)
    fun outfitUnarchive(id: String) = OUTFIT_UNARCHIVE.with("id", id)
    fun photo(name: String) = PHOTO.with("name", name)
    fun photoCutOut(name: String) = PHOTO_CUT_OUT.with("name", name)
    fun photoReading(name: String) = PHOTO_READING.with("name", name)

    private fun String.with(parameter: String, value: String) =
        replace("{$parameter}", value.encodeURLPathPart())
}
