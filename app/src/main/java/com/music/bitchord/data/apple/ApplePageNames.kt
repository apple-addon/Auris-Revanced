package com.music.bitchord.data.apple

import com.music.bitchord.data.model.BrowseItem
import java.text.Normalizer
import java.util.Locale

/** Whom an Apple song is by, as its entry in the catalogue names them. */
@kotlinx.serialization.Serializable
data class AppleArtistRef(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("name") val name: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
)

/**
 * Finds the page of an artist or album that is known by name only. Nothing rather than
 * a stranger's: it has to be called exactly that, and an album has to be by the same people.
 */
internal object ApplePageNames {
    private val ACCENTS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val REST = Regex("[^\\p{L}\\p{N}\\p{M}]+")

    /** Without case, accents, spaces and signs; the vowel signs of Hindi and Urdu stay. */
    fun plain(text: String): String {
        val low = text.lowercase(Locale.ROOT)
        return Normalizer.normalize(low, Normalizer.Form.NFKD).replace(ACCENTS, "").replace(REST, "").ifEmpty { low.trim() }
    }

    fun same(a: String, b: String): Boolean = plain(a) == plain(b)

    fun pick(rows: List<BrowseItem>, name: String, by: String?): BrowseItem? {
        val called = rows.filter { same(it.title, name) }
        val credit = by?.let(::plain)?.takeIf { it.isNotEmpty() } ?: return called.firstOrNull()
        return called.firstOrNull { row -> plain(row.subtitle).let { credit in it || (it.isNotEmpty() && it in credit) } }
    }
}

/** The page of the album and of the first artist, when the server names them. */
internal val AppleItem.albumPage: String?
    get() = albumID?.takeIf { it.isNotBlank() }?.let { AppleSources.ALBUM_PREFIX + it }

internal val AppleItem.artistPage: String?
    get() = artists.firstOrNull { it.id.isNotBlank() }?.let { AppleSources.ARTIST_PREFIX + it.id }
