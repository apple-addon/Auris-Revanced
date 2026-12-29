package com.music.bitchord.data.apple

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.music.bitchord.perf.Marks
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.URI
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Apple Music music videos without Widevine:
 *
 * The addon mints the FairPlay stream and returns the playlist URLs plus one raw
 * AES-128 key and content IV for every FairPlay key URI the master can use.
 * The playlists keep Apple's FairPlay `skd://` key line, which Media3 knows but
 * cannot play on Android; our DataSource removes that line on the way to
 * ExoPlayer, sanitises the init segment to plain fMP4 and decrypts each cbcs
 * sample on the phone.  Segments still come straight from Apple's CDN; the
 * server never carries video bytes.
 */
internal data class FairPlayKeyMaterial(val key: ByteArray, val iv: ByteArray)

internal data class FairPlayCrypto(
    val cryptBlocks: Int = 0,
    val skipBlocks: Int = 0,
)

internal data class FairPlayTrackRef(
    val keyUri: String,
    val init: Boolean,
)

internal class FairPlaySession(
    keys: List<AppleFairPlayKey>,
    /**
     * Asks the addon for one key when its answer came without them (`?keys=later`), as soon as a playlist names
     * it: the player reads the playlists and the first segments from Apple meanwhile, and only the first sample
     * waits. Asked again after a failure.
     */
    private val later: ((String) -> CompletableFuture<List<AppleFairPlayKey>>)? = null,
    /** What the player will begin with; null: its lists stay in their order and nothing of them is asked for ahead. */
    private val begins: HlsStart? = null,
    /** Where in the video it begins. */
    private val startMs: Long = 0L,
) {
    private val keyMap = ConcurrentHashMap<String, FairPlayKeyMaterial>().apply { putAll(decode(keys)) }
    private val refs = ConcurrentHashMap<String, FairPlayTrackRef>()
    private val cryptoByKey = ConcurrentHashMap<String, FairPlayCrypto>()

    private val asking = ConcurrentHashMap<String, CompletableFuture<List<AppleFairPlayKey>>>()

    /** How many media segments told their timings (the first ones only). */
    internal val timed = AtomicInteger()

    /** Playlists the play answer brought along, by their address: each served once, instead of asked for. */
    private val brought = ConcurrentHashMap<String, ByteArray>()

    fun bring(url: String, body: ByteArray) {
        brought[url] = body
    }

    internal fun takeBrought(url: String): ByteArray? = brought.remove(url)

    /** Each media playlist's first segment, by the address of its init. */
    private val firstSegments = ConcurrentHashMap<String, String>()
    private val ahead = ConcurrentHashMap<String, FairPlayAhead>()
    private val askedAhead = HashSet<String>()
    private val began = System.nanoTime()

    /**
     * The init at [initUrl] is being read as the video starts: the first segment after it is asked for now, so
     * the two waits on Apple (about 260 ms each before a first byte, 2026-12-28) come side by side instead of one
     * after the other. Only at the start (the first [AHEAD_WINDOW_MS], [AHEAD_MOST] of them: picture and sound),
     * where the player begins at the first segment; one not taken within [AHEAD_KEEP_MS] is let go.
     */
    internal fun askAhead(initUrl: String, make: () -> DataSource) {
        if ((System.nanoTime() - began) / 1_000_000 > AHEAD_WINDOW_MS) return
        askSegment(firstSegments[initUrl]?.takeIf { it != initUrl } ?: return, make, AHEAD_KEEP_MS)
    }

    private fun askSegment(segment: String, make: () -> DataSource, keepMs: Long) {
        synchronized(askedAhead) {
            if (askedAhead.size >= AHEAD_MOST || !askedAhead.add(segment)) return
        }
        val early = runCatching { FairPlayAhead.open(make(), segment) }.getOrNull() ?: return
        ahead[segment] = early
        FairPlayAhead.later(keepMs) { ahead.remove(segment, early) && early.drop() }
    }

    /** Lists and inits asked for before the player asks: the lists as [transformPlaylist] makes them. */
    private val whole = ConcurrentHashMap<String, CompletableFuture<ByteArray>>()

    private fun askWhole(
        url: String,
        make: () -> DataSource,
        list: Boolean = false,
        most: Int = WHOLE_MOST,
        then: (ByteArray) -> ByteArray = { it },
    ) {
        if (whole.size >= most) return
        whole.computeIfAbsent(url) {
            CompletableFuture.supplyAsync({
                val began = System.nanoTime()
                (lists[url] ?: inits[url])?.let { return@supplyAsync then(it) }
                val source = make()
                val raw = try {
                    // Without the flag it comes as it is: a film's lists are 2 MB so, and 65 KB packed.
                    source.open(DataSpec.Builder().setUri(url).setFlags(if (list) DataSpec.FLAG_ALLOW_GZIP else 0).build())
                    readAll(source)
                } finally {
                    runCatching { source.close() }
                }
                val got = System.nanoTime()
                then(raw).also {
                    Marks.say("video: ${raw.size / 1024} KB ahead in ${(got - began) / 1_000_000} ms, read in ${(System.nanoTime() - got) / 1_000_000} ms")
                }
            }, FairPlayAhead.openers)
        }
    }

    /** What [askWhole] brought for [url]; waits for it when it is under way. Null: not asked for, or it failed. */
    internal fun takeWhole(url: String): ByteArray? {
        val asked = whole.remove(url) ?: return null
        return try {
            asked.get(AHEAD_WAIT_S, TimeUnit.SECONDS)
        } catch (stopped: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("FairPlay: stopped while a list was coming")
        } catch (failed: Exception) {
            null
        }
    }

    /**
     * The index of the video: its pictures in the order the player will want them, and the lists it will ask for
     * next already under way, side by side. See [HlsStart].
     */
    private fun beginWith(indexUrl: String, index: String, make: () -> DataSource): String {
        val pick = begins?.pick(index) ?: return index
        val base = runCatching { URI(indexUrl) }.getOrNull() ?: return index
        listOfNotNull(pick.variant.uri, pick.audio).map { resolve(base, it) }.distinct().forEach { url ->
            askWhole(url, make, list = true) { raw -> transformPlaylist(url, raw, make) }
        }
        Marks.say("video: begins with ${pick.variant.width}x${pick.variant.height} at ${pick.variant.bandwidth / 1000} kbit/s")
        return begins.first(index, pick)
    }

    /** The segment at [url] asked for ahead, opened; null when there is none or it failed. */
    internal fun takeAhead(url: String): DataSource? {
        val early = ahead.remove(url) ?: return null
        return try {
            early.opening.get(AHEAD_WAIT_S, TimeUnit.SECONDS)
            early.source
        } catch (stopped: InterruptedException) {
            early.drop()
            Thread.currentThread().interrupt()
            throw InterruptedIOException("FairPlay: stopped while a segment was opening")
        } catch (failed: Exception) {
            early.drop()
            null
        }
    }

    /** The film's lists as they came, by address: each is read once, however often the viewer goes back to it. */
    private val lists = ConcurrentHashMap<String, ByteArray>()

    internal fun list(url: String): ByteArray? = lists[url]

    /**
     * The inits as they came: 1 KB each, a few to a film, asked for anew by the player after every jump and for every other
     * sound. Behind the film's own pieces, 6 to 20 MB each, that kilobyte came after 2.6 to 2.9 s (2026-12-30).
     */
    private val inits = ConcurrentHashMap<String, ByteArray>()

    internal fun init(url: String): ByteArray? = inits[url]

    internal fun keepInit(url: String, raw: ByteArray) {
        if (raw.size > INIT_MOST_BYTES) return
        if (inits.size >= INITS_MOST) inits.clear()
        inits[url] = raw
    }

    /** The inits the list [raw] at [url] names; none for a list of byte ranges: its init is a part of the whole film's file. */
    internal fun initsOf(url: String, raw: ByteArray): List<String> {
        val base = runCatching { URI(url) }.getOrNull() ?: return emptyList()
        val text = String(raw, Charsets.UTF_8)
        if (text.contains("BYTERANGE")) return emptyList()
        return INIT.findAll(text).map { resolve(base, it.groupValues[1]) }.distinct().take(INITS_OF_A_LIST).toList()
    }

    /** All of [initsOf] that are not here yet, fetched to be kept. */
    private fun fetchInits(url: String, raw: ByteArray, make: () -> DataSource) {
        initsOf(url, raw).filter { !inits.containsKey(it) }.forEach { init ->
                CompletableFuture.runAsync({
                    runCatching {
                        val source = make()
                        try {
                            source.open(DataSpec(Uri.parse(init)))
                            keepInit(init, readAll(source))
                        } finally {
                            source.close()
                        }
                    }
                }, FairPlayAhead.openers)
            }
    }

    /** The keys and lists [other] has: the same film's. */
    fun share(other: FairPlaySession) {
        keyMap.putAll(other.keyMap)
        lists.putAll(other.lists)
        inits.putAll(other.inits)
    }

    /** Another connection like the player's; set by the data source's factory. */
    @Volatile
    internal var source: (() -> DataSource)? = null

    /** The lists at [urls] and their inits, before the player asks: another sound is there at once then. */
    fun warm(urls: List<String>) {
        val make = source ?: return
        urls.take(WARM_MOST).forEach { url ->
            askWhole(url, make, list = true, most = WHOLE_MOST + 2 * WARM_MOST) { raw ->
                transformPlaylist(url, raw).also { fetchInits(url, raw, make) }
            }
        }
    }

    fun ref(url: String): FairPlayTrackRef? = refs[url]

    /** The key for [keyUri]; waits for keys still on their way (`?keys=later`). */
    fun keyMaterial(keyUri: String): FairPlayKeyMaterial? {
        keyMap[keyUri]?.let { return it }
        val answer = ask(keyUri) ?: return null
        val got = try {
            answer.get(KEYS_WAIT_S, TimeUnit.SECONDS)
        } catch (failed: ExecutionException) {
            throw IOException("FairPlay keys could not be fetched: ${failed.cause?.message}", failed.cause ?: failed)
        } catch (slow: TimeoutException) {
            throw IOException("FairPlay keys took more than $KEYS_WAIT_S s", slow)
        } catch (stopped: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("FairPlay keys: stopped while waiting")
        }
        keyMap.putAll(decode(got))
        return keyMap[keyUri]
    }

    /** The question for [keyUri] under way, or a new one (none yet, the last failed or came without it). */
    private fun ask(keyUri: String): CompletableFuture<List<AppleFairPlayKey>>? {
        val fetch = later ?: return null
        return asking.compute(keyUri) { _, old ->
            old?.takeUnless { it.isCompletedExceptionally || (it.isDone && keyMap[keyUri] == null) }
                // Into the table as the answer comes, so "done but without it" never means a key still unread.
                ?: fetch(keyUri).thenApply { keys -> keys.also { keyMap.putAll(decode(it)) } }
        }
    }

    private fun material(keyUri: String): Pair<FairPlayKeyMaterial, FairPlayCrypto> {
        val material = keyMaterial(keyUri) ?: throw IOException("FairPlay key is missing for $keyUri")
        val crypto = cryptoByKey[keyUri] ?: throw IOException("FairPlay init segment was not read yet")
        return material to crypto
    }

    /** A media segment decrypted while it downloads from [source]; see [FairPlayStream]. */
    fun streamSegment(keyUri: String, source: (ByteArray, Int, Int) -> Int): FairPlayStream =
        FairPlayStream(source) { material(keyUri) }

    /**
     * Reads a media playlist, records which key and whether an init/segment
     * each URL is, and returns the same playlist without FairPlay key lines so
     * Media3 treats the decrypted fMP4 as clear.
     *
     * With [make] it is read as the video starts: what the player will want after this list is asked for at once.
     */
    fun transformPlaylist(playlistUrl: String, raw: ByteArray, make: (() -> DataSource)? = null): ByteArray {
        val text = String(raw, Charsets.UTF_8)
        if (text.contains("#EXT-X-STREAM-INF")) {
            return if (make == null) raw else beginWith(playlistUrl, text, make).toByteArray(Charsets.UTF_8)
        }
        if (lists.size >= LISTS_MOST) lists.clear()
        // The first time a list is read as a film starts: the inits of its later parts come once the start is over.
        if (lists.put(playlistUrl, raw) == null && make != null) {
            FairPlayAhead.later(INITS_AFTER_MS) { fetchInits(playlistUrl, raw, make) }
        }
        val base = runCatching { URI(playlistUrl) }.getOrNull()
        val out = StringBuilder(text.length)
        var currentKey: String? = null
        var changed = false
        var initUrl: String? = null
        val ranged = text.contains("#EXT-X-BYTERANGE")
        // The pieces the player will begin with: the ones [startMs] falls in, asked for as soon as they are read here.
        var ask = make?.takeUnless { ranged || text.contains("BYTERANGE=") }
        var inForce: String? = null
        var length = 0.0
        var reached = 0.0
        val lines = text.split('\n')
        for ((index, rawLine) in lines.withIndex()) {
            val line = rawLine.trimEnd('\r')
            if (line.startsWith("#EXT-X-KEY:")) {
                val uri = attribute(line, "URI")
                if (uri.startsWith("skd://")) {
                    currentKey = uri
                    changed = true
                    if (!keyMap.containsKey(uri)) ask(uri) // on its way while the init and the first segment come
                    continue
                }
            }
            if (base != null && currentKey != null) {
                if (line.startsWith("#EXT-X-MAP:")) {
                    val uri = attribute(line, "URI")
                    if (uri.isNotEmpty()) {
                        initUrl = resolve(base, uri)
                        inForce = initUrl
                        refs[initUrl] = FairPlayTrackRef(currentKey, init = true)
                    }
                } else if (ask != null && line.startsWith("#EXTINF:")) {
                    length = line.substring(8).substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                } else if (line.isNotEmpty() && !line.startsWith("#")) {
                    val segment = resolve(base, line.trim())
                    refs[segment] = FairPlayTrackRef(currentKey, init = false)
                    // A playlist of byte ranges reads one file in parts: nothing to ask for ahead there.
                    if (!ranged) initUrl?.let { firstSegments.putIfAbsent(it, segment) }
                    initUrl = null
                    val asking = ask
                    val init = inForce
                    if (asking != null && init != null) {
                        reached += length
                        if (reached * 1000 > startMs) {
                            askWhole(init, asking)
                            askSegment(segment, asking, BEGIN_KEEP_MS)
                            ask = null
                        }
                    }
                }
            }
            out.append(line)
            if (index != lines.lastIndex) out.append('\n')
        }
        return if (changed) out.toString().toByteArray(Charsets.UTF_8) else raw
    }

    fun sanitizeInit(keyUri: String, raw: ByteArray): ByteArray {
        val (clean, crypto) = FairPlayMp4.sanitizeInit(raw)
        cryptoByKey[keyUri] = crypto
        return clean
    }

    fun decryptSegment(keyUri: String, raw: ByteArray): ByteArray {
        val (material, crypto) = material(keyUri)
        return FairPlayMp4.decryptSegment(raw, material.key, material.iv, crypto)
    }

    private fun attribute(line: String, name: String): String {
        val match = Regex("""(?:^|[:,])${Regex.escape(name)}="([^"]*)"""").find(line) ?: return ""
        return match.groupValues[1]
    }

    private fun resolve(base: URI, relative: String): String {
        if (relative.startsWith("https://")) return relative.trim() // most are, 1,600 to a film's list
        val target = runCatching { base.resolve(relative.trim()) }.getOrNull() ?: return relative.trim()
        return target.toString()
    }

    internal companion object {
        const val KEYS_WAIT_S = 40L
        const val AHEAD_MOST = 2
        const val AHEAD_WINDOW_MS = 4_000L
        const val AHEAD_KEEP_MS = 1_200L
        const val AHEAD_WAIT_S = 15L
        const val WHOLE_MOST = 6
        const val WARM_MOST = 3
        /** About 1 MB each. */
        const val LISTS_MOST = 10
        const val INITS_MOST = 60
        const val INITS_OF_A_LIST = 6
        const val INIT_MOST_BYTES = 64 * 1024
        const val INITS_AFTER_MS = 2_500L
        private val INIT = Regex("""#EXT-X-MAP:[^\n]*URI="([^"]+)"""")

        /** From a list's first lines to the player's own question: it reads the whole list first, 1.2 MB of a film. */
        const val BEGIN_KEEP_MS = 5_000L

        fun readAll(source: DataSource): ByteArray {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = source.read(buffer, 0, buffer.size)
                if (read == -1) break
                if (read > 0) out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }

        fun decode(keys: List<AppleFairPlayKey>): Map<String, FairPlayKeyMaterial> = buildMap {
            for (item in keys) {
                val decoded = runCatching {
                    val key = Base64.getDecoder().decode(item.key)
                    val iv = Base64.getDecoder().decode(item.iv)
                    if (key.size == 16 && iv.size == 16) FairPlayKeyMaterial(key, iv) else null
                }.getOrNull() ?: continue
                put(item.uri, decoded)
            }
        }
    }
}

/** A segment opened ahead of the player's question (see [FairPlaySession.askAhead]). */
internal class FairPlayAhead private constructor(val source: DataSource, val opening: CompletableFuture<Long>) {
    /** Closed once its opening is over, so it downloads no further. */
    fun drop(): Boolean {
        opening.whenComplete { _, _ -> runCatching { source.close() } }
        return true
    }

    companion object {
        val openers: java.util.concurrent.ExecutorService = Executors.newCachedThreadPool { work -> Thread(work, "fairplay-ahead").apply { isDaemon = true } }
        private val clock = Executors.newSingleThreadScheduledExecutor { work ->
            Thread(work, "fairplay-ahead-clock").apply { isDaemon = true }
        }

        fun open(source: DataSource, url: String): FairPlayAhead =
            FairPlayAhead(source, CompletableFuture.supplyAsync({ source.open(DataSpec(Uri.parse(url))) }, openers))

        fun later(ms: Long, work: () -> Unit) {
            clock.schedule({ runCatching(work) }, ms, TimeUnit.MILLISECONDS)
        }
    }
}

@kotlinx.serialization.Serializable
internal data class FairPlayKeysAnswer(
    @kotlinx.serialization.SerialName("keys") val keys: List<AppleFairPlayKey> = emptyList(),
)

/** The keys of a FairPlay video answered before them: `GET <keysURL>` waits on the addon until they are there. */
internal object FairPlayKeysLater {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    /** The key [keyUri] (and any others already there) from [keysUrl]. */
    fun ask(client: OkHttpClient, keysUrl: String, keyUri: String): CompletableFuture<List<AppleFairPlayKey>> {
        val answer = CompletableFuture<List<AppleFairPlayKey>>()
        val url = keysUrl.toHttpUrlOrNull()?.newBuilder()?.addQueryParameter("uri", keyUri)?.build()
            ?: return answer.apply { completeExceptionally(IOException("FairPlay keys: no address")) }
        val began = System.nanoTime()
        val patient = client.newBuilder().readTimeout(40, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS).build()
        patient.newCall(Request.Builder().url(url).get().build()).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                answer.completeExceptionally(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val text = it.body?.string().orEmpty()
                    val keys = if (it.isSuccessful) {
                        runCatching { json.decodeFromString(FairPlayKeysAnswer.serializer(), text).keys }.getOrNull()
                    } else {
                        null
                    }
                    com.music.bitchord.data.TrackLog.d(
                        "BitChord",
                        "TIMING video keys ${it.code} ${keys?.size ?: 0} after ${(System.nanoTime() - began) / 1_000_000} ms",
                    )
                    when {
                        keys.isNullOrEmpty() -> answer.completeExceptionally(
                            IOException("FairPlay keys: ${it.code} ${text.take(160)}"),
                        )
                        else -> answer.complete(keys)
                    }
                }
            }
        })
        return answer
    }
}

