package com.wardrobapp.presentation

import com.wardrobapp.data.GarmentRecord
import com.wardrobapp.data.SuggestedOutfit
import com.wardrobapp.domain.Occasion
import com.wardrobapp.presentation.OutfitsScreenState.Suggestion
import java.io.IOException
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OutfitsScreenModelTest {

    private fun suggestion(id: String, vararg garmentIds: String) = Suggestion(
        id = id,
        outfit = SuggestedOutfit(
            name = "Suggestion $id",
            score = 1.0,
            garments = garmentIds.map { testGarment(it) },
            reasons = emptyList(),
        ),
    )

    private inner class FakeSource : OutfitsSource {
        val requests = mutableListOf<SuggestionRequest>()
        var next = listOf(suggestion("s1", "g1", "g2"), suggestion("s2", "g3", "g4"))
        var failWrites: Exception? = null
        val writes = mutableListOf<String>()
        var archived = 0L

        override suspend fun garment(id: String): GarmentRecord? = testGarment(id)
        override suspend fun suggest(request: SuggestionRequest): List<Suggestion> {
            requests += request
            return next
        }
        val swaps = mutableListOf<SwapRequest>()
        /** The shoes there are, in the order a swap reaches them; see swapGarment. */
        var shoes = listOf("shoes1", "shoes2", "shoes3")
        override suspend fun swap(request: SwapRequest): Suggestion? {
            swaps += request
            val others = shoes - request.garmentIds.toSet()
            val next = others.firstOrNull { it !in request.tried } ?: others.firstOrNull() ?: return null
            val garments = request.garmentIds.map { if (it == request.replacedId) next else it }
            return suggestion("swap${swaps.size}", *garments.toTypedArray())
        }
        override suspend fun saved(includeArchived: Boolean) =
            SavedOutfits(outfits = listOf(testOutfit("o1", "g1")), archivedCount = archived)
        override suspend fun keep(suggestion: Suggestion) = log("keep ${suggestion.id}")
        override suspend fun rate(suggestion: Suggestion, rating: Int) {
            log("rate ${suggestion.id} $rating")
            archived++
        }
        override suspend fun unarchive(outfitId: String) = log("unarchive $outfitId")
        override suspend fun setPinned(outfitId: String, pinned: Boolean) = log("pin $outfitId $pinned")
        override suspend fun delete(outfitId: String) = log("delete $outfitId")
        override suspend fun undoDelete(outfitId: String): Boolean {
            log("undo $outfitId")
            return true
        }

        private fun log(write: String) {
            failWrites?.let { throw it }
            writes += write
        }
    }

    @Test
    fun `loads the saved outfits, and suggests nothing until asked`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        advanceUntilIdle()

        assertEquals(listOf("o1"), model.state.value.saved.map { it.id })
        assertEquals(emptyList(), source.requests)
    }

    @Test
    fun `a second batch is asked not to repeat what is on screen`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        advanceUntilIdle()

        model.onOccasionTapped(Occasion.WORK)
        model.generate()
        advanceUntilIdle()
        model.generate()
        advanceUntilIdle()

        assertEquals(emptyList(), source.requests.first().alreadySeen)
        assertEquals(listOf(listOf("g1", "g2"), listOf("g3", "g4")), source.requests.last().alreadySeen)
        assertEquals(Occasion.WORK, source.requests.last().filters.occasion)
        assertTrue(model.state.value.hasGenerated)
    }

    @Test
    fun `suggestions built around a garment ask for it, until cleared`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        advanceUntilIdle()

        model.onSeedRequested("g7")
        advanceUntilIdle()
        assertEquals("g7", source.requests.last().seedGarmentId)
        assertEquals("g7", model.state.value.seed?.id)

        model.onSeedCleared()
        advanceUntilIdle()
        assertNull(source.requests.last().seedGarmentId)
    }

    private fun OutfitsScreenModel.firstOutfit() = state.value.suggestions.first().outfit.garments.map { it.id }

    @Test
    fun `swapping a garment changes that one, on the same card, as another outfit`() = runTest {
        val source = FakeSource().apply { next = listOf(suggestion("s1", "top", "shoes1"), suggestion("s2", "g3", "g4")) }
        val model = OutfitsScreenModel(this, source)
        model.generate()
        advanceUntilIdle()
        // Rated and saved, both of which are about the outfit with the old shoes.
        model.onRated(model.state.value.suggestions.first(), 2)
        model.onSaveRequested(model.state.value.suggestions.first())
        advanceUntilIdle()

        model.onSwapRequested(model.state.value.suggestions.first(), "shoes1")
        advanceUntilIdle()

        val swapped = model.state.value.suggestions.first()
        assertEquals(listOf("top", "shoes2"), model.firstOutfit())
        assertEquals("s1", swapped.cardId, "the card stays where it is")
        assertEquals("swap1", swapped.id, "a row under the old id says what the old outfit was")
        assertNull(swapped.rating)
        assertFalse(swapped.saved)
        assertEquals(listOf("g3", "g4"), model.state.value.suggestions.last().outfit.garments.map { it.id })
    }

    @Test
    fun `tapping the same shoes again walks on through them, and round to the start`() = runTest {
        val source = FakeSource().apply { next = listOf(suggestion("s1", "top", "shoes1")) }
        val model = OutfitsScreenModel(this, source)
        model.generate()
        advanceUntilIdle()

        val worn = mutableListOf<String>()
        repeat(5) {
            val card = model.state.value.suggestions.first()
            model.onSwapRequested(card, card.outfit.garments.last().id)
            advanceUntilIdle()
            worn += model.firstOutfit().last()
        }

        assertEquals(listOf("shoes2", "shoes3", "shoes1", "shoes2", "shoes3"), worn)
    }

    @Test
    fun `with nothing else to wear the outfit stays, and the card says so until something else happens`() = runTest {
        val source = FakeSource().apply {
            next = listOf(suggestion("s1", "top", "shoes1"))
            shoes = listOf("shoes1")
        }
        val model = OutfitsScreenModel(this, source)
        model.generate()
        advanceUntilIdle()

        model.onSwapRequested(model.state.value.suggestions.first(), "shoes1")
        advanceUntilIdle()
        assertEquals(listOf("top", "shoes1"), model.firstOutfit())
        assertEquals("s1", model.state.value.nothingToSwapOn)
        assertNull(model.state.value.error, "nothing failed")

        model.generate()
        advanceUntilIdle()
        assertNull(model.state.value.nothingToSwapOn)
    }

    @Test
    fun `two quick taps swap once`() = runTest {
        // Both ask about the outfit on screen when they were tapped, and the
        // second answer is about one that is no longer there.
        val source = FakeSource().apply { next = listOf(suggestion("s1", "top", "shoes1")) }
        val model = OutfitsScreenModel(this, source)
        model.generate()
        advanceUntilIdle()

        val card = model.state.value.suggestions.first()
        model.onSwapRequested(card, "shoes1")
        model.onSwapRequested(card, "shoes1")
        advanceUntilIdle()

        assertEquals(listOf("top", "shoes2"), model.firstOutfit())
        assertEquals("swap1", model.state.value.suggestions.first().id)
    }

    @Test
    fun `saving a suggestion marks it saved once it is`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        model.generate()
        advanceUntilIdle()

        model.onSaveRequested(model.state.value.suggestions.first())
        advanceUntilIdle()

        assertEquals(listOf("keep s1"), source.writes)
        assertTrue(model.state.value.suggestions.first().saved)
    }

    @Test
    fun `a save that fails is not shown as saved`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        model.generate()
        advanceUntilIdle()
        source.failWrites = IOException("full")

        model.onSaveRequested(model.state.value.suggestions.first())
        advanceUntilIdle()

        assertFalse(model.state.value.suggestions.first().saved)
        assertEquals("full", model.state.value.error, "the re-read after the write must not wipe out its error")
    }

    @Test
    fun `a write's error is cleared by the next action, not by the next read`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        advanceUntilIdle()
        source.failWrites = IOException("locked")
        model.onPinToggled(model.state.value.saved.first())
        advanceUntilIdle()

        model.refresh()
        advanceUntilIdle()
        assertEquals("locked", model.state.value.error)

        source.failWrites = null
        model.onPinToggled(model.state.value.saved.first())
        advanceUntilIdle()
        assertNull(model.state.value.error)
    }

    @Test
    fun `a failed read's error is cleared by a read that succeeds`() = runTest {
        var fail = true
        val failingOnce = object : OutfitsSource by FakeSource() {
            override suspend fun saved(includeArchived: Boolean): SavedOutfits =
                if (fail) throw IOException("busy") else SavedOutfits(emptyList(), 0)
        }
        val model = OutfitsScreenModel(this, failingOnce)
        advanceUntilIdle()
        assertEquals("busy", model.state.value.error)

        fail = false
        model.refresh()
        advanceUntilIdle()
        assertNull(model.state.value.error)
    }

    @Test
    fun `rating stores the rating, then offers to keep the outfit`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        model.generate()
        advanceUntilIdle()
        val first = model.state.value.suggestions.first()

        model.onRated(first, 2)
        assertEquals(2, model.state.value.suggestions.first().rating, "the stars show before the write lands")
        advanceUntilIdle()

        assertEquals(listOf("rate s1 2"), source.writes)
        assertEquals("s1", model.state.value.keeping?.id)
        assertEquals(1, model.state.value.archivedCount)

        model.onKeepRequested()
        advanceUntilIdle()
        assertEquals(listOf("rate s1 2", "unarchive s1"), source.writes)
        assertTrue(model.state.value.suggestions.first().saved)
        assertNull(model.state.value.keeping)
    }

    @Test
    fun `a rating that fails does not offer to keep anything`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        model.generate()
        advanceUntilIdle()
        source.failWrites = IOException()

        model.onRated(model.state.value.suggestions.first(), 4)
        advanceUntilIdle()

        assertNull(model.state.value.keeping)
    }

    @Test
    fun `deleting asks first`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        advanceUntilIdle()
        val outfit = model.state.value.saved.first()

        model.onDeleteRequested(outfit)
        model.onDeleteDismissed()
        model.onDeleteConfirmed()
        advanceUntilIdle()
        assertEquals(emptyList(), source.writes)

        model.onDeleteRequested(outfit)
        model.onDeleteConfirmed()
        advanceUntilIdle()
        assertEquals(listOf("delete o1"), source.writes)
    }

    @Test
    fun `a deleted outfit is offered back`() = runTest {
        val source = FakeSource()
        val undo = UndoHost(this, windowMillis = 1_000)
        val model = OutfitsScreenModel(this, source, undo)
        advanceUntilIdle()

        model.onDeleteRequested(model.state.value.saved.first())
        model.onDeleteConfirmed()
        runCurrent()
        assertEquals(Undoable.OUTFIT_DELETED, undo.offer.value?.what)

        undo.onUndo()
        advanceUntilIdle()
        assertEquals(listOf("delete o1", "undo o1"), source.writes)
    }

    @Test
    fun `pinning flips the outfit's pin`() = runTest {
        val source = FakeSource()
        val model = OutfitsScreenModel(this, source)
        advanceUntilIdle()

        model.onPinToggled(model.state.value.saved.first())
        advanceUntilIdle()

        assertEquals(listOf("pin o1 true"), source.writes)
    }
}
