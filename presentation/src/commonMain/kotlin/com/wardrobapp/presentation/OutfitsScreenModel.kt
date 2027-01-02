package com.wardrobapp.presentation

import com.wardrobapp.data.GarmentRecord
import com.wardrobapp.data.OutfitRecord
import com.wardrobapp.domain.Occasion
import com.wardrobapp.domain.Season
import com.wardrobapp.domain.Weather
import com.wardrobapp.presentation.OutfitsScreenState.Suggestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** What the outfits screen asks the engine for. */
@Serializable
data class SuggestionRequest(
    val filters: OutfitFilters,
    /**
     * What is on screen right now, as each outfit's garment ids, so a second tap
     * does not hand back the same three outfits. Read from the state rather than
     * kept in a field of its own: the batch on screen *is* the memory.
     */
    val alreadySeen: List<List<String>>,
    /** A garment every suggestion must be built around, or null for the whole wardrobe. */
    val seedGarmentId: String?,
    val count: Int,
    /**
     * Breadth over the best, for a training session; see
     * GenerateSuggestionsOptions.explore. False for the outfits tab, and for a
     * browser older than the field, which the default also covers.
     */
    val explore: Boolean = false,
)

/** One garment of a suggestion to be changed for the next best thing; see swapGarment in :domain. */
@Serializable
data class SwapRequest(
    /** What is asked of outfits on the screen as it stands, since the garment that replaces one answers to the same. */
    val filters: OutfitFilters,
    /** The outfit as it is now. */
    val garmentIds: List<String>,
    /** The one to change. */
    val replacedId: String,
    /** What has already been worn on this card in this sitting, so a second tap moves on. */
    val tried: List<String>,
)

/** The saved outfits, and how many are archived whether or not they are shown. */
@Serializable
data class SavedOutfits(val outfits: List<OutfitRecord>, val archivedCount: Long)

/** Where the outfits screen's suggestions and saved outfits come from, and where its changes go. */
interface OutfitsSource {
    suspend fun garment(id: String): GarmentRecord?

    /**
     * New suggestions, each with the id it will be saved under if it is kept.
     *
     * The source rolls the dice and reads the clock -- the season the wardrobe is
     * judged against when none is picked -- because both belong to the side that
     * holds the wardrobe; the engine only ever sees their answers.
     */
    suspend fun suggest(request: SuggestionRequest): List<Suggestion>

    /**
     * A suggestion with one garment changed; null when there is nothing else to
     * wear there. A new suggestion with an id of its own, because it is another
     * outfit: the first may be saved or rated already, and a row under its id
     * says what *it* was.
     */
    suspend fun swap(request: SwapRequest): Suggestion?

    suspend fun saved(includeArchived: Boolean): SavedOutfits

    /**
     * Save a suggestion to wear: stored if it is not yet, and un-archived if
     * rating it already stored it archived. Idempotent either way.
     */
    suspend fun keep(suggestion: Suggestion)

    /**
     * Rate a suggestion, which stores it archived first -- a rating is a rating
     * *of* an outfit, so the outfit has to exist -- and out of the way until
     * somebody asks to keep it.
     */
    suspend fun rate(suggestion: Suggestion, rating: Int)

    /** Bring a rated outfit out of the archive. */
    suspend fun unarchive(outfitId: String)

    suspend fun setPinned(outfitId: String, pinned: Boolean)

    /**
     * Delete an outfit and its ratings, together. The garments are untouched: an
     * outfit is a grouping of them, not a thing that owns them.
     */
    suspend fun delete(outfitId: String)

    /** Put a deleted outfit back, rating and all; false when it is too late. See GarmentDetailSource.undoDelete. */
    suspend fun undoDelete(outfitId: String): Boolean = false
}

