package com.music.bitchord.data.apple

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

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

internal class FairPlaySession(keys: List<AppleFairPlayKey>) {
    private val keyMap: Map<String, FairPlayKeyMaterial?> = keys.associate { item ->
        val decoded = runCatching {
            val key = Base64.getDecoder().decode(item.key)
            val iv = Base64.getDecoder().decode(item.iv)
            if (key.size == 16 && iv.size == 16) FairPlayKeyMaterial(key, iv) else null
        }.getOrNull()
        item.uri to decoded
    }
    private val refs = ConcurrentHashMap<String, FairPlayTrackRef>()
    private val cryptoByKey = ConcurrentHashMap<String, FairPlayCrypto>()

    fun ref(url: String): FairPlayTrackRef? = refs[url]

    fun keyMaterial(keyUri: String): FairPlayKeyMaterial? = keyMap[keyUri]

    /**
     * Reads a media playlist, records which key and whether an init/segment
     * each URL is, and returns the same playlist without FairPlay key lines so
     * Media3 treats the decrypted fMP4 as clear.
     */
    fun transformPlaylist(playlistUrl: String, raw: ByteArray): ByteArray {
        val text = String(raw, Charsets.UTF_8)
        val base = runCatching { URI(playlistUrl) }.getOrNull()
        val out = StringBuilder(text.length)
        var currentKey: String? = null
        var changed = false
        val lines = text.split('\n')
        for ((index, rawLine) in lines.withIndex()) {
            val line = rawLine.trimEnd('\r')
            if (line.startsWith("#EXT-X-KEY:")) {
                val uri = attribute(line, "URI")
                if (uri.startsWith("skd://")) {
                    currentKey = uri
                    changed = true
                    continue
                }
            }
            if (base != null && currentKey != null) {
                if (line.startsWith("#EXT-X-MAP:")) {
                    val uri = attribute(line, "URI")
                    if (uri.isNotEmpty()) {
                        refs[resolve(base, uri)] = FairPlayTrackRef(currentKey, init = true)
                    }
                } else if (line.isNotEmpty() && !line.startsWith("#")) {
                    refs[resolve(base, line.trim())] = FairPlayTrackRef(currentKey, init = false)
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
        val material = keyMap[keyUri] ?: throw IOException("FairPlay key is missing for $keyUri")
        val crypto = cryptoByKey[keyUri] ?: throw IOException("FairPlay init segment was not read yet")
        return FairPlayMp4.decryptSegment(raw, material.key, material.iv, crypto)
    }

    private fun attribute(line: String, name: String): String {
        val match = Regex("""(?:^|[:,])${Regex.escape(name)}="([^"]*)"""").find(line) ?: return ""
        return match.groupValues[1]
    }

    private fun resolve(base: URI, relative: String): String {
        val target = runCatching { base.resolve(relative.trim()) }.getOrNull() ?: return relative.trim()
        return target.toString()
    }
}

/** Wraps the video connections and handles FairPlay playlists, init and media bytes. */
internal class FairPlayDataSource(
    private val upstream: DataSource,
    private val session: FairPlaySession,
) : BaseDataSource(/* isNetwork = */ true) {
    private var direct = false
    private var data: ByteArray? = null
    private var startPosition = 0
    private var lengthToRead = 0
    private var served = 0
    private var responseHeaders: Map<String, List<String>> = emptyMap()
    private var opened = false
    private var currentUri: Uri? = null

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
        transferInitializing(dataSpec)
        transferStarted(dataSpec)
        opened = true
        try {
            val whole = dataSpec.buildUpon()
                .setPosition(0)
                .setLength(C.LENGTH_UNSET.toLong())
                .build()
            upstream.open(whole)
            val raw = try {
                readAll(upstream)
            } finally {
                responseHeaders = upstream.responseHeaders
                upstream.close()
            }
            val output = when {
                playlist -> session.transformPlaylist(url, raw)
                ref!!.init -> session.sanitizeInit(ref.keyUri, raw)
                else -> session.decryptSegment(ref.keyUri, raw)
            }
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
            transferEnded()
            opened = false
            throw error
        } catch (error: Exception) {
            runCatching { upstream.close() }
            transferEnded()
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
        val source = data ?: return -1
        if (served >= lengthToRead) return -1
        val count = minOf(readLength, lengthToRead - served)
        System.arraycopy(source, startPosition + served, buffer, offset, count)
        served += count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = currentUri

    override fun getResponseHeaders(): Map<String, List<String>> = responseHeaders

    override fun close() {
        if (direct) {
            runCatching { upstream.close() }
        } else if (opened) {
            runCatching { upstream.close() }
        }
        if (opened) {
            transferEnded()
            opened = false
        }
        direct = false
        data = null
        startPosition = 0
        lengthToRead = 0
        served = 0
        responseHeaders = emptyMap()
        currentUri = null
    }

    private fun readAll(source: DataSource): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = source.read(buffer, 0, buffer.size)
            if (read == -1) break
            if (read > 0) out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val session: FairPlaySession,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            FairPlayDataSource(upstream.createDataSource(), session)
    }
}

private data class Mp4Box(val type: String, val start: Int, val header: Int, val size: Int) {
    val payload: Int get() = start + header
    val end: Int get() = start + size
}

private class CryptoHolder(var value: FairPlayCrypto? = null)

private data class SubSample(val clear: Int, val protectedSize: Int)

private data class SampleSpan(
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

    fun decryptSegment(raw: ByteArray, key: ByteArray, iv: ByteArray, crypto: FairPlayCrypto): ByteArray {
        val boxes = parseBoxes(raw)
        val out = ByteArrayOutputStream(raw.size)
        var index = 0
        while (index < boxes.size) {
            val box = boxes[index]
            if (box.type == "moof" && index + 1 < boxes.size && boxes[index + 1].type == "mdat") {
                val mdat = boxes[index + 1]
                val spans = parseSpans(raw, box, mdat)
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

    private fun parseSpans(data: ByteArray, moof: Mp4Box, mdat: Mp4Box): List<SampleSpan> {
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
            val base = baseDataOffset ?: moof.start.toLong()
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

    private fun stripMoofEncryption(data: ByteArray, moof: Mp4Box): ByteArray {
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
