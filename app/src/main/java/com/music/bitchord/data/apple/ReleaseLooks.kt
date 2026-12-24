package com.music.bitchord.data.apple

import com.music.bitchord.data.model.ShelfItem

/**
 * How the album and playlist pages behind the cards seen so far look: their
 * tall picture, their moving cover and their colour.
 *
 * The addon sends these with every card, but a search row, a link or a saved
 * shortcut carries only a title and a square cover, so its page opened on
 * that square over black and changed once its own answer came (user,
 * 2026-12-16). Every Apple card leaves its look here as it is read; the page
 * starts from it whichever way it is opened.
 */
object ReleaseLooks {
    data class Look(
        val heroUrl: String?,
        val heroIsEditorial: Boolean,
        /** The page's colour, "#RRGGBB"; null with [colourless] false is "not told". */
        val pageColour: String?,
        /** Apple has no colour for this cover: it has to be read off the cover. */
        val colourless: Boolean,
        val motionUrl: String?,
        val motionTallUrl: String?,
        val motionPreviewUrl: String?,
        val motionTallPreviewUrl: String?,
        /** The cover's own colour as Apple publishes it: light mode's page is made from it. */
        val artworkColour: String? = null,
        /** The page itself has said what header it has; a card can leave it out. */
        val answered: Boolean = false,
    )

    /** An album or playlist page, Apple's or the listener's library copy. */
    fun isRelease(browseId: String?): Boolean = browseId != null && (
        browseId.startsWith(AppleSources.ALBUM_PREFIX) ||
            browseId.startsWith(AppleSources.CPAGE_PREFIX) ||
            browseId.startsWith(AppleSources.LIB_ALBUM_PREFIX) ||
            browseId.startsWith(AppleSources.PAGE_PREFIX)
        )

    private const val MAX = 1500

