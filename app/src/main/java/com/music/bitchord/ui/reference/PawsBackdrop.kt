package com.music.bitchord.ui.reference

import kotlin.math.pow
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.components.rememberRemoteArtworkUrl
import com.music.bitchord.ui.player.rememberArtworkColors
import kotlinx.coroutines.flow.MutableStateFlow

/** The cover of what plays, for the pages about its sound: they are opened from the player, from Settings and from a window of their own. */
internal object PlayingCover {
    val url = MutableStateFlow<String?>(null)
}

@Composable
internal fun FollowPlayingCover(song: Song?) {
    // As the bar has it, so it is read from what is already there.
    val url = rememberRemoteArtworkUrl(song)?.artworkAt(COVER_PX)
    SideEffect { PlayingCover.url.value = url }
}

/**
 * The page the sound is set on lies in the light of the cover that plays, as the player does (2026-12-28, user: the hub
 * was all black and stood apart from the rest of the app). Two soft lights that do not move: nothing is drawn again
 * while a fader is.
 */
@Composable
internal fun Modifier.pawsBackdrop(): Modifier {
    val url by PlayingCover.url.collectAsState()
    val palette = rememberArtworkColors(url)
    val light = PawsTheme.light
    val known = url != null && !palette.standIn && palette.colors.size > 1
    val quiet = pawsTone(Color(0xFF3A3A3E))
    val one by animateColorAsState(if (known) palette.colors[0] else quiet, tween(COLOUR_MS), label = "pawsOne")
    val two by animateColorAsState(if (known) palette.colors[1] else quiet, tween(COLOUR_MS), label = "pawsTwo")
    val page = PawsColors.Page
    return drawWithCache {
        val reach = maxOf(size.width, size.height)
        val strong = if (light) 0.34f else 0.50f
        val lightOne = if (light) one else calmLight(one, strong)
        val lightTwo = if (light) two else calmLight(two, strong * 0.78f)
        val first = Brush.radialGradient(
            0f to lightOne.copy(alpha = strong), 0.55f to lightOne.copy(alpha = strong * 0.42f), 1f to lightOne.copy(alpha = 0f),
            center = Offset(size.width * 0.12f, -size.height * 0.05f), radius = reach * 0.85f,
        )
        val second = Brush.radialGradient(
            0f to lightTwo.copy(alpha = strong * 0.78f), 0.55f to lightTwo.copy(alpha = strong * 0.32f), 1f to lightTwo.copy(alpha = 0f),
            center = Offset(size.width * 0.95f, size.height * 0.42f), radius = reach * 0.75f,
        )
        // The controls at the foot stand on a quiet page.
        val foot = Brush.verticalGradient(0.45f to page.copy(alpha = 0f), 1f to page.copy(alpha = 0.55f))
        onDrawBehind {
            drawRect(page)
            drawRect(first)
            drawRect(second)
            drawRect(foot)
        }
    }
}

/**
 * [colour] as it may shine on a black page at [strength]: a white cover lit it so far that the small grey words on it were
 * gone. A deep red or blue is dark to the eye already and stays as it is.
 */
internal fun calmLight(colour: Color, strength: Float): Color {
    val seen = Color(colour.red * strength, colour.green * strength, colour.blue * strength).luminance()
    if (seen <= LIGHT_MOST) return colour
    val part = (LIGHT_MOST / seen).toDouble().pow(1 / 2.2).toFloat()
    return Color(colour.red * part, colour.green * part, colour.blue * part, colour.alpha)
}

/** Under a panel's own veil this leaves the grey words 4.5 to 1. */
private const val LIGHT_MOST = 0.02f

private const val COVER_PX = 160
private const val COLOUR_MS = 700
