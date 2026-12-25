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
fun String.inOrder(): String =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) keptTogether() else this

/** Two marks nobody sees, around a text without Arabic letters. */
fun String.keptTogether(): String =
    if (isEmpty() || any { it in '\u0590'..'\u08FF' }) this else "\u2066$this\u2069"

/** The parts of one line ("Thriller · 2026 · 2 hr 5 min"), each reading its own way inside an Urdu one. */
@Composable
fun List<String>.inLine(separator: String = " · "): String =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) joinToString(separator) { "\u2068$it\u2069" } else joinToString(separator)

/** An English paragraph inside an Urdu page: its full stop stands at its end, not at its beginning. */
@Composable
fun String.sentencesInOrder(): String =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) lines().joinToString("\n") { it.keptTogether() } else this
