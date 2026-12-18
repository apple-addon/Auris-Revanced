package com.music.bitchord.playback

/**
 * The cache-key suffix for a source-backed track's rendition.
 *
 * An explicit quality-upgrade marker or per-item `rend` wins; otherwise the
 * track keeps the rendition it was opened as. Lossless keeps the historical
 * plain key (no suffix), so existing warm entries stay valid.
 */
internal fun sourceRenditionCacheTag(qTag: String?, uriRend: String?, heldTag: String): String? =
    qTag ?: uriRend ?: heldTag.takeUnless { it == "lossless" }
