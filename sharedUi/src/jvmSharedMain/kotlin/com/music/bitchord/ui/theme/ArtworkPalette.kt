package com.music.bitchord.ui.theme

import com.music.bitchord.data.model.MINI_ART_PX
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.ImageBitmap
import coil3.compose.LocalPlatformContext
import com.music.bitchord.ui.graphics.ColorUtils
import com.music.bitchord.ui.graphics.Swatch
import com.music.bitchord.ui.graphics.forPixelAccess
import com.music.bitchord.ui.graphics.paletteSwatches
import com.music.bitchord.ui.graphics.toImageBitmap
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.player.DefaultNowPlayingPalette
import com.music.bitchord.ui.player.NowPlayingPalette
import com.music.bitchord.ui.player.computeNowPlayingPalette
import com.music.bitchord.ui.motion.AppMotion
import com.music.bitchord.ui.motion.rememberMotionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * The colours an album, playlist or artist page paints itself in.
 *
 * Apple Music's release pages are not one design tinted five ways — the whole
 * page is derived from the sleeve, down to which grey the metadata line is. So
 * rather than hand callers a raw swatch and let each of them guess, this is the
 * finished set: a page tint, an accent that is legible *on that tint*, and the
 * two text colours and hairline that go with them.
 *
 * Every value is theme-aware. The same sleeve yields a near-black tint in dark
 * mode and a pale wash of the same hue in light mode, which is the only way the
 * pages stay readable when the app's theme disagrees with the artwork's.
 */
@Immutable
data class ArtworkPalette(
    /** The page's background wash. */
    val background: Color,
    /**
     * The colour the artwork's own bottom edge blurs down to.
     *
     * A blur wide enough to lose the picture leaves the mean of what it
     * sampled, so a page that starts from this colour where the artwork stops
     * reads as that blur carrying on rather than as a second surface beginning.
     * Lighter than [background]. A detail page is this colour, flat, all the
     * way down.
     */
    val wash: Color,
    /** Fill for the glass buttons and chips that sit on [background]. */
    val elevated: Color,
    /** The artwork's own colour, contrast-corrected — titles, icons, Play. */
    val accent: Color,
    val onBackground: Color,
    val onBackgroundVariant: Color,
    val divider: Color,
)

/**
 * Colours that came with the artwork rather than from decoding it — Apple
 * Music publishes a background and a text colour for every artist photograph.
 */
@Immutable
data class ArtworkKeyColors(val background: Color, val accent: Color)

/**
 * Pulls [ArtworkPalette] out of the artwork at [imageUrl], or out of
 * [keyColors] when the source already supplied them and there is nothing to
 * decode.
 *
 * Artwork that has already been read once is tinted on the very first frame,
 * off [seedCache] — a sheet opened from a page it shares a cover with, or a
 * page opened twice, has nothing to wait for and nothing to fade. Only a sleeve
 * genuinely being seen for the first time starts from the theme's own colours
 * and warms into the artwork's, so it never flashes a placeholder tint.
 * "Reduce animation" turns that crossfade into a cut.
 */
@Composable
fun rememberArtworkPalette(
    imageUrl: String?,
    dark: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f,
    /**
     * The artwork size to read, which should be whichever one the surface
     * already has on screen, matching the backdrop drawn from it.
     *
     * A quantiser cares about a thumbnail's resolution no more than a blur
     * does, so the only thing this choice decides is whether the read comes
     * out of the cache or off the network.
     */
    artPx: Int = CARD_ART_PX,
    keyColors: ArtworkKeyColors? = null,
    /**
     * False hands back the colours as soon as they are read, unfaded, for a
     * caller that runs its own single fade (two chained fades step visibly).
     */
    animate: Boolean = true,
): ArtworkPalette {
    val scheme = MaterialTheme.colorScheme
    val motionMode = rememberMotionMode()
    // Always asked, so the composable call is unconditional; handed nothing to
    // read when the colours are already in hand.
    val decoded = rememberArtworkSeed(if (keyColors == null) imageUrl else null, artPx)
    val seed = keyColors?.toSeed() ?: decoded
    // Whether the colours were there from the first frame. If they were, there
    // is nothing to crossfade *from* and animating would only put a delay in
    // front of a surface that could already be right.
    val knownUpFront = remember(imageUrl) { decoded != null }

    val target = seed?.toPalette(dark) ?: ArtworkPalette(
        background = scheme.background,
        wash = scheme.background,
        elevated = scheme.surfaceVariant,
        accent = scheme.primary,
        onBackground = scheme.onBackground,
        onBackgroundVariant = scheme.onSurfaceVariant,
        divider = scheme.outline,
    )

    val spec: AnimationSpec<Color> = if (knownUpFront || !animate) {
        snap()
    } else {
        AppMotion.tween(motionMode, fullMs = TINT_FADE_MS)
    }
    return ArtworkPalette(
        background = animateColorAsState(target.background, spec, label = "tintBackground").value,
        wash = animateColorAsState(target.wash, spec, label = "tintWash").value,
        elevated = animateColorAsState(target.elevated, spec, label = "tintElevated").value,
        accent = animateColorAsState(target.accent, spec, label = "tintAccent").value,
        onBackground = animateColorAsState(target.onBackground, spec, label = "tintOn").value,
        onBackgroundVariant = animateColorAsState(
            target.onBackgroundVariant, spec, label = "tintOnVariant",
        ).value,
        divider = animateColorAsState(target.divider, spec, label = "tintDivider").value,
    )
}

