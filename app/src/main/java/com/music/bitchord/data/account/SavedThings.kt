package com.music.bitchord.data.account

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.auth.AppLoginSession
import com.music.bitchord.data.Http
import com.music.bitchord.data.apple.Watching
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.module.AurisModuleIdentity
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.stats.ListeningStats
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The listener's own things, on every phone they sign in on: playlists made in the
 * app, favourites, pins, saved videos and stations, blocked artists, presets, their
 * settings and what they heard.
 *
 * The phone keeps everything itself and works without the server. A few seconds
 * after a change, at the start and when the app comes back to the screen, only what
 * is different goes up, and only what other phones changed comes down. The later
 * change wins, thing by thing. No links, no passwords, no files, no search history.
 */
internal object SavedThings {
    private const val TAG = "BitChord"
    private const val PATH = "/account/api/saved"
    private const val AFTER_CHANGE_MS = 5_000L
    private const val AFTER_START_MS = 6_000L
    private const val BETWEEN_VISITS_MS = 60_000L
    private const val HISTORY_EVERY_MS = 30 * 60_000L
    private const val MOST_CHANGES = 1_000
    private const val MOST_BYTES = 1_200_000
    private const val PREFS = "saved_things"
    private const val KEY_ON = "on"
    private val JSON = "application/json".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    data class Status(
        val on: Boolean = true,
        val busy: Boolean = false,
        /** When phone and account last agreed; 0 for never. */
        val lastAt: Long = 0,
        val failed: Boolean = false,
        /** Things of another account that were never saved and are still on this phone. */
        val foreign: Int = 0,
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val turn = Mutex()
    private var waiting: Job? = null
    private var lastTry = 0L

    /** How far this phone's clock is behind the server's, from its last answer. */
    @Volatile
    private var skew = 0L
    private var clockSeen = false

    private val kinds: List<SavedKind> = listOf(
        SavedPlaylists,
        SavedCards("pin", { AppSettings.applePins.value }, AppSettings::setApplePins),
        SavedCards("video", { AppSettings.appleSavedVideos.value }, AppSettings::setAppleSavedVideos),
        SavedCards("radio", { AppSettings.appleSavedRadio.value }, AppSettings::setAppleSavedRadio),
        SavedWatching,
        SavedBlocked,
        SavedHidden,
        SavedPresets,
        SavedSettings,
    )

    /** Kept: SharedPreferences holds its listeners weakly. */
    private val settingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key in SavedSettings.SETTINGS) soon()
    }
    private val anythingChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key?.startsWith("flow_s") != true) soon() }

    /** For tests: the server is one of theirs. */
    internal fun attach(context: Context, server: ((String, JsonObject) -> JsonObject)? = null) {
        app = context.applicationContext
        testServer = server
    }

    private var testServer: ((String, JsonObject) -> JsonObject)? = null

    fun start(context: Context) {
        attach(context)
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _status.value = Status(on = prefs.getBoolean(KEY_ON, true), lastAt = SavedState.read(app).lastAt)
        app.getSharedPreferences("bitchord_settings", Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(settingsChanged)
        listOf("paws_eq_library", "bitchord_flow", com.music.bitchord.data.stats.HiddenHistory.STORE).forEach {
            app.getSharedPreferences(it, Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(anythingChanged)
        }
        scope.launch {
            merge(
                LocalPlaylistStore.playlists.drop(1),
                AppSettings.applePins.drop(1),
                AppSettings.appleSavedVideos.drop(1),
                AppSettings.appleSavedRadio.drop(1),
                AppSettings.blockedArtists.drop(1),
                AppSettings.applePlaylistOrder.drop(1),
                Watching.worthTelling.drop(1),
                AppSettings.networkRecovered,
                SourceRegistry.configs.map { PortableIds.own() }.distinctUntilChanged().drop(1),
            ).collect { soon() }
        }
        scope.launch {
            AppAuth.session.map { it?.sessionToken.orEmpty() }.distinctUntilChanged().collect { if (it.isNotBlank()) soon(AFTER_START_MS) }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    if (System.currentTimeMillis() - lastTry > BETWEEN_VISITS_MS) soon()
                }

                // The app goes away: what was heard since goes up now.
                override fun onStop(owner: LifecycleOwner) = soon(1_000L)
            },
        )
    }

    /** Several changes in a row are one visit. */
    private fun soon(after: Long = AFTER_CHANGE_MS) {
        if (!_status.value.on) return
        waiting?.cancel()
        waiting = scope.launch {
            delay(after)
            agree()
        }
    }

    fun now() = soon(0L)

    /** A page opens that shows what other phones may have changed: asked for, if that was not just done. */
    fun look() {
        if (System.currentTimeMillis() - lastTry > BETWEEN_VISITS_MS) soon(0L)
    }

    /** Off: nothing goes up or down any more. What is on the phone stays. */
    fun turn(on: Boolean) {
        prefs.edit().putBoolean(KEY_ON, on).apply()
        _status.value = _status.value.copy(on = on, failed = false)
        if (on) now() else waiting?.cancel()
    }

    /** Deletes everything the account has saved and stops saving. The phone keeps its own copy. */
    suspend fun forgetOnServer(): Boolean = turn.withLock {
        val session = AppAuth.session.value ?: return false
        runCatching { call(Request.Builder().url(AurisModuleIdentity.SITE + PATH).delete(), session) }.isSuccess.also { done ->
            if (done) {
                turn(false)
                val state = SavedState.read(app)
                SavedState.write(app, SavedState(install = state.install, version = SavedState.VERSION))
                _status.value = _status.value.copy(lastAt = 0)
            }
        }
    }

    /** How many of each kind the account has. */
    suspend fun counts(): Map<String, Int>? = AppAuth.session.value?.let { session ->
        runCatching {
            val answer = call(Request.Builder().url(AurisModuleIdentity.SITE + PATH), session)
            val rows = (answer["kinds"] ?: answer["counts"]) as? JsonObject ?: answer
            rows.mapNotNull { (kind, count) -> (count as? JsonPrimitive)?.intOrNull?.let { kind to it } }.toMap()
        }.getOrNull()
    }

    /** Put off until the next start of the app. */
    private var later = false

    /** Nothing is saved and nothing deleted; asked again at the next start. */
    fun askLater() {
        later = true
        _status.value = _status.value.copy(foreign = 0)
    }

    /** What another account left here unsaved: added to the one signed in now, or thrown away. */
    fun settleForeign(keep: Boolean) {
        scope.launch {
            turn.withLock {
                val state = SavedState.read(app)
                if (!keep) clear(state.unsent.filterValues { it.hash != null }.keys, state)
                SavedState.write(app, SavedState.anew())
                _status.value = _status.value.copy(foreign = 0)
            }
            now()
        }
    }

    // ---- One visit ----------------------------------------------------------

    private suspend fun agree() {
        val session = AppAuth.session.value?.takeIf { it.sessionToken.isNotBlank() } ?: return
        if (AppSettings.effectiveOffline.value || PortableIds.own().isEmpty()) return
        turn.withLock {
            if (!_status.value.on || later) return
            lastTry = System.currentTimeMillis()
            _status.value = _status.value.copy(busy = true)
            val done = runCatching { meet(SavedState.read(app), session)?.let { visit(it, session) } }
            (done.exceptionOrNull() as? CancellationException)?.let {
                _status.value = _status.value.copy(busy = false)
                throw it
            }
            done.exceptionOrNull()?.let { Log.w(TAG, "saved things: not this time: ${it.message}") }
            _status.value = _status.value.copy(
                busy = false,
                failed = done.isFailure,
                lastAt = done.getOrNull()?.lastAt ?: _status.value.lastAt,
            )
        }
    }

    /**
     * After every sign-in: is it the account whose things are on this phone? The
     * server says so, for one account can be signed in to with Google and with
     * Discord. Null while the listener has not said what becomes of another
     * account's things.
     */
    internal suspend fun meet(from: SavedState, session: AppLoginSession): SavedState? {
        val signedIn = SavedState.hashOf(JsonPrimitive(session.sessionToken))
        if (from.session == signedIn && from.version == SavedState.VERSION) return from
        val whole = from.version != SavedState.VERSION
        val (rev, theirs, account) = exchange(if (whole) 0 else from.rev, emptyList(), session)
        if (from.account.isNotEmpty() && from.account != account) {
            return leave(from)?.copy(account = account, session = signedIn)?.also { SavedState.write(app, it) }
        }
        var state = from
        if (from.joined) {
            if (whole && heardMoreBefore(from, theirs)) state = from.copy(install = SavedState.anew().install)
            state = accept(state, theirs, kinds + SavedHistory(state.install), emptyMap()).copy(rev = rev)
        }
        return state.copy(account = account, session = signedIn, version = SavedState.VERSION).also { SavedState.write(app, it) }
    }

    /**
     * The account knows more of this phone's own listening than the phone itself: it was
     * emptied since. What it heard before is another phone's then, and only added up.
     */
    private suspend fun heardMoreBefore(state: SavedState, theirs: Map<String, JsonElement?>): Boolean {
        val here = ListeningStats.exportAll().associate { it.month to it.heardMs() }
        return theirs.any { (key, value) ->
            val month = key.removePrefix("history/").removeSuffix(":${state.install}")
            key == "history/$month:${state.install}" && SavedHistory.read(value)?.let { it.heardMs() > (here[month] ?: 0L) } == true
        }
    }

    internal suspend fun visit(from: SavedState, session: AppLoginSession): SavedState {
        val began = System.currentTimeMillis()
        // Once an hour or so is enough for what was heard; a song is a change every few minutes.
        val withHistory = began - from.historyAt > HISTORY_EVERY_MS
        val looking = if (withHistory) kinds + SavedHistory(from.install) else kinds
        var state = from
        // The first time here: first everything the account has, so that a new phone's
        // defaults never win over what the listener set up elsewhere.
        if (!state.joined) {
            val (rev, theirs) = exchange(state.rev, emptyList(), session)
            state = accept(state, theirs, looking + SavedHistory(from.install), emptyMap(), joining = true)
                .copy(rev = rev, joined = true, known = setOf(SavedWatching.KIND))
            SavedState.write(app, state)
        }
        if (!clockSeen) exchange(state.rev, emptyList(), session).let { (rev, theirs) ->
            state = accept(state, theirs, kinds + SavedHistory(from.install), emptyMap()).copy(rev = rev)
        }
        if (SavedWatching.KIND !in state.known) {
            val theirs = exchange(0, emptyList(), session).theirs.filterKeys(SavedWatching::looksAt)
            state = accept(state, theirs, listOf(SavedWatching), emptyMap()).let { it.copy(known = it.known + SavedWatching.KIND) }
        }
        val here = gather(looking, state)
        state = state.noting(here, { key -> looking.any { it.looksAt(key) } }, began)
        // Written before it is sent: a change keeps its hour also when the phone is offline for days.
        SavedState.write(app, state)
        val sending = state.unsent.filterKeys { key -> looking.any { it.looksAt(key) } }
        val (rev, theirs) = exchange(state.rev, sending.map { (key, change) -> Change(key, if (change.hash == null) null else here[key], change.at) }, session)
        val agreed = HashMap(state.agreed)
        sending.forEach { (key, change) ->
            if (change.hash == null) agreed.remove(key) else agreed[key] = Agreed(change.hash, SavedState.placeOf(here[key]))
        }
        state = state.copy(agreed = agreed, unsent = state.unsent - sending.keys)
        state = accept(state, theirs, kinds + SavedHistory(from.install), here)
            .copy(rev = rev, lastAt = System.currentTimeMillis(), historyAt = if (withHistory) began else from.historyAt)
        SavedState.write(app, state)
        return state
    }

    private suspend fun gather(looking: List<SavedKind>, state: SavedState): Map<String, JsonElement> {
        val out = LinkedHashMap<String, JsonElement>()
        val places = state.places
        looking.forEach { out += it.here(app, places) }
        return out
    }

    /**
     * Takes over [theirs]. What this phone changed again while it was talking keeps its
     * own version and goes up next time; what comes back as it already is does nothing.
     */
    private suspend fun accept(
        from: SavedState,
        theirs: Map<String, JsonElement?>,
        looking: List<SavedKind>,
        before: Map<String, JsonElement>,
        joining: Boolean = false,
    ): SavedState {
        if (theirs.isEmpty()) return from
        val agreed = HashMap(from.agreed)
        for (kind in looking) {
            val all = theirs.filterKeys { it.substringBefore('/') in kind.kinds }
            if (all.isEmpty()) continue
            val here = kind.here(app, from.places)
            // Changed again while phone and account talked, or simply later here.
            val later = all.filter { (key, value) ->
                val now = here[key]
                now != null && value != null && kind.looksAt(key) &&
                    (before[key] != null && now != before[key] || kind.newer(now, value))
            }
            // Agreed is what the account has, so that this phone's own goes up at the next visit.
            later.forEach { (key, value) -> agreed[key] = Agreed(SavedState.hashOf(value!!), SavedState.placeOf(value)) }
            val mine = all.filter { (key, value) ->
                val now = here[key]
                when {
                    key in later -> false
                    // A phone that was set up already keeps its settings when it joins; a new
                    // one has none of its own and gets them all. Later changes reach both.
                    joining && key.startsWith("setting/") && now != null -> false
                    before.isNotEmpty() && kind.looksAt(key) && now != before[key] && before[key] != null -> false
                    // Deleted elsewhere, long ago, and never known here: what is here stays.
                    value == null -> key in from.agreed || !kind.looksAt(key)
                    else -> now == null || SavedState.hashOf(now) != SavedState.hashOf(value)
                }
            }
            all.keys.filter { it !in mine && it !in later }.forEach { key -> here[key]?.let { agreed[key] = Agreed(SavedState.hashOf(it), SavedState.placeOf(it)) } }
            if (mine.isEmpty()) continue
            val places = from.places + mine.mapNotNull { (key, value) -> SavedState.placeOf(value)?.let { key to it } }
            kind.take(app, mine, places)
            // Agreed is what the phone makes of it, not what was sent: another version of
            // the app writes the same thing a little differently, and must not get it back.
            val after = kind.here(app, places)
            mine.keys.forEach { key ->
                val now = after[key]
                if (now == null) agreed.remove(key) else agreed[key] = Agreed(SavedState.hashOf(now), SavedState.placeOf(now))
            }
        }
        return from.copy(agreed = agreed, unsent = from.unsent.filterKeys { it !in theirs || it !in agreed })
    }

    /** Another account is signed in: the last one's things leave this phone, for they are saved. */
    internal suspend fun leave(state: SavedState): SavedState? {
        val here = gather(kinds + SavedHistory(state.install), state)
        val noted = state.noting(here, { true }, System.currentTimeMillis())
        val unsaved = noted.unsent.count { (key, change) -> change.hash != null && key.substringBefore('/') !in setOf(SavedWatching.KIND, "setting", "flow", "order", "history") }
        // Where somebody was in a film is no question for the next one: it goes with them.
        clear(state.agreed.keys + noted.unsent.keys.filter(SavedWatching::looksAt), state)
        if (unsaved == 0) return SavedState.anew()
        // Asked, never thrown away unasked.
        SavedState.write(app, noted.copy(agreed = emptyMap()))
        _status.value = _status.value.copy(foreign = unsaved)
        return null
    }

    private suspend fun clear(keys: Set<String>, state: SavedState) {
        for (kind in kinds.filter { it != SavedSettings }) {
            kind.take(app, keys.filter { kind.looksAt(it) }.associateWith { null }, state.places)
        }
        ListeningStats.forgetAll()
    }

    // ---- The server ---------------------------------------------------------

    private class Change(val key: String, val value: JsonElement?, val at: Long)
    private data class Answer(val rev: Long, val theirs: Map<String, JsonElement?>, val account: String)

    /** Sends [changes] in pieces and returns the newest number and everything others changed. */
    private suspend fun exchange(since: Long, changes: List<Change>, session: AppLoginSession): Answer {
        val theirs = LinkedHashMap<String, JsonElement?>()
        var rev = since
        var account = ""
        val left = ArrayDeque(changes)
        do {
            var bytes = 0
            val part = ArrayList<Change>()
            while (left.isNotEmpty() && part.size < MOST_CHANGES && bytes < MOST_BYTES) left.removeFirst().let { part += it; bytes += it.value.toString().length + it.key.length + 40 }
            val body = buildJsonObject {
                put("since", rev)
                put(
                    "changes",
                    buildJsonArray {
                        part.forEach { change ->
                            add(
                                buildJsonObject {
                                    put("k", change.key.substringBefore('/'))
                                    put("id", change.key.substringAfter('/'))
                                    put("v", change.value ?: JsonNull)
                                    // The later change wins, so every phone counts by the server's clock.
                                    put("at", change.at + skew)
                                },
                            )
                        }
                    },
                )
            }
            val answer = testServer?.let { clockSeen = true; it(session.subject, body) } ?: call(Request.Builder().url(AurisModuleIdentity.SITE + PATH + "/sync").header("Content-Encoding", "gzip").post(packed(body.toString()).toRequestBody(JSON)), session)
            answer["changes"]?.jsonArray?.forEach { row ->
                val one = row.jsonObject
                val kind = (one["k"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                val id = (one["id"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                theirs["$kind/$id"] = one["v"].orNull
            }
            (answer["account"] as? JsonPrimitive)?.contentOrNull?.let { account = it }
            rev = (answer["rev"] as? JsonPrimitive)?.longOrNull ?: throw IOException("no number in the answer")
            val more = (answer["more"] as? JsonPrimitive)?.booleanOrNull == true
        } while (more || left.isNotEmpty())
        return Answer(rev, theirs, account.ifBlank { ownerOf(session) })
    }

    private fun call(request: Request.Builder, session: AppLoginSession): JsonObject =
        Http.client.newCall(request.header("Authorization", "Bearer ${session.sessionToken}").header("Accept", "application/json").build())
            .execute().use { response ->
                val text = response.body?.string().orEmpty()
                response.headers.getDate("Date")?.let { skew = it.time - System.currentTimeMillis(); clockSeen = true }
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                json.parseToJsonElement(text.ifBlank { "{}" }).jsonObject
            }

    private fun packed(text: String): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }.toByteArray()

    private fun ownerOf(session: AppLoginSession): String =
        MessageDigest.getInstance("SHA-256").digest("${session.provider}:${session.subject}".toByteArray()).take(12).joinToString("") { "%02x".format(it) }
}
