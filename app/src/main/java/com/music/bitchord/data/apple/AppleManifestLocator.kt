package com.music.bitchord.data.apple

import com.music.bitchord.data.account.Refusal
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.addon.AddonClient
import com.music.bitchord.data.sources.addon.AddonManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds the installed Apple Music manifest.
 *
 * Apple's catalogue is not read from inside the app: it is read from an addon
 * the listener installs, which holds the account, the developer token and the
 * storefront. So "is Apple available?" is not a question about the app's
 * capabilities — it is a question about what the listener has installed.
 *
 * The manifest is found by what it publishes — `catalogueProvider:
 * "apple-music"` — rather than by the addon's name or address. A listener's
 * own Apple Music server is an ordinary addon that happens to serve Apple's
 * catalogue, and it is recognised by its manifest like any other.
 *
 * The answer is cached for a short while, because it is asked on every screen
 * that draws Apple content and a manifest does not change often.
 */
object AppleManifestLocator {

    /** How long a found manifest is trusted before the addons are asked again. */
    private const val TTL_MS = 60_000L

    private val clients = ConcurrentHashMap<String, AddonClient>()

    @Volatile
    private var cachedBaseUrl: String? = null

    @Volatile
    private var cachedAt: Long = 0L

    /**
     * What the last answer was: true when a manifest was found, false when
     * the addons were asked and none of them was Apple's, and null when the
     * question has not been asked yet.
     */
    @Volatile
    private var lastInstalled: Boolean? = null

