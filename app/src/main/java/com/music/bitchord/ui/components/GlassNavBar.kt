/*
 * The bar's structure and its inline/expanded behaviour are
 * EchoMusicApp/Echo-Music's AppFloatingNavBar + FloatingMiniPlayer (GPL-3.0),
 * over the FloatingTabBar vendored in [com.music.bitchord.ui.components.floatingtabbar].
 * BitChord's own tabs, song model, transport and haptics are wired through it in
 * place of Echo's Screens routing and PlayerConnection.
 */
@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.music.bitchord.ui.components

import com.music.bitchord.ui.player.miniNames
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.ui.motion.pressFeedback
import com.music.bitchord.data.model.MINI_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.floatingtabbar.FloatingTabBar
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.player.PlayerDock

@Composable
internal fun GlassNowPlaying(
    song: Song,
    isInline: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    contentColor: Color,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    dock: PlayerDock?,
    pull: MiniPlayerPull?,
    modifier: Modifier = Modifier,
    /** On a big screen there is room for these: a step back, and the player's words and its queue. */
    onLyrics: (() -> Unit)? = null,
    onQueue: (() -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    val pressSource = remember { MutableInteractionSource() }
    val isPressed by pressSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 1.04f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "accessoryPressScale",
    )

    val art = MiniArt.of(isInline)
    if (dock != null) com.music.bitchord.ui.player.PanelColourReady(song, dock)

    Box(
        // Inline, the accessory is stretched to the row's height by the tab bar
        // (`fillMaxHeight` on a row measured at IntrinsicSize.Max), and this row
        // is shorter than that — the tab pill beside it, with a 25dp glyph in
        // 10dp of padding, is the tallest thing in the row and sets the height.
        // A Box defaults to TopStart, so the artwork and the transport sat a
        // couple of dp above the pill's centre line. Expanded the Box wraps its
        // content, so centring is a no-op there.
        contentAlignment = Alignment.Center,
        // The row sees the height the pill is stretched to, so the cover can sit
        // on the centre of that pill's end cap rather than the row's.
        propagateMinConstraints = true,
        // The gestures and the tap belong to the whole glass surface, not the
        // row centred in it. Inline, that row is shorter than the pill it sits
        // in, and a pull started in the strip above or below it went nowhere —
        // on a bar only 45dp tall to begin with.
        modifier = Modifier
            .playerDockPill(dock)
            // Outside the press scale, which it lifts along with everything else.
            .miniPlayerGestures(
                pull = pull,
                onNext = {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                },
                onPrevious = {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                },
                locked = controlsLocked,
                onBlocked = onBlockedControl,
            )
            .graphicsLayer {
                // Level while the panel is up: the player's cover flies to and
                // from the artwork laid out inside this, and a press still
                // easing back would move that target from under it.
                val factor = if (dock?.panelShown == true) 1f else pressScale
                scaleX = factor
                scaleY = factor
            }
            .then(modifier)
            .clickable(
                interactionSource = pressSource,
                indication = null,
                onClick = onExpand,
            ),
    ) {
        GlassMiniRow(
            song = song,
            isInline = isInline,
            isPlaying = isPlaying,
            isLoading = isLoading,
            contentColor = contentColor,
            onPlayPause = onPlayPause,
            onNext = onNext,
            onPrevious = onPrevious,
            controlsLocked = controlsLocked,
            onLyrics = onLyrics,
            onQueue = onQueue,
            dock = dock,
            // Whichever of the two densities is on screen is the one the player flies to: only one is composed at rest.
            artModifier = Modifier.playerDockArt(dock, art.corner),
        ) { dock?.coversMiniArt == true }
    }
}

/**
 * What stands in the player's bar: cover, names and buttons. Only the bar draws it: on the way to the player and back
 * each of them flies (see [com.music.bitchord.ui.player.DockSlot]), and no second row is built for that.
 */
