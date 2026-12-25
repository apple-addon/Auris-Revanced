package com.music.bitchord.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * "300+ MB/hr", "512 MB" or "TV+" as it is, also in an Urdu line. Written from
 * right to left, Android otherwise puts the unit before the number and the
 * plus on the other side.
 */
@Composable
internal fun String.inOrder(): String =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) keptTogether() else this

/** Two marks nobody sees, around a text without Arabic letters. */
internal fun String.keptTogether(): String =
    if (isEmpty() || any { it in '\u0590'..'\u08FF' }) this else "\u2066$this\u2069"