/** Suggestions and saved outfits: what OutfitsViewModel did, in common code. See ScreenModels.kt. */
class OutfitsScreenModel(
    private val scope: CoroutineScope,
    private val source: OutfitsSource,
    /** Where a delete is offered back; null where there is nothing to draw the offer. */
    private val undo: UndoHost? = null,
) {
    private val _state = MutableStateFlow(OutfitsScreenState())
    val state: StateFlow<OutfitsScreenState> = _state.asStateFlow()

    init {
        loadSaved()
    }

    fun onSeasonTapped(season: Season?) {
        _state.update { it.copy(filters = it.filters.withSeasonToggled(season)) }
    }

    fun onOccasionTapped(occasion: Occasion?) {
        _state.update { it.copy(filters = it.filters.withOccasionSelected(occasion)) }
    }

    /**
     * Dress for this weather, or for the time of year when it is null.
     *
     * Suggests again at once, unlike the season chips above it: those wait for
     * the button because somebody may be setting two of them, and Home, which
     * is where this is asked, has no button.
     */
    fun onWeatherChanged(weather: Weather?) {
        _state.update { it.copy(filters = it.filters.copy(weather = weather)) }
        generate()
    }

    /**
     * Build every suggestion around one garment.
     *
     * The engine has supported this from the start and nothing ever asked it to:
     * "what goes with this?" is the question somebody holding a garment actually
     * has, and it was reachable only from a test.
     */
    fun onSeedRequested(garmentId: String) {
        scope.launch {
            attempt { source.garment(garmentId) }
                .onSuccess { garment ->
                    _state.update { it.copy(seed = garment) }
                    generate()
                }
                .onFailure { e -> showError(e) }
        }
    }

    /** Back to suggesting from the whole wardrobe. */
    fun onSeedCleared() {
        _state.update { it.copy(seed = null) }
        generate()
    }

    /** The batch being asked for, so that asking again is instead of it rather than as well. */
    private var generating: Job? = null

    fun generate() {
        // Two taps on Home's weather are two questions, and the first answer to
        // arrive late would be dressed for weather no longer selected.
        generating?.cancel()

        val request = _state.value.let { state ->
            SuggestionRequest(
                filters = state.filters,
                alreadySeen = state.suggestions.map { s -> s.outfit.garments.map { it.id } },
                seedGarmentId = state.seed?.id,
                count = SUGGESTION_COUNT,
            )
        }
        clearError()
        _state.update { it.copy(generating = true, nothingToSwapOn = null) }

        generating = scope.launch {
            attempt { source.suggest(request) }
                .onSuccess { suggested ->
                    // A fresh batch is fresh cards, so nothing has been tried on them.
                    triedOn.clear()
                    _state.update { it.copy(generating = false, hasGenerated = true, suggestions = suggested) }
                }
                .onFailure { e ->
                    _state.update { it.copy(generating = false, hasGenerated = true) }
                    showError(e)
                }
        }
    }

    /**
     * Every garment each place on each card has held since the outfit was
     * suggested, by [Suggestion.cardId] and position. What lets a second tap on
     * the shoes offer a third pair rather than hand back the first. By position,
     * which a swap keeps, so coming round to the start of the shoes does not
     * also forget which shirts were tried.
     */
    private val triedOn = mutableMapOf<Pair<String, Int>, Set<String>>()

    /**
     * Change one garment of a suggestion for the next best thing.
     *
     * Not a rating, and nothing is learned from it. It is tempting: somebody has
     * pointed at the one piece that was wrong, which is more than a star rating
     * ever says. But the usual reason a pair of shoes will not do is that they are
     * wet, or upstairs, or were worn yesterday, and an engine that took it for a
     * dislike would stop suggesting somebody's favourites. The outfit they end up
     * with can be rated, and that says what a rating says.
     */
    fun onSwapRequested(suggestion: Suggestion, garmentId: String) {
        val card = suggestion.cardId
        val place = card to suggestion.outfit.garments.indexOfFirst { it.id == garmentId }
        val tried = triedOn[place].orEmpty() + garmentId
        val request = SwapRequest(
            filters = _state.value.filters,
            garmentIds = suggestion.outfit.garments.map { it.id },
            replacedId = garmentId,
            tried = tried.toList(),
        )
        clearError()
        _state.update { it.copy(nothingToSwapOn = null) }

        scope.launch {
            attempt { source.swap(request) }
                .onSuccess { swapped ->
                    if (swapped == null) {
                        _state.update { it.copy(nothingToSwapOn = card) }
                        return@onSuccess
                    }
                    // One tried before means the walk has come round to the start,
                    // so it starts again with nothing tried. Not even the one just
                    // taken off, or the second time round would skip it.
                    val arrived = swapped.outfit.garments.map { it.id } - request.garmentIds.toSet()
                    triedOn[place] = if (arrived.any { it in tried }) emptySet() else tried

                    _state.update { current ->
                        current.copy(
                            suggestions = current.suggestions.map {
                                // By id, not by card: two quick taps are two
                                // answers about the same outfit, and the second
                                // is about one that is no longer there.
                                if (it.id == suggestion.id) swapped.copy(swappedOnCard = card) else it
                            },
                        )
                    }
                }
                .onFailure { e -> showError(e) }
        }
    }

    fun onSaveRequested(suggestion: Suggestion) {
        scope.launch {
            // Marked saved only if it was: saying so after a failed write would
            // hide the outfit that is not there.
            if (write { source.keep(suggestion) }) markSaved(suggestion.id)
            loadSaved()
        }
    }

    /**
     * Record a rating, and ask whether the outfit is worth keeping.
     *
     * Rating used to save. That is the whole of what a rating could do, so the only
     * way to teach the engine anything was to put an outfit you had just called
     * two stars into the list of outfits you intend to wear -- which is a good
     * reason never to rate anything.
     *
     * So a rating archives instead: stored, learned from, and out of the way. The
     * prompt that follows offers to keep it. Written *before* the prompt rather
     * than in answer to it, deliberately: the rating is the part that must not be
     * lost, and a dialog dismissed by a stray tap or a rotation would lose it.
     */
    fun onRated(suggestion: Suggestion, rating: Int) {
        // Shown immediately: the stars are the user's own input and should not
        // wait on a write to appear.
        _state.update { current ->
            current.copy(
                suggestions = current.suggestions.map { if (it.id == suggestion.id) it.copy(rating = rating) else it },
            )
        }

        scope.launch {
            // Only asked once the rating is safely down, and only if it is: a
            // prompt offering to keep an outfit whose rating failed to write would
            // be offering to keep nothing.
            if (write { source.rate(suggestion, rating) }) {
                _state.update { it.copy(keeping = suggestion.copy(rating = rating)) }
            }
            loadSaved()
        }
    }

    /** Keep the rated outfit in the list of outfits to wear. */
    fun onKeepRequested() {
        val suggestion = _state.value.keeping ?: return
        _state.update { it.copy(keeping = null) }

        scope.launch {
            if (write { source.unarchive(suggestion.id) }) markSaved(suggestion.id)
            loadSaved()
        }
    }

    /**
     * Leave it archived.
     *
     * Nothing to write: rating already put it there. Dismissing the prompt any
     * other way means the same thing, which is why this is the safe default.
     */
    fun onKeepDismissed() = _state.update { it.copy(keeping = null) }

    /** Show or hide the outfits that were rated but not kept. */
    fun onArchivedToggled() {
        _state.update { it.copy(showingArchived = !it.showingArchived) }
        loadSaved()
    }

    fun onPinToggled(outfit: OutfitRecord) {
        scope.launch {
            write { source.setPinned(outfit.id, !outfit.isPinned) }
            loadSaved()
        }
    }

    fun refresh() = loadSaved()

    fun onDeleteRequested(outfit: OutfitRecord) {
        _state.update { it.copy(deleting = outfit) }
    }

    fun onDeleteDismissed() {
        _state.update { it.copy(deleting = null) }
    }

    /** Delete the outfit being asked about. */
    fun onDeleteConfirmed() {
        val outfit = _state.value.deleting ?: return
        _state.update { it.copy(deleting = null) }

        scope.launch {
            if (write { source.delete(outfit.id) }) {
                undo?.offer(Undoable.OUTFIT_DELETED, undo = { source.undoDelete(outfit.id) })
            }
            loadSaved()
        }
    }

    private fun markSaved(id: String) {
        _state.update { current ->
            current.copy(suggestions = current.suggestions.map { if (it.id == id) it.copy(saved = true) else it })
        }
    }

    /**
     * Whether the error on screen is a failure to read the saved outfits, which a
     * read that then succeeds has answered.
     *
     * Every write is followed by a re-read, and the re-read used to clear any
     * error at all on success -- so a write that failed set its error and the
     * read right behind it wiped it out, and a failed save, rating, pin or delete
     * was never seen. A write's error now stays until the next action starts.
     */
    private var errorFromLoad = false

    private fun loadSaved() {
        scope.launch {
            val showArchived = _state.value.showingArchived
            attempt { source.saved(includeArchived = showArchived) }
                .onSuccess { saved ->
                    val clear = errorFromLoad
                    errorFromLoad = false
                    _state.update {
                        it.copy(
                            saved = saved.outfits,
                            archivedCount = saved.archivedCount,
                            error = if (clear) null else it.error,
                        )
                    }
                }
                // Reported, not swallowed: the React Native screen logged this and
                // left the list at its previous value, so a failed read was
                // indistinguishable from having saved nothing.
                .onFailure { e -> showError(e, fromLoad = true) }
        }
    }

    private fun showError(e: Throwable, fromLoad: Boolean = false) {
        errorFromLoad = fromLoad
        _state.update { it.copy(error = e.readableMessage()) }
    }

    /** A new action: whatever went wrong before it has been superseded. */
    private fun clearError() {
        errorFromLoad = false
        _state.update { it.copy(error = null) }
    }

    /**
     * Run a write, surfacing a failure rather than logging it. Returns whether it
     * got through, so callers do not report a change that did not happen.
     */
    private suspend fun write(block: suspend () -> Unit): Boolean {
        clearError()
        return attempt { block() }.onFailure { e -> showError(e) }.isSuccess
    }

    private companion object {
        const val SUGGESTION_COUNT = 3
    }
}
