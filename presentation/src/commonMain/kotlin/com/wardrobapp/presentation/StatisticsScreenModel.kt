package com.wardrobapp.presentation

import com.wardrobapp.data.DuplicateGarmentGroup
import com.wardrobapp.data.GapWithPhotos
import com.wardrobapp.data.GarmentToLetGo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/**
 * Every count the statistics page draws, as read.
 *
 * Kept by the model, so re-sorting brands does not re-read them. Keys rather
 * than the queries' labels -- see Distribution -- since these hold colours and
 * brands as often as categories.
 */
@Serializable
data class StatisticsCounts(
    val inUse: Long,
    val retired: Long,
    val categories: List<Distribution>,
    val colors: List<Distribution>,
    val brands: List<Distribution>,
    val subcategories: Map<String, List<Distribution>>,
    val lifespans: List<LifespanEntry>,
)

/** Where the statistics page's numbers come from. */
interface StatisticsSource {
    suspend fun counts(): StatisticsCounts

    /**
     * The duplicate sweep: every garment compared with every other in its
     * category. By far the most expensive thing the page can ask for, which is
     * why the model only asks when its section is opened.
     */
    suspend fun duplicates(): List<DuplicateGarmentGroup>

    /**
     * What the wardrobe is missing for this time of year.
     *
     * "This time of year" is the source's to decide, because a clock belongs to
     * the side that stores the wardrobe; the analysis only ever sees the season,
     * which is what lets the same wardrobe be told the same thing twice.
     */
    suspend fun gaps(): List<GapWithPhotos>

    /** What could go, most against it first. See LettingGo in :domain for what counts. */
    suspend fun letGo(): List<GarmentToLetGo>

    /** Archive a garment, or put it back: the garment screen's own write, asked for from a list. */
    suspend fun setInUse(id: String, inUse: Boolean)
}

