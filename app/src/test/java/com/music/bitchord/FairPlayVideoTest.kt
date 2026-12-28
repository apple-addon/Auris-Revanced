package com.music.bitchord

import com.music.bitchord.data.apple.AppleFairPlayKey
import com.music.bitchord.data.apple.AppleTvPlayback
import com.music.bitchord.data.apple.FairPlaySession
import java.io.ByteArrayOutputStream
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
import org.junit.Test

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