/** Wraps the video connections and handles FairPlay playlists, init and media bytes. */
internal class FairPlayDataSource(
    private val upstream: DataSource,
    private val session: FairPlaySession,
    /** Another connection like [upstream], for a segment asked for ahead. */
    private val another: () -> DataSource = { throw IllegalStateException("no second source") },
) : BaseDataSource(/* isNetwork = */ true) {
    private var direct = false
    private var data: ByteArray? = null
    private var startPosition = 0
    private var lengthToRead = 0
    private var served = 0
    private var responseHeaders: Map<String, List<String>> = emptyMap()
    private var opened = false
    /** What is read whole is told to the player's meter: a piece is, a list or an init is not. */
    private var counted = false
    private var currentUri: Uri? = null
    private var stream: FairPlayStream? = null
    private var streamBegan = 0L
    /** The source of the segment being streamed: [upstream], or one opened ahead. */
    private var streamSource: DataSource? = null

    override fun open(dataSpec: DataSpec): Long {
        close()
        currentUri = dataSpec.uri
        val url = dataSpec.uri.toString()
        val path = dataSpec.uri.path.orEmpty().lowercase()
        val playlist = path.endsWith(".m3u8") || path.endsWith(".m3u")
        val ref = session.ref(url)
        if (!playlist && ref == null) {
            transferInitializing(dataSpec)
            val openedLength = upstream.open(dataSpec)
            transferStarted(dataSpec)
            direct = true
            opened = true
            return openedLength
        }
        if (!playlist && ref != null && !ref.init &&
            dataSpec.position == 0L && dataSpec.length == C.LENGTH_UNSET.toLong()
        ) {
            // A whole segment from its start: decrypted while it downloads. A load resumed part-way, or a
            // byte range, is read whole below: both give the same bytes.
            transferInitializing(dataSpec)
            val source = session.takeAhead(url) ?: upstream.also {
                try {
                    it.open(dataSpec)
                } catch (error: IOException) {
                    runCatching { it.close() }
                    throw error
                }
            }
            streamSource = source
            streamBegan = System.nanoTime()
            responseHeaders = source.responseHeaders
            transferStarted(dataSpec)
            opened = true
            stream = session.streamSegment(ref.keyUri) { buffer, offset, length -> source.read(buffer, offset, length) }
            return C.LENGTH_UNSET.toLong()
        }
        if (ref?.init == true) session.askAhead(url, another)
        // Lists and inits are not told to the player's meter: it took the way to our server, and what came out of
        // memory, for what the line carries, and changed the quality by it before the first piece.
        counted = !playlist && ref?.init != true
        if (counted) {
            transferInitializing(dataSpec)
            transferStarted(dataSpec)
        }
        opened = true
        val began = System.nanoTime()
        try {
            val whole = dataSpec.buildUpon()
                .setPosition(0)
                .setLength(C.LENGTH_UNSET.toLong())
                .build()
            val ready = session.takeWhole(url)
            val before = if (playlist) session.list(url) else if (ref!!.init) session.init(url) else null
            val raw = (if (playlist) session.takeBrought(url) else null) ?: ready ?: before ?: run {
                upstream.open(whole)
                try {
                    FairPlaySession.readAll(upstream)
                } finally {
                    responseHeaders = upstream.responseHeaders
                    upstream.close()
                }
            }
            val output = when {
                playlist && raw === ready -> raw
                playlist -> session.transformPlaylist(url, raw, another)
                ref!!.init -> {
                    if (before == null) session.keepInit(url, raw)
                    session.sanitizeInit(ref.keyUri, raw)
                }
                else -> session.decryptSegment(ref.keyUri, raw)
            }
            Marks.say(
                "video: ${if (playlist) "list" else if (ref!!.init) "init" else "piece"} ${output.size / 1024} KB after " +
                    "${(System.nanoTime() - began) / 1_000_000} ms${if (ready != null) ", asked for ahead" else ""}",
            )
            data = output
            startPosition = dataSpec.position.toInt().coerceIn(0, output.size)
            val left = output.size - startPosition
            lengthToRead = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                left
            } else {
                minOf(left.toLong(), dataSpec.length).toInt().coerceAtLeast(0)
            }
            served = 0
            return lengthToRead.toLong()
        } catch (error: IOException) {
            runCatching { upstream.close() }
            if (counted) transferEnded()
            opened = false
            throw error
        } catch (error: Exception) {
            runCatching { upstream.close() }
            if (counted) transferEnded()
            opened = false
            throw IOException("FairPlay stream could not be prepared: ${error.message}", error)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, readLength: Int): Int {
        if (readLength == 0) return 0
        if (direct) {
            val read = upstream.read(buffer, offset, readLength)
            if (read > 0) bytesTransferred(read)
            return read
        }
        stream?.let { streaming ->
            val read = try {
                streaming.read(buffer, offset, readLength)
            } catch (error: IOException) {
                throw error
            } catch (error: Exception) {
                throw IOException("FairPlay segment could not be decrypted: ${error.message}", error)
            }
            if (read > 0) bytesTransferred(read)
            if (read == C.RESULT_END_OF_INPUT) tellTimings(streaming)
            return read
        }
        val source = data ?: return -1
        if (served >= lengthToRead) return -1
        val count = minOf(readLength, lengthToRead - served)
        System.arraycopy(source, startPosition + served, buffer, offset, count)
        served += count
        if (counted) bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = currentUri

    override fun getResponseHeaders(): Map<String, List<String>> = responseHeaders

    override fun close() {
        val other = streamSource?.takeIf { it !== upstream }
        streamSource = null
        if (other != null) runCatching { other.close() }
        // Always, also when opening it failed or was called off (a choice of the viewer's put in force while the film
        // starts): left open it refused the next piece, and with it the film (2026-12-30).
        runCatching { upstream.close() }
        if (opened) {
            if (direct || stream != null || counted) transferEnded()
            opened = false
        }
        counted = false
        direct = false
        stream = null
        data = null
        startPosition = 0
        lengthToRead = 0
        served = 0
        responseHeaders = emptyMap()
        currentUri = null
    }

    /** The first segments of a video say how long their first sample took, and what of it was waiting for keys. */
    private fun tellTimings(streaming: FairPlayStream) {
        val number = session.timed.incrementAndGet()
        if (number > 3) return
        val ms = { nanos: Long -> if (nanos <= 0L) -1L else nanos / 1_000_000 }
        Marks.say("video: piece $number, first sample after ${ms(streaming.firstSampleAt - streamBegan)} ms, keys ${ms(streaming.keyWait)} ms, whole ${ms(System.nanoTime() - streamBegan)} ms, ${streaming.taken / 1024} KB")
        com.music.bitchord.data.TrackLog.d(
            "BitChord",
            "TIMING video segment $number: first sample ${ms(streaming.firstSampleAt - streamBegan)} ms " +
                "(keys ${ms(streaming.keyWait)} ms), whole ${ms(System.nanoTime() - streamBegan)} ms, " +
                "${streaming.taken / 1024} KiB",
        )
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val session: FairPlaySession,
    ) : DataSource.Factory {
        init {
            session.source = { upstream.createDataSource() }
        }

        override fun createDataSource(): DataSource =
            FairPlayDataSource(upstream.createDataSource(), session) { upstream.createDataSource() }
    }
}

/**
 * One media segment decrypted while it downloads. 2026-12-28: the first picture of a video waited for its whole
 * first segment (4.9 MB at 1080p) to arrive and be decrypted before the player had one sample of it.
 *
 * Each moof is read whole, then the samples of the mdat after it one at a time, as their bytes arrive. The bytes
 * are exactly those [FairPlayMp4.decryptSegment] makes of the whole segment, so a load the player resumes part-way
 * (read whole, served from its position) joins up. What this cannot follow sample by sample (an mdat that runs to
 * the end, samples that overlap, a huge moof) is read to the end and done by [FairPlayMp4.decryptSegment] itself.
 */
internal class FairPlayStream(
    private val source: (ByteArray, Int, Int) -> Int,
    private val material: () -> Pair<FairPlayKeyMaterial, FairPlayCrypto>,
) {
    private class Header(val bytes: ByteArray, val type: String, val headerSize: Int, val size: Long)

    private class Fragment(val payload: Long, val spans: List<SampleSpan>) {
        var index = 0
        var cursor = 0L
    }

    private val chunk = ByteArray(CHUNK)
    private var out: ByteArray = chunk
    private var outAt = 0
    private var outEnd = 0
    private var lookahead: Header? = null
    /** Bytes of the box being passed on as they are; -1: up to the end. */
    private var passLeft = 0L
    private var fragment: Fragment? = null
    private var ended = false
    private var decrypter: CbcsDecrypter? = null

    /** Bytes taken from [source]. */
    var taken = 0L
        private set
    /** [System.nanoTime] when the first decrypted sample was ready; 0 until then. */
    var firstSampleAt = 0L
        private set
    /** How long the keys were waited for. */
    var keyWait = 0L
        private set

    fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (outAt >= outEnd) {
            if (ended) return C.RESULT_END_OF_INPUT
            next()
        }
        val count = minOf(length, outEnd - outAt)
        System.arraycopy(out, outAt, buffer, offset, count)
        outAt += count
        return count
    }

    private fun emit(bytes: ByteArray, end: Int = bytes.size) {
        out = bytes
        outAt = 0
        outEnd = end
    }

    private fun next() {
        fragment?.let { return nextInFragment(it) }
        if (passLeft != 0L) return passOn()
        val header = lookahead ?: readHeader()
        lookahead = null
        if (header == null) {
            ended = true
            return
        }
        if (header.type == "moof") return moof(header)
        emit(header.bytes)
        passLeft = if (header.size < 0) -1L else header.size - header.headerSize
    }

    private fun passOn() {
        val want = if (passLeft < 0) CHUNK else minOf(passLeft, CHUNK.toLong()).toInt()
        val read = source(chunk, 0, want)
        if (read == C.RESULT_END_OF_INPUT) {
            if (passLeft > 0) throw IOException("FairPlay segment ends inside a box")
            passLeft = 0L
            ended = true
            return
        }
        taken += read
        if (passLeft > 0) passLeft -= read
        emit(chunk, read)
    }

    private fun moof(header: Header) {
        val origin = taken - header.bytes.size
        if (header.size < 0 || header.size > MOST_MOOF) return wholeRest(header.bytes, origin)
        val moof = ByteArray(header.size.toInt())
        header.bytes.copyInto(moof)
        if (readUpTo(moof, header.bytes.size, moof.size - header.bytes.size) < moof.size - header.bytes.size) {
            throw IOException("invalid MP4 box moof size ${header.size}")
        }
        val after = readHeader()
        if (after == null || after.type != "mdat") {
            // As for the whole segment: a moof without its mdat goes on as it is.
            lookahead = after
            return emit(moof)
        }
        val data = moof + after.bytes
        if (after.size < 0 || after.size > Int.MAX_VALUE) return wholeRest(data, origin)
        val moofBox = Mp4Box("moof", 0, header.headerSize, moof.size)
        // Only its header is here: the spans need where the payload starts and ends, not its bytes.
        val mdatBox = Mp4Box("mdat", moof.size, after.headerSize, after.size.toInt())
        val spans = FairPlayMp4.parseSpans(data, moofBox, mdatBox, origin).sortedBy { it.offset }
        if (spans.zipWithNext().any { (first, second) -> second.offset < first.offset + first.size }) {
            return wholeRest(data, origin)
        }
        fragment = Fragment(after.size - after.headerSize, spans)
        emit(FairPlayMp4.stripMoofEncryption(data, moofBox) + after.bytes)
    }

    private fun nextInFragment(part: Fragment) {
        if (part.index < part.spans.size) {
            val span = part.spans[part.index]
            val gap = span.offset - part.cursor
            if (gap > 0) return passPayload(part, minOf(gap, CHUNK.toLong()).toInt())
            val sample = ByteArray(span.size)
            if (readUpTo(sample, 0, span.size) < span.size) throw IOException("FairPlay segment ends inside a sample")
            decrypt(sample, span)
            part.cursor += span.size
            part.index++
            return emit(sample)
        }
        val left = part.payload - part.cursor
        if (left > 0) return passPayload(part, minOf(left, CHUNK.toLong()).toInt())
        fragment = null
    }

    private fun passPayload(part: Fragment, want: Int) {
        val read = source(chunk, 0, want)
        if (read == C.RESULT_END_OF_INPUT) throw IOException("FairPlay segment ends inside its mdat")
        taken += read
        part.cursor += read
        emit(chunk, read)
    }

    private fun decrypt(sample: ByteArray, span: SampleSpan) {
        val cipher = decrypter ?: run {
            val began = System.nanoTime()
            val (key, crypto) = material()
            keyWait += System.nanoTime() - began
            CbcsDecrypter(key.key, key.iv, crypto).also { decrypter = it }
        }
        cipher.decryptSample(sample, 0, sample.size, span.subsamples)
        if (firstSampleAt == 0L) firstSampleAt = System.nanoTime()
    }

    /** The rest of the segment read whole and decrypted as the whole segment would be. */
    private fun wholeRest(prefix: ByteArray, origin: Long) {
        val rest = ByteArrayOutputStream(maxOf(prefix.size, CHUNK))
        rest.write(prefix)
        while (true) {
            val read = source(chunk, 0, CHUNK)
            if (read == C.RESULT_END_OF_INPUT) break
            taken += read
            rest.write(chunk, 0, read)
        }
        val began = System.nanoTime()
        val (key, crypto) = material()
        keyWait += System.nanoTime() - began
        val done = FairPlayMp4.decryptSegment(rest.toByteArray(), key.key, key.iv, crypto, origin)
        if (firstSampleAt == 0L) firstSampleAt = System.nanoTime()
        ended = true
        emit(done)
    }

    /** A box header, or null at the end (as for the whole segment, a tail shorter than a header is left out). */
    private fun readHeader(): Header? {
        val first = ByteArray(8)
        if (readUpTo(first, 0, 8) < 8) return null
        val size = u32(first, 0)
        val type = String(first, 4, 4, Charsets.ISO_8859_1)
        return when (size) {
            1L -> {
                val large = first.copyOf(16)
                if (readUpTo(large, 8, 8) < 8) throw IOException("truncated MP4 box header $type")
                val full = u64(large, 8)
                if (full < 16) throw IOException("invalid MP4 box $type size $full")
                Header(large, type, 16, full)
            }
            0L -> Header(first, type, 8, -1L)
            else -> {
                if (size < 8) throw IOException("invalid MP4 box $type size $size")
                Header(first, type, 8, size)
            }
        }
    }

    private fun readUpTo(buffer: ByteArray, offset: Int, length: Int): Int {
        var got = 0
        while (got < length) {
            val read = source(buffer, offset + got, length - got)
            if (read == C.RESULT_END_OF_INPUT) break
            got += read
            taken += read
        }
        return got
    }

    private companion object {
        const val CHUNK = 64 * 1024
        const val MOST_MOOF = 8L * 1024 * 1024
    }
}

