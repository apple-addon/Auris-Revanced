package com.music.bitchord.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.music.bitchord.words.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import com.music.bitchord.R

/**
 * A page's own small menu (its sort orders, an artist's extras) in the glass
 * of the app's other menus, hanging from the button that opened it. It is
 * drawn by the root, because only there can the glass see the page under it;
 * a button on a page only says where it is and what is on offer.
 */
internal object AnchoredMenu {
    data class Option(
        val label: String,
        val icon: ImageVector? = null,
        val selected: Boolean = false,
        val onClick: () -> Unit,
    )

    private class Open(val anchor: IntRect, val options: List<Option>)

    private var open by mutableStateOf<Open?>(null)

    fun show(anchor: IntRect, options: List<Option>) {
        if (options.isNotEmpty()) open = Open(anchor, options)
    }

    fun close() {
        open = null
    }

    /** Draws the open menu. Called once, by the root, over its pages. */
    @Composable
    fun Host() {
        val menu = open ?: return
        val close = { open = null }
        com.music.bitchord.ui.components.PageShadedMenu(ofPage = true) { GlassActionMenu(
            anchor = menu.anchor,
            pageFill = PagePalettes.underMenus,
            onDismiss = close,
            menuWidth = 250.dp,
            overPage = true,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                menu.options.forEach { option ->
                    OptionRow(option) {
                        close()
                        option.onClick()
                    }
                }
            }
        } }
    }

    @Composable
    private fun OptionRow(option: Option, onClick: () -> Unit) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = 46.dp)
                .padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = option.label,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            val glyph = if (option.selected) Icons.Rounded.Check else option.icon ?: return@Row
            Spacer(Modifier.width(12.dp))
            Icon(
                imageVector = glyph,
                contentDescription = if (option.selected) stringResource(R.string.selected) else null,
                tint = if (option.selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Holds the [button] that opens an [AnchoredMenu] of [options], and knows where it is. */
@Composable
internal fun MenuAnchor(
    options: List<AnchoredMenu.Option>,
    modifier: Modifier = Modifier,
    button: @Composable (open: () -> Unit) -> Unit,
) {
    val place = remember { arrayOf(IntRect.Zero) }
    Box(modifier.onGloballyPositioned { place[0] = it.boundsInWindow().roundToIntRect() }) {
        button { AnchoredMenu.show(place[0], options) }
    }
}