/**
 * The expanded player's palette, read from the same decode the page tint
 * uses. Nothing else about the page's colours is involved: the player needs
 * one light foreground and one dark backdrop from *this* sleeve.
 */
@Composable
internal fun rememberNowPlayingPalette(
    imageUrl: String?,
    artPx: Int = CARD_ART_PX,
): NowPlayingPalette = rememberArtworkSeed(imageUrl, artPx)?.nowPlaying ?: DefaultNowPlayingPalette

@Composable
private fun rememberArtworkSeed(imageUrl: String?, artPx: Int): Seed? {
    val context = LocalPlatformContext.current
    var seed by remember(imageUrl) { mutableStateOf(imageUrl?.let(seedCache::get)) }

    LaunchedEffect(imageUrl, artPx) {
        if (imageUrl == null || seed != null) return@LaunchedEffect
        readArtworkSeed(context, imageUrl, artPx)?.let { seed = it }
    }
    return seed
}

/** The colour of the cover at [imageUrl], from memory or read now. On the main thread, as [seedCache] is. */
private suspend fun readArtworkSeed(context: PlatformContext, imageUrl: String, artPx: Int): Seed? {
    val lock = seedLocks.getOrPut(imageUrl) { Mutex() }
    try {
        return lock.withLock {
            // A concurrent caller may have populated the cache while we waited.
            seedCache[imageUrl]?.let { return@withLock it }
            val loader = SingletonImageLoader.get(context)
            suspend fun read(url: String?, download: Boolean) = loader.execute(
                ImageRequest.Builder(context)
                    .data(url)
                    .size(PALETTE_PX)
                    .forPixelAccess()
                    .apply { if (!download) networkCachePolicy(CachePolicy.DISABLED) }
                    .build(),
            ) as? SuccessResult
            // Any size the phone already holds will do: the picture is
            // read at PALETTE_PX, and a download is what takes the time.
            val asked = imageUrl.artworkAt(artPx)
            val result = listOf(asked, imageUrl.artworkAt(ROW_ART_PX), imageUrl.artworkAt(CARD_ART_PX))
                .distinct()
                .firstNotNullOfOrNull { read(it, download = false) }
                ?: read(asked, download = true)
            val bitmap = result?.image?.toImageBitmap() ?: return@withLock null
            withContext(Dispatchers.Default) { seedOf(bitmap) }?.also { seedCache[imageUrl] = it }
        }
    } finally {
        seedLocks.remove(imageUrl, lock)
    }
}

/** Reads a cover's colour before the page that wears it is opened: it has it in its first frame then. */
suspend fun readArtworkColourAhead(context: PlatformContext, imageUrl: String) {
    withContext(Dispatchers.Main) { readArtworkSeed(context, imageUrl, CARD_ART_PX) }
}

/**
 * Colours already read, keyed by artwork URL.
 *
 * Reading them again costs a decode and a quantise for an answer that cannot
 * have changed — the artwork at a URL is the artwork at that URL. Access is
 * from composition and from the resumption of [rememberArtworkPalette]'s
 * effect, both on the main thread, so it needs no locking of its own.
 */
private val seedCache = object : LinkedHashMap<String, Seed>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, Seed>) = size > SEED_CACHE_ENTRIES
}