private data class Mp4Box(val type: String, val start: Int, val header: Int, val size: Int) {
    val payload: Int get() = start + header
    val end: Int get() = start + size
}

private class CryptoHolder(var value: FairPlayCrypto? = null)

internal data class SubSample(val clear: Int, val protectedSize: Int)

internal data class SampleSpan(
    val offset: Int,
    val size: Int,
    val subsamples: List<SubSample>?,
)

private object FairPlayMp4 {
    private const val VISUAL_ENTRY_HEADER = 78
    private const val AUDIO_ENTRY_HEADER = 28

    fun sanitizeInit(raw: ByteArray): Pair<ByteArray, FairPlayCrypto> {
        val out = ByteArrayOutputStream()
        val holder = CryptoHolder()
        for (box in parseBoxes(raw)) {
            when (box.type) {
                "moov" -> out.write(transformBox(raw, box, holder))
                "pssh" -> Unit
                else -> out.write(slice(raw, box))
            }
        }
        return out.toByteArray() to (holder.value ?: FairPlayCrypto())
    }

    private fun transformBox(data: ByteArray, box: Mp4Box, holder: CryptoHolder): ByteArray {
        return when (box.type) {
            "moov", "trak", "mdia", "minf" -> rebuild(data, box) { child ->
                if (child.type == "pssh") null else transformBox(data, child, holder)
            }
            "stbl" -> rebuild(data, box) { child ->
                if ((child.type == "sbgp" || child.type == "sgpd") && isEncryptionGroup(data, child)) {
                    null
                } else {
                    transformBox(data, child, holder)
                }
            }
            "stsd" -> transformStsd(data, box, holder)
            else -> slice(data, box)
        }
    }

