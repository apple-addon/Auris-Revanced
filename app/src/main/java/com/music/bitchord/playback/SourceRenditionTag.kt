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

/**
 * The version a source-backed track's cache [key] stands for, [base] being the track's part of it. What is fetched
 * into a file has to be that version, whatever the setting or the address says by then. An upgrade's file is lossless.
 */
internal fun renditionOfKey(key: String, base: String): String? = when {
    key == base -> "lossless"
    !key.startsWith("$base#") -> null
    else -> key.removePrefix("$base#").let { if (it.startsWith("hifi")) "lossless" else it }
}

/**
 * The [query] of a source-backed track's address, asking for the version [rend], or for the setting's when null.
 *
 * The mark of an upgrade ([QualityUpgrade.MARKER]) names a file of its own and goes with the version it was made
 * for. Left in, Dolby and lossless were written into one file: a song that had begun in low quality played the
 * wrong version after a tap on the badge, or stopped with a decoding error (2026-12-30).
 */
internal fun queryWithRendition(query: String?, rend: String?): String? =
    (query.orEmpty().split('&').filterNot { it.isEmpty() || it.startsWith("rend=") || it.startsWith("${QualityUpgrade.MARKER}=hifi") } +
        listOfNotNull(rend?.let { "rend=$it" })).joinToString("&").ifEmpty { null }