/** Deep enough to cover a session's browsing without holding a screenful of colours. */
private const val SEED_CACHE_ENTRIES = 128

/** In-flight cold reads, keyed like [seedCache]; entries are removed on completion. */
private val seedLocks = mutableMapOf<String, Mutex>()

private const val PALETTE_PX = 128

/**
 * The colour of the artwork's last few pixel rows, raw: no tint, no lightness
 * correction. A square cover set at the top of a taller card is carried on
 * below in this colour, so the card reads as one surface, the way Apple draws
 * a station with no portrait art. Apple's own bgColor is the cover's average,
 * which for a photo on a coloured ground is often far off the edge (a grey
 * under an olive cover, navy under a bright blue one).
 *
 * Null until it has been read; cached by URL like [seedCache].
 */
@Composable
fun rememberArtworkBottomRowColor(imageUrl: String?, artPx: Int = CARD_ART_PX): Color? {
    val context = LocalPlatformContext.current
    var colour by remember(imageUrl) { mutableStateOf(imageUrl?.let(bottomRowCache::get)) }
    LaunchedEffect(imageUrl, artPx) {
        if (imageUrl == null || colour != null) return@LaunchedEffect
        val request = ImageRequest.Builder(context)
            .data(imageUrl.artworkAt(artPx))
            .size(PALETTE_PX)
            .forPixelAccess()
            .build()
        val result = SingletonImageLoader.get(context).execute(request)
        val bitmap = (result as? SuccessResult)?.image?.toImageBitmap() ?: return@LaunchedEffect
        val found = withContext(Dispatchers.Default) { bitmap.bottomRowsColor() } ?: return@LaunchedEffect
        bottomRowCache[imageUrl] = found
        colour = found
    }
    return colour
}

private val bottomRowCache = object : LinkedHashMap<String, Color>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, Color>) = size > SEED_CACHE_ENTRIES
}

/**
 * The colour of the whole cover, averaged, as "#RRGGBB": near enough to the one
 * Apple publishes for it to stand in until that arrives. Only read from a copy
 * the phone already holds: a page opened from a card has that card's picture,
 * and a download would take as long as Apple's own answer. Null until then.
 */
@Composable
fun rememberCoverAverage(imageUrl: String?): String? {
    val context = LocalPlatformContext.current
    var average by remember(imageUrl) { mutableStateOf(imageUrl?.let(averageCache::get)) }
    LaunchedEffect(imageUrl) {
        if (imageUrl == null || average != null) return@LaunchedEffect
        val loader = SingletonImageLoader.get(context)
        val bitmap = listOf(CARD_ART_PX, ROW_ART_PX, MINI_ART_PX).firstNotNullOfOrNull { px ->
            val request = ImageRequest.Builder(context)
                .data(imageUrl.artworkAt(px))
                .size(PALETTE_PX)
                .forPixelAccess()
                .networkCachePolicy(CachePolicy.DISABLED)
                .build()
            (loader.execute(request) as? SuccessResult)?.image?.toImageBitmap()
        } ?: return@LaunchedEffect
        val found = withContext(Dispatchers.Default) { bitmap.rowsColor(bitmap.height) } ?: return@LaunchedEffect
        val hex = "#" + (found.toArgb() and 0xFFFFFF).toString(16).padStart(6, '0')
        averageCache[imageUrl] = hex
        average = hex
    }
    return average
}

/**
 * The photo colour of an artist Apple publishes none for: the average of the picture the page was opened
 * with, kept for as long as the page is open whatever picture comes after it. Such a page took this colour
 * while it waited, went black when the answer had none, and then took a third one from the header's own
 * picture (2026-12-24, S22). Null while [wanted] is false or there is no picture.
 */
@Composable
fun rememberArtistCoverColour(browseId: String?, imageUrl: String?, wanted: Boolean): Color? {
    val average = rememberCoverAverage(imageUrl.takeIf { wanted })
    val held = remember(browseId) { arrayOfNulls<Color>(1) }
    if (held[0] == null) held[0] = parseAppleHexColor(average)
    return held[0]
}

/** Averages already read, by URL; main thread only, like [seedCache]. */
private val averageCache = object : LinkedHashMap<String, String>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > SEED_CACHE_ENTRIES
}

/** Mean of the bottom [BOTTOM_ROWS_BAND] of the picture, edge pixels only. */
private fun ImageBitmap.bottomRowsColor(): Color? =
    rowsColor((height * BOTTOM_ROWS_BAND).toInt())

