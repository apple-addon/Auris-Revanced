package com.music.bitchord.playback

/**
 * YouTube's own Opus copy of a recording, for the version aligner.
 *
 * Lining up two cuts of a song means reading the audio of both, and the
 * lightest copy of each is YouTube's Opus. Playback may deliberately use a
 * source substitute (such as an addon) or a lossless upgrade, and those cache
 * entries are not interchangeable with the one this marker writes: asking for
 * YouTube Opus explicitly keeps the bytes it fetches separate from whatever
 * the listener is hearing.
 */
object OpusCopySource {
    const val OPUS_QUERY_PARAMETER = "opus_copy"

    /**
     * A private playback URI for reads nobody hears.
     *
     * A normal `watch?v=` URI is allowed to reuse the source race already
     * pinned for audible playback. That is exactly the wrong thing for the
     * explicit Opus request: its independently cached copy must be YouTube
     * Opus, even while playback is an addon or a lossless upgrade.
     */
    fun opusUri(videoId: String): String = "bitchord://watch?v=$videoId&$OPUS_QUERY_PARAMETER=1"

    fun requestsYouTubeOpus(marker: String?): Boolean = marker == "1"

    /**
     * Whether a track's URI has bytes worth fetching for a copy.
     *
     * A local file has no stream to fetch and is already whole; a content URI
     * is a document handed over by the platform, not an address the cache can
     * pull from with the source's own headers. Everything else is fetchable,
     * including the app's own `bitchord://` addresses, which is how an
     * addon-served track is reached.
     */
    fun schemeIsFetchable(scheme: String?): Boolean = scheme != "file" && scheme != "content"
}