/** The statistics page: what StatisticsViewModel did, in common code. See ScreenModels.kt. */
class StatisticsScreenModel(
    private val scope: CoroutineScope,
    private val source: StatisticsSource,
    /** The app's undo line, for archiving from the list of what could go. */
    private val undo: UndoHost? = null,
) {
    private var counts: StatisticsCounts? = null

    /** The last answer to what could go, whole; the screen's is this without [leaving]. */
    private var couldGo: List<GarmentToLetGo>? = null

    /** Garments being archived, whose write has not come back yet. */
    private var leaving: Set<String> = emptySet()

    /** Waiting for somebody to finish archiving things before working it all out again; see [lookAgain]. */
    private var settling: Job? = null

    private val _state = MutableStateFlow(StatisticsScreenState())
    val state: StateFlow<StatisticsScreenState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        settling?.cancel()
        _state.update { it.copy(loading = true, error = null, archiveFailed = false) }

        scope.launch {
            attempt { source.counts() }
                .onSuccess { read ->
                    counts = read
                    couldGo = null
                    _state.update {
                        it.copy(
                            loading = false,
                            view = read.viewSortedBy(it.brandSort),
                            // Dropped rather than recomputed. This runs on every
                            // return to the tab, and the sweep is by far the most
                            // expensive thing the screen can ask for. Doing that to
                            // fill in a section nobody has opened made the whole
                            // page wait for an answer most visits never look at.
                            duplicates = null,
                            // Dropped alongside the duplicates, and for the same
                            // reason: the wardrobe has just been re-read, so an
                            // answer computed from the previous read is stale.
                            gaps = null,
                            letGo = null,
                            error = null,
                        )
                    }

                    // The sections above were just emptied, and nothing else would
                    // ever ask for them again: they fill in when a section is
                    // opened, and these are already open. This runs on every return
                    // to the tab, so without it, opening a section, tapping through
                    // to a garment and coming back left it spinning forever.
                    askForWhatIsOnScreen()
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.readableMessage()) } }
        }
    }

    /**
     * Whether the page is drawing every section at once, as it does on a desktop.
     *
     * Not [StatisticsScreenState.openSections] with everything in it: that is
     * what the reader opened, and it has to survive a visit to a wide window
     * and back. This is only about what is on screen to be answered.
     */
    private var everySectionShown = false

    private val shown: Collection<StatisticsSection>
        get() = if (everySectionShown) StatisticsSection.entries else _state.value.openSections

    /**
     * The page has started, or stopped, drawing every section at once.
     *
     * It has to say so, because the slow sections are asked for by being opened,
     * and on a desktop nobody opens anything. Until this existed nobody asked
     * either: the counts were read, the two sections under them drew a spinner,
     * and it turned for as long as the page was up.
     */
    fun onEverySectionShown(shown: Boolean) {
        everySectionShown = shown
        // Not before the counts are in: the read in flight empties the answers
        // when it lands and then asks for them itself, so asking now would be
        // asking twice for the most expensive thing on the page.
        if (shown && !_state.value.loading) askForWhatIsOnScreen()
    }

    /** Go and find what the sections on screen have to say, where that is not known yet. */
    private fun askForWhatIsOnScreen() {
        if (StatisticsSection.DUPLICATES in shown && _state.value.duplicates == null) sweepForDuplicates()
        if (StatisticsSection.GAPS in shown && _state.value.gaps == null) lookForGaps()
        if (StatisticsSection.LET_GO in shown && _state.value.letGo == null) lookForWhatCouldGo()
    }

    /** Open or close one section of the page. */
    fun onSectionTapped(section: StatisticsSection) {
        val opening = section !in _state.value.openSections

        _state.update {
            it.copy(openSections = if (opening) it.openSections + section else it.openSections - section)
        }

        // The sections that have to go and find their answer. Asked for here
        // rather than in `refresh` so that the cost falls on opening them, and only
        // the first time between one read of the wardrobe and the next.
        if (opening) askForWhatIsOnScreen()
    }

    /**
     * The sweep in flight, so shutting and reopening the section does not start a
     * second one. Null or finished while nothing is running, which is also how
     * [sweepForDuplicates] knows a previous one finished or failed.
     */
    private var sweep: Job? = null

    private fun sweepForDuplicates() {
        if (sweep?.isActive == true) return

        sweep = scope.launch {
            // A failure leaves the section empty rather than setting `error`: the
            // counts are on screen and correct, and turning a page that mostly
            // worked into an error page would be a worse answer than one section
            // that did not fill in. Null means opening it again tries again.
            //
            // An answer already on screen stays there too, where this was a second
            // look at it; see [lookAgain].
            val groups = attempt { source.duplicates() }.getOrNull()
            _state.update { it.copy(duplicates = groups ?: it.duplicates) }
        }
    }

    /**
     * The gap analysis in flight. Its own job rather than shared with [sweep]: the
     * two sections are independent, and one cancelling the other would leave
     * whichever lost the race showing a spinner forever.
     */
    private var search: Job? = null

    private fun lookForGaps() {
        if (search?.isActive == true) return

        search = scope.launch {
            // Not `error`, exactly as the duplicate sweep does not.
            val found = attempt { source.gaps() }.getOrNull()
            _state.update { it.copy(gaps = found ?: it.gaps) }
        }
    }

    /** What could go, being worked out. Its own job, as [search] is and for the same reason. */
    private var sorting: Job? = null

    private fun lookForWhatCouldGo() {
        if (sorting?.isActive == true) return

        sorting = scope.launch {
            attempt { source.letGo() }.onSuccess {
                couldGo = it
                showWhatCouldGo()
            }
        }
    }

    // ---- archiving from the list of what could go ---------------------------

    /** Running for as long as the rows have only just moved up; see [onArchived]. */
    private var closingUp: Job? = null

    private fun showWhatCouldGo() {
        _state.update { it.copy(letGo = couldGo?.filterNot { row -> row.garment.id in leaving }) }
    }

    /**
     * Archive a garment from the list.
     *
     * No confirmation, where the garment's own screen asks: there, archiving is
     * one of three buttons under a photo, and here it is what the list is for.
     * Somebody working down it would be answering the same question at every row.
     * What it gets instead is an undo, which costs nothing to whoever meant it.
     *
     * The row goes at once rather than when the write lands, and comes back where
     * it was if the write does not.
     *
     * Which puts the next row's button where this one's was, under a finger that
     * may not have finished. A double tap archived two garments, the second of
     * them one nobody had looked at, and the undo only ever holds the last thing
     * done, so it offered back the wrong half. A tap that lands before the row
     * under it can have been read is therefore not taken as meant for it.
     */
    fun onArchived(garmentId: String) {
        if (closingUp?.isActive == true) return
        closingUp = scope.launch { delay(DOUBLE_TAP_MILLIS) }

        leaving = leaving + garmentId
        _state.update { it.copy(archiveFailed = false) }
        showWhatCouldGo()

        scope.launch {
            attempt { source.setInUse(garmentId, inUse = false) }
                .onSuccess {
                    couldGo = couldGo?.filterNot { it.garment.id == garmentId }
                    leaving = leaving - garmentId
                    undo?.offer(
                        Undoable.GARMENT_ARCHIVED,
                        undo = {
                            source.setInUse(garmentId, inUse = true)
                            true
                        },
                    )
                    lookAgain()
                }
                .onFailure {
                    leaving = leaving - garmentId
                    _state.update { it.copy(archiveFailed = true) }
                    showWhatCouldGo()
                }
        }
    }

    /**
     * Read the page again after a garment left it, with the answers kept on
     * screen meanwhile.
     *
     * They are all out of date. The tiles count it; the garment it was a
     * duplicate of may have nothing else against it; the outfits it made up are
     * gone from everything they were with; and if it was the only one of its
     * kind, it is now something the wardrobe is missing. But [refresh] empties
     * what it re-reads, and a list that turned into a spinner after every tap
     * could not be worked down.
     *
     * Nor is it worked down one at a time. The counts are cheap and are read at
     * once; the rest waits for a pause, since the gaps alone are the slowest
     * thing the app computes and five garments archived in a row would have five
     * of them running side by side.
     */
    private fun lookAgain() {
        // Whatever is running began before the garment went, so its answer still
        // has it in.
        sweep?.cancel()
        search?.cancel()
        sorting?.cancel()

        scope.launch {
            attempt { source.counts() }.onSuccess { read ->
                counts = read
                _state.update { it.copy(view = read.viewSortedBy(it.brandSort)) }
            }
        }

        settling?.cancel()
        settling = scope.launch {
            delay(SETTLE_MILLIS)
            // Forgotten where nobody is looking, so opening it asks afresh.
            if (StatisticsSection.DUPLICATES in shown) {
                sweepForDuplicates()
            } else {
                _state.update { it.copy(duplicates = null) }
            }
            if (StatisticsSection.GAPS in shown) lookForGaps() else _state.update { it.copy(gaps = null) }
            if (StatisticsSection.LET_GO in shown) {
                lookForWhatCouldGo()
            } else {
                couldGo = null
                showWhatCouldGo()
            }
        }
    }

    /** Open or close one category's subcategory breakdown. */
    fun onCategoryTapped(category: String) {
        _state.update {
            it.copy(expanded = if (category in it.expanded) it.expanded - category else it.expanded + category)
        }
    }

    /**
     * By count or by name.
     *
     * Re-derived from the counts already read rather than re-read: the order is
     * the module's business and the numbers have not changed.
     */
    fun onBrandSortChanged(sort: BrandSort) {
        _state.update { it.copy(brandSort = sort, view = counts?.viewSortedBy(sort) ?: it.view) }
    }

    private fun StatisticsCounts.viewSortedBy(sort: BrandSort): StatisticsView = statisticsView(
        inUse = inUse,
        categories = categories,
        colors = colors,
        brands = brands,
        subcategories = subcategories,
        brandSort = sort,
        retired = retired,
        lifespans = lifespans,
    )

    companion object {
        /** Longer than it takes to find the next row to tap, shorter than anybody waits to be told. */
        const val SETTLE_MILLIS = 800L

        /**
         * The slowest second tap that is still part of the first. What a desktop
         * allows a double click, which is longer than a phone allows a double tap,
         * and still shorter than reading a row and deciding about it.
         */
        const val DOUBLE_TAP_MILLIS = 500L
    }
}