    private val looks = object : LinkedHashMap<String, Look>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Look>) = size > MAX
    }

    fun of(browseId: String?): Look? = browseId?.let { synchronized(looks) { looks[it] } }

    /** Fields a thinner card leaves out never erase what a fuller one said. */
    fun remember(browseId: String?, look: Look) {
        if (browseId.isNullOrEmpty() || !tells(look)) return
        synchronized(looks) {
            val old = looks[browseId]
            looks[browseId] = if (old == null) look else Look(
                heroUrl = if (look.heroIsEditorial || !old.heroIsEditorial) look.heroUrl ?: old.heroUrl else old.heroUrl,
                heroIsEditorial = look.heroIsEditorial || old.heroIsEditorial,
                pageColour = look.pageColour ?: old.pageColour,
                colourless = (look.pageColour ?: old.pageColour) == null && (look.colourless || old.colourless),
                motionUrl = look.motionUrl ?: old.motionUrl,
                motionTallUrl = look.motionTallUrl ?: old.motionTallUrl,
                motionPreviewUrl = look.motionPreviewUrl ?: old.motionPreviewUrl,
                motionTallPreviewUrl = look.motionTallPreviewUrl ?: old.motionTallPreviewUrl,
                artworkColour = look.artworkColour ?: old.artworkColour,
                answered = look.answered || old.answered,
            )
        }
    }

    /** Leaves [item]'s look for the page it opens. */
    fun remember(item: ShelfItem) {
        if (!isRelease(item.browseId)) return
        remember(
            item.browseId,
            look(
                hero = item.detailHeroArtworkUrl,
                heroIsEditorial = item.heroIsEditorial,
                pageColour = item.pageBackgroundColor,
                motion = item.motionArtworkUrl,
                motionTall = item.motionTallUrl,
                motionPreview = item.motionPreviewUrl,
                motionTallPreview = item.motionTallPreviewUrl,
                artworkColour = item.artworkBgColor,
            ),
        )
    }

    /**
     * Whether the page's colour can be read off its cover without waiting for
     * the page's own answer. Only for catalogue pages: a library row can lack
     * a colour its page then has.
     */
    fun readsOwnColour(browseId: String): Boolean =
        (browseId.startsWith(AppleSources.ALBUM_PREFIX) || browseId.startsWith(AppleSources.CPAGE_PREFIX)) &&
            of(browseId)?.colourless == true

    /**
     * An album or playlist whose header is not known yet. It may turn out to
     * be the tall one, so its square cover waits for the answer. A row of the
     * library tells the page's colour and no more: the square cover stood
     * there, went, and the tall one came (2026-12-24). A listener's shared
     * playlist (pl.u-) never has one.
     */
    fun headerUnknown(browseId: String): Boolean =
        (
            browseId.startsWith(AppleSources.ALBUM_PREFIX) ||
                browseId.startsWith(AppleSources.CPAGE_PREFIX + "pl.") &&
                !browseId.startsWith(AppleSources.CPAGE_PREFIX + "pl.u-")
            ) && of(browseId).let { it == null || !it.answered && it.heroUrl == null && it.motionTallUrl == null }

    /**
     * Whether a page's header is the full-width 3:4 one. Apple's rule: the
     * release has a tall clip, or a tall picture made for its page. Every
     * album also has a `superHeroTall` (crop code SHT), which is only its
     * square cover stretched by a machine for shelf cards; Apple's album page
     * shows the plain cover then.
     */
    fun tallHeader(album: Boolean, heroUrl: String?, heroIsEditorial: Boolean, motionTallUrl: String?): Boolean =
        motionTallUrl != null ||
            heroIsEditorial && heroUrl != null && !(album && CARD_CROP.containsMatchIn(heroUrl))

    private val CARD_CROP = Regex("""/\d+x\d+SHT\.""")

    private val FULL_TALL = Regex("""/1200x1600(?=[a-z]{0,3}\.(?:jpg|jpeg|png|webp)(?:$|\?))""")

    /**
     * The page's tall picture at a sixth of its size (about 50 KB, not 320),
     * for fetching before the page is opened and showing until the full one
     * is in. Null for a picture that is not Apple's 3:4 page header.
     */
    fun smallTall(url: String?): String? =
        url?.takeIf { it.contains("mzstatic.com") && FULL_TALL.containsMatchIn(it) }
            ?.let { FULL_TALL.replace(it, "/450x600") }

    private fun tells(look: Look) =
        look.heroUrl != null || look.pageColour != null || look.motionUrl != null || look.motionTallUrl != null || look.answered

    /**
     * A look from the addon's fields. A card that names only its moving cover
     * still has the page's tall picture: the clip's first frame, which the
     * addon sends at 1000 px for cards and at 1200x1600 for the page.
     */
    fun look(
        hero: String?,
        heroIsEditorial: Boolean,
        pageColour: String?,
        motion: String?,
        motionTall: String?,
        motionPreview: String?,
        motionTallPreview: String?,
        artworkColour: String? = null,
    ): Look {
        val frame = motionTallPreview
            // Only while the page's own picture is not known.
            ?.takeIf { motionTall != null && hero == null }
            ?.replace("/1000x1000bb.", "/1200x1600bb.")
        val editorial = heroIsEditorial && hero != null
        // A card can move to another clip than its page does (Bollywood Hits:
        // a black card, a blue page). The page's still is then not the clip's
        // first frame, and the page waits for its own clip.
        val otherClip = hero != null && motionTallPreview != null &&
            hero.substringBeforeLast('/') != motionTallPreview.substringBeforeLast('/')
        return Look(
            heroUrl = if (editorial) hero else frame ?: hero,
            heroIsEditorial = editorial || frame != null,
            pageColour = pageColour?.takeIf { it.isNotBlank() },
            // The addon names the square cover as the page's picture only
            // after looking for Apple's colour, so none here means none.
            colourless = pageColour.isNullOrBlank() && hero != null && !editorial && frame == null,
            motionUrl = motion,
            motionTallUrl = motionTall.takeUnless { otherClip },
            motionPreviewUrl = motionPreview,
            motionTallPreviewUrl = motionTallPreview.takeUnless { otherClip },
            // A moving cover brings its own type colour, which can turn the
            // light page dark: only the page's answer has it.
            artworkColour = artworkColour?.takeIf { it.isNotBlank() && motion == null && motionTall == null },
        )
    }
}