    /**
     * The base URL of the installed Apple Music manifest, if there is one.
     *
     * Null means the listener has not installed an Apple Music manifest, and
     * so the Apple axes cannot be satisfied. It is not an error: the app says
     * so rather than pretending.
     */
    suspend fun baseUrl(): String? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cachedBaseUrl?.let { base ->
            if (now - cachedAt < TTL_MS) return@withContext base
        }
        unreachable = false
        val found = find()
        cachedBaseUrl = found
        cachedAt = now
        // An addon that could not be reached says nothing about what is
        // installed: at launch, before the network is up, every addon fails
        // that way, and answering "not installed" left Home without Apple's
        // shelves until the app was restarted. Unknown, not no.
        lastInstalled = if (found == null && unreachable) null else found != null
        installed.value = lastInstalled
        found
    }

    /** Whether the last lookup failed to reach an addon (no network, DNS, 5xx). */
    @Volatile
    private var unreachable = false

    /** Whether an Apple Music manifest is installed. */
    suspend fun isInstalled(): Boolean = baseUrl() != null

    /**
     * Whether a config is the installed Apple Music manifest's own, as far as
     * the last answer goes.
     *
     * Null when the question has not been answered yet: an unknown answer is
     * not a "no", and the rule that keeps the app to Apple's catalogue must
     * not refuse a track because the app had not looked.
     */
    fun isAppleConfigCached(configId: String): Boolean? {
        val base = cachedBaseUrl ?: return null
        val config = SourceRegistry.configs.value.firstOrNull { it.baseUrl == base } ?: return null
        return config.id == configId
    }

    /**
     * Whether an Apple Music manifest is installed, as far as the last answer
     * goes.
     *
     * Null when the question has not been asked yet: an unknown answer is not
     * a "no", and a listener who has just installed the addon must not be
     * told their manifest is missing because the app had not looked yet.
     */
    fun isInstalledKnown(): Boolean? = lastInstalled

    /**
     * [isInstalledKnown], observable: null until the first lookup, or while
     * the addons cannot be reached. The Apple look switches follow it.
     */
    val installed = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)

    /**
     * Whether [configId] is the installed Apple Music manifest's own id.
     *
     * The answer is what tells the resolver that a track's id is an Apple
     * catalogue id — and therefore that another addon may be asked for that
     * very id, rather than for the track by name.
     */
    suspend fun isAppleConfig(configId: String): Boolean {
        val base = baseUrl() ?: return false
        val config = SourceRegistry.configs.value.firstOrNull { it.id == configId }
            ?: return false
        return config.baseUrl == base
    }

    /**
     * The manifest itself, for the fields that say what the addon publishes.
     */
    suspend fun manifest(): Pair<String, AddonManifest>? {
        val base = baseUrl() ?: return null
        val manifest = client(base).manifest().getOrNull() ?: return null
        return base to manifest
    }

    /**
     * The servers the Apple combinations trust: the Auris addon's own. Its
     * gate returns the manifest only for a known, paid account (401 for an
     * unknown token, 402 without a paid slot), so a fresh 200 from it is the
     * server's own word that this listener's addon is real (2026-12-15, user).
     */
    private val OLD_HOSTS = setOf(
        "music.csproject.org",
        "apple-addon.duckdns.org",
        "addon-utility.csproject.org",
        "addon-utility.duckdns.org",
    )
    private val OWN_HOSTS = OLD_HOSTS + setOf(
        // The names from 2026-12-25 on.
        "alac.in",
        "music.alac.in",
        "us.alac.in",
    )

    /**
     * [baseUrl] under the name it has today, or null when it has that already. The
     * old names were not ours and end on 2027-01-19; the links are the same.
     */
    internal fun underNewName(baseUrl: String): String? {
        val url = baseUrl.trim()
        val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull() ?: return null
        return if (host in OLD_HOSTS && "/legacy/" in url) "https://music.alac.in" + url.substringAfter(host).replace(Regex("^:\\d+"), "") else null
    }

    /** Whether [baseUrl] is on one of the Auris addon's own servers. */
    fun isOwnHost(baseUrl: String): Boolean =
        runCatching { java.net.URI(baseUrl.trim()).host?.lowercase() }.getOrNull() in OWN_HOSTS

    /** What the Apple choices may show. */
    enum class Access {
        /** No Auris addon switched on, or its server said no. Locked. */
        NONE,

        /** One is there and its server has never answered yet. Shown as usual; a tap waits for the answer. */
        CHECKING,

        /** The server confirmed this very addon, now or on an earlier run. */
        READY,
    }

    internal enum class Verdict { CONFIRMED, REFUSED, UNREACHABLE }

    /**
     * Whether the Apple combinations and looks are usable, known before any
     * screen asks. The server's last yes is remembered across launches and
     * asked for again in the background, so the Providers page and sheet open
     * in their final state. They used to open locked and unlock when the
     * server answered, every time (2026-12-15, user).
     */
    val access = kotlinx.coroutines.flow.MutableStateFlow(Access.CHECKING)

    /**
     * Whether this listener has the Auris Apple addon at all, switched on or
     * off. It unlocks the Apple looks, which do not need the catalogue. The
     * EQ hub and Sound Character are for everyone (2026-12-17, user).
     */
    val membership = kotlinx.coroutines.flow.MutableStateFlow(Access.CHECKING)

    private const val RECHECK_MS = 6 * 60 * 60_000L

    @Volatile
    private var lastAskedAt = 0L

    private const val KEY_CONFIRMED = "confirmed"
    private var prefs: android.content.SharedPreferences? = null
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val verifying = kotlinx.coroutines.sync.Mutex()

    /** Fingerprints, never addresses: an address carries the listener's token. */
    @Volatile
    private var confirmed: Set<String> = emptySet()

    @Volatile
    private var refused: Set<String> = emptySet()

    @Volatile
    private var asked: Set<String>? = null

    /** The Apple addon address the server last confirmed, or null. */
    @Volatile
    var verifiedBaseUrl: String? = null
        private set

    fun init(context: android.content.Context) {
        val stored = context.getSharedPreferences("apple_addon_access", android.content.Context.MODE_PRIVATE)
        prefs = stored
        OWN_HOSTS.forEach(com.music.bitchord.data.Rescue::watch)
        confirmed = stored.getStringSet(KEY_CONFIRMED, null)?.toSet().orEmpty()
    }

    internal fun ownAddons(
        configs: List<com.music.bitchord.data.sources.SourceConfig>,
        evenOff: Boolean = false,
    ): List<String> = configs
        .filter { it.kind == SourceKind.ADDON && (it.enabled || evenOff) && isOwnHost(it.baseUrl) }
        .map { it.baseUrl }

    /** Where the listener's own addon lives, the one in use first. */
    internal fun ownBase(): String? = ownAddons(SourceRegistry.configs.value).firstOrNull()

    internal fun fingerprint(baseUrl: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(baseUrl.trim().trimEnd('/').toByteArray())
            .joinToString("") { "%02x".format(it) }

    internal fun accessFor(addons: List<String>, confirmed: Set<String>, refused: Set<String>): Access {
        val prints = addons.map(::fingerprint)
        return when {
            prints.any { it in confirmed } -> Access.READY
            prints.all { it in refused } -> Access.NONE
            else -> Access.CHECKING
        }
    }

    /**
     * What an answer means. Only the server itself can refuse: no network, a
     * busy or a broken server says nothing about the addon.
     */
    internal fun verdictFor(code: Int, isApple: Boolean): Verdict = when (code) {
        200 -> if (isApple) Verdict.CONFIRMED else Verdict.REFUSED
        401, 402, 403, 404, 410 -> Verdict.REFUSED
        else -> Verdict.UNREACHABLE
    }

    private fun publish(configs: List<com.music.bitchord.data.sources.SourceConfig>) {
        val addons = ownAddons(configs)
        verifiedBaseUrl = addons.firstOrNull { fingerprint(it) in confirmed }
        access.value = accessFor(addons, confirmed, refused)
        membership.value = accessFor(ownAddons(configs, evenOff = true), confirmed, refused)
    }

    /**
     * The addon list was read or changed. Settles [access] from what is known,
     * at once, and asks the server in the background when the Auris addons are
     * not the ones it was last asked about (so once per launch, too).
     */
    fun onSourcesChanged(configs: List<com.music.bitchord.data.sources.SourceConfig>) {
        publish(configs)
        val addons = ownAddons(configs, evenOff = true).toSet()
        if (addons == asked) return
        asked = addons
        if (addons.isNotEmpty()) scope.launch { verifyWithServer() }
    }

    /**
     * Asks again in the background if the server has not been reached yet, or
     * last answered a while ago: music can keep one launch alive for days.
     */
    fun recheck() {
        val member = membership.value
        val stale = member == Access.READY && System.currentTimeMillis() - lastAskedAt > RECHECK_MS
        if (member == Access.CHECKING || stale) scope.launch { verifyWithServer() }
    }

    /** What the server says about the addon at [base], asked now. Blocks. */
    private fun ask(base: String): Verdict {
        val json = kotlinx.serialization.json.Json {
            isLenient = true
            ignoreUnknownKeys = true
            explicitNulls = false
            coerceInputValues = true
        }
        val client = com.music.bitchord.data.Http.client.newBuilder()
            .callTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        return runCatching {
            val request = okhttp3.Request.Builder()
                .url(AddonClient.manifestUrl(base))
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(request).execute().use { response ->
                val body = if (response.code == 200 || response.code == 402) response.body?.string().orEmpty() else ""
                // "Playing in another place" is no word about the addon: taken for one, the app left Apple Music.
                if (response.code == 402 && Refusal.inBody(body) != null) Verdict.UNREACHABLE else verdictFor(
                    response.code,
                    response.code == 200 &&
                        AppleManifest.detect(json.decodeFromString(AddonManifest.serializer(), body)),
                )
            }
        }.getOrDefault(Verdict.UNREACHABLE)
    }

    /** Whether the link [base] is a running addon of ours. */
    suspend fun answers(base: String): Boolean = withContext(Dispatchers.IO) { isOwnHost(base) && ask(base) == Verdict.CONFIRMED }

    /**
     * Asks the server, bypassing every saved copy, whether the installed Apple
     * addon is a real Auris one: an addon on one of [OWN_HOSTS] whose manifest
     * answers 200 and is Apple's. A switched-off one is asked about too, for
     * [membership]; the Spotify + Apple and Apple Music combinations still
     * need it on. Returns whether those are unlocked.
     */
    suspend fun verifyWithServer(): Boolean = withContext(Dispatchers.IO) {
        verifying.withLock {
            lastAskedAt = System.currentTimeMillis()
            // A link under an old name moves over once the new one has answered for this
            // very link. Everything else about the source stays as the listener has it.
            for (config in SourceRegistry.configs.value.filter { it.kind == SourceKind.ADDON }) {
                val next = underNewName(config.baseUrl) ?: continue
                if (ask(next) != Verdict.CONFIRMED) continue
                confirmed = confirmed + fingerprint(next)
                invalidate()
                SourceRegistry.update(config.copy(baseUrl = next))
                android.util.Log.i("BitChord", "the addon's link has its new name now")
            }
            for (base in ownAddons(SourceRegistry.configs.value, evenOff = true)) {
                val verdict = ask(base)
                val print = fingerprint(base)
                when (verdict) {
                    Verdict.CONFIRMED -> {
                        confirmed = confirmed + print
                        refused = refused - print
                    }
                    Verdict.REFUSED -> {
                        confirmed = confirmed - print
                        refused = refused + print
                    }
                    Verdict.UNREACHABLE -> Unit
                }
            }
            prefs?.edit()?.putStringSet(KEY_CONFIRMED, confirmed)?.apply()
            publish(SourceRegistry.configs.value)
            access.value == Access.READY
        }
    }

    /** Forgets the cached answer, so the next question asks the addons again. */
    fun invalidate() {
        cachedBaseUrl = null
        cachedAt = 0L
    }

    private suspend fun find(): String? {
        val configs = SourceRegistry.configs.value.filter { config ->
            config.kind == SourceKind.ADDON &&
                config.enabled &&
                config.baseUrl.isNotBlank()
        }
        for (config in configs) {
            val result = client(config.baseUrl).manifest()
            val manifest = result.getOrNull()
            if (manifest == null) {
                if (result.exceptionOrNull() !is com.music.bitchord.data.sources.addon.AddonNotFound) unreachable = true
                continue
            }
            if (AppleManifest.detect(manifest)) return config.baseUrl
        }
        return null
    }

    private fun client(baseUrl: String): AddonClient =
        clients.getOrPut(baseUrl) { AddonClient(baseUrl) }
}
