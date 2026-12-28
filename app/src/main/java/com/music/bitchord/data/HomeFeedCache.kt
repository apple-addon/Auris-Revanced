package com.music.bitchord.data

import android.content.Context
import com.music.bitchord.data.model.HomeChip
import com.music.bitchord.data.model.HomeHeader
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * The home page as it last stood, kept on disk between launches.
 *
 * A cold start used to draw a skeleton until the network answered: about a
 * second for YouTube Music's feed, and several for Spotify's, which needs a
 * token first. The page the listener saw last time is a better first frame
 * than a skeleton, so it is drawn from here while the fresh feed is fetched,
 * and the fresh feed replaces it when it lands — the same in-place swap a
 * pull to refresh makes.
 *
 * Kept per catalogue (one file each) and per listener: a page read for one
 * account is never drawn for another. The listener is whatever the caller
 * names as the page's owner (on Spotify, the Spotify session as well as the
 * Google one) and is stored only as a hash. A copy older than [MAX_AGE_MS] is not
 * used, because a home page that old is not "last time" any more.
 *
 * Only the whole page is kept. A chip narrows the page by asking Spotify a
 * different question, and drawing the whole page under a chip would be
 * drawing the wrong answer.
 */
object HomeFeedCache {

    /** What a cached page holds: the shelves in feed order, and the header above them. */
    data class Snapshot(
        val shelves: List<HomeShelf>,
        val header: HomeHeader? = null,
    )

    /** How old a kept page may be and still be drawn. */
    const val MAX_AGE_MS = 24 * 60 * 60 * 1000L

    /**
     * Bumped when a kept page starts carrying something the old shape cannot
     * reconstruct. A cached row is a first frame, not a document: drawing one
     * that lacks the new editorial hero would reopen a page on the old
     * printed square until the network answered.
     */
    private const val CACHE_VERSION = 4

    private fun file(context: Context, catalogue: String) =
        File(context.filesDir, "bitchord_home_${catalogue.lowercase()}.json")

    /**
     * The page kept for [catalogue] and [listener], or null when there is none
     * that may be drawn. Reads a file: call it off the main thread.
     */
    fun load(
        context: Context,
        catalogue: String,
        listener: String?,
        now: Long = System.currentTimeMillis(),
    ): Snapshot? {
        val file = file(context, catalogue)
        if (!file.isFile) return null
        return runCatching { decode(file.readText(), listener, now) }.getOrNull()
    }

    /** Keeps [snapshot] for the next launch. Writes a file: call it off the main thread. */
    fun save(
        context: Context,
        catalogue: String,
        listener: String?,
        snapshot: Snapshot,
        now: Long = System.currentTimeMillis(),
    ) {
        if (snapshot.shelves.isEmpty()) return
        // One writer at a time: a load and an overlapping refresh can both
        // save, and they share the temporary file. Writes are rare and small,
        // so one lock for both catalogues is enough.
        synchronized(this) { write(context, catalogue, listener, snapshot, now) }
    }

    private fun write(context: Context, catalogue: String, listener: String?, snapshot: Snapshot, now: Long) {
        runCatching {
            val target = file(context, catalogue)
            // Written aside under a unique name and moved into place, so a
            // process that dies halfway through cannot leave a half page for
            // the next launch and overlapping writers cannot share a temp file.
            writeTextAtomically(target, encode(snapshot, listener, now))
        }
    }

    internal fun encode(snapshot: Snapshot, listener: String?, now: Long): String =
        JSONObject()
            .put("version", CACHE_VERSION)
            .put("savedAt", now)
            .put("listener", listenerKey(listener))
            .put("shelves", JSONArray().apply { snapshot.shelves.forEach { put(it.toJson()) } })
            .apply { snapshot.header?.let { put("header", it.toJson()) } }
            .toString()

    internal fun decode(text: String, listener: String?, now: Long): Snapshot? {
        val root = JSONObject(text)
        if (root.optInt("version", 0) != CACHE_VERSION) return null
        val savedAt = root.optLong("savedAt", 0L)
        if (now - savedAt !in 0 until MAX_AGE_MS) return null
        if (root.optString("listener") != listenerKey(listener)) return null
        val array = root.optJSONArray("shelves") ?: return null
        val shelves = (0 until array.length()).mapNotNull { array.optJSONObject(it)?.toShelf() }
        if (shelves.isEmpty()) return null
        return Snapshot(shelves, root.optJSONObject("header")?.toHeader())
    }

