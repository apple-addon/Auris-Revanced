package com.music.bitchord

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.music.bitchord.data.apple.AppleFairPlayKey
import com.music.bitchord.data.apple.FairPlayDataSource
import com.music.bitchord.data.apple.AppleTvPlayback
import com.music.bitchord.data.apple.FairPlaySession
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric for android.net.Uri, which the data source reads its addresses with.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class FairPlayVideoTest {
    private val testKey = ByteArray(16) { (it * 7 + 3).toByte() }
    private val testIv = ByteArray(16) { (it * 5 + 11).toByte() }
    private val keyUri = "skd://itunes.apple.com/p809091052/c0"

    private fun session(): FairPlaySession = FairPlaySession(
        listOf(
            AppleFairPlayKey(
                uri = keyUri,
                key = Base64.getEncoder().encodeToString(testKey),
                iv = Base64.getEncoder().encodeToString(testIv),
            ),
        ),
    )

    @Test
    fun playlistKeepsSegmentsButHidesFairplayKeyLine() {
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="$keyUri",KEYFORMAT="com.apple.streamingkeydelivery",KEYFORMATVERSIONS="1"
            #EXT-X-MAP:URI="https://cdn.example/init.mp4"
            #EXTINF:6,
            https://cdn.example/seg1.m4s
            #EXT-X-ENDLIST
        """.trimIndent().toByteArray()
        val session = session()
        val out = String(session.transformPlaylist("https://addon.example/a/variant.m3u8?v=0", playlist))
        assertFalse(out.contains("#EXT-X-KEY"))
        assertTrue(out.contains("#EXT-X-MAP"))
        assertTrue(out.contains("seg1.m4s"))
        assertEquals(keyUri, session.ref("https://cdn.example/init.mp4")?.keyUri)
        assertEquals(true, session.ref("https://cdn.example/init.mp4")?.init)
        assertEquals(keyUri, session.ref("https://cdn.example/seg1.m4s")?.keyUri)
        assertEquals(false, session.ref("https://cdn.example/seg1.m4s")?.init)

        val playback = AppleTvPlayback(
            manifestURL = "https://addon.example/a/master.m3u8",
            drm = "fairplay",
            keys = listOf(AppleFairPlayKey(keyUri, "AA==", "AA==")),
        )
        assertTrue(playback.isPlayable)
        assertFalse(playback.copy(keys = emptyList()).isPlayable)
        assertTrue(AppleTvPlayback(manifestURL = "x", drm = "none").isPlayable)
        assertTrue(AppleTvPlayback(manifestURL = "x", drm = "widevine", licenseURL = "l").isPlayable)
        assertFalse(AppleTvPlayback(manifestURL = "x", drm = "widevine").isPlayable)
    }

    @Test
    fun sanitiseInitAndDecryptVideoCbcsSample() {
        val session = session()
        val init = buildInit(crypt = 1, skip = 9, codec = "avc1", kind = "video")
        val clean = session.sanitizeInit(keyUri, init)
        val cleanText = String(clean, Charsets.ISO_8859_1)
        assertFalse(cleanText.contains("sinf"))
        assertFalse(cleanText.contains("pssh"))
        assertFalse(cleanText.contains("seig"))
        assertFalse(cleanText.contains("encv"))
        assertTrue(cleanText.contains("avc1"))
        assertTrue(cleanText.contains("avcC"))

        val plain = ByteArray(300) { (it * 13 + 1).toByte() }
        val subSamples = listOf(
            listOf(Pair(8, 160), Pair(4, 80)),
            listOf(Pair(12, 32)),
        )
        val encrypted = encryptSamples(plain, subSamples, crypt = 1, skip = 9)
        val segment = buildSegment(encrypted, listOf(160 + 80 + 8 + 4, 12 + 32), subSamples)
        val out = session.decryptSegment(keyUri, segment)
        val outText = String(out, Charsets.ISO_8859_1)
        assertFalse(outText.contains("senc"))
        assertFalse(outText.contains("saiz"))
        assertFalse(outText.contains("saio"))
        assertArrayEquals(plain, mdatPayload(out))
        assertArrayEquals(encrypted, mdatPayload(segment))
    }

    @Test
    fun decryptAudioFullRegionCbcsSample() {
        val session = session()
        val init = buildInit(crypt = 0, skip = 0, codec = "mp4a", kind = "audio")
        session.sanitizeInit(keyUri, init)
        val plain = ByteArray(64) { (it * 9 + 5).toByte() }
        val subSamples = listOf(listOf(Pair(6, 48)))
        val encrypted = encryptSamples(plain, subSamples, crypt = 0, skip = 0)
        val segment = buildSegment(encrypted, listOf(54), subSamples)
        val out = session.decryptSegment(keyUri, segment)
        assertArrayEquals(plain, mdatPayload(out))
    }

    @Test
    fun missingKeyOrUnknownSegmentIsRejectedCleanly() {
        val session = session()
        val unknown = buildSegment(ByteArray(16), listOf(16), listOf(emptyList()))
        try {
            session.decryptSegment("skd://other", unknown)
            throw AssertionError("expected missing key")
        } catch (expected: java.io.IOException) {
            assertTrue(expected.message!!.contains("missing"))
        }
        try {
            session.decryptSegment(keyUri, unknown)
            throw AssertionError("expected missing init")
        } catch (expected: java.io.IOException) {
            assertTrue(expected.message!!.contains("init"))
        }
    }

    // --- tiny fMP4 builders for the test -----------------------------------

    // Streamed segments (2026-12-28): the first picture no longer waits for the whole first segment. Every way the
    // bytes can arrive must give exactly the whole segment's bytes, because a load the player resumes part-way is
    // read whole and served from where it stopped.

    private val plainA = ByteArray(300) { (it * 13 + 1).toByte() }
    private val plainB = ByteArray(200) { (it * 7 + 40).toByte() }
    private val subsA = listOf(listOf(Pair(8, 160), Pair(4, 80)), listOf(Pair(12, 32)))
    private val subsB = listOf(listOf(Pair(5, 64)), listOf(Pair(3, 112)))
    private val sizesA = listOf(160 + 80 + 8 + 4, 12 + 32) // 4 bytes after the last sample
    private val sizesB = listOf(69, 115) // 16 bytes after the last sample

    private fun videoSession(later: ((String) -> CompletableFuture<List<AppleFairPlayKey>>)? = null): FairPlaySession {
        val made = if (later == null) session() else FairPlaySession(emptyList(), later)
        made.sanitizeInit(keyUri, buildInit(crypt = 1, skip = 9, codec = "avc1", kind = "video"))
        return made
    }

    @Test
    fun streamedSegmentGivesTheWholeSegmentsBytesInAnyPieces() {
        val session = videoSession()
        val styp = box("styp", "msdh".toByteArray(Charsets.ISO_8859_1) + u32(0) + "msdhmsix".toByteArray(Charsets.ISO_8859_1))
        val segment = styp +
            fragment(encryptSamples(plainA, subsA, 1, 9), sizesA, subsA) +
            fragment(encryptSamples(plainB, subsB, 1, 9), sizesB, subsB, lead = 6) +
            box("free", ByteArray(10)) +
            ByteArray(5) { 9 } // a tail shorter than a box header: left out, as for the whole segment
        val whole = session.decryptSegment(keyUri, segment)
        assertArrayEquals(plainA, mdatPayload(whole))
        for (piece in listOf(1, 2, 3, 7, 16, 17, 61, 1000, Int.MAX_VALUE)) {
            for (ask in listOf(1, 5, 13, 4096)) {
                assertArrayEquals("pieces of $piece, read $ask", whole, streamed(session, segment, piece, ask))
            }
        }
    }

    @Test
    fun streamedSegmentFollowsBaseDataOffsetsCountedFromTheSegmentsStart() {
        val session = videoSession()
        val styp = box("styp", "msdh".toByteArray(Charsets.ISO_8859_1) + u32(0))
        val first = fragment(encryptSamples(plainA, subsA, 1, 9), sizesA, subsA, baseOffset = styp.size.toLong())
        val second = fragment(
            encryptSamples(plainB, subsB, 1, 9), sizesB, subsB, lead = 3, baseOffset = (styp.size + first.size).toLong(),
        )
        val segment = styp + first + second
        val whole = session.decryptSegment(keyUri, segment)
        assertArrayEquals(plainA, mdatPayload(whole))
        val afterFirst = (styp.size + u32At(whole, styp.size)).let { it + u32At(whole, it) } // its moof, then its mdat
        val secondOut = whole.copyOfRange(afterFirst, whole.size)
        assertArrayEquals(ByteArray(3) { 0x55 } + plainB, mdatPayload(secondOut))
        for (piece in listOf(1, 9, 64, Int.MAX_VALUE)) {
            assertArrayEquals("pieces of $piece", whole, streamed(session, segment, piece, 777))
        }
    }

    @Test
    fun streamedSegmentKeepsAMoofWithoutItsMdatAndAnMdatToTheEnd() {
        val session = videoSession()
        val frag = fragment(encryptSamples(plainA, subsA, 1, 9), sizesA, subsA)
        val moofSize = u32At(frag, 0)
        // A box between the moof and its mdat: both go on as they are, for the whole segment too.
        val apart = frag.copyOfRange(0, moofSize) + box("free", ByteArray(4)) + frag.copyOfRange(moofSize, frag.size)
        assertArrayEquals(session.decryptSegment(keyUri, apart), streamed(session, apart, 5, 100))
        // An mdat whose size is 0 runs to the end: read whole, decrypted all the same.
        val toTheEnd = frag.copyOf().also { putU32(it, moofSize, 0) }
        val whole = session.decryptSegment(keyUri, toTheEnd)
        assertArrayEquals(plainA, mdatPayload(whole.copyOf().also { putU32(it, strippedSize(it, 0), it.size - strippedSize(it, 0)) }))
        assertArrayEquals(whole, streamed(session, toTheEnd, 11, 64))
    }

    @Test
    fun keysThatComeAfterTheAnswerAreWaitedForAndAskedAgainAfterAFailure() {
        val key = AppleFairPlayKey(
            uri = keyUri,
            key = Base64.getEncoder().encodeToString(testKey),
            iv = Base64.getEncoder().encodeToString(testIv),
        )
        var asks = 0
        val session = videoSession { asked ->
            assertEquals(keyUri, asked)
            asks++
            if (asks == 1) {
                CompletableFuture<List<AppleFairPlayKey>>().apply { completeExceptionally(IOException("addon away")) }
            } else {
                CompletableFuture.supplyAsync {
                    Thread.sleep(80)
                    listOf(key)
                }
            }
        }
        assertEquals(0, asks) // nothing named yet
        val playlist = "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"$keyUri\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n" +
            "#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:6,\nseg.m4s\n"
        session.transformPlaylist("https://cdn.example/v.m3u8", playlist.toByteArray())
        assertEquals(1, asks) // asked as soon as the playlist named it, before any segment
        // That first answer failed: the first sample asks again, once.
        val segment = fragment(encryptSamples(plainA, subsA, 1, 9), sizesA, subsA)
        val out = streamed(session, segment, 100, 4096)
        assertEquals(2, asks) // the failed answer was asked again by the first sample, once
        assertArrayEquals(plainA, mdatPayload(out))
        streamed(session, segment, 100, 4096)
        assertEquals(2, asks)

        val never = videoSession { CompletableFuture<List<AppleFairPlayKey>>().apply { completeExceptionally(IOException("addon away")) } }
        try {
            streamed(never, segment, 100, 4096)
            fail("a segment without its key must fail")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("could not be fetched"))
        }
    }

    @Test
    fun aKeyThatCameBeforeItsFirstSampleIsNotAskedForAgain() {
        val key = AppleFairPlayKey(
            uri = keyUri,
            key = Base64.getEncoder().encodeToString(testKey),
            iv = Base64.getEncoder().encodeToString(testIv),
        )
        var asks = 0
        val session = videoSession {
            asks++
            CompletableFuture.completedFuture(listOf(key))
        }
        val playlist = "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"$keyUri\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n" +
            "#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:6,\nseg.m4s\n"
        session.transformPlaylist("https://cdn.example/v.m3u8", playlist.toByteArray())
        val segment = fragment(encryptSamples(plainA, subsA, 1, 9), sizesA, subsA)
        assertArrayEquals(plainA, mdatPayload(streamed(session, segment, 1000, 4096)))
        assertEquals(1, asks) // 2026-12-28: a done answer not yet in the table was asked again by every first sample
    }

    /** Addresses served from memory, each open and close written down with the thread that made it. */
    @Test
    fun `a film's list is read once, also by the player that takes over`() {
        val url = "https://cdn.example/words/audio.m3u8"
        var opened = 0
        val body = "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"$keyUri\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n#EXTINF:6.0,\nseg1.m4s\n".toByteArray()
        fun line() = object : DataSource {
            private var at = 0
            override fun open(dataSpec: DataSpec): Long {
                opened++
                at = 0
                return body.size.toLong()
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (at >= body.size) return -1
                val count = minOf(length, body.size - at)
                System.arraycopy(body, at, buffer, offset, count)
                at += count
                return count
            }
            override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) = Unit
            override fun getUri(): Uri? = null
            override fun close() = Unit
        }
        val first = FairPlaySession(keys = emptyList())
        val one = readAll(FairPlayDataSource.Factory({ line() }, first).createDataSource(), url)
        val second = FairPlaySession(keys = emptyList()).apply { share(first) }
        val other = readAll(FairPlayDataSource.Factory({ line() }, second).createDataSource(), url)
        assertEquals(1, opened)
        assertArrayEquals(one, other)
        assertEquals("its pieces are known to both", keyUri, second.ref("https://cdn.example/words/seg1.m4s")?.keyUri)
    }

    @Test
    fun `an init is fetched once and kept for every jump`() {
        val init = buildInit(crypt = 1, skip = 9, codec = "avc1", kind = "video")
        var opened = 0
        fun line() = object : DataSource {
            private var at = 0
            override fun open(dataSpec: DataSpec): Long {
                // The first piece is asked for ahead with every init: only the init itself is counted.
                if (dataSpec.uri.toString().endsWith("film.mp4")) opened++
                at = 0
                return init.size.toLong()
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (at >= init.size) return -1
                val count = minOf(length, init.size - at)
                System.arraycopy(init, at, buffer, offset, count)
                at += count
                return count
            }
            override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) = Unit
            override fun getUri(): Uri? = null
            override fun close() = Unit
        }
        val list = ("#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"$keyUri\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n" +
            "#EXT-X-MAP:URI=\"film.mp4\"\n#EXTINF:6.0,\nseg1.m4s\n").toByteArray()
        fun session() = FairPlaySession(keys = emptyList()).apply { transformPlaylist("https://cdn.example/film/list.m3u8", list) }
        val first = session()
        val url = "https://cdn.example/film/film.mp4"
        val one = readAll(FairPlayDataSource.Factory({ line() }, first).createDataSource(), url)
        assertArrayEquals(one, readAll(FairPlayDataSource.Factory({ line() }, first).createDataSource(), url))
        val second = session().apply { share(first) }
        assertArrayEquals(one, readAll(FairPlayDataSource.Factory({ line() }, second).createDataSource(), url))
        assertEquals(1, opened)
    }

    @Test
    fun `the inits of a list are found, but never the whole file of a list of byte ranges`() {
        val session = FairPlaySession(keys = emptyList())
        val url = "https://cdn.example/film/list.m3u8"
        val plain = "#EXTM3U\n#EXT-X-MAP:URI=\"a.mp4\"\n#EXTINF:6,\n1.m4s\n#EXT-X-MAP:URI=\"b.mp4\"\n#EXTINF:6,\n2.m4s\n#EXT-X-MAP:URI=\"a.mp4\"\n#EXTINF:6,\n3.m4s\n"
        assertEquals(listOf("https://cdn.example/film/a.mp4", "https://cdn.example/film/b.mp4"), session.initsOf(url, plain.toByteArray()))
        val ranged = "#EXTM3U\n#EXT-X-MAP:URI=\"all.mp4\",BYTERANGE=\"900@0\"\n#EXTINF:6,\n#EXT-X-BYTERANGE:5000@900\nall.mp4\n"
        assertEquals(emptyList<String>(), session.initsOf(url, ranged.toByteArray()))
    }

    /** As Media3's own source is: it refuses to be opened while it is open, also when its opening failed. */
    @Test
    fun `a connection whose opening was called off is closed before the next one`() {
        var left = false
        var opened = 0
        val strict = object : DataSource {
            override fun open(dataSpec: DataSpec): Long {
                check(!left) { "still open" }
                left = true
                if (++opened == 1) throw java.io.InterruptedIOException("called off")
                return 0
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int) = -1
            override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) = Unit
            override fun getUri(): Uri? = null
            override fun close() {
                left = false
            }
        }
        val source = FairPlayDataSource(strict, FairPlaySession(keys = emptyList()))
        val words = DataSpec(Uri.parse("https://cdn.example/words.webvtt"))
        org.junit.Assert.assertThrows(java.io.IOException::class.java) { source.open(words) }
        source.open(words)
        assertEquals(2, opened)
    }

    private class Served(private val bodies: Map<String, ByteArray>, failOnce: Set<String> = emptySet()) {
        private val failing = java.util.Collections.synchronizedSet(failOnce.toMutableSet())
        val log: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()

        /** What was asked for packed. */
        val packed: MutableSet<String> = java.util.concurrent.CopyOnWriteArraySet()

        fun opens(url: String) = log.count { it.startsWith("open $url ") }

        fun source(): DataSource = object : DataSource {
            private var body = ByteArray(0)
            private var at = 0
            private var uri: Uri? = null
            override fun addTransferListener(transferListener: TransferListener) = Unit
            override fun open(dataSpec: DataSpec): Long {
                val url = dataSpec.uri.toString()
                log += "open $url ${Thread.currentThread().name}"
                if (dataSpec.isFlagSet(DataSpec.FLAG_ALLOW_GZIP)) packed += url
                if (failing.remove(url)) throw IOException("refused $url")
                body = bodies[url] ?: throw IOException("unknown $url")
                at = dataSpec.position.toInt()
                uri = dataSpec.uri
                return (body.size - at).toLong()
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (at >= body.size) return C.RESULT_END_OF_INPUT
                val count = minOf(length, body.size - at, 7_000) // in pieces, as from a network
                System.arraycopy(body, at, buffer, offset, count)
                at += count
                return count
            }
            override fun getUri(): Uri? = uri
            override fun close() {
                uri?.let { log += "close $it ${Thread.currentThread().name}" }
                uri = null
            }
        }
    }

    private fun readAll(source: DataSource, url: String): ByteArray {
        source.open(DataSpec(Uri.parse(url)))
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val read = source.read(buffer, 0, buffer.size)
            if (read == C.RESULT_END_OF_INPUT) break
            out.write(buffer, 0, read)
        }
        source.close()
        return out.toByteArray()
    }

    private val videoPlaylist = "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"$keyUri\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n" +
        "#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:6,\nseg1.m4s\n#EXTINF:6,\nseg2.m4s\n"

    @Test
    fun theFirstSegmentIsAskedForWhileItsInitIsReadAndServedFromThatOneRequest() {
        val session = session()
        session.transformPlaylist("https://cdn.example/v.m3u8", videoPlaylist.toByteArray())
        val segment = fragment(encryptSamples(plainA, subsA, 1, 9), sizesA, subsA)
        val served = Served(
            mapOf(
                "https://cdn.example/init.mp4" to buildInit(crypt = 1, skip = 9, codec = "avc1", kind = "video"),
                "https://cdn.example/seg1.m4s" to segment,
                "https://cdn.example/seg2.m4s" to segment,
            ),
        )
        val factory = FairPlayDataSource.Factory({ served.source() }, session)
        readAll(factory.createDataSource(), "https://cdn.example/init.mp4")
        val out = readAll(factory.createDataSource(), "https://cdn.example/seg1.m4s")
        assertArrayEquals(plainA, mdatPayload(out))
        assertArrayEquals(session.decryptSegment(keyUri, segment), out)
        // One request for it, made beside the init's, and closed once read.
        assertEquals(1, served.opens("https://cdn.example/seg1.m4s"))
        assertTrue(served.log.any { it.startsWith("open https://cdn.example/seg1.m4s fairplay-ahead") })
        assertTrue(served.log.any { it.startsWith("close https://cdn.example/seg1.m4s ") })
        // The next segment is asked for when the player asks, as before; the init again asks for nothing more.
        readAll(factory.createDataSource(), "https://cdn.example/init.mp4")
        assertArrayEquals(out, readAll(factory.createDataSource(), "https://cdn.example/seg2.m4s"))
        assertEquals(1, served.opens("https://cdn.example/seg1.m4s"))
        assertEquals(1, served.opens("https://cdn.example/seg2.m4s"))
        assertFalse(served.log.any { it.startsWith("open https://cdn.example/seg2.m4s fairplay-ahead") })
    }

    @Test
    fun aMasterBroughtByTheAnswerIsServedOnceWithoutAsking() {
        val session = session()
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=900000\nhttps://addon.example/a/variant.m3u8?v=0\n"
        val fetched = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nhttps://addon.example/a/variant.m3u8?v=1\n"
        session.bring("https://addon.example/a/master.m3u8", master.toByteArray())
        val served = Served(mapOf("https://addon.example/a/master.m3u8" to fetched.toByteArray()))
        val factory = FairPlayDataSource.Factory({ served.source() }, session)
        assertEquals(master, String(readAll(factory.createDataSource(), "https://addon.example/a/master.m3u8")))
        assertEquals(0, served.opens("https://addon.example/a/master.m3u8"))
        // Asked for again (a player that starts over): from the addon, as before.
        assertEquals(fetched, String(readAll(factory.createDataSource(), "https://addon.example/a/master.m3u8")))
        assertEquals(1, served.opens("https://addon.example/a/master.m3u8"))
    }

    /** A video with two pictures and one sound, three segments each, the smaller picture named first. */
    private fun beginning(startMs: Long): Pair<Served, FairPlayDataSource.Factory> {
        val list = { name: String ->
            "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"$keyUri\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n" +
                "#EXT-X-MAP:URI=\"https://cdn.example/$name-init.mp4\"\n" +
                (1..3).joinToString("\n") { "#EXTINF:6.0,\nhttps://cdn.example/$name-$it.m4s" } + "\n#EXT-X-ENDLIST\n"
        }
        val index = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",DEFAULT=YES,URI=\"https://cdn.example/sound.m3u8\"\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=400000,RESOLUTION=640x360,AUDIO=\"a\"\nhttps://cdn.example/small.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=8000000,RESOLUTION=1920x1080,AUDIO=\"a\"\nhttps://cdn.example/large.m3u8\n"
        val init = buildInit(crypt = 1, skip = 9, codec = "avc1", kind = "video")
        val segment = fragment(encryptSamples(plainA, subsA, 1, 9), sizesA, subsA)
        val served = Served(
            buildMap {
                put("https://cdn.example/index.m3u8", index.toByteArray())
                for (name in listOf("small", "large", "sound")) {
                    put("https://cdn.example/$name.m3u8", list(name).toByteArray())
                    put("https://cdn.example/$name-init.mp4", init)
                    for (n in 1..3) put("https://cdn.example/$name-$n.m4s", segment)
                }
            },
        )
        val session = FairPlaySession(
            listOf(AppleFairPlayKey(keyUri, Base64.getEncoder().encodeToString(testKey), Base64.getEncoder().encodeToString(testIv))),
            begins = com.music.bitchord.data.apple.HlsStart(30_000_000),
            startMs = startMs,
        )
        return served to FairPlayDataSource.Factory({ served.source() }, session)
    }

    @Test
    fun theFirstQuestionBringsEverythingTheVideoBeginsWith() {
        val (served, factory) = beginning(startMs = 0)
        val index = String(readAll(factory.createDataSource(), "https://cdn.example/index.m3u8"))
        assertTrue("the picture that is played comes first", index.indexOf("large.m3u8") < index.indexOf("small.m3u8"))
        // All of it is asked for before the player asks for anything more.
        val wanted = listOf("large.m3u8", "sound.m3u8", "large-init.mp4", "large-1.m4s", "sound-init.mp4", "sound-1.m4s").map { "https://cdn.example/$it" }
        val until = System.currentTimeMillis() + 5_000
        while (wanted.any { served.opens(it) == 0 } && System.currentTimeMillis() < until) Thread.sleep(10)
        assertEquals(wanted.associateWith { 1 }, wanted.associateWith { served.opens(it) })
        val list = String(readAll(factory.createDataSource(), "https://cdn.example/large.m3u8"))
        assertFalse(list.contains("skd://"))
        readAll(factory.createDataSource(), "https://cdn.example/large-init.mp4")
        assertArrayEquals(plainA, mdatPayload(readAll(factory.createDataSource(), "https://cdn.example/large-1.m4s")))
        // And nothing twice, nor what nobody plays.
        assertEquals(wanted.associateWith { 1 }, wanted.associateWith { served.opens(it) })
        assertEquals(0, served.opens("https://cdn.example/small.m3u8"))
        assertEquals(0, served.opens("https://cdn.example/large-2.m4s"))
        assertEquals("the lists come packed, the pieces as they are", setOf("https://cdn.example/large.m3u8", "https://cdn.example/sound.m3u8"), served.packed)
    }

    @Test
    fun aVideoGoneOnWithBeginsAtItsPlace() {
        val (served, factory) = beginning(startMs = 7_000)
        readAll(factory.createDataSource(), "https://cdn.example/index.m3u8")
        val until = System.currentTimeMillis() + 5_000
        while (served.opens("https://cdn.example/sound-2.m4s") + served.opens("https://cdn.example/large-2.m4s") < 2 && System.currentTimeMillis() < until) Thread.sleep(10)
        assertEquals(1, served.opens("https://cdn.example/large-2.m4s"))
        assertEquals(1, served.opens("https://cdn.example/sound-2.m4s"))
        assertEquals(0, served.opens("https://cdn.example/large-1.m4s"))
    }

    @Test
    fun aSegmentAskedForAheadThatFailsOrIsNotTakenCostsNothing() {
        val segment = fragment(encryptSamples(plainA, subsA, 1, 9), sizesA, subsA)
        val init = buildInit(crypt = 1, skip = 9, codec = "avc1", kind = "video")
        // Refused the first time: the player's own request goes on as before.
        val refusing = session()
        refusing.transformPlaylist("https://cdn.example/v.m3u8", videoPlaylist.toByteArray())
        val bodies = mapOf("https://cdn.example/init.mp4" to init, "https://cdn.example/seg1.m4s" to segment)
        val flaky = Served(bodies, failOnce = setOf("https://cdn.example/seg1.m4s"))
        val factory = FairPlayDataSource.Factory({ flaky.source() }, refusing)
        readAll(factory.createDataSource(), "https://cdn.example/init.mp4")
        assertArrayEquals(plainA, mdatPayload(readAll(factory.createDataSource(), "https://cdn.example/seg1.m4s")))
        val seg1 = flaky.log.filter { it.startsWith("open https://cdn.example/seg1.m4s ") }
        assertEquals(2, seg1.size) // the early one, refused, then the player's own
        assertTrue(seg1[0].endsWith(" fairplay-ahead"))
        assertFalse(seg1[1].endsWith(" fairplay-ahead"))

        // Never taken (the player began elsewhere): closed after a while, so it downloads no further.
        val idle = session()
        idle.transformPlaylist("https://cdn.example/v.m3u8", videoPlaylist.toByteArray())
        val left = Served(bodies)
        val idleFactory = FairPlayDataSource.Factory({ left.source() }, idle)
        readAll(idleFactory.createDataSource(), "https://cdn.example/init.mp4")
        val until = System.currentTimeMillis() + 5_000
        while (left.log.none { it.startsWith("close https://cdn.example/seg1.m4s ") } && System.currentTimeMillis() < until) {
            Thread.sleep(50)
        }
        assertEquals(1, left.opens("https://cdn.example/seg1.m4s"))
        assertTrue(left.log.any { it.startsWith("close https://cdn.example/seg1.m4s ") })

        // A playlist of byte ranges: nothing asked for ahead.
        val ranged = session()
        ranged.transformPlaylist(
            "https://cdn.example/r.m3u8",
            ("#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"$keyUri\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n" +
                "#EXT-X-MAP:URI=\"all.mp4\",BYTERANGE=\"900@0\"\n#EXTINF:6,\n#EXT-X-BYTERANGE:5000@900\nall.mp4\n").toByteArray(),
        )
        val whole = Served(mapOf("https://cdn.example/all.mp4" to init))
        readAll(FairPlayDataSource.Factory({ whole.source() }, ranged).createDataSource(), "https://cdn.example/all.mp4")
        Thread.sleep(100)
        assertFalse(whole.log.any { it.contains("fairplay-ahead") })
    }

    private fun streamed(session: FairPlaySession, segment: ByteArray, piece: Int, ask: Int): ByteArray {
        var at = 0
        val stream = session.streamSegment(keyUri) { buffer, offset, length ->
            if (at >= segment.size) {
                -1
            } else {
                val count = minOf(length, piece, segment.size - at)
                segment.copyInto(buffer, offset, at, at + count)
                at += count
                count
            }
        }
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(ask)
        while (true) {
            val read = stream.read(buffer, 0, ask)
            if (read == -1) break
            assertTrue(read > 0)
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /** One moof + mdat; [lead] bytes in the mdat before the samples; [baseOffset]: tfhd's absolute base instead of the moof. */
    private fun fragment(
        encrypted: ByteArray,
        sampleSizes: List<Int>,
        subSamples: List<List<Pair<Int, Int>>>,
        lead: Int = 0,
        baseOffset: Long? = null,
    ): ByteArray {
        val sencPayload = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 0, 2))
            write(u32(sampleSizes.size))
            for (subs in subSamples) {
                write(u16(subs.size))
                for ((clear, protectedSize) in subs) {
                    write(u16(clear))
                    write(u32(protectedSize))
                }
            }
        }.toByteArray()
        val tfhd = if (baseOffset == null) {
            box("tfhd", byteArrayOf(0, 2, 0, 0) + u32(1))
        } else {
            box("tfhd", byteArrayOf(0, 0, 0, 1) + u32(1) + u32((baseOffset ushr 32).toInt()) + u32(baseOffset.toInt()))
        }
        val trunPayload = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 2, 1))
            write(u32(sampleSizes.size))
            write(u32(0))
            for (size in sampleSizes) write(u32(size))
        }.toByteArray()
        val traf = box(
            "traf",
            tfhd + box("senc", sencPayload) +
                box("saiz", byteArrayOf(0, 0, 0, 0, 0) + u32(sampleSizes.size) + byteArrayOf(8)) +
                box("saio", byteArrayOf(0, 0, 0, 0) + u32(1) + u32(16)) +
                box("trun", trunPayload),
        )
        val moof = box("moof", box("mfhd", byteArrayOf(0, 0, 0, 0) + u32(1)) + traf)
        val trunAt = findBox(moof, "trun") ?: error("trun")
        putU32(moof, trunAt + 16, moof.size + 8 + lead)
        return moof + box("mdat", ByteArray(lead) { 0x55 } + encrypted)
    }

    private fun u32At(data: ByteArray, at: Int): Int =
        ((data[at].toInt() and 0xFF) shl 24) or ((data[at + 1].toInt() and 0xFF) shl 16) or
            ((data[at + 2].toInt() and 0xFF) shl 8) or (data[at + 3].toInt() and 0xFF)

    /** The size of the (stripped) moof at [at] of a decrypted segment. */
    private fun strippedSize(data: ByteArray, at: Int): Int = u32At(data, at)

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArray(8 + payload.size)
        val size = out.size
        out[0] = (size ushr 24).toByte(); out[1] = (size ushr 16).toByte()
        out[2] = (size ushr 8).toByte(); out[3] = size.toByte()
        type.toByteArray(Charsets.ISO_8859_1).copyInto(out, 4)
        payload.copyInto(out, 8)
        return out
    }

    private fun u32(value: Int) = byteArrayOf(
        (value ushr 24).toByte(), (value ushr 16).toByte(),
        (value ushr 8).toByte(), value.toByte(),
    )

    private fun u16(value: Int) = byteArrayOf((value ushr 8).toByte(), value.toByte())

    private fun buildInit(crypt: Int, skip: Int, codec: String, kind: String): ByteArray {
        val tencPayload = ByteArrayOutputStream().apply {
            write(byteArrayOf(1, 0, 0, 0, 0, ((crypt shl 4) or skip).toByte(), 1, 0))
            write(ByteArray(16))
            write(16)
            write(ByteArray(16) { 0x22 })
        }.toByteArray()
        val sinf = box(
            "sinf",
            box("frma", codec.toByteArray(Charsets.ISO_8859_1)) +
                box("schm", byteArrayOf(0, 0, 0, 0) + "cbcs".toByteArray() + byteArrayOf(0, 1, 0, 0)) +
                box("schi", box("tenc", tencPayload)),
        )
        val fixed = if (kind == "video") ByteArray(78) else ByteArray(28)
        val entryType = if (kind == "video") "encv" else "enca"
        val entry = box(
            entryType,
            fixed + sinf + box(if (kind == "video") "avcC" else "esds", ByteArray(8) { 1 }),
        )
        val stsd = box(
            "stsd",
            byteArrayOf(0, 0, 0, 0) + u32(1) + entry,
        )
        val seig = box("sgpd", byteArrayOf(1, 0, 0, 0) + "seig".toByteArray() + ByteArray(8))
        val roll = box("sgpd", byteArrayOf(1, 0, 0, 0) + "roll".toByteArray() + ByteArray(8))
        val stbl = box("stbl", stsd + seig + roll + box("stts", ByteArray(8)))
        val minf = box("minf", stbl)
        val mdia = box("mdia", minf)
        val trak = box("trak", mdia)
        val moov = box(
            "moov",
            box("mvhd", ByteArray(100)) + trak + box("pssh", ByteArray(32)),
        )
        return box("ftyp", "isom".toByteArray() + ByteArray(8)) + moov + box("pssh", ByteArray(16))
    }

    private fun encryptSamples(plain: ByteArray, subSamples: List<List<Pair<Int, Int>>>, crypt: Int, skip: Int): ByteArray {
        val out = plain.copyOf()
        val cipher = Cipher.getInstance("AES/CBC/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(testKey, "AES"), IvParameterSpec(testIv))
        }
        var cursor = 0
        for (sampleSubs in subSamples) {
            for ((clear, protectedSize) in sampleSubs) {
                cursor += clear
                encryptRegion(out, cursor, protectedSize, cipher, crypt, skip)
                cursor += protectedSize
            }
        }
        return out
    }

    private fun encryptRegion(
        data: ByteArray,
        offset: Int,
        length: Int,
        cipher: Cipher,
        cryptBlocks: Int,
        skipBlocks: Int,
    ) {
        if (cryptBlocks == 0 || skipBlocks == 0) {
            val aligned = (length / 16) * 16
            if (aligned > 0) {
                val encoded = cipher.doFinal(data, offset, aligned)
                System.arraycopy(encoded, 0, data, offset, aligned)
            }
            return
        }
        val cryptBytes = cryptBlocks * 16
        val patternBytes = (cryptBlocks + skipBlocks) * 16
        val chunks = ArrayList<Pair<Int, Int>>()
        var at = 0
        while (at < length) {
            val take = minOf(cryptBytes, length - at)
            val aligned = (take / 16) * 16
            if (aligned <= 0) break
            chunks.add((offset + at) to aligned)
            at += patternBytes
        }
        if (chunks.isEmpty()) return
        val joined = ByteArray(chunks.sumOf { it.second })
        var pos = 0
        for ((start, count) in chunks) {
            System.arraycopy(data, start, joined, pos, count)
            pos += count
        }
        val encrypted = cipher.doFinal(joined)
        pos = 0
        for ((start, count) in chunks) {
            System.arraycopy(encrypted, pos, data, start, count)
            pos += count
        }
    }

    private fun buildSegment(
        mdatPayload: ByteArray,
        sampleSizes: List<Int>,
        subSamples: List<List<Pair<Int, Int>>>,
    ): ByteArray {
        val sencPayload = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 0, 2)) // flags = subsample encryption
            write(u32(sampleSizes.size))
            for (subs in subSamples) {
                write(u16(subs.size))
                for ((clear, protectedSize) in subs) {
                    write(u16(clear))
                    write(u32(protectedSize))
                }
            }
        }.toByteArray()
        val senc = box("senc", sencPayload)
        val saiz = box("saiz", byteArrayOf(0, 0, 0, 0, 0, sampleSizes.size.toByte()) + u32(sampleSizes.size) + byteArrayOf(8))
        val saio = box("saio", byteArrayOf(0, 0, 0, 0) + u32(1) + u32(16))
        val tfhd = box("tfhd", byteArrayOf(0, 2, 0, 0) + u32(1)) // default-base-is-moof
        val trunPayload = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 2, 1)) // flags: data_offset + sample_size
            write(u32(sampleSizes.size))
            write(u32(0)) // data_offset placeholder
            for (size in sampleSizes) write(u32(size))
        }.toByteArray()
        val trun = box("trun", trunPayload)
        val traf = box("traf", tfhd + senc + saiz + saio + trun)
        val moof = box("moof", box("mfhd", byteArrayOf(0, 0, 0, 0) + u32(1)) + traf)
        // trun data_offset is relative to moof start and points at mdat payload.
        val moofSize = moof.size
        val dataOffset = moofSize + 8
        val trunOffsetInMoof = findBox(moof, "trun") ?: error("trun")
        putU32(moof, trunOffsetInMoof + 16, dataOffset)
        val mdat = box("mdat", mdatPayload)
        return moof + mdat
    }

    private fun findBox(data: ByteArray, type: String, start: Int = 0, end: Int = data.size): Int? {
        var at = start
        while (at + 8 <= end) {
            val size = ((data[at].toInt() and 0xFF) shl 24) or
                ((data[at + 1].toInt() and 0xFF) shl 16) or
                ((data[at + 2].toInt() and 0xFF) shl 8) or
                (data[at + 3].toInt() and 0xFF)
            val boxType = String(data, at + 4, 4, Charsets.ISO_8859_1)
            if (boxType == type) return at
            if (size < 8 || at + size > end) return null
            if (boxType == "moof" || boxType == "traf") {
                findBox(data, type, at + 8, at + size)?.let { return it }
            }
            at += size
        }
        return null
    }

    private fun mdatPayload(data: ByteArray): ByteArray {
        var at = 0
        while (at + 8 <= data.size) {
            val size = ((data[at].toInt() and 0xFF) shl 24) or
                ((data[at + 1].toInt() and 0xFF) shl 16) or
                ((data[at + 2].toInt() and 0xFF) shl 8) or
                (data[at + 3].toInt() and 0xFF)
            val type = String(data, at + 4, 4, Charsets.ISO_8859_1)
            if (type == "mdat") return data.copyOfRange(at + 8, at + size)
            if (size < 8) break
            at += size
        }
        error("no mdat")
    }

    private fun putU32(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 24).toByte()
        data[offset + 1] = (value ushr 16).toByte()
        data[offset + 2] = (value ushr 8).toByte()
        data[offset + 3] = value.toByte()
    }
}