/** Mean of the bottom [rows] rows. */
private fun ImageBitmap.rowsColor(rows: Int): Color? {
    if (width <= 0 || height <= 0) return null
    val band = rows.coerceIn(1, height)
    val pixels = IntArray(width * band)
    readPixels(pixels, startX = 0, startY = height - band, width = width, height = band)
    var red = 0L
    var green = 0L
    var blue = 0L
    pixels.forEach { pixel ->
        red += (pixel shr 16) and 0xFF
        green += (pixel shr 8) and 0xFF
        blue += pixel and 0xFF
    }
    val count = pixels.size.coerceAtLeast(1)
    return Color(red = (red / count).toInt(), green = (green / count).toInt(), blue = (blue / count).toInt())
}

/** Three rows of a 128px decode: the edge itself, not the picture above it. */
private const val BOTTOM_ROWS_BAND = 0.025f

/** Short: this is a surface settling into its colour, not an effect in itself. */
private const val TINT_FADE_MS = 260

/**
 * The raw artwork colours: what the page is mostly made of, its brightest
 * note, and what its bottom edge averages out to.
 */
private data class Seed(
    val dominant: Color,
    val vibrant: Color,
    val edge: Color,
    /** The expanded player's light-on-dark chrome, from the same pixels. */
    val nowPlaying: NowPlayingPalette,
)

private fun seedOf(bitmap: ImageBitmap): Seed? {
    fun swatches(clearFilters: Boolean) =
        paletteSwatches(bitmap, SWATCH_COUNT, clearFilters)

    // The default filter deliberately throws away near-black and near-white.
    // That is useful while looking for an accent, but it is the wrong answer
    // to "what colour is this page mostly made of?" A dark photograph would
    // otherwise be reduced to whatever warm face or tiny coloured detail
    // survived the filter, and a monochrome sleeve to an anti-aliased fringe.
    // Both cases used to turn into the same maroon page.
    val all = swatches(clearFilters = true)
    if (all.isEmpty()) return null
    val accentCandidates = swatches(clearFilters = false).ifEmpty { all }
    val tint = chooseArtworkTint(all, accentCandidates) ?: return null
    return Seed(
        dominant = tint.page,
        vibrant = tint.accent,
        // A sleeve owned by one colour hands over in that colour, not in a
        // different one the page was moved to.
        edge = if (tint.leadingShare >= SINGLE_COLOUR_SHARE) tint.page else bitmap.bottomEdgeColor(),
        nowPlaying = computeNowPlayingPalette(bitmap.paletteSamples()),
    )
}

/**
 * The page and accent a quantised sleeve can honestly support.
 *
 * A sleeve that is one colour most of the way across is not a page tint, it is
 * a single flat hue painted over everything — the case that made automatic
 * artwork colour look muddy. Once one swatch owns [SINGLE_COLOUR_SHARE] of the
 * pixels the page moves to black and white, and the accent borrows the most
 * present *other* colour the artwork holds. If it holds none, the accent is
 * the same black and white: better a clean monochrome page than a different
 * shade of the one colour already everywhere.
 */
internal data class ArtworkTint(
    val page: Color,
    val accent: Color,
    val leadingShare: Float,
    val secondary: Color?,
)

internal fun chooseArtworkTint(
    swatches: List<Swatch>,
    accentCandidates: List<Swatch> = swatches,
): ArtworkTint? {
    if (swatches.isEmpty()) return null
    val total = swatches.sumOf { it.population }.coerceAtLeast(1)
    val lead = swatches.maxBy { it.population }
    val share = lead.population.toFloat() / total

    if (share < SINGLE_COLOUR_SHARE) {
        val accent = (accentCandidates.ifEmpty { swatches }).maxBy(::vibrance)
        return ArtworkTint(
            page = Color(lead.rgb),
            accent = Color(accent.rgb),
            leadingShare = share,
            secondary = null,
        )
    }

    val lessUsed = swatches
        .filter { it !== lead }
        .filter { it.population >= total * SECONDARY_MIN_SHARE }
        .filter { it.holdsAnotherHue(than = lead.rgb) }
        .maxByOrNull(::vibrance)
    val page = neutralized(lead.rgb)
    return ArtworkTint(
        page = page,
        accent = lessUsed?.let { Color(it.rgb) } ?: page,
        leadingShare = share,
        secondary = lessUsed?.let { Color(it.rgb) },
    )
}

