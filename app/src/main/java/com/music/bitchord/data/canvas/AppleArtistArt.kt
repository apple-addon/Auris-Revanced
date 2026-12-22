package com.music.bitchord.data.canvas

import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.Http
import androidx.compose.ui.graphics.Color
import com.music.bitchord.ui.theme.ArtworkKeyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/**
 * What Apple Music's artist page shows at the top: a hero photograph, usually
 * the artist's title logo drawn over it as a separate image, and for some
 * artists a looping video that stands in for the photograph.
 *
 * [logoUrl] is a transparent PNG, null for the many artists without one;
 * [logoAspect] is its width over its height, so the caller can size it without
 * waiting for the image to decode. [videoUrl] is an HLS playlist.
 *
 * [background] and [accent] are Apple's own colours for the photograph (as
 * ARGB), so the page can be tinted without decoding the image to find them.
 */
@kotlinx.serialization.Serializable
data class AppleArtistArt(
    val heroUrl: String,
    val logoUrl: String?,
    val logoAspect: Float,
    val videoUrl: String?,
    val background: Int,
    val accent: Int,
    /** The colour Apple fills the artist's Play button with; absent for some artists. */
    val keyColor: Int?,
)

/** Apple's colours for this artist, in the form the palette takes. */
fun AppleArtistArt.keyColors() = ArtworkKeyColors(Color(background), Color(accent))

/**
 * Finds [AppleArtistArt] from nothing but an artist's name.
 *
 * Two public, unauthenticated requests: the iTunes search API turns the name
 * into an Apple Music artist id, and the artist's own music.apple.com page
 * carries its header art in the JSON it embeds for hydration. That JSON is not
 * an API Apple publishes, so every step here treats a surprise as "no art" —
 * the YouTube header is always underneath.
 *
 * A search will happily return somebody else, so an answer is only taken when
 * the name Apple gives back is the name that was asked for. Most artists have
 * no logo; those, and every miss, are cached so a revisit costs nothing.
 */
object AppleArtistArtRepository {

    private const val TAG = "AppleArtistArt"
    private const val CACHE_SIZE = 64
    private const val HERO_WIDTH = 1200
    private const val LOGO_WIDTH = 1000
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0 Safari/537.36"

    private const val PREFS = "artist_art"
    private const val KEPT_ON_DEVICE = 200
    private const val FRESH_MS = 3 * 24 * 60 * 60 * 1000L

    private class Entry(val art: AppleArtistArt?, val at: Long = System.currentTimeMillis()) {
        val fresh get() = System.currentTimeMillis() - at in 0..FRESH_MS
    }

    private var prefs: android.content.SharedPreferences? = null

    /** Artists seen before open in their own picture and colours, also after a restart. */
    fun init(context: android.content.Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    }

    /** What an artist is kept under: Apple's id where the page has one, else the name. */
    internal fun keyFor(artistName: String, browseId: String?): String =
        appleId(browseId)?.let { "id:$it" } ?: artistName.normalized()

    internal fun appleId(browseId: String?): String? = browseId
        ?.takeIf { it.startsWith(com.music.bitchord.data.apple.AppleSources.ARTIST_PREFIX) }
        ?.removePrefix(com.music.bitchord.data.apple.AppleSources.ARTIST_PREFIX)
        ?.takeIf { id -> id.isNotEmpty() && id.all { it.isDigit() } }

    /**
     * The header that came with the artist's own page. It is there with the
     * songs, seconds before Apple's web page; that is still read once after it,
     * for the Play button's colour, which only it has.
     */
    fun offer(browseId: String, header: com.music.bitchord.data.apple.AppleArtistHeader) {
        val key = "id:" + (appleId(browseId) ?: return)
        if (known(key) != null) return
        keep(key, Entry(fromPage(header) ?: return, at = 0))
        com.music.bitchord.data.TransitionLog.note { "artist header: came with the page" }
        _updates.value++
    }

