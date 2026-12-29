package com.wardrobapp.presentation

import com.wardrobapp.data.DuplicateGarmentGroup
import com.wardrobapp.data.GapWithPhotos
import com.wardrobapp.data.GarmentToLetGo
import com.wardrobapp.data.normalizeGarmentRow
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatisticsScreenModelTest {

    private class FakeSource : StatisticsSource {
        var countReads = 0
        var sweeps = 0
        var gapSearches = 0
        var failSweep = false
        var sweepGate: CompletableDeferred<Unit>? = null

        /** What could go is whatever is in use; the rules are LettingGoTest's. */
        val inUse = mutableListOf("a", "b", "c")
        var letGoReads = 0
        var failArchive = false
        var archiveGate: CompletableDeferred<Unit>? = null

        override suspend fun counts(): StatisticsCounts {
            countReads++
            return StatisticsCounts(
                inUse = 3,
                retired = 1,
                categories = listOf(Distribution("tops", 2), Distribution("bottoms", 1)),
                colors = emptyList(),
                brands = listOf(Distribution("Zara", 1), Distribution("Acne", 2)),
                subcategories = emptyMap(),
                lifespans = emptyList(),
            )
        }

        override suspend fun duplicates(): List<DuplicateGarmentGroup> {
            sweeps++
            sweepGate?.await()
            if (failSweep) throw IOException()
            return emptyList()
        }

        override suspend fun gaps(): List<GapWithPhotos> {
            gapSearches++
            return emptyList()
        }

        override suspend fun letGo(): List<GarmentToLetGo> {
            letGoReads++
            return inUse.sorted().map {
                GarmentToLetGo(normalizeGarmentRow(mapOf("id" to it, "category" to "tops"), ""), ratedLowOver = 3)
            }
        }

        override suspend fun setInUse(id: String, inUse: Boolean) {
            archiveGate?.await()
            if (failArchive) throw IOException()
            if (inUse) this.inUse += id else this.inUse -= id
        }
    }

    private val StatisticsScreenModel.couldGo get() = state.value.letGo?.map { it.garment.id }

    @Test
    fun `reads the counts but not the expensive sections`() = runTest {
        val source = FakeSource()
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()

        assertFalse(model.state.value.loading)
        assertEquals(1, source.countReads)
        assertEquals(0, source.sweeps, "the sweep waits until its section is opened")
        assertEquals(0, source.gapSearches)
    }

    @Test
    fun `opening a section looks for its answer, once`() = runTest {
        val source = FakeSource()
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()

        model.onSectionTapped(StatisticsSection.DUPLICATES)
        advanceUntilIdle()
        assertNotNull(model.state.value.duplicates)

        model.onSectionTapped(StatisticsSection.DUPLICATES)
        model.onSectionTapped(StatisticsSection.DUPLICATES)
        advanceUntilIdle()
        assertEquals(1, source.sweeps, "closing and reopening keeps the answer it has")
    }

    @Test
    fun `reopening while a sweep is running does not start a second`() = runTest {
        val source = FakeSource().apply { sweepGate = CompletableDeferred() }
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()

        model.onSectionTapped(StatisticsSection.DUPLICATES)
        advanceUntilIdle()
        model.onSectionTapped(StatisticsSection.DUPLICATES)
        model.onSectionTapped(StatisticsSection.DUPLICATES)
        advanceUntilIdle()
        source.sweepGate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, source.sweeps)
    }

    @Test
    fun `a refresh re-runs the open sections, since their answers went stale`() = runTest {
        val source = FakeSource()
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()
        model.onSectionTapped(StatisticsSection.DUPLICATES)
        model.onSectionTapped(StatisticsSection.GAPS)
        advanceUntilIdle()

        model.refresh()
        advanceUntilIdle()

        assertEquals(2, source.sweeps)
        assertEquals(2, source.gapSearches)
        assertNotNull(model.state.value.duplicates, "an open section must not be left spinning")
    }

    @Test
    fun `a page showing everything asks for all of it, with nothing opened`() = runTest {
        // The desktop's page. Every section is drawn open and none is a button,
        // so waiting for a tap left both of these spinning forever.
        val source = FakeSource()
        val model = StatisticsScreenModel(this, source)
        model.onEverySectionShown(true)
        advanceUntilIdle()

        assertNotNull(model.state.value.duplicates)
        assertNotNull(model.state.value.gaps)
        assertEquals(1, source.sweeps, "shown while the counts were being read, and asked for once")
        assertEquals(1, source.gapSearches)
        assertEquals(emptySet(), model.state.value.openSections, "nobody opened anything")

        model.refresh()
        advanceUntilIdle()
        assertNotNull(model.state.value.duplicates, "coming back to the page fills them in again")
        assertEquals(2, source.sweeps)
    }

    @Test
    fun `a window widened after the counts are in asks then, and one narrowed stops asking`() = runTest {
        val source = FakeSource()
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()
        assertEquals(0, source.sweeps)

        model.onEverySectionShown(true)
        advanceUntilIdle()
        assertEquals(1, source.sweeps)

        model.onEverySectionShown(false)
        model.refresh()
        advanceUntilIdle()
        assertEquals(1, source.sweeps, "a phone's width pays for what is opened, and nothing is")
    }

    @Test
    fun `a failed sweep empties its section without failing the page`() = runTest {
        val source = FakeSource().apply { failSweep = true }
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()

        model.onSectionTapped(StatisticsSection.DUPLICATES)
        advanceUntilIdle()

        assertNull(model.state.value.duplicates)
        assertNull(model.state.value.error)
    }

    @Test
    fun `archiving takes the row away at once and the rest stay put`() = runTest {
        val source = FakeSource().apply { archiveGate = CompletableDeferred() }
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()
        model.onSectionTapped(StatisticsSection.LET_GO)
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), model.couldGo)

        model.onArchived("b")
        assertEquals(listOf("a", "c"), model.couldGo, "gone before the write has landed")

        source.archiveGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("a", "c"), model.couldGo)
        assertEquals(listOf("a", "c"), source.inUse)
        assertEquals(2, source.countReads, "the tiles count it")
    }

    @Test
    fun `working down the list works it all out again once, at the end`() = runTest {
        val source = FakeSource()
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()
        model.onSectionTapped(StatisticsSection.LET_GO)
        model.onSectionTapped(StatisticsSection.GAPS)
        advanceUntilIdle()

        model.onArchived("a")
        // Long enough to be a second decision, and not long enough to be a pause.
        advanceTimeBy(StatisticsScreenModel.DOUBLE_TAP_MILLIS + 1)
        model.onArchived("b")
        runCurrent()
        assertEquals(listOf("c"), model.couldGo, "never a spinner in the middle of it")
        assertNotNull(model.state.value.gaps)

        advanceUntilIdle()
        assertEquals(2, source.letGoReads)
        assertEquals(2, source.gapSearches)
        assertEquals(0, source.sweeps, "and nothing for the section nobody has open")
    }

    @Test
    fun `a double tap archives the one garment that was tapped`() = runTest {
        val source = FakeSource()
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()
        model.onSectionTapped(StatisticsSection.LET_GO)
        advanceUntilIdle()

        // The list closes up, so the second tap of the pair lands on the next row.
        model.onArchived("a")
        advanceTimeBy(150)
        model.onArchived("b")
        advanceUntilIdle()

        assertEquals(listOf("b", "c"), source.inUse)
        assertEquals(listOf("b", "c"), model.couldGo)
    }

    @Test
    fun `an answer from before the garment went does not bring it back`() = runTest {
        val source = FakeSource().apply { sweepGate = CompletableDeferred() }
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()
        model.onSectionTapped(StatisticsSection.LET_GO)
        model.onSectionTapped(StatisticsSection.DUPLICATES)
        advanceUntilIdle()

        // The sweep is still running, and began with the garment there.
        model.onArchived("a")
        advanceUntilIdle()
        source.sweepGate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, source.sweeps)
        assertNotNull(model.state.value.duplicates)
    }

    @Test
    fun `a garment that could not be archived comes back where it was, and says so`() = runTest {
        val source = FakeSource().apply { failArchive = true }
        val undo = UndoHost(this, windowMillis = 1_000)
        val model = StatisticsScreenModel(this, source, undo)
        advanceUntilIdle()
        model.onSectionTapped(StatisticsSection.LET_GO)
        advanceUntilIdle()

        model.onArchived("b")
        advanceUntilIdle()

        assertEquals(listOf("a", "b", "c"), model.couldGo)
        assertTrue(model.state.value.archiveFailed)
        assertNull(undo.offer.value, "nothing happened, so there is nothing to undo")

        source.failArchive = false
        model.onArchived("b")
        assertFalse(model.state.value.archiveFailed, "trying again is not still failing")
        advanceUntilIdle()
        assertEquals(listOf("a", "c"), model.couldGo)
    }

    @Test
    fun `archiving can be undone from the line it leaves behind`() = runTest {
        val source = FakeSource()
        val undo = UndoHost(this, windowMillis = 10_000)
        val model = StatisticsScreenModel(this, source, undo)
        advanceUntilIdle()
        model.onSectionTapped(StatisticsSection.LET_GO)
        advanceUntilIdle()

        model.onArchived("b")
        runCurrent()
        assertEquals(Undoable.GARMENT_ARCHIVED, undo.offer.value?.what)

        undo.onUndo()
        runCurrent()
        assertEquals(1, undo.restored.value)
        // What the shell does with that: the screen on top reads itself again.
        model.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), model.couldGo)
    }

    @Test
    fun `re-sorting brands uses the counts already read`() = runTest {
        val source = FakeSource()
        val model = StatisticsScreenModel(this, source)
        advanceUntilIdle()

        model.onBrandSortChanged(BrandSort.ALPHA)

        assertEquals(1, source.countReads)
        assertEquals(BrandSort.ALPHA, model.state.value.brandSort)
        assertEquals(
            statisticsView(
                inUse = 3,
                categories = listOf(Distribution("tops", 2), Distribution("bottoms", 1)),
                colors = emptyList(),
                brands = listOf(Distribution("Zara", 1), Distribution("Acne", 2)),
                subcategories = emptyMap(),
                brandSort = BrandSort.ALPHA,
                retired = 1,
                lifespans = emptyList(),
            ),
            model.state.value.view,
        )
    }
}