/**
 * The accent has to earn its place twice over: a colour nobody sees enough of
 * reads as arbitrary, and a grey one isn't an accent at all. Scoring on
 * saturation against the *square root* of population is what stops a sleeve
 * that is four-fifths black sky from accenting in black.
 */
private fun vibrance(swatch: Swatch): Float {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(swatch.rgb, it) }
    return hsl[1] * sqrt(swatch.population.toFloat())
}

/** At or above this share, one colour owns the sleeve and stops being a usable page tint. */
internal const val SINGLE_COLOUR_SHARE = 0.70f

/** How much of the sleeve a secondary colour must cover before it can carry the accent. */
private const val SECONDARY_MIN_SHARE = 0.06f

/** Below this a swatch is a grey, not a colour worth reaching for. */
private const val SECONDARY_MIN_SATURATION = 0.30f

/** A leading swatch below this is neutral, so hue distance from it means nothing. */
private const val NEUTRAL_LEAD_SATURATION = 0.15f

/** Degrees of hue between the leading colour and the one asked to stand in for it. */
private const val SECONDARY_MIN_HUE_GAP = 30f

private fun Swatch.holdsAnotherHue(than: Int): Boolean {
    val candidate = FloatArray(3).also { ColorUtils.colorToHSL(rgb, it) }
    if (candidate[1] < SECONDARY_MIN_SATURATION) return false
    val lead = FloatArray(3).also { ColorUtils.colorToHSL(than, it) }
    if (lead[1] < NEUTRAL_LEAD_SATURATION) return true
    val gap = kotlin.math.abs(candidate[0] - lead[0])
    return (if (gap > 180f) 360f - gap else gap) >= SECONDARY_MIN_HUE_GAP
}

/** The same tone with its hue removed, so a flat sleeve becomes black and white. */
private fun neutralized(rgb: Int): Color {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(rgb, it) }
    return Color(ColorUtils.HSLToColor(floatArrayOf(0f, 0f, hsl[2])))
}

/**
 * A seed with every note taken from the supplied colours: the page is the
 * background from top to edge, and the accent is the supplied one.
 */
private fun ArtworkKeyColors.toSeed() = Seed(
    dominant = background,
    vibrant = accent,
    edge = background,
    nowPlaying = computeNowPlayingPalette(listOf(background.toArgb(), accent.toArgb())),
)

private const val SWATCH_COUNT = 24

/**
 * The mean of the artwork's bottom band — what a blur wide enough to lose the
 * picture leaves behind at that edge.
 *
 * A flat mean rather than a quantised swatch on purpose: a blur has no notion
 * of which colour is *important*, and the page under the artwork has to match
 * what the blur actually produced, not what the picture is about.
 */
private fun ImageBitmap.bottomEdgeColor(): Color {
    val band = (height * EDGE_BAND).toInt().coerceIn(1, height)
    val pixels = IntArray(width * band)
    readPixels(pixels, startX = 0, startY = height - band, width = width, height = band)

    var red = 0L
    var green = 0L
    var blue = 0L
    pixels.forEach { pixel ->
        red += (pixel shr 16) and 0xFF
        green += (pixel shr 8) and 0xFF
        blue += pixel and 0xFF
    }
    val count = pixels.size.coerceAtLeast(1)
    return Color(
        red = (red / count).toInt(),
        green = (green / count).toInt(),
        blue = (blue / count).toInt(),
    )
}

/** How much of the artwork's height the edge colour is read from. */
private const val EDGE_BAND = 0.18f

/**
 * A bounded sample of the sleeve's pixels for the player's palette. The whole
 * 128 px decode is only sixteen thousand pixels, but the palette clusters it
 * and the cover may already be the largest thing on the main thread's plate.
 */
private fun ImageBitmap.paletteSamples(limit: Int = PALETTE_SAMPLES): List<Int> {
    if (width <= 0 || height <= 0) return emptyList()
    val pixels = IntArray(width * height)
    readPixels(pixels, startX = 0, startY = 0, width = width, height = height)
    val step = (pixels.size / limit).coerceAtLeast(1)
    return buildList(minOf(pixels.size, limit)) {
        var index = 0
        while (index < pixels.size) {
            add(pixels[index])
            index += step
        }
    }
}

private const val PALETTE_SAMPLES = 4_096