    private fun rebuild(data: ByteArray, box: Mp4Box, mapper: (Mp4Box) -> ByteArray?): ByteArray {
        val payload = ByteArrayOutputStream()
        for (child in parseBoxes(data, box.payload, box.end)) {
            val transformed = mapper(child) ?: continue
            payload.write(transformed)
        }
        return makeBox(box.type, payload.toByteArray())
    }

    private fun isEncryptionGroup(data: ByteArray, box: Mp4Box): Boolean {
        if (box.size < box.header + 8) return false
        val grouping = String(data, box.payload + 4, 4, Charsets.ISO_8859_1)
        return grouping == "seig" || grouping == "seam"
    }

    private fun transformStsd(data: ByteArray, box: Mp4Box, holder: CryptoHolder): ByteArray {
        if (box.payload + 8 > box.end) return slice(data, box)
        val versionFlags = data.copyOfRange(box.payload, box.payload + 4)
        val entries = parseBoxes(data, box.payload + 8, box.end)
        val out = ByteArrayOutputStream()
        out.write(versionFlags)
        val count = ByteArray(4)
        putU32(count, 0, entries.size.toLong())
        out.write(count)
        for (entry in entries) out.write(transformSampleEntry(data, entry, holder))
        return makeBox("stsd", out.toByteArray())
    }