    internal fun fromPage(header: com.music.bitchord.data.apple.AppleArtistHeader): AppleArtistArt? {
        if (header.width <= 0 || header.height <= 0) return null
        val background = header.background.toArgb() ?: return null
        val logo = header.logo?.takeIf { header.logoWidth > 0 && header.logoHeight > 0 }
            ?.fill(LOGO_WIDTH, (LOGO_WIDTH.toLong() * header.logoHeight / header.logoWidth).toInt(), "png")
        return AppleArtistArt(
            heroUrl = header.url.fill(HERO_WIDTH, (HERO_WIDTH.toLong() * header.height / header.width).toInt(), "jpg")
                ?: return null,
            logoUrl = logo,
            logoAspect = if (logo != null) header.logoWidth.toFloat() / header.logoHeight else 1f,
            videoUrl = header.video?.takeIf { it.startsWith("http") },
            background = background,
            accent = header.accent.toArgb() ?: background,
            keyColor = null,
        )
    }

    private fun known(key: String): Entry? {
        if (key.isEmpty()) return null
        synchronized(cache) { cache[key] }?.let { return it }
        val kept = prefs?.getString(key, null)?.let(::decode) ?: return null
        synchronized(cache) { cache[key] = kept }
        return kept
    }

    private fun keep(key: String, entry: Entry) {
        synchronized(cache) { cache[key] = entry }
        val store = prefs ?: return
        val edit = store.edit()
        // An arbitrary half goes when it is full: a forgotten artist costs one lookup.
        if (store.all.size >= KEPT_ON_DEVICE) store.all.keys.take(KEPT_ON_DEVICE / 2).forEach { edit.remove(it) }
        edit.putString(key, encode(entry.art, entry.at)).apply()
    }

    @kotlinx.serialization.Serializable
    private class Kept(val at: Long, val art: AppleArtistArt? = null)

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    internal fun encode(art: AppleArtistArt?, at: Long): String =
        json.encodeToString(Kept.serializer(), Kept(at, art))

    private fun decode(text: String): Entry? = decodeArt(text)?.let { (at, art) -> Entry(art, at) }

    internal fun decodeArt(text: String): Pair<Long, AppleArtistArt?>? =
        runCatching { json.decodeFromString(Kept.serializer(), text) }.getOrNull()?.let { it.at to it.art }