private fun Seed.toPalette(dark: Boolean): ArtworkPalette = if (dark) {
    ArtworkPalette(
        // Deep enough that white body text clears contrast on any sleeve, but
        // not so deep the hue is gone — the whole point is that the page is
        // recognisably *this* record's colour.
        background = dominant.withHsl(
            saturation = { adaptedArtworkSaturation(it, minimum = 0.20f, maximum = 0.62f) },
            lightness = { 0.13f },
        ),
        // Follows the edge's own brightness within a band that stays clear of
        // white body text at the top and of [background] at the bottom: a
        // sleeve that ends dark hands over almost invisibly, one that ends
        // bright leaves a page that is visibly lit from under the artwork.
        wash = edge.withHsl(
            saturation = { adaptedArtworkSaturation(it, minimum = 0.18f, maximum = 0.58f) },
            lightness = { it.coerceIn(0.14f, 0.24f) },
        ),
        elevated = dominant.withHsl(
            saturation = { adaptedArtworkSaturation(it, minimum = 0.20f, maximum = 0.62f) },
            lightness = { 0.22f },
        ),
        accent = vibrant.withHsl(
            saturation = { adaptedArtworkSaturation(it, minimum = 0.55f, maximum = 1f) },
            lightness = { it.coerceIn(0.62f, 0.78f) },
        ),
        onBackground = Color.White,
        // Well above the grey the untinted screens use for secondary text. A
        // tint is a *coloured* background, not a black one, so the contrast a
        // dim grey has against black is not the contrast it has here — artist
        // names were sinking into the wash on mid-toned sleeves.
        onBackgroundVariant = Color.White.copy(alpha = 0.80f),
        divider = Color.White.copy(alpha = 0.12f),
    )
} else {
    ArtworkPalette(
        background = dominant.withHsl(
            saturation = { adaptedArtworkSaturation(it, minimum = 0.14f, maximum = 0.50f) },
            lightness = { 0.91f },
        ),
        wash = edge.withHsl(
            saturation = { adaptedArtworkSaturation(it, minimum = 0.12f, maximum = 0.46f) },
            lightness = { it.coerceIn(0.78f, 0.90f) },
        ),
        elevated = dominant.withHsl(
            saturation = { adaptedArtworkSaturation(it, minimum = 0.14f, maximum = 0.50f) },
            lightness = { 0.83f },
        ),
        accent = vibrant.withHsl(
            saturation = { adaptedArtworkSaturation(it, minimum = 0.55f, maximum = 1f) },
            lightness = { it.coerceIn(0.30f, 0.44f) },
        ),
        onBackground = Color.Black,
        onBackgroundVariant = Color.Black.copy(alpha = 0.70f),
        divider = Color.Black.copy(alpha = 0.10f),
    )
}

/**
 * Replaces an artwork-derived page tint with the flat wash Apple itself uses.
 *
 * Musicify does not blur the sleeve's bottom edge for a collection page; it
 * takes the artwork's published key colour, keeps the hue, clamps lightness
 * into [0.18, 0.30] and chroma below 0.125, and paints the rows in that. The
 * addon runs the same Oklch adjustment and hands back the finished #RRGGBB, so
 * this only has to install it. White type and glass controls are part of the
 * same treatment, not a guess layered on top.
 */
fun ArtworkPalette.withApplePageBackground(
    hex: String?,
    /** The artwork's own published colour, which light mode's fill is made from. */
    artworkHex: String? = null,
    dark: Boolean = true,
    /** The type colour that came with a moving cover — see [AppleCollectionScheme.lightPage]. */
    textHex: String? = null,
): ArtworkPalette {
    val page = (if (dark) null else AppleCollectionScheme.lightPage(artworkHex, textHex))
        ?: parseAppleHexColor(hex)
        ?: return this
    return copy(background = page, wash = page).withAppleInk(page)
}

/** Apple's type and buttons for a page filled with [fill]: white on dark, black on light. */
fun ArtworkPalette.withAppleInk(fill: Color): ArtworkPalette {
    if (AppleCollectionScheme.takesWhiteType(fill)) {
        return copy(
            elevated = Color.White.copy(alpha = 0.14f),
            accent = Color.White,
            onBackground = Color.White,
            onBackgroundVariant = Color.White.copy(alpha = 0.68f),
            divider = Color.White.copy(alpha = 0.12f),
        )
    }
    return copy(
        elevated = AppleCollectionScheme.burn(fill, Color(0xFF767680), 0.12f),
        accent = Color.Black,
        onBackground = Color.Black,
        onBackgroundVariant = AppleCollectionScheme.burn(fill, Color(0xFF3C3C41), 0.60f),
        divider = AppleCollectionScheme.burn(fill, Color(0xFF3C3C43), 0.29f),
    )
}