    private fun transformSampleEntry(data: ByteArray, entry: Mp4Box, holder: CryptoHolder): ByteArray {
        val fixed = when (entry.type) {
            "encv" -> VISUAL_ENTRY_HEADER
            "enca" -> AUDIO_ENTRY_HEADER
            else -> return slice(data, entry)
        }
        val childStart = entry.payload + fixed
        if (childStart > entry.end) return slice(data, entry)
        val prefix = data.copyOfRange(entry.payload, childStart)
        val kept = ByteArrayOutputStream()
        var originalFormat: String? = null
        for (child in parseBoxes(data, childStart, entry.end)) {
            if (child.type != "sinf") {
                kept.write(slice(data, child))
                continue
            }
            for (part in parseBoxes(data, child.payload, child.end)) {
                when (part.type) {
                    "frma" -> if (part.size >= part.header + 4) {
                        originalFormat = String(data, part.payload, 4, Charsets.ISO_8859_1)
                    }
                    "schi" -> {
                        val tenc = parseBoxes(data, part.payload, part.end).firstOrNull { it.type == "tenc" }
                        if (tenc != null) holder.value = parseTenc(data, tenc)
                    }
                }
            }
        }
        val type = originalFormat ?: if (entry.type == "encv") "avc1" else "mp4a"
        val payload = ByteArrayOutputStream()
        payload.write(prefix)
        payload.write(kept.toByteArray())
        return makeBox(type, payload.toByteArray())
    }

