package com.wardrobapp.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.wardrobapp.data.SuggestedOutfit
import com.wardrobapp.domain.Temperature
import com.wardrobapp.domain.Weather
import com.wardrobapp.presentation.HomeScreenState
import com.wardrobapp.presentation.OutfitFilters
import com.wardrobapp.presentation.OutfitsScreenState
import com.wardrobapp.ui.HomeScreen
import com.wardrobapp.ui.TodaySection
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The counts on the home screen, and where they lead.
 *
 * A number on a screen that answers a tap is worth a test for one reason: the two
 * counts sit side by side and lead to two different lists, so a wiring mistake is
 * invisible -- both cards look right, and the wrong one opens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h2000dp")
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var wardrobe = 0
    private var archived = 0
    private var trainings = 0

    private val idea = OutfitsScreenState.Suggestion(
        id = "s1",
        outfit = SuggestedOutfit(name = "Shirt + Jeans", score = 0.8, garments = emptyList()),
    )

    private val temperatures = mutableListOf<Temperature>()
    private var rains = 0

    private fun show(state: HomeScreenState, trainingOffered: Boolean = false, ideas: OutfitsScreenState? = null) {
        val today: (@Composable () -> Unit)? = if (ideas == null) {
            null
        } else {
            {
                TodaySection(
                    state = ideas,
                    onTemperatureTapped = { temperatures += it },
                    onRainTapped = { rains++ },
                    onOutfitsRequested = {},
                    onSave = {},
                    onRate = { _, _ -> },
                    onSwap = { _, _ -> },
                    onKeep = {},
                    onKeepDismissed = {},
                    onGarmentOpened = {},
                )
            }
        }

        compose.setContent {
            HomeScreen(
                state = state,
                // No card: these tests are about the two counts, and a checklist
                // above them would be four more rows for a text lookup to match.
                // What the card shows is FirstStepsCardTest's business.
                firstSteps = null,
                onFirstStepsDismissed = {},
                onFirstStep = {},
                onAddRequested = {},
                onWardrobeRequested = { wardrobe++ },
                onArchivedRequested = { archived++ },
                onOutfitsRequested = {},
                onStatisticsRequested = {},
                onSettingsRequested = {},
                onRetry = {},
                trainingOffered = trainingOffered,
                onTrainRequested = { trainings++ },
                today = today,
            )
        }
    }

    @Test
    fun `training is a card only while it is offered`() {
        show(HomeScreenState(loading = false, items = 14), trainingOffered = true)
        compose.onNodeWithText("Train your taste").performClick()
        assertEquals(1, trainings)
    }

    @Test
    fun `once it is not offered, there is no card`() {
        show(HomeScreenState(loading = false, items = 14), trainingOffered = false)
        compose.onAllNodesWithText("Train your taste").assertCountEquals(0)
    }

    @Test
    fun `the item count opens the wardrobe and the archived count opens the archive`() {
        show(HomeScreenState(loading = false, items = 14, archived = 3))

        compose.onNodeWithText("14").performClick()
        assertEquals(1, wardrobe)
        assertEquals(0, archived)

        compose.onNodeWithText("3").performClick()
        assertEquals(1, archived)
        assertEquals(1, wardrobe)
    }

    @Test
    fun `today asks what it is like out, and about rain only once it knows how warm it is`() {
        show(HomeScreenState(loading = false, items = 14), ideas = OutfitsScreenState(suggestions = listOf(idea)))

        compose.onAllNodesWithText("Rain").assertCountEquals(0)
        compose.onNodeWithText("Cold").performClick()
        assertEquals(listOf(Temperature.COLD), temperatures)
    }

    @Test
    fun `rain is offered beside a temperature`() {
        show(
            HomeScreenState(loading = false, items = 14),
            ideas = OutfitsScreenState(suggestions = listOf(idea), filters = OutfitFilters(weather = Weather(Temperature.MILD))),
        )

        compose.onNodeWithText("Rain").performClick()
        assertEquals(1, rains)
    }

    @Test
    fun `a wardrobe that makes no outfit is told so, and is not asked about the weather`() {
        show(HomeScreenState(loading = false, items = 1), ideas = OutfitsScreenState(hasGenerated = true))

        compose.onNodeWithText("Nothing you own makes a whole outfit yet", substring = true).assertExists()
        compose.onAllNodesWithText("Cold").assertCountEquals(0)
    }

    @Test
    fun `an empty wardrobe has no today`() {
        show(HomeScreenState(loading = false, items = 0), ideas = OutfitsScreenState(hasGenerated = true))
        compose.onAllNodesWithText("Today").assertCountEquals(0)
    }

    @Test
    fun `a count that is not known yet is a dash, and still a way in`() {
        // The counts read as a dash while the database is being read or after it
        // failed. Tapping is still worth allowing: the wardrobe screen can say what
        // went wrong far better than a card with a dash on it can.
        show(HomeScreenState(loading = true))

        // Both of them, which is why this is counted rather than looked up: two
        // nodes with the same text is a match failure, not an assertion.
        compose.onAllNodesWithText("—").assertCountEquals(2)
    }
}