    private val cache = object : LinkedHashMap<String, Entry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) =
            size > CACHE_SIZE
    }

    private val _updates = MutableStateFlow(0)

    /**
     * Ticks whenever a lookup settles. The page that asked for the art is not the
     * only thing coloured by it — the bars above and below the page are drawn
     * from outside it — so anything that reads [cached] re-reads on this.
     */
    val updates: StateFlow<Int> = _updates

    /**
     * What is already known for [artistName], without a request — null for a
     * name never looked up *and* for one known to have nothing, which is the
     * same thing to a caller that is only deciding what to draw first.
     */
    fun cached(artistName: String, browseId: String? = null): AppleArtistArt? =
        known(keyFor(artistName, browseId))?.art

    /**
     * The header art for an artist, or null when Apple has none. Never throws.
     * With Apple's own id in [browseId] the name is not searched for: that was
     * a second request ahead of the page itself, and iTunes slows it at will.
     */
    suspend fun artFor(artistName: String, browseId: String? = null): AppleArtistArt? {
        val key = keyFor(artistName, browseId)
        if (key.isEmpty()) return null
        val before = known(key)
        if (before != null && before.fresh) {
            com.music.bitchord.data.TransitionLog.note { "artist header: kept" }
            return before.art
        }
        val asked = System.nanoTime()

        // Null here is a network hiccup, not an answer — only a settled result
        // (including a genuine "no logo") is worth remembering.
        val entry = withContext(Dispatchers.IO) {
            runCatching {
                val id = appleId(browseId)
                if (id != null) get("https://music.apple.com/us/artist/$id")?.let { Entry(parse(it)) }
                else lookup(artistName, key)
            }
                .onFailure { Log.d(TAG, "lookup failed for $artistName: $it") }
                .getOrNull()
        } ?: return before?.art
        com.music.bitchord.data.TransitionLog.note { "artist header: web page read in ${(System.nanoTime() - asked) / 1_000_000} ms" }
        keep(key, entry)
        _updates.value++
        return entry.art
    }

    private fun lookup(artistName: String, key: String): Entry? {
        val search = get(
            "https://itunes.apple.com/search?term=${URLEncoder.encode(artistName, "UTF-8")}" +
                "&entity=musicArtist&limit=5",
        ) ?: return null
        val results = JSONObject(search).optJSONArray("results") ?: JSONArray()
        var page: String? = null
        for (i in 0 until results.length()) {
            val r = results.getJSONObject(i)
            if (r.optString("artistName").normalized() == key) {
                // The link carries the artist's slug; the bare id answers with
                // a redirect to it, one more round trip for the same page.
                page = r.optString("artistLinkUrl").substringBefore('?').takeIf { it.isNotBlank() }
                    ?: r.optLong("artistId").takeIf { it > 0 }?.let { "https://music.apple.com/us/artist/$it" }
                break
            }
        }
        if (page == null) return Entry(null)

        val html = get(page) ?: return null
        return Entry(parse(html))
    }

    private fun parse(html: String): AppleArtistArt? {
        val marker = html.indexOf("id=\"serialized-server-data\"")
        if (marker < 0) return null
        val start = html.indexOf('>', marker) + 1
        val end = html.indexOf("</script>", start)
        if (start <= 0 || end < 0) return null
        val header = findHeader(JSONObject(html.substring(start, end).let { "{\"d\":$it}" }).get("d"))
            ?: return null

        // Absent for most artists: the key is there and null.
        val logo = header.optJSONObject("artistLogo")?.optJSONObject("dictionary")
        val hero = (header.optJSONObject("artwork") ?: header.optJSONObject("colorBackdropArtwork"))
            ?.optJSONObject("dictionary") ?: return null

        val logoW = logo?.optInt("width") ?: 0
        val logoH = logo?.optInt("height") ?: 0
        val heroW = hero.optInt("width").takeIf { it > 0 } ?: return null
        val heroH = hero.optInt("height").takeIf { it > 0 } ?: return null

        val heroUrl = hero.optString("url").fill(
            HERO_WIDTH, (HERO_WIDTH.toLong() * heroH / heroW).toInt(), "jpg",
        ) ?: return null
        val logoUrl = if (logo != null && logoW > 0 && logoH > 0) {
            logo.optString("url").fill(LOGO_WIDTH, (LOGO_WIDTH.toLong() * logoH / logoW).toInt(), "png")
        } else {
            null
        }
        val clip = header.optJSONObject("videoArtwork")?.optJSONObject("dictionary")
            ?.optJSONObject("motionArtistSquare1x1")
        val video = clip?.optString("video")?.takeIf { it.startsWith("http") }
        // The clip is a different picture from the still, with its own colours
        // — the page has to match whichever one is on screen.
        val colours = clip?.optJSONObject("previewFrame")?.takeIf { video != null } ?: hero
        val background = colours.optString("bgColor").toArgb()
            ?: hero.optString("bgColor").toArgb() ?: return null
        val accent = colours.optString("textColor1").toArgb() ?: background
        return AppleArtistArt(
            heroUrl = heroUrl,
            logoUrl = logoUrl,
            logoAspect = if (logoUrl != null) logoW.toFloat() / logoH else 1f,
            videoUrl = video,
            background = background,
            accent = accent,
            keyColor = header.optString("keyColor").toArgb(),
        )
    }

    /** The first object anywhere in [node] that has an `artistLogo` key. */
    private fun findHeader(node: Any?): JSONObject? {
        when (node) {
            is JSONObject -> {
                if (node.has("artistLogo")) return node
                val keys = node.keys()
                while (keys.hasNext()) findHeader(node.opt(keys.next()))?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) findHeader(node.opt(i))?.let { return it }
        }
        return null
    }

    /** Apple's colours are six hex digits with no prefix. */
    private fun String.toArgb(): Int? =
        takeIf { it.length == 6 }?.toIntOrNull(16)?.let { 0xFF000000.toInt() or it }

    private fun String.fill(w: Int, h: Int, format: String): String? {
        if (isBlank() || !contains("{w}")) return null
        return replace("{w}", w.toString())
            .replace("{h}", h.toString())
            .replace("{c}", "bb")
            .replace("{f}", format)
    }

    private fun get(url: String): String? {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.body?.string()
        }
    }

    /** Case, accents and punctuation are not what makes two names different. */
    private fun String.normalized(): String =
        java.text.Normalizer.normalize(lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .filter { it.isLetterOrDigit() }
}