    private fun parseTenc(data: ByteArray, box: Mp4Box): FairPlayCrypto {
        val p = box.payload
        if (p + 8 > box.end) return FairPlayCrypto()
        val version = data[p].toInt() and 0xFF
        if (version >= 1 && p + 8 <= box.end) {
            val pattern = data[p + 5].toInt() and 0xFF
            return FairPlayCrypto(cryptBlocks = (pattern ushr 4) and 0xF, skipBlocks = pattern and 0xF)
        }
        return FairPlayCrypto()
    }

    /** [origin]: where [raw] begins in the segment (base data offsets count from the segment's start). */
    fun decryptSegment(
        raw: ByteArray,
        key: ByteArray,
        iv: ByteArray,
        crypto: FairPlayCrypto,
        origin: Long = 0L,
    ): ByteArray {
        val boxes = parseBoxes(raw)
        val out = ByteArrayOutputStream(raw.size)
        var index = 0
        while (index < boxes.size) {
            val box = boxes[index]
            if (box.type == "moof" && index + 1 < boxes.size && boxes[index + 1].type == "mdat") {
                val mdat = boxes[index + 1]
                val spans = parseSpans(raw, box, mdat, origin)
                val stripped = stripMoofEncryption(raw, box)
                val mdatCopy = raw.copyOfRange(mdat.start, mdat.end)
                val decrypter = CbcsDecrypter(key, iv, crypto)
                for (span in spans) {
                    val absolute = mdat.header + span.offset
                    if (absolute < mdat.header || absolute + span.size > mdatCopy.size) {
                        throw IOException("FairPlay sample lies outside the fragment")
                    }
                    decrypter.decryptSample(mdatCopy, absolute, span.size, span.subsamples)
                }
                out.write(stripped)
                out.write(mdatCopy)
                index += 2
            } else {
                out.write(slice(raw, box))
                index += 1
            }
        }
        return out.toByteArray()
    }