/** Apple's quiet type on an album or playlist: numbers, credits, notes, the foot of the page. */
fun ArtworkPalette.appleQuiet(): Color =
    if (onBackground == Color.White) AppleCollectionScheme.lit(wash, Color(0xFFEBEBF5), 0.6f) else onBackgroundVariant

/** The lines between Apple's rows. */
fun ArtworkPalette.appleLine(): Color =
    if (onBackground == Color.White) AppleCollectionScheme.lit(wash, Color.White, 0.17f) else onBackground.copy(alpha = 0.2f)

/** Secondary type at [onDark] of white on a dark page; Apple's one secondary shade on a light one. */
fun ArtworkPalette.appleSecondary(onDark: Float): Color =
    if (onBackground == Color.White) onBackground.copy(alpha = onDark) else onBackgroundVariant

/**
 * This theme as a page wearing [palette] needs it: whatever on the page reads
 * the theme instead of the palette (row titles, the credits, the glass) then
 * suits the page's fill rather than the app's light or dark mode.
 */
fun ColorScheme.onArtworkPage(palette: ArtworkPalette): ColorScheme = copy(
    background = palette.wash,
    surface = palette.wash,
    onBackground = palette.onBackground,
    onSurface = palette.onBackground,
    onSurfaceVariant = palette.onBackgroundVariant,
    surfaceVariant = palette.elevated.compositeOver(palette.wash),
    outline = palette.divider,
    outlineVariant = palette.divider,
)

/** An artist page in Apple's fill for its photograph — see [AppleCollectionScheme.artistPage]. */
fun ArtworkPalette.withAppleArtistPage(photo: Color?): ArtworkPalette {
    val page = AppleCollectionScheme.artistPage(photo ?: return this)
    return copy(
        background = page,
        wash = page,
        elevated = Color.White.copy(alpha = 0.14f),
        onBackground = Color.White,
        onBackgroundVariant = Color.White.copy(alpha = 0.68f),
        divider = Color.White.copy(alpha = 0.12f),
    )
}

/** Apple's `#RRGGBB` colour, or null when [hex] isn't one. */
fun parseAppleHexColor(hex: String?): Color? {
    val value = hex?.trim()?.removePrefix("#") ?: return null
    if (value.length != 6) return null
    val rgb = value.toLongOrNull(16) ?: return null
    return Color(
        red = ((rgb shr 16) and 0xFF).toFloat() / 255f,
        green = ((rgb shr 8) and 0xFF).toFloat() / 255f,
        blue = (rgb and 0xFF).toFloat() / 255f,
        alpha = 1f,
    )
}

/**
 * Keeps neutral artwork neutral instead of inventing a hue for it.
 *
 * HSL represents grey with hue zero. Raising that grey to a saturation floor
 * therefore does not make it "more colourful"; it manufactures red, which
 * becomes brown/maroon once the page lightness is lowered. A small real amount
 * of colour is kept as-is, while an unmistakably chromatic swatch can still be
 * strengthened enough to make controls legible and the page recognisable.
 */
internal fun adaptedArtworkSaturation(source: Float, minimum: Float, maximum: Float): Float {
    val saturation = source.coerceIn(0f, 1f)
    return if (saturation < CHROMATIC_SATURATION_THRESHOLD) {
        saturation
    } else {
        saturation.coerceIn(minimum, maximum)
    }
}

/** Below this, boosting saturation makes quantisation noise visible as a tint. */
private const val CHROMATIC_SATURATION_THRESHOLD = 0.12f

private fun Color.withHsl(
    saturation: (Float) -> Float = { it },
    lightness: (Float) -> Float = { it },
): Color {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(toArgb(), it) }
    hsl[1] = saturation(hsl[1]).coerceIn(0f, 1f)
    hsl[2] = lightness(hsl[2]).coerceIn(0f, 1f)
    return Color(ColorUtils.HSLToColor(hsl))
}

/** Perceived brightness, used only to tell a dark theme from a light one. */
private fun Color.luminance(): Float = ColorUtils.calculateLuminance(toArgb()).toFloat()
