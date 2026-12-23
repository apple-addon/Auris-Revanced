package com.music.bitchord.ui.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.player.CanvasArtworkPlayer
import com.music.bitchord.ui.player.CoverHandoff
import com.music.bitchord.ui.player.rememberCanvasArtwork

/**
 * The song's motion cover in the mini player's thumbnail, over its still.
 *
 * Asked for the user (2026-12-13): the cover was animated in the player and
 * still in the bar, so every open and close switched between the two. The
 * same lookup the player makes ([rememberCanvasArtwork], with its settings and
 * metered-network gate), Apple's square cut at a thumbnail's rendition, and
 * in step with the player's copy of the same clip (see ClipSync in
 * CanvasArtworkPlayer), so handing the cover between them shows one picture.
 * It comes in over the still once its first frame is drawn; a song without a
 * clip leaves the still alone.
 */
@Composable
internal fun MiniArtClip(
    song: Song,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    /**
     * Whether the thumbnail is standing aside for the player's own flying
     * cover. Applied on the video view itself: a Compose layer's alpha over a
     * TextureView isn't reliably composited.
     */
    hidden: () -> Boolean = { false },
) {
    com.music.bitchord.ui.player.PreparePlayerBackdrop(rememberRemoteArtworkUrl(song))
    val enabled by com.music.bitchord.data.settings.AppSettings.miniPlayerMotion.collectAsStateWithLifecycle()
    if (!enabled) return
    val canvas = rememberCanvasArtwork(song, isPlaying) ?: return
    val clip = remember(canvas) { canvas.forSquare() }
    var rendered by remember(clip) { mutableStateOf(false) }
    val reveal by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        animationSpec = tween(MINI_CLIP_REVEAL_MS, easing = LinearOutSlowInEasing),
        label = "miniArtClip",
    )
    // Under the clip: the frame the player was held on as it closed, until
    // this copy (a new one, opening on that frame) draws its own. The still
    // under it showed through for the load and the fade (2026-12-13, user).
    CoverHandoff.frameFor(clip)?.let { frame ->
        androidx.compose.foundation.Image(
            bitmap = frame,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = modifier.graphicsLayer { alpha = if (hidden()) 0f else 1f },
        )
    }
    // The bar never plays its clip, so a frame handed over by the player is
    // all it shows. Starting its own copy on top only swapped in a frame a
    // few milliseconds off, then dropped it again when the bar settled: a
    // visible blip after every close (2026-12-14, user). Its own copy is for
    // when nothing has been handed over yet, e.g. a fresh start.
    if (CoverHandoff.frameFor(clip) != null) return
    CanvasArtworkPlayer(
        canvas = clip,
        // Never plays by itself: the bar holds the frame the player's video
        // was on when the close began (ClipSync.settle moves it there), as
        // the lyrics and queue headers hold theirs, and the player opening
        // over it plays on from that frame (2026-12-13, user).
        isPlaying = false,
        presentationAlpha = { if (hidden()) 0f else reveal },
        onRenderedChanged = { rendered = it },
        // Its frame for the player opening over it: see CoverHandoff.
        // Only while it is the picture on screen: under the player, the
        // player's own frame is the newer one (left when it is held).
        onFrameCaptured = { if (!hidden()) CoverHandoff.offer(clip, it, song.videoId) },
        refreshFrameEveryMs = HANDOFF_FRAME_MS,
        frameCapturePx = MINI_CLIP_PX,
        maxVideoPx = MINI_CLIP_PX,
        inLayers = true,
        modifier = modifier,
    )
}

/** The rendition the thumbnail asks for: its size on a 3x screen, with room. */
private const val MINI_CLIP_PX = 360
private const val MINI_CLIP_REVEAL_MS = 350
/** How fresh the frame left for the player opening is. */
private const val HANDOFF_FRAME_MS = 200L
