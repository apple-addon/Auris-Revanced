package com.music.bitchord.ui.audio.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Poweramp-shaped geometry for the Audio settings hierarchy.
 *
 * Colour is deliberately not declared here: every primitive reads the app's
 * existing Material theme, so the current dark background and blue accent
 * remain the only palette. These are only measurements and the few
 * semantic status colours the directive allows.
 */
object AudioSettingsTokens {
    val screenPadding = 20.dp
    val topBarHeight = 60.dp
    val rowVerticalPadding = 16.dp
    val sectionTopPadding = 20.dp
    val sectionBottomPadding = 8.dp
    val chipHeight = 38.dp
    val chipHorizontalPadding = 14.dp
    val calloutBarWidth = 2.5.dp
    val calloutGap = 12.dp
    val knobSize = 58.dp

    val titleSize = 18.sp
    val subtitleSize = 13.5.sp
    val subtitleLineHeight = 18.sp
    val footnoteSize = 12.5.sp
    val overlineSize = 13.sp
    val valueSize = 13.5.sp

    /** Live verification colours only; everything else uses the blue accent. */
    @Composable
    fun success(): Color = Color(0xFF4CAF50)
    @Composable
    fun warning(): Color = Color(0xFFFFB300)
    @Composable
    fun error(): Color = MaterialTheme.colorScheme.error
}