@Composable
internal fun GlassMiniRow(
    song: Song,
    isInline: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    contentColor: Color,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    controlsLocked: Boolean,
    onLyrics: (() -> Unit)?,
    onQueue: (() -> Unit)?,
    /** The player this row opens into: everything in the row flies there and back. See [DockSlot]. */
    dock: PlayerDock?,
    artModifier: Modifier,
    /** The player's own cover is on its way: this one stands aside. */
    covered: () -> Boolean,
) {
    val haptics = rememberHaptics()
    val art = MiniArt.of(isInline)
    // With five buttons in the row they stand closer, for the name's sake.
    val crowded = onQueue != null
    val glyphSlot = if (isInline) 32.dp else if (crowded) 38.dp else 40.dp
    val between = if (crowded) 3.dp else 8.dp
    val glyphSize = if (isInline) 24.dp else 32.dp
    val flight = rememberMiniFlight(dock)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .miniArtPadding(art),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .size(art.size)
                // Whichever of the two densities is on screen is the one
                // the player flies to: only one is composed at rest.
                .then(artModifier)
                .clip(art.shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = rememberRemoteArtworkUrl(song)?.artworkAt(MINI_ART_PX),
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
            )
            MiniArtClip(song, isPlaying, Modifier.matchParentSize()) { covered() }
        }
        Spacer(Modifier.width(art.gap))
        if (isInline) {
            Text(
                text = song.title,
                // The same size the expanded row sets it in. Collapsing the
                // bar drops the artist line and the skip button, not the
                // title's weight in the row — a title that shrank as well
                // would read as a different component rather than the same
                // one folded up, and the shared element carrying it between
                // the two states has one less thing to interpolate.
                //
                // It costs nothing in height: the row is stretched to the
                // tab pill's 45dp either way, and titleMedium's line box
                // still clears the 32dp artwork beside it.
                style = MaterialTheme.typography.titleMedium,
                color = contentColor,
                // The inline row shares its width with the tab pill and the
                // Search circle, so most titles will not fit at this size.
                // Cut with an ellipsis rather than wrapped or scaled.
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).miniNames(dock).then(flight.title(MaterialTheme.typography.titleMedium)),
            )
        } else {
            Column(Modifier.weight(1f).miniNames(dock)) {
                ExplicitSongTitle(
                    song = song,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    titleModifier = flight.title(MaterialTheme.typography.titleMedium),
                    markModifier = flight.mark(),
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = flight.artist(MaterialTheme.typography.bodyMedium),
                )
            }
        }
        val live = song.radioKind == com.music.bitchord.data.model.RADIO_KIND_LIVE
        if (onQueue != null) {
            val backSource = remember { MutableInteractionSource() }
            IconButton(
                interactionSource = backSource,
                onClick = {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                },
                enabled = !controlsLocked && !live,
                modifier = Modifier.size(glyphSlot),
            ) {
                val name = androidx.compose.ui.res.stringResource(com.music.bitchord.R.string.widget_previous)
                Box(
                    flight.next(com.music.bitchord.ui.player.DockSlot.PREVIOUS)
                        .pressFeedback(backSource, com.music.bitchord.ui.motion.PressSize.GLYPH)
                        .graphicsLayer { scaleX = -1f }
                        .semantics(mergeDescendants = true) { contentDescription = name },
                ) { MiniPlayerNextGlyph(tint = contentColor.copy(alpha = if (controlsLocked || live) 0.3f else 1f)) }
            }
            Spacer(Modifier.width(between))
        }
        if (isLoading) {
            Box(Modifier.size(glyphSlot), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = contentColor,
                    strokeWidth = 2.dp,
                    modifier = flight.spinner(if (isInline) 18.dp else 22.dp).size(if (isInline) 18.dp else 22.dp),
                )
            }
        } else {
            val playSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            IconButton(
                onClick = {
                    haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                    onPlayPause()
                },
                modifier = Modifier.size(glyphSlot),
                interactionSource = playSource,
            ) {
                MiniPlayPauseGlyph(
                    isPlaying = isPlaying,
                    tint = contentColor,
                    modifier = flight.play(glyphSize)
                        .pressFeedback(playSource, com.music.bitchord.ui.motion.PressSize.GLYPH)
                        .size(glyphSize),
                    live = song.radioKind == com.music.bitchord.data.model.RADIO_KIND_LIVE,
                )
            }
        }
        // Dropped inline: the collapsed row is sharing its width with the
        // tab pill and the Search circle, and the title is what has to
        // survive that, not a second transport button.
        if (!isInline) {
            Spacer(Modifier.width(between))
            val nextSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            IconButton(
                interactionSource = nextSource,
                onClick = {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                },
                // Nothing to skip to on a live station.
                enabled = !controlsLocked && song.radioKind != com.music.bitchord.data.model.RADIO_KIND_LIVE,
                modifier = Modifier.size(glyphSlot),
            ) {
                val faded = controlsLocked || song.radioKind == com.music.bitchord.data.model.RADIO_KIND_LIVE
                Box(flight.next(com.music.bitchord.ui.player.DockSlot.NEXT).pressFeedback(nextSource, com.music.bitchord.ui.motion.PressSize.GLYPH)) {
                    MiniPlayerNextGlyph(
                    tint = contentColor.copy(alpha = if (faded) 0.3f else 1f),
                )
                }
            }
        }
        if (onQueue != null) {
            Spacer(Modifier.width(between))
            @Composable
            fun way(slot: com.music.bitchord.ui.player.DockSlot, icon: com.music.bitchord.ui.player.PlayerIcon, name: String, on: Boolean, onClick: () -> Unit) {
                val source = remember { MutableInteractionSource() }
                IconButton(onClick = onClick, enabled = on, interactionSource = source, modifier = Modifier.size(glyphSlot)) {
                    androidx.compose.material3.Icon(
                        icon.painter(), name,
                        tint = contentColor.copy(alpha = if (on) 0.85f else 0.3f),
                        modifier = flight.icon(slot, 22.dp).pressFeedback(source, com.music.bitchord.ui.motion.PressSize.GLYPH).size(22.dp),
                    )
                }
            }
            if (onLyrics != null) way(
                com.music.bitchord.ui.player.DockSlot.LYRICS,
                com.music.bitchord.ui.player.PlayerIcons.Lyrics,
                androidx.compose.ui.res.stringResource(com.music.bitchord.R.string.sound_header_lyrics), !live, onLyrics,
            )
            way(
                com.music.bitchord.ui.player.DockSlot.QUEUE,
                com.music.bitchord.ui.player.PlayerIcons.Queue,
                androidx.compose.ui.res.stringResource(com.music.bitchord.R.string.queue), true, onQueue,
            )
        }
    }
}
