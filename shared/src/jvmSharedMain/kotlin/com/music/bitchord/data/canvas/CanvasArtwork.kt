package com.music.bitchord.data.canvas

import java.text.Normalizer
import java.util.Locale

/**
 * Which provider a clip came from — read in one place, by
 * [CanvasArtworkPlayer][com.music.bitchord.ui.player.CanvasArtworkPlayer]'s
 * caller, to decide whether the backdrop should keep re-tinting itself off
 * the clip as it loops rather than settling on its first frame. See that
 * call site for why Spotify's Canvas gets the periodic re-tint and the other
 * three don't.
 */
enum class CanvasSource { SPOTIFY, OTHER }

/**
 * A looping video that stands in for a track's cover art — what Spotify calls
 * a Canvas and Apple calls motion artwork.
 *
 * [url] is what the player mounts; [fallbackUrl] is tried once if that errors,
 * which is how the Apple provider hands over a second rendition of the same
 * clip when the preferred one won't decode. The three metadata fields are not
 * decoration: providers search by free text and will happily return the wrong
 * album's clip, so [matches] re-checks the answer against what's playing.
 */
data class CanvasArtwork(
    val url: String,
    val fallbackUrl: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val source: CanvasSource = CanvasSource.OTHER,
    /**
     * Apple's square cut of the same clip, when [url] is its tall 3:4 cut.
     * Apple frames the tall cut for a tall surface, the cover enlarged about
     * 1.33x to fill the height, so a square card playing it shows a zoomed
     * picture that doesn't line up with the still cover. Square surfaces
     * play this one.
     */
    val squareUrl: String? = null,
) {
    /**
     * The clip itself, whichever cut of it this is: Apple's square and tall
     * cuts share one timeline, so copies of either are kept in step and hand
     * frames to each other under this key.
     */
    val syncKey: String get() = squareUrl ?: url

    /** The rendition for a square surface: the square cut, the tall one as its retry. */
    fun forSquare(): CanvasArtwork =
        squareUrl?.takeIf { it.isNotBlank() && it != url }
            ?.let { copy(url = it, fallbackUrl = url, squareUrl = null) }
            ?: this

    /**
     * Whether this clip really belongs to the track we asked about.
     *
     * Title and artists must match exactly once punctuation, case and accents
     * are stripped — a near miss here is a different song by the same artist,
     * which is the one failure mode users notice. The album is only held to
     * that standard when both sides know it: BitChord resolves a track's album
     * asynchronously after the player opens, and a track queued from search
     * may never get one, so requiring it outright would mean no canvas at all
     * for most of a session.
     */
    fun matches(wantTitle: String, wantArtist: String, wantAlbum: String?): Boolean {
        val wantTitleNorm = wantTitle.normalizeForMatch()
        val hitTitleNorm = title?.normalizeForMatch().orEmpty()
        val wantAlbumNorm = wantAlbum?.normalizeForMatch().orEmpty()
        val hitAlbumNorm = album?.normalizeForMatch().orEmpty()
        val albumExact = wantAlbumNorm.isNotBlank() && hitAlbumNorm == wantAlbumNorm

        // A feature credit or an edition tag can lengthen one title and not
        // the other. When the artist and album are exact, that is the same
        // recording — and for album motion artwork it is the same picture
        // either way. Without that anchor the title still has to match.
        val titleOk = title == null || wantTitle.isBlank() ||
            hitTitleNorm == wantTitleNorm ||
            (albumExact && (
                hitTitleNorm.contains(wantTitleNorm) ||
                    wantTitleNorm.contains(hitTitleNorm)
                ))

        val titleArtists = splitArtists(wantArtist)
        val ourArtists = splitArtists(artist.orEmpty())
        val artistOk = artist == null || wantArtist.isBlank() ||
            (titleArtists.isNotEmpty() && ourArtists.isNotEmpty() &&
                titleArtists.all { want -> ourArtists.any { it == want } })

        // Editions and deluxe reissues rename the album without changing the
        // record. Title and artist are still exact, so a matching album whose
        // name merely contains the other is the same release.
        val albumOk = album.isNullOrBlank() || wantAlbum.isNullOrBlank() ||
            hitAlbumNorm == wantAlbumNorm ||
            hitAlbumNorm.contains(wantAlbumNorm) ||
            wantAlbumNorm.contains(hitAlbumNorm)

        return titleOk && artistOk && albumOk
    }
}

/**
 * Case, accents and punctuation all differ between YouTube Music, Apple and
 * Tidal for the same release — "Beyoncé - CRAZY IN LOVE (feat. JAY-Z)" against
 * "Beyonce Crazy in Love feat Jay Z". Fold all three away before comparing.
 */
fun String.normalizeForMatch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

/**
 * One credit string into its individual artists. Every service picks its own
 * separator — commas, ampersands, "feat.", a bare "x" between collaborators —
 * so comparing the joined strings would fail on formatting alone.
 */
fun splitArtists(raw: String): List<String> =
    raw.split(ARTIST_SEPARATORS)
        .map { it.normalizeForMatch() }
        .filter { it.isNotBlank() }

private val ARTIST_SEPARATORS = Regex(
    "(?:\\s*,\\s*|\\s*&\\s*|\\s+×\\s+|\\s+x\\s+|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bwith\\b)",
    RegexOption.IGNORE_CASE,
)