    fun parseSpans(data: ByteArray, moof: Mp4Box, mdat: Mp4Box, origin: Long = 0L): List<SampleSpan> {
        val mdatPayloadStart = mdat.payload
        val mdatPayloadEnd = mdat.end
        val spans = ArrayList<SampleSpan>()
        for (child in parseBoxes(data, moof.payload, moof.end)) {
            if (child.type != "traf") continue
            val trafBoxes = parseBoxes(data, child.payload, child.end)
            val tfhd = trafBoxes.firstOrNull { it.type == "tfhd" }
            val truns = trafBoxes.filter { it.type == "trun" }
            var defaultSize = 0
            var hasDefaultSize = false
            var baseDataOffset: Long? = null
            var defaultBaseIsMoof = false
            if (tfhd != null) {
                val p = tfhd.payload
                if (p + 8 <= tfhd.end) {
                    val flags = u32(data, p) and 0xFFFFFFL
                    var at = p + 8 // fullbox + track_id
                    if (flags and 0x1L != 0L && at + 8 <= tfhd.end) {
                        baseDataOffset = u64(data, at)
                        at += 8
                    }
                    if (flags and 0x2L != 0L) at += 4
                    if (flags and 0x8L != 0L) at += 4
                    if (flags and 0x10L != 0L && at + 4 <= tfhd.end) {
                        defaultSize = u32(data, at).toInt()
                        hasDefaultSize = true
                        at += 4
                    }
                    defaultBaseIsMoof = (flags and 0x20000L) != 0L
                }
            }
            val base = baseDataOffset?.minus(origin) ?: moof.start.toLong()
            var previousCursor = 0
            val trafSpans = ArrayList<Pair<Int, Int>>() // offset, size
            for (trun in truns) {
                val p = trun.payload
                if (p + 8 > trun.end) continue
                val flags = u32(data, p) and 0xFFFFFFL
                var at = p + 4
                val sampleCount = u32(data, at).toInt().also { at += 4 }
                if (flags and 0x1L != 0L && at + 4 <= trun.end) {
                    val dataOffset = i32(data, at)
                    at += 4
                    previousCursor = (base + dataOffset - mdatPayloadStart).toInt()
                } else if (defaultBaseIsMoof) {
                    // fall through with the previous cursor
                }
                if (flags and 0x4L != 0L) at += 4
                val hasDuration = flags and 0x100L != 0L
                val hasSize = flags and 0x200L != 0L
                val hasFlags = flags and 0x400L != 0L
                val hasCto = flags and 0x800L != 0L
                val entryBytes = (if (hasDuration) 4 else 0) + (if (hasSize) 4 else 0) +
                    (if (hasFlags) 4 else 0) + (if (hasCto) 4 else 0)
                for (i in 0 until sampleCount) {
                    // sample fields are fixed order: duration, size, flags, cto
                    var field = at
                    if (hasDuration) field += 4
                    val size = if (hasSize) {
                        if (field + 4 > trun.end) throw IOException("FairPlay trun is truncated")
                        val value = u32(data, field).toInt()
                        field += 4
                        value
                    } else if (hasDefaultSize) {
                        defaultSize
                    } else {
                        throw IOException("FairPlay trun has no sample size")
                    }
                    at += entryBytes
                    if (size < 0 || previousCursor < 0 || previousCursor + size > mdatPayloadEnd - mdatPayloadStart) {
                        throw IOException("FairPlay sample lies outside the fragment")
                    }
                    trafSpans.add(previousCursor to size)
                    previousCursor += size
                }
            }
            val senc = trafBoxes.firstOrNull { it.type == "senc" }
            val sencSubs = if (senc != null) parseSenc(data, senc) else null
            if (sencSubs != null) {
                if (sencSubs.size != trafSpans.size) {
                    throw IOException("FairPlay senc has ${sencSubs.size} entries for ${trafSpans.size} samples")
                }
                for (i in trafSpans.indices) {
                    spans.add(SampleSpan(trafSpans[i].first, trafSpans[i].second, sencSubs[i]))
                }
            } else {
                for ((offset, size) in trafSpans) spans.add(SampleSpan(offset, size, null))
            }
        }
        return spans
    }

