package com.music.bitchord.ui.player

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import com.music.bitchord.data.canvas.CanvasArtwork

/**
 * The motion cover's latest frame, for wherever the video itself can't be.
 *
 * The cover that flies between the mini player and the player is drawn from a
 * recorded copy of the player's sleeve, and a video view is not part of that
 * copy: for the whole flight, both ways, the only picture is the one the app
 * draws itself, which used to be the still (2026-12-13, user's recordings of
 * "Lover"). So every copy of the clip that is held on a frame leaves that
 * frame here — the bar's while it is on screen, the player's the moment a
 * close (or any other move) holds it — and the flying cover, the player's
 * sleeve and the bar's thumbnail all draw it under their video. The copies
 * then open on that same frame (ClipSync), so the hand-over is one picture
 * and the clip plays on from it.
 *
 * One frame, for one clip: only the playing song's is ever wanted.
 */
object CoverHandoff {
    private class Held(val key: String, val songId: String?, val frame: ImageBitmap)

    private val held = mutableStateOf<Held?>(null)

    /** [frame] is what the clip [canvas] shows now; [songId] when the caller knows it. */
    fun offer(canvas: CanvasArtwork, frame: ImageBitmap, songId: String? = null) =
        offer(canvas.syncKey, frame, songId)

    fun offer(syncKey: String, frame: ImageBitmap, songId: String? = null) {
        val before = held.value
        // A copy that doesn't know the song (the player's own, held for a
        // move) keeps the song the bar already tied to this clip.
        val song = songId ?: before?.songId?.takeIf { before.key == syncKey }
        held.value = Held(syncKey, song, frame)
    }

    /**
     * [frame] of the same moment as the one held, at a larger size: replaces
     * it only if it is sharper (or the held one is another clip's).
     */
    fun offerIfSharper(syncKey: String, frame: ImageBitmap) {
        val before = held.value
        if (before != null && before.key == syncKey && before.frame.width >= frame.width) return
        offer(syncKey, frame)
    }

    /** The latest frame of [canvas], if any copy has left one. Reading it observes it. */
    fun frameFor(canvas: CanvasArtwork?): ImageBitmap? {
        if (canvas == null) return null
        val now = held.value ?: return null
        return now.frame.takeIf { now.key == canvas.syncKey }
    }

    /**
     * The latest frame for the song [songId], for a player that does not have
     * its clip in hand yet: it is the same picture the bar is showing.
     */
    fun frameForSong(songId: String?): ImageBitmap? {
        if (songId == null) return null
        val now = held.value ?: return null
        return now.frame.takeIf { now.songId == songId }
    }
}
