package com.music.bitchord.data.sources

import com.music.bitchord.data.model.Song
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

/** What every source's answer is judged by: whether its address can be opened, whether this phone can play it, how good it is. */
internal object StreamRules {
    const val TAG = "BitChord"

    /**
     * Whether a module's stream URL is one no server could answer, decided
     * without asking one.
     *
     * A module is somebody else's JavaScript against somebody else's
     * backend, and when either has a bad day the damage lands here as a URL
     * that is syntactically fine and semantically nonsense. The case this is
     * written for, seen on the Tidal backend of `claudo-tidal` in August
     * 2026 on two unrelated devices:
     *
     * ```
     *   https://sp-ad-fa.audio.tidal.com/mediatracks/<blob>/
     *   https://sp-ad-fa.audio.tidal.com/mediatracks/<blob>/0.mp4?token=<exp>~<sig>
     * ```
     *
     * — its own origin pasted in twice, the second copy sitting in the path
     * of the first. Tidal answered 404 to every one. Not an expiry, which is
     * the other thing a signed URL does: the signature decodes to a single
     * copy of `/mediatracks/<blob>/` and was minted an hour before use.
     *
     * Nor is it the whole module going down for a while. Three seconds after
     * the URL above, the same module answered the same `LOSSLESS` request
     * for a different track with a clean lossless URL that played — so the
     * fault belongs to *one of the backends a module can resolve to*, and
     * one bad URL says nothing about the next. Which is why this is a test
     * on the URL in hand and nothing is remembered between calls.
     *
     * Caught here rather than downstream because here it is free: no
     * network, no playback attempt, and returning null is already how this
     * class says "I don't have this after all", so [SourceResolver] moves to
     * the next candidate, the next source, and finally to YouTube without a
     * listener hearing anything go wrong. That pays off on both paths this
     * feeds — the live resolve, where the alternative was a track that never
     * played at all, and the mid-song upgrade, where one doubled URL cost
     * four seconds of audition retries before being dropped.
     *
     * Repair is possible and is deliberately not done. The duplicated prefix
     * is removable and the token proves what the answer should be, so this
     * could hand the player a working FLAC rather than leaving it on Opus.
     * It stays a rejection because reconstructing the intent behind somebody
     * else's broken output is a liability the app would then own forever,
     * and the price of refusing is one quality tier on affected tracks
     * instead of silence.
     *
     * Deliberately narrower than "contains two schemes". A URL that passes a
     * target to a proxy — `https://cdn/get?url=https://real/f.flac`, or the
     * same thing in the path — holds two schemes and is perfectly good, and
     * some modules are entitled to hand one over. What is never good is a
     * URL carrying a *second copy of its own origin*, which is what a
     * concatenation against the wrong base produces and what a proxy
     * pointing somewhere else cannot.
     *
     * ### The other half: URLs the player cannot even parse
     *
     * The doubled URL is well formed, which is why it reached a server and
     * came back 404. A separate report — a Xiaomi on Android 14, and only
     * four lines of it — failed one step earlier:
     *
     * ```
     *   HttpDataSource$HttpDataSourceException: Malformed URL
     *     at OkHttpDataSource.makeRequest
     * ```
     *
     * That message is OkHttp's for a string its own parser refused, so no
     * request was ever made. Nothing between here and there edits the URL,
     * so whatever the module returned could not be parsed as http — a
     * relative path, a scheme OkHttp doesn't speak, an unescaped space, an
     * error string in the `streamUrl` field. The empty check above caught
     * only the blank case.
     *
     * So the test is [okhttp3.HttpUrl]'s own, not a hand-rolled one: the
     * question is precisely "will the layer that opens this accept it", and
     * the only answer that can't drift from the truth is that layer's
     * parser, which is already on the classpath and is what threw.
     */
    fun malformed(url: String): Boolean {
        // The gate the player itself will apply, asked here where refusing
        // is free. Restricting modules to http(s) as a side effect is not
        // unwelcome: a module cannot hand the player `file:///data/data/…`
        // and have it read local storage on the module's behalf.
        if (url.toHttpUrlOrNull() == null) return true
        // Parseable, and dead anyway.
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return false
        val originEnd = url.indexOf('/', schemeEnd + 3)
        if (originEnd < 0) return false
        return url.indexOf(url.substring(0, originEnd), originEnd) >= 0
    }

