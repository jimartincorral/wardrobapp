package com.wardrobapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wardrobapp.domain.Temperature
import com.wardrobapp.presentation.OutfitsScreenState
import com.wardrobapp.presentation.temperatureChips
import com.wardrobapp.ui.resources.Res
import com.wardrobapp.ui.resources.home_today_ask
import com.wardrobapp.ui.resources.home_today_title
import com.wardrobapp.ui.resources.outfits_suggest
import com.wardrobapp.ui.resources.weather_rain
import org.jetbrains.compose.resources.stringResource

/**
 * What to wear today: one tap for what it is like out, and a few outfits for it.
 *
 * On Home rather than on the outfits tab because it answers a different
 * question. The tab is for putting outfits together, for any day, with every
 * filter there is; this is somebody dressed in a towel with the coffee on, and
 * it has already asked the engine by the time they look.
 *
 * Three temperatures and no degrees, for the reason [Temperature] gives, and
 * nothing selected until something is: outfits for the time of year are a fair
 * guess until somebody says it is cold, and a chip that was on without being
 * tapped would be claiming to know.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodaySection(
    state: OutfitsScreenState,
    onTemperatureTapped: (Temperature) -> Unit,
    onRainTapped: () -> Unit,
    /** To the outfits tab, for more than this has: a button on the desktop, whose Home has no card for it. */
    onOutfitsRequested: () -> Unit,
    onSave: (OutfitsScreenState.Suggestion) -> Unit,
    onRate: (OutfitsScreenState.Suggestion, Int) -> Unit,
    onSwap: (OutfitsScreenState.Suggestion, String) -> Unit,
    onKeep: () -> Unit,
    onKeepDismissed: () -> Unit,
    onGarmentOpened: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(Res.string.home_today_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(Res.string.home_today_ask),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isExpanded()) {
                OutlinedButton(
                    onClick = onOutfitsRequested,
                    contentPadding = PaddingValues(start = 16.dp, end = 24.dp),
                    modifier = Modifier.height(40.dp).clickCursor(),
                ) {
                    Icon(Glyph.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(Res.string.outfits_suggest), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }

        // Not over a wardrobe that makes no outfits at all: three questions
        // whose every answer is the same sentence.
        if (state.suggestions.isNotEmpty() || state.generating) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (chip in state.filters.temperatureChips()) {
                    val temperature = chip.value ?: continue
                    WeatherChip(stringResource(temperature.labelRes), chip.active) { onTemperatureTapped(temperature) }
                }
                // Once there is a temperature for it to go with. Offered from the
                // start, a tap on it alone would have to be read as some
                // temperature or other, and whichever it was would be a guess
                // drawn as though somebody had said it.
                state.filters.weather?.let { weather ->
                    WeatherChip(stringResource(Res.string.weather_rain), weather.rain, onRainTapped)
                }
            }
        }

        OutfitIdeas(
            state = state,
            onSave = onSave,
            onRate = onRate,
            onSwap = onSwap,
            onKeep = onKeep,
            onKeepDismissed = onKeepDismissed,
            onGarmentOpened = onGarmentOpened,
        )
    }
}

@Composable
private fun WeatherChip(label: String, active: Boolean, onTap: () -> Unit) {
    FilterChip(
        selected = active,
        onClick = onTap,
        label = { Text(label) },
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.testTag(WEATHER_CHIP),
    )
}

/** Every weather chip, which a test tells apart by their labels. */
const val WEATHER_CHIP = "weather-chip"
