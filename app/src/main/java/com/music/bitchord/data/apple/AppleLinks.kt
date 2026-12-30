package com.music.bitchord.data.apple

import com.music.bitchord.data.model.AppleEditorialDestination
import java.net.URI
import java.net.URLDecoder

/** The prefix for a typed Apple editorial destination stored in a browse id. */
internal const val APPLE_DESTINATION_BROWSE_PREFIX = "apple:destination:"

/** What an Apple Music link opens inside the app. */
internal sealed interface AppleLinkTarget {
    /** A typed Apple page: room, grouping, charts or the concerts hub. */
    data class Destination(val destination: AppleEditorialDestination) : AppleLinkTarget

    /** An ordinary in-app page with its own browse-id prefix. */
    data class Page(val browseId: String) : AppleLinkTarget

    /** The app's own Replay page. */
    data object Replay : AppleLinkTarget
}

/** The browse id an [AppleEditorialDestination] is stored under. */
internal fun AppleEditorialDestination.browseId(): String = buildString {
    append(APPLE_DESTINATION_BROWSE_PREFIX)
    append(kind)
    append(':')
    append(id)
    append(':')
    append(popId)
    if (geo.isNotBlank()) append(':').append(geo)
}

/** The destination behind a typed destination browse id, or null for any other id. */
internal fun appleDestinationFromBrowseId(browseId: String): AppleEditorialDestination? {
    if (!browseId.startsWith(APPLE_DESTINATION_BROWSE_PREFIX)) return null
    val parts = browseId.removePrefix(APPLE_DESTINATION_BROWSE_PREFIX).split(':')
    val kind = parts.getOrNull(0).orEmpty()
    if (kind.isBlank()) return null
    return AppleEditorialDestination(
        kind = kind,
        id = parts.getOrNull(1).orEmpty(),
        popId = parts.getOrNull(2).orEmpty(),
        geo = parts.getOrNull(3).orEmpty(),
    )
}

/** The browse id a parsed link opens, when it has one. */
internal fun AppleLinkTarget.browseId(): String? = when (this) {
    is AppleLinkTarget.Page -> browseId
    is AppleLinkTarget.Destination -> if (destination.kind == "room") {
        AppleSources.MULTIROOM_PREFIX + destination.id
    } else {
        destination.browseId()
    }
    AppleLinkTarget.Replay -> null
}

/**
 * Splits an Apple link into the in-app route it opens, or the external URL it
 * must keep when the app has no page for it.
 *
 * Uses the same link shapes as the addon's `_editorial_destination`: the
 * concerts hub, collection rooms (`?fcId=`), groupings, chart links, plus the
 * app's own multi-room, curator and playlist pages, its Replay page and the
 * legacy WebObjects `viewMultiRoom?fcId=` room links Apple still publishes on
 * editorial heroes.
 */
internal fun appleLinkRoute(
    url: String?,
    keepExternal: (String) -> Boolean,
): Pair<String?, String?> {
    val raw = url?.trim().orEmpty()
    if (raw.isEmpty()) return null to null
    return when (val target = parseAppleLinkTarget(raw)) {
        is AppleLinkTarget.Page -> target.browseId to null
        is AppleLinkTarget.Destination -> target.browseId() to null
        AppleLinkTarget.Replay -> null to AppleSources.REPLAY_URL
        null -> null to raw.takeIf(keepExternal)
    }
}

/** What a link tapped or shared from outside the app opens. */
internal sealed interface SharedAppleLink {
    data class Opens(val target: AppleLinkTarget) : SharedAppleLink

    /** One song: it plays. [albumId] and [words] are for an addon that cannot look a song up by its number. */
    data class OneSong(val id: String, val albumId: String?, val words: String) : SharedAppleLink
}

/** Like [parseAppleLinkTarget], plus the albums, artists, songs and stations people share. */
internal fun parseSharedAppleLink(url: String?): SharedAppleLink? {
    parseAppleLinkTarget(url)?.let { return SharedAppleLink.Opens(it) }
    val uri = runCatching { URI(url?.trim().orEmpty()) }.getOrNull() ?: return null
    val host = uri.host?.lowercase()?.removePrefix("geo.") ?: return null
    if (host != "music.apple.com" && host != "itunes.apple.com") return null
    val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        .let { if (it.firstOrNull()?.length == 2) it.drop(1) else it }
    val id = parts.drop(1).lastOrNull()?.removePrefix("id") ?: return null
    fun page(prefix: String) =
        id.takeIf(DIGITS::matches)?.let { SharedAppleLink.Opens(AppleLinkTarget.Page(prefix + it)) }
    val named = parts.getOrNull(1)?.takeIf { parts.size > 2 }.orEmpty().replace('-', ' ').trim()
    return when (parts.first().lowercase()) {
        // "?i=" is the song somebody shared, out of the album the link names.
        "album" -> parseQuery(uri.rawQuery)["i"]?.trim()?.takeIf(DIGITS::matches)
            ?.let { SharedAppleLink.OneSong(it, id.takeIf(DIGITS::matches), named) }
            ?: page(AppleSources.ALBUM_PREFIX)
        "artist" -> page(AppleSources.ARTIST_PREFIX)
        "music-video" -> page(AppleSources.MUSIC_VIDEO_PREFIX)
        "station" -> id.takeIf { it.startsWith("ra.") }
            ?.let { SharedAppleLink.Opens(AppleLinkTarget.Page(AppleSources.STATION_PREFIX + it)) }
        "song" -> id.takeIf(DIGITS::matches)?.let { SharedAppleLink.OneSong(it, null, named) }
        else -> null
    }
}

