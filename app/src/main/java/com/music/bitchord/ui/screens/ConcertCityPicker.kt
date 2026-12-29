package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import com.music.bitchord.words.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.apple.ConcertCity
import com.music.bitchord.data.apple.ConcertPlaces
import kotlinx.coroutines.launch

/**
 * Which town the concerts are of: a line with its name once there is one, else the big
 * towns of the listener's country and a field for any other.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConcertCityPicker(current: String?, onPick: (ConcertCity) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val language = context.resources.configuration.locales[0].language
    val here = remember(current) { current?.let { ConcertPlaces.named(context, it) } }
    var choosing by rememberSaveable(current) { mutableStateOf(current == null) }
    var typed by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    // Null until the name was looked up.
    var found by remember { mutableStateOf<List<ConcertCity>?>(null) }

    fun pick(city: ConcertCity) {
        focus.clearFocus()
        ConcertPlaces.choose(context, city)
        onPick(city)
    }

    fun search() {
        val name = typed.trim()
        if (name.isEmpty() || searching) return
        focus.clearFocus()
        searching = true
        scope.launch {
            found = ConcertPlaces.search(context, name)
            searching = false
        }
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        if (!choosing) {
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).clickable { choosing = true }.heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Place, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = here?.let { stringResource(R.string.concerts_near, it.nameIn(language)) } ?: stringResource(R.string.concerts_your_city),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Text(stringResource(R.string.concerts_change), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            return@Column
        }
        Box(
            Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 11.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (typed.isEmpty()) {
                Text(
                    stringResource(R.string.concerts_which_city),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = typed,
                onValueChange = {
                    typed = it
                    found = null
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onBackground),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { ConcertPlaces.matching(typed).singleOrNull()?.let(::pick) ?: search() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
        if (typed.isBlank()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                remember { ConcertPlaces.offered(ConcertPlaces.country(context)) }.forEach { city ->
                    Text(
                        city.nameIn(language),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .clip(CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable { pick(city) }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
        } else {
            val known = remember(typed) { ConcertPlaces.matching(typed) }
            (found ?: known).forEach { city ->
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape).clickable { pick(city) }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Place, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Text(city.nameIn(language), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
                }
            }
            when {
                searching -> Text(stringResource(R.string.concerts_looking), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                found == null -> Text(
                    stringResource(R.string.concerts_look_for, typed.trim()),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = ::search).padding(vertical = 12.dp),
                )
                found?.isEmpty() == true -> Text(stringResource(R.string.concerts_no_city, typed.trim()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
            }
        }
    }
}