    /** The listener, as something that can be compared but not read back. */
    private fun listenerKey(listener: String?): String =
        MessageDigest.getInstance("SHA-256")
            .digest((listener ?: "guest").toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun HomeShelf.toJson(): JSONObject = JSONObject()
        .put("title", title)
        .put("subtitle", subtitle)
        .putOpt("moreBrowseId", moreBrowseId)
        .putOpt("moreParams", moreParams)
        .put("layout", layout)
        .put("items", items.toJson())

    private fun JSONObject.toShelf(): HomeShelf? {
        val title = optString("title").takeIf { it.isNotBlank() } ?: return null
        val items = optJSONArray("items")?.toItems().orEmpty()
        if (items.isEmpty()) return null
        return HomeShelf(
            title = title,
            items = items,
            subtitle = optString("subtitle"),
            moreBrowseId = optStringOrNull("moreBrowseId"),
            moreParams = optStringOrNull("moreParams"),
            layout = optString("layout"),
        )
    }

    private fun List<ShelfItem>.toJson(): JSONArray = JSONArray().also { array ->
        forEach { item ->
            array.put(
                JSONObject()
                    .put("title", item.title)
                    .put("subtitle", item.subtitle)
                    .putOpt("thumbnailUrl", item.thumbnailUrl)
                    .putOpt("videoId", item.videoId)
                    .putOpt("browseId", item.browseId)
                    .putOpt("year", item.year)
                    .putOpt("popularity", item.popularity)
                    .putOpt("externalUrl", item.externalUrl)
                    .putOpt("heroArtworkUrl", item.heroArtworkUrl)
                    .putOpt("heroWideArtworkUrl", item.heroWideArtworkUrl)
                    .put("heroIsEditorial", item.heroIsEditorial)
                    .putOpt("detailHeroArtworkUrl", item.detailHeroArtworkUrl)
                    .putOpt("pageBackgroundColor", item.pageBackgroundColor)
                    .putOpt("artworkBgColor", item.artworkBgColor)
                    .put("badge", item.badge)
                    .put("cardNote", item.cardNote)
                    .put("description", item.description)
                    .putOpt("stationId", item.stationId)
                    .put("isLive", item.isLive)
                    .put("editorialType", item.editorialType)
                    .put("heroKind", item.heroKind)
                    // Motion too: a card restored from here without it stood
                    // still until the network copy replaced it.
                    .putOpt("motionArtworkUrl", item.motionArtworkUrl)
                    .putOpt("motionTallUrl", item.motionTallUrl)
                    .putOpt("motionPreviewUrl", item.motionPreviewUrl)
                    .putOpt("motionTallPreviewUrl", item.motionTallPreviewUrl)
                    .put("motionInLists", item.motionInLists)
                    .put("designTag", item.designTag)
                    .put("footerTitle", item.footerTitle)
                    .putOpt("footerArtworkUrl", item.footerArtworkUrl)
                    .putOpt("dateAdded", item.dateAdded),
            )
        }
    }

    private fun JSONArray.toItems(): List<ShelfItem> = (0 until length()).mapNotNull { index ->
        val item = optJSONObject(index) ?: return@mapNotNull null
        ShelfItem(
            title = item.optString("title"),
            subtitle = item.optString("subtitle"),
            thumbnailUrl = item.optStringOrNull("thumbnailUrl"),
            videoId = item.optStringOrNull("videoId"),
            browseId = item.optStringOrNull("browseId"),
            year = if (item.has("year")) item.optInt("year") else null,
            popularity = if (item.has("popularity")) item.optInt("popularity") else null,
            externalUrl = item.optStringOrNull("externalUrl"),
            heroArtworkUrl = item.optStringOrNull("heroArtworkUrl"),
            heroWideArtworkUrl = item.optStringOrNull("heroWideArtworkUrl"),
            heroIsEditorial = item.optBoolean("heroIsEditorial"),
            detailHeroArtworkUrl = item.optStringOrNull("detailHeroArtworkUrl"),
            pageBackgroundColor = item.optStringOrNull("pageBackgroundColor"),
            artworkBgColor = item.optStringOrNull("artworkBgColor"),
            badge = item.optString("badge"),
            cardNote = item.optString("cardNote"),
            description = item.optString("description"),
            stationId = item.optStringOrNull("stationId"),
            isLive = item.optBoolean("isLive"),
            editorialType = item.optString("editorialType"),
            heroKind = item.optString("heroKind"),
            motionArtworkUrl = item.optStringOrNull("motionArtworkUrl"),
            motionTallUrl = item.optStringOrNull("motionTallUrl"),
            motionPreviewUrl = item.optStringOrNull("motionPreviewUrl"),
            motionTallPreviewUrl = item.optStringOrNull("motionTallPreviewUrl"),
            motionInLists = item.optBoolean("motionInLists"),
            designTag = item.optString("designTag"),
            footerTitle = item.optString("footerTitle"),
            footerArtworkUrl = item.optStringOrNull("footerArtworkUrl"),
            dateAdded = item.optStringOrNull("dateAdded"),
        )
    }

    private fun HomeHeader.toJson(): JSONObject = JSONObject()
        .putOpt("greeting", greeting)
        .put("shortcuts", shortcuts.toJson())
        .put("chips", JSONArray().apply { chips.forEach { put(it.toJson()) } })
        .put("chip", chip)

    private fun JSONObject.toHeader(): HomeHeader = HomeHeader(
        greeting = optStringOrNull("greeting"),
        shortcuts = optJSONArray("shortcuts")?.toItems().orEmpty(),
        chips = optJSONArray("chips")?.toChips().orEmpty(),
        chip = optString("chip"),
    )

    private fun HomeChip.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("label", label)
        .put("subChips", JSONArray().apply { subChips.forEach { put(it.toJson()) } })

    private fun JSONArray.toChips(): List<HomeChip> = (0 until length()).mapNotNull { index ->
        val chip = optJSONObject(index) ?: return@mapNotNull null
        HomeChip(
            id = chip.optString("id"),
            label = chip.optString("label"),
            subChips = chip.optJSONArray("subChips")?.toChips().orEmpty(),
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
}