/** Parses an Apple Music web link into the page this app draws for it. */
internal fun parseAppleLinkTarget(url: String?): AppleLinkTarget? {
    val raw = url?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val uri = runCatching { URI(raw) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
    if (host == "replay.music.apple.com") return AppleLinkTarget.Replay
    if (host != "music.apple.com" && host != "itunes.apple.com") return null

    val path = uri.path.orEmpty()
    val lowerPath = path.lowercase()
    val trimmedLower = lowerPath.trimEnd('/')
    val query = parseQuery(uri.rawQuery)
    fun param(name: String): String = query[name.lowercase()].orEmpty().trim()

    if (REPLAY_PATH.matches(trimmedLower)) return AppleLinkTarget.Replay
    if (CONCERTS_PATH.matches(path)) {
        return AppleLinkTarget.Destination(AppleEditorialDestination(kind = "concerts"))
    }

    ROOM_PATH.find(path)?.let { match ->
        return AppleLinkTarget.Destination(
            AppleEditorialDestination(kind = "room", id = match.groupValues[1]),
        )
    }
    if (trimmedLower.endsWith("/viewmultiroom")) {
        val roomId = param("fcId")
        if (DIGITS.matches(roomId)) {
            return AppleLinkTarget.Destination(
                AppleEditorialDestination(kind = "room", id = roomId),
            )
        }
    }
    CURATOR_PATH.find(path)?.let { match ->
        return AppleLinkTarget.Page(AppleSources.CURATOR_PREFIX + match.groupValues[1])
    }
    playlistId(path)?.let { id ->
        val browseId = if (id.startsWith("pl.u-")) {
            AppleSources.PAGE_PREFIX + id
        } else {
            AppleSources.CPAGE_PREFIX + id
        }
        return AppleLinkTarget.Page(browseId)
    }

    if (lowerPath.contains("/collection/")) {
        val roomId = param("fcId")
        if (DIGITS.matches(roomId)) {
            return AppleLinkTarget.Destination(
                AppleEditorialDestination(kind = "room", id = roomId),
            )
        }
    }
    if (trimmedLower.endsWith("/viewgrouping") || trimmedLower.endsWith("/viewgenre")) {
        val groupingId = param("id")
        if (DIGITS.matches(groupingId)) {
            return AppleLinkTarget.Destination(
                AppleEditorialDestination(kind = "grouping", id = groupingId),
            )
        }
    }
    if (trimmedLower.endsWith("/viewfeature")) {
        val featureId = param("id")
        if (DIGITS.matches(featureId)) {
            return AppleLinkTarget.Destination(
                AppleEditorialDestination(kind = "feature", id = featureId),
            )
        }
    }
    if (VIEW_TOP_ENDINGS.any { trimmedLower.endsWith(it) }) {
        val genreId = param("genreId")
        if (DIGITS.matches(genreId)) {
            val popId = param("popId").takeIf(DIGITS::matches).orEmpty()
            return AppleLinkTarget.Destination(
                AppleEditorialDestination(kind = "charts", id = genreId, popId = popId),
            )
        }
    }
    return null
}

private val DIGITS = Regex("""\d{1,20}""")
private val REPLAY_PATH = Regex("""^/(?:[a-z]{2}/)?replay$""", RegexOption.IGNORE_CASE)
private val CONCERTS_PATH = Regex("""^/(?:[a-z]{2}/)?concerts/?$""", RegexOption.IGNORE_CASE)
private val ROOM_PATH = Regex("""(?:^|/)(?:multi-room|room)/(\d{1,20})(?:/|$)""", RegexOption.IGNORE_CASE)
private val CURATOR_PATH = Regex("""(?:^|/)curator/(?:[^/]+/)?(\d{1,20})(?:/|$)""", RegexOption.IGNORE_CASE)
private val PLAYLIST_ID = Regex("""pl\.[A-Za-z0-9._-]+""")
private val VIEW_TOP_ENDINGS = listOf("/viewtop", "/viewtoptenslist", "/viewtopfifty")

private fun playlistId(path: String): String? {
    val segments = path.split('/').filter { it.isNotEmpty() }
    val index = segments.indexOfFirst { it.equals("playlist", ignoreCase = true) }
    if (index < 0) return null
    return segments.drop(index + 1).firstOrNull { PLAYLIST_ID.matches(it) }
}

private fun parseQuery(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    val out = linkedMapOf<String, String>()
    for (part in raw.split('&')) {
        if (part.isEmpty()) continue
        val rawKey = part.substringBefore('=')
        val rawValue = if ('=' in part) part.substringAfter('=') else ""
        val key = runCatching { URLDecoder.decode(rawKey, "UTF-8") }.getOrDefault(rawKey)
        val value = runCatching { URLDecoder.decode(rawValue, "UTF-8") }.getOrDefault(rawValue)
        out.putIfAbsent(key.lowercase(), value)
    }
    return out
}
