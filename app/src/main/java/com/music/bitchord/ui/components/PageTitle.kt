package com.music.bitchord.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The side of a big screen a page of Settings opens in, beside the list. */
@Stable
internal class SidePane {
    /** What stands over the page with a way back: its name, when it was opened from another page there. */
    var title by mutableStateOf<String?>(null)
}

/** Set for a page that opens beside the list it was chosen from. */
internal val LocalSidePane = staticCompositionLocalOf<SidePane?> { null }

/**
 * The large name a page begins with. Beside the list of Settings it has none: the row it was opened by is marked there,
 * and the room is the page's (2026-12-28, user).
 */
@Composable
internal fun PageTitle(text: String, inset: Dp = 20.dp, below: Dp = 14.dp) {
    if (LocalSidePane.current != null) return
    Text(
        text = text,
        style = MaterialTheme.typography.displayLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = inset, end = inset, top = 8.dp, bottom = below),
    )
}
