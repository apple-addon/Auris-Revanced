package com.music.bitchord.ui.components

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.apple.AppleCatalogue
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.AppleStorefront
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.appText
import com.music.bitchord.ui.motion.popZoom
import com.music.bitchord.words.stringResource
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import java.text.Collator
import java.util.Locale

private val LIST_HEIGHT = 340.dp

/** Whether the picker is open: the setting is deep in a page, and the card is drawn over the whole app. */
object CatalogueCountryPicker {
    var open by mutableStateOf(false)
}

/** A country's name in the app's language; Apple's own English name where Android has none. */
fun countryName(code: String, fallback: String = code.uppercase()): String {
    val locale = AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault()
    return Locale.Builder().setRegion(code.uppercase()).build().getDisplayCountry(locale)
        .takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) } ?: fallback
}

/** Which country's Apple Music the pages show: the same card as [TranslationLanguageDialog], with Apple's countries. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun CatalogueCountryDialog(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val chosen by AppSettings.appleCatalogueStorefront.collectAsStateWithLifecycle()
    val here by AppSettings.appleCatalogueHere.collectAsStateWithLifecycle()
    val account by AppSettings.appleAccountStorefront.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(ALERT_CORNER)
    var query by remember { mutableStateOf("") }
    // Null while they are read, empty when they could not be.
    var countries by remember { mutableStateOf<List<Pair<AppleStorefront, String>>?>(null) }
    LaunchedEffect(Unit) {
        val rows = AppleSources.handle()?.let { AppleCatalogue.storefronts(it.baseUrl).getOrNull() }?.storefronts.orEmpty()
        val order = Collator.getInstance(AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault())
        countries = rows.map { it to countryName(it.id, it.name) }.sortedWith { a, b -> order.compare(a.second, b.second) }
    }
    val needle = query.trim()
    val shown = remember(countries, needle) {
        countries.orEmpty().filter { (country, name) ->
            name.contains(needle, ignoreCase = true) || country.name.contains(needle, ignoreCase = true) ||
                country.id.equals(needle, ignoreCase = true)
        }
    }

    val pop = com.music.bitchord.ui.motion.rememberPopMotion()
    val popTier = com.music.bitchord.ui.motion.LocalPageTier.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind { drawRect(SCRIM_COLOR, alpha = 1f - pop.value) }
            .clickable(
                onClickLabel = appText("Close"),
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .popZoom(popTier) { pop.value }
                .width(ALERT_WIDTH)
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.regular(MaterialTheme.colorScheme.surface),
                        )
                    },
                )
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.apple_catalogue_storefront),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.W600,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.apple_catalogue_storefront_subtitle),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }

            AlertRule()
            SearchField(query = query, hint = stringResource(R.string.apple_catalogue_storefront_search)) { query = it }
            AlertRule()

            // Always in reach, however far down the chosen country is.
            if (needle.isEmpty()) {
                val at = here.ifBlank { account }
                LanguageChoiceRow(
                    label = stringResource(R.string.crossfade_automatic),
                    detail = if (at.isBlank()) "" else countryName(at),
                    selected = chosen.isBlank(),
                    onClick = {
                        AppSettings.setAppleCatalogueStorefront("")
                        onDismiss()
                    },
                )
            }
            // Opens at the country in use, with one above it to show that the list goes on.
            val list = rememberLazyListState()
            LaunchedEffect(countries) {
                val at = countries.orEmpty().indexOfFirst { it.first.id == chosen }
                if (at > 0 && needle.isEmpty()) list.scrollToItem(at)
            }
            LaunchedEffect(needle) { if (needle.isNotEmpty()) list.scrollToItem(0) }
            LazyColumn(modifier = Modifier.heightIn(max = LIST_HEIGHT), state = list) {
                items(shown, key = { it.first.id }) { (country, name) ->
                    AlertRule()
                    LanguageChoiceRow(
                        label = name,
                        detail = country.name.takeIf { !it.equals(name, ignoreCase = true) } ?: country.id.uppercase(),
                        selected = chosen == country.id,
                        onClick = {
                            AppSettings.setAppleCatalogueStorefront(country.id)
                            onDismiss()
                        },
                    )
                }
                if (shown.isEmpty()) {
                    item(key = "none") {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp), contentAlignment = Alignment.Center) {
                            if (countries == null) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            } else {
                                Text(
                                    text = stringResource(
                                        if (countries.isNullOrEmpty()) R.string.apple_catalogue_storefront_failed
                                        else R.string.apple_catalogue_storefront_none,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
            AlertRule()
            AlertAction(
                label = stringResource(R.string.done),
                emphasised = true,
                onClick = onDismiss,
            )
        }
    }
}
