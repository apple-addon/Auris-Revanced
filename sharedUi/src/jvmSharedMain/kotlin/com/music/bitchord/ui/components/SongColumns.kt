package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * How many loose songs stand side by side: what a search found, downloads, a chart, a day of the history. On a big
 * screen one song's name and its three dots stood a hand apart, and half as many songs fitted (2026-12-28, user). One on
 * every phone. An album and a playlist stay one list, as Apple's.
 */
@Composable
fun songColumns(): Int = if (LocalBigScreen.current) byWidth { if (it >= TWO_SONGS_FROM) 2 else 1 } else 1

private val TWO_SONGS_FROM = 760.dp

/** Rows in [columns], read across and then down. [row] is told whether anything stands under it, for its line. */
fun <T> LazyListScope.itemsInColumns(
    items: List<T>,
    columns: Int,
    key: (Int, T) -> Any,
    contentType: (Int, T) -> Any? = { _, _ -> null },
    row: @Composable LazyItemScope.(index: Int, item: T, last: Boolean) -> Unit,
) {
    if (columns <= 1) {
        itemsIndexed(items, key, contentType) { index, item -> row(index, item, index == items.lastIndex) }
        return
    }
    val lines = (items.size + columns - 1) / columns
    items(
        count = lines,
        key = { line -> key(line * columns, items[line * columns]) },
        contentType = { "songs in columns" },
    ) { line ->
        val scope = this
        Row {
            for (index in line * columns until (line + 1) * columns) {
                Column(Modifier.weight(1f)) { items.getOrNull(index)?.let { scope.row(index, it, line == lines - 1) } }
            }
        }
    }
}
