package com.wardrobapp.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wardrobapp.presentation.DatabaseHomeSource
import com.wardrobapp.presentation.DatabaseOutfitsSource
import com.wardrobapp.presentation.HomeScreenModel
import com.wardrobapp.presentation.HomeScreenState
import com.wardrobapp.presentation.TodayScreenModel
import com.wardrobapp.presentation.dayNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow

/**
 * Three counts, a set of doors, and what to wear today.
 *
 * No pure module behind the counts, deliberately: there is no arithmetic to get
 * wrong. Each is a single query that Analytics and Settings already read, and
 * the doors are navigation.
 *
 * The third count is not on screen anywhere. It is what the first-steps card's last row
 * asks -- has anybody rated an outfit -- and it is read here rather than by the
 * card, because deciding what the card says from a number this model already
 * fetches is cheaper than a second model and a second read.
 *
 * What it does lives in HomeScreenModel, in common code, so the browser can run
 * it too; this is the Android half: the scope that ends with the screen, and the
 * phone's own database as where the counts come from. Today is TodayScreenModel,
 * over the same engine the outfits tab asks and with suggestions of its own, so
 * rating one here does not disturb what was left on that tab.
 */
class HomeViewModel(container: AppContainer) : ViewModel() {

    private val model = HomeScreenModel(
        scope = viewModelScope,
        source = DatabaseHomeSource(container.garments, container.outfits, Dispatchers.IO),
    )

    val state: StateFlow<HomeScreenState> = model.state

    val today = TodayScreenModel(
        scope = viewModelScope,
        outfits = DatabaseOutfitsSource(
            garments = container.garments,
            outfits = container.outfits,
            outfitWrites = container.outfitWrites,
            suggestions = container.suggestions,
            io = Dispatchers.IO,
            recentlyDeleted = container.recentlyDeleted,
        ),
        day = { dayNow() },
        undo = container.undo,
    )

    fun refresh() {
        model.refresh()
        today.refresh()
    }
}