    /**
     * Whether the rendition a module has just handed over is one that must
     * not be played.
     *
     * Only Dolby Atmos, and only because it is the one tier a module can
     * serve that a phone can be flatly unable to decode — see
     * [DeviceCodecs] for why the player is the wrong place to find that
     * out. Every other codec a module returns is either in Android's own
     * set or fails loudly enough for the recovery path to hear it.
     *
     * [atmosAllowed] is the two answers folded into one, because from here
     * they mean the same thing and neither is more binding than the other:
     * the device has no decoder
     * ([DeviceCodecs.playsDolbyAtmos]) or the request in hand does not ask
     * for Atmos. The caller keeps them apart only to say which it was in
     * the log.
     *
     * Caught *here*, where the module answers, rather than by ranking it
     * lower in [SourceResolver]: an Atmos rendition is routinely the only
     * one a module will give for a track, so there is no lower-ranked
     * sibling of it to fall to and a ranking has nothing to choose between.
     * The Tidal module traced in September 2026 is exactly that shape — it
     * ignores the tier it is passed and always asks its backend for `MAX`,
     * so a track with an Atmos master answers a `LOSSLESS` request with
     * Atmos, over a FLAC of the same recording the same backend serves
     * happily when asked for one. Refusing is what lets [SourceResolver]
     * move to a source that can be heard. Nothing on this side can reach
     * past the module to the copy it declined to offer, so on a device with
     * no Dolby decoder that track is YouTube's until the module is fixed.
     */
    internal fun unplayable(format: StreamFormat, atmosAllowed: Boolean): Boolean =
        format.isDolbyAtmos && !atmosAllowed

    /**
     * The three tiers every compatible module speaks, whatever it
     * calls them on the way out: `LOSSLESS`, `FLAC 16-bit / 44.1kHz` and
     * `hires-96` are one tier; `320kbps` and `HIGH` are another.
     */
    const val LOSSLESS = "LOSSLESS"
    const val HIGH = "HIGH"
    const val LOW = "LOW"

    /**
     * A row that is the immersive mix, whatever bitrate label it carries.
     *
     * Deliberately not a rung on the same ladder as the other three. Atmos
     * is a different *mix*, not a better or worse copy of the same one, and
     * the catalogues that publish it do not agree on where it sits: Tidal
     * files its immersive rows under `audioQuality: LOW`, which read as a
     * bitrate would rank the mix a listener switched Atmos on for below
     * every stereo row in the list. Tagging it as what it is lets the one
     * place that decides — [SourceResolver.preferred][com.music.bitchord.data.sources.SourceResolver]
     * — ask the listener's preference instead of a number.
     */
    const val DOLBY = "DOLBY"

    /** Worst to best, so a row's best available tier can be picked out by index. */
    val TIERS = listOf(LOW, HIGH, LOSSLESS)

    /**
     * Which tier a module's free-text quality label describes, or null
     * when it doesn't describe one.
     *
     * Order matters: `FLAC 16-bit / 44.1kHz` contains a bit depth *and* a
     * codec, and it is the codec that settles it.
     */
    fun qualityTier(label: String): String? {
        val text = label.uppercase(Locale.ROOT)
        return when {
            text.isBlank() -> null
            LOSSLESS_HINTS.any { it in text } -> LOSSLESS
            LOW_HINTS.any { it in text } -> LOW
            HIGH_HINTS.any { it in text } -> HIGH
            else -> null
        }
    }

    private val LOSSLESS_HINTS =
        listOf("LOSSLESS", "FLAC", "ALAC", "HI-RES", "HI_RES", "HIRES", "24-BIT", "16-BIT", "WAV")
    private val LOW_HINTS = listOf("LOW", "128", "96KBPS", "64")
    private val HIGH_HINTS = listOf("HIGH", "320", "MP3", "AAC", "M4A", "OPUS", "OGG")

    /** Below this, a capped connection is better served by the module's own small tier. */
    const val LOW_CEILING_KBPS = 128

    private val AUDIO_EXTENSIONS =
        setOf("flac", "alac", "wav", "aiff", "mp3", "m4a", "aac", "ogg", "opus", "webm")

    /** `320kbps` in a label, and the `.128.` a CDN puts in the filename. */
    private val KBPS_LABEL = Regex("""(\d{2,4})\s*kbps""", RegexOption.IGNORE_CASE)
    private val KBPS_URL = Regex("""\.(\d{2,4})\.(?:mp3|m4a|aac|ogg)""", RegexOption.IGNORE_CASE)

    /**
     * How long the fan-out waits for a first useful answer, and how much
     * longer the rest then get. Both are latency the listener spends
     * staring at a paused player, so neither is generous.
     */
    const val SEARCH_BUDGET_MS = 8_000L
    const val SEARCH_GRACE_MS = 2_500L

    /**
     * The budget for the background pass, which runs while a track is
     * already playing and is therefore allowed to be slow. This is where
     * the module dropped at [SEARCH_GRACE_MS] gets its hearing — and it is
     * routinely the one holding the lossless copy.
     */
    const val SEARCH_PATIENT_MS = 25_000L

    /**
     * How long the stragglers get once someone useful has answered, on the
     * patient path.
     *
     * The counterpart to [SEARCH_GRACE_MS], sized for a caller that is not
     * holding up audio: long enough for a slow-but-working module to land
     * its answer and be compared, short enough that a module which is not
     * going to answer at all cannot define the cost of the track. Ends the
     * search the moment everyone has spoken, so a healthy index never
     * spends any of it.
     */
    const val SEARCH_PATIENT_GRACE_MS = 8_000L

    /**
     * Delimiter between the module id and the upstream track id inside
     * the packed [Song.videoId]. Must not appear in either component;
     * `::` is safe because module ids use alphanumeric-plus-hyphen
     * naming and upstream ids don't include `::`.
     */
    const val MOD_SEPARATOR = "::"
}
