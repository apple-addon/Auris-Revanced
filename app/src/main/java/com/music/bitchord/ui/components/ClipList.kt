package com.music.bitchord.ui.components

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory
import androidx.media3.exoplayer.upstream.ParsingLoadable

private val Pathway = Regex(""",?PATHWAY-ID="([^"]*)"""")
private val Unused = listOf("#EXT-X-CONTENT-STEERING", "#EXT-X-SESSION-DATA", "#EXT-X-I-FRAME-STREAM-INF", "#EXT-X-MEDIA:TYPE=SUBTITLES")

/**
 * Apple's list of a clip, as far as a clip needs it. It offers its sizes over two networks ("pathways") and not the same sizes over
 * both; Media3 1.11 takes that for a broken list ("The set of available pathway IDs is inconsistent") and plays nothing at all.
 * One network is left, the one Apple names first, and of the pictures the ones every phone shows ([codec], no HDR) where there are any.
 * Three hundred kilobytes become some twenty, which is less to read before the first picture too.
 */
internal fun oneNetwork(list: String, codec: String = "avc1"): String {
    if ("PATHWAY-ID" !in list) return list
    val lines = list.lines()
    val first = Pathway.find(lines.firstOrNull { it.startsWith("#EXT-X-CONTENT-STEERING") } ?: lines.first { "PATHWAY-ID" in it })?.groupValues?.get(1)
    fun here(line: String) = Pathway.find(line)?.groupValues?.get(1)?.let { it == first } ?: true
    fun plain(line: String) = codec in line && ("VIDEO-RANGE" !in line || "VIDEO-RANGE=SDR" in line)
    val sizes = lines.filter { it.startsWith("#EXT-X-STREAM-INF") && here(it) }
    val some = sizes.any(::plain)
    val kept = StringBuilder(32_768)
    var skipAddress = false
    for (line in lines) {
        if (line.startsWith("#EXT-X-STREAM-INF")) skipAddress = !here(line) || some && !plain(line)
        else if (skipAddress && line.isNotBlank() && !line.startsWith("#")) {
            skipAddress = false
            continue
        }
        if (skipAddress && line.startsWith("#EXT-X-STREAM-INF")) continue
        if (Unused.any(line::startsWith) || line.startsWith("#EXT-X-MEDIA") && !here(line)) continue
        kept.append(if (line.startsWith("#EXT")) line.replace(Pathway, "") else line).append('\n')
    }
    return kept.toString()
}

/** Reads a clip's list through [oneNetwork]; the lists of its single sizes are read as they are. */
@OptIn(UnstableApi::class)
internal class ClipListReader : HlsPlaylistParserFactory {
    private val usual = DefaultHlsPlaylistParserFactory()

    override fun createPlaylistParser(): ParsingLoadable.Parser<HlsPlaylist> {
        val reads = usual.createPlaylistParser()
        return ParsingLoadable.Parser { uri, stream -> reads.parse(uri, oneNetwork(stream.readBytes().decodeToString()).byteInputStream()) }
    }

    override fun createPlaylistParser(all: HlsMultivariantPlaylist, before: HlsMediaPlaylist?): ParsingLoadable.Parser<HlsPlaylist> =
        usual.createPlaylistParser(all, before)
}