    private fun parseSenc(data: ByteArray, senc: Mp4Box): List<List<SubSample>> {
        val p = senc.payload
        if (p + 8 > senc.end) return emptyList()
        val flags = ((data[p + 1].toInt() and 0xFF) shl 16) or
            ((data[p + 2].toInt() and 0xFF) shl 8) or (data[p + 3].toInt() and 0xFF)
        val count = u32(data, p + 4).toInt()
        var at = p + 8
        // Apple's cbcs tracks use a constant content IV (no per-sample IV).
        val perSampleIV = 0
        at += count * perSampleIV
        if (flags and 0x2 == 0) {
            return List(count) { emptyList() }
        }
        val all = ArrayList<List<SubSample>>(count)
        for (i in 0 until count) {
            if (at + 2 > senc.end) throw IOException("FairPlay senc is truncated")
            val n = u16(data, at)
            at += 2
            val subs = ArrayList<SubSample>(n)
            for (j in 0 until n) {
                if (at + 6 > senc.end) throw IOException("FairPlay senc is truncated")
                val clear = u16(data, at)
                val protectedSize = u32(data, at + 2).toInt()
                at += 6
                subs.add(SubSample(clear, protectedSize))
            }
            all.add(subs)
        }
        return all
    }

    fun stripMoofEncryption(data: ByteArray, moof: Mp4Box): ByteArray {
        var removed = 0
        val moofChildren = parseBoxes(data, moof.payload, moof.end)
        for (child in moofChildren) {
            when (child.type) {
                "pssh" -> removed += child.size
                "traf" -> {
                    for (part in parseBoxes(data, child.payload, child.end)) {
                        if (part.type == "senc" || part.type == "saiz" || part.type == "saio") {
                            removed += part.size
                        }
                    }
                }
            }
        }
        val outChildren = ByteArrayOutputStream()
        for (child in moofChildren) {
            when (child.type) {
                "pssh" -> Unit
                "traf" -> {
                    val trafOut = ByteArrayOutputStream()
                    for (part in parseBoxes(data, child.payload, child.end)) {
                        if (part.type == "senc" || part.type == "saiz" || part.type == "saio") continue
                        var bytes = slice(data, part)
                        if (part.type == "trun" && part.payload + 8 <= part.end) {
                            val flags = u32(data, part.payload) and 0xFFFFFFL
                            if (flags and 0x1L != 0L) {
                                val fieldOffset = part.header + 8
                                if (fieldOffset + 4 <= bytes.size) {
                                    val old = i32(bytes, fieldOffset)
                                    putU32(bytes, fieldOffset, (old - removed).toLong() and 0xFFFFFFFFL)
                                }
                            }
                        }
                        trafOut.write(bytes)
                    }
                    outChildren.write(makeBox("traf", trafOut.toByteArray()))
                }
                else -> outChildren.write(slice(data, child))
            }
        }
        return makeBox("moof", outChildren.toByteArray())
    }

    private fun parseBoxes(data: ByteArray, start: Int = 0, end: Int = data.size): List<Mp4Box> {
        val boxes = ArrayList<Mp4Box>()
        var at = start
        while (at + 8 <= end) {
            var size = u32(data, at)
            val type = String(data, at + 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L) {
                if (at + 16 > end) throw IOException("truncated MP4 box header $type")
                size = u64(data, at + 8)
                header = 16
            } else if (size == 0L) {
                size = (end - at).toLong()
            }
            if (size < header || size > (end - at).toLong()) throw IOException("invalid MP4 box $type size $size")
            boxes.add(Mp4Box(type, at, header, size.toInt()))
            at += size.toInt()
        }
        return boxes
    }
}

private class CbcsDecrypter(keyBytes: ByteArray, ivBytes: ByteArray, private val crypto: FairPlayCrypto) {
    private val cipher = Cipher.getInstance("AES/CBC/NoPadding")

    init {
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
    }
    private val cryptBytes = crypto.cryptBlocks * 16
    private val patternBytes = (crypto.cryptBlocks + crypto.skipBlocks) * 16

    fun decryptSample(data: ByteArray, offset: Int, size: Int, subsamples: List<SubSample>?) {
        if (subsamples.isNullOrEmpty()) {
            decryptRegion(data, offset, size)
            return
        }
        var cursor = 0
        for (sub in subsamples) {
            cursor += sub.clear
            val start = offset + cursor
            val end = start + sub.protectedSize
            if (cursor < 0 || sub.protectedSize < 0 || end > offset + size) {
                throw IOException("FairPlay subsample lies outside its sample")
            }
            decryptRegion(data, start, sub.protectedSize)
            cursor += sub.protectedSize
        }
    }

    private fun decryptRegion(data: ByteArray, offset: Int, length: Int) {
        if (length < 16) return
        if (crypto.cryptBlocks == 0 || crypto.skipBlocks == 0) {
            val aligned = (length / 16) * 16
            if (aligned <= 0) return
            val plain = cipher.doFinal(data, offset, aligned)
            System.arraycopy(plain, 0, data, offset, aligned)
            return
        }
        val chunks = ArrayList<Pair<Int, Int>>()
        var index = 0
        while (index < length) {
            val take = minOf(cryptBytes, length - index)
            val aligned = (take / 16) * 16
            if (aligned <= 0) break
            chunks.add((offset + index) to aligned)
            index += patternBytes
        }
        if (chunks.isEmpty()) return
        val total = chunks.sumOf { it.second }
        val joined = ByteArray(total)
        var at = 0
        for ((start, count) in chunks) {
            System.arraycopy(data, start, joined, at, count)
            at += count
        }
        val plain = cipher.doFinal(joined)
        at = 0
        for ((start, count) in chunks) {
            System.arraycopy(plain, at, data, start, count)
            at += count
        }
    }
}

private fun slice(data: ByteArray, box: Mp4Box): ByteArray = data.copyOfRange(box.start, box.end)

private fun makeBox(type: String, payload: ByteArray): ByteArray {
    val out = ByteArray(8 + payload.size)
    putU32(out, 0, out.size.toLong())
    type.toByteArray(Charsets.ISO_8859_1).copyInto(out, 4)
    payload.copyInto(out, 8)
    return out
}

private fun u16(data: ByteArray, offset: Int): Int =
    ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

private fun u32(data: ByteArray, offset: Int): Long =
    ((data[offset].toLong() and 0xFF) shl 24) or
        ((data[offset + 1].toLong() and 0xFF) shl 16) or
        ((data[offset + 2].toLong() and 0xFF) shl 8) or
        (data[offset + 3].toLong() and 0xFF)

private fun i32(data: ByteArray, offset: Int): Int = u32(data, offset).toInt()

private fun u64(data: ByteArray, offset: Int): Long =
    (u32(data, offset) shl 32) or u32(data, offset + 4)

private fun putU32(data: ByteArray, offset: Int, value: Long) {
    data[offset] = ((value ushr 24) and 0xFF).toByte()
    data[offset + 1] = ((value ushr 16) and 0xFF).toByte()
    data[offset + 2] = ((value ushr 8) and 0xFF).toByte()
    data[offset + 3] = (value and 0xFF).toByte()
}
