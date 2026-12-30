package com.music.bitchord.download

import com.music.bitchord.download.Mp4Boxes.child
import com.music.bitchord.download.Mp4Boxes.readU32
import com.music.bitchord.download.Mp4Boxes.readU64
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel

/**
 * Finishes a downloaded MP4 without ever holding it in memory: its tags ([Mp4Tagger]) and, for a fragmented one, the index
 * it needs in order to seek ([Mp4Sidx]).
 *
 * Both were done on the whole file in memory, which had to end at 32 MB. Everything Lossless, Hi-Res or Dolby above that was
 * saved unfinished (found 2026-12-30, on a phone without internet): no lyrics, no title, no cover, and every jump in the
 * song ignored. What has to be read is the front of the file and the small head of every fragment; the sound is copied.
 */
internal object Mp4OnDisk {

    private class Top(val type: String, val offset: Long, val size: Long) {
        val end get() = offset + size
    }

    /** The front and what lies behind it; null for a layout this does not finish. */
    private class Layout(val front: ByteArray, val moov: Mp4Boxes.Box, val moofs: List<Top>, val indexed: Boolean, val size: Long)

    /**
     * Writes [source] to [sink] with its front run through [tag] and with an index if it lacks one. False, and nothing
     * written, when there is nothing to do or no safe way to do it: `moov` behind the sound, a fragment that names absolute
     * places in the file.
     */
    fun rewrite(source: FileChannel, sink: OutputStream, tag: (ByteArray) -> ByteArray): Boolean {
        val layout = layoutOf(source) ?: return false
        val index = if (layout.indexed || layout.moofs.isEmpty()) null else index(source, layout) ?: return false
        val front = tag(layout.front)
        if (front === layout.front && index == null) return false
        sink.write(front)
        index?.let(sink::write)
        val out = Channels.newChannel(sink)
        var at = layout.moov.end.toLong()
        while (at < layout.size) {
            val moved = source.transferTo(at, minOf(layout.size - at, COPY), out)
            if (moved <= 0) error("file ended ${layout.size - at} B before its end")
            at += moved
        }
        return true
    }

    /** Without a tag (no lyrics, no title, no cover), or in fragments and without an index: it plays from its beginning only. */
    fun unfinished(source: FileChannel): Boolean = layoutOf(source)?.let { layout ->
        val meta = child(layout.front, layout.moov, "udta")?.let { child(layout.front, it, "meta") }
        // `meta` counts a version before its first box.
        val tagged = meta != null && Mp4Boxes.boxes(layout.front, meta.content + 4, meta.end).any { it.type == "ilst" }
        !tagged || layout.moofs.isNotEmpty() && !layout.indexed
    } ?: false

    private fun layoutOf(source: FileChannel): Layout? {
        val size = source.size()
        val tops = mutableListOf<Top>()
        var at = 0L
        while (at + 8 <= size) {
            val head = read(source, at, minOf(16L, size - at).toInt()) ?: return null
            val declared = readU32(head, 0)
            val length = when (declared) {
                1L -> if (head.size < 16) return null else readU64(head, 8)
                0L -> size - at
                else -> declared
            }
            // A last box that was cut off is no reason to leave the rest unfinished, one in the middle cannot be told from it.
            if (length < 8 || at + length > size) break
            tops += Top(String(head, 4, 4, Charsets.ISO_8859_1), at, length)
            at += length
        }
        val moov = tops.firstOrNull { it.type == "moov" } ?: return null
        if (moov.end > FRONT_MOST) return null
        val moofs = tops.filter { it.type == "moof" }
        if (moofs.isNotEmpty() && moofs.first().offset < moov.end) return null
        val front = read(source, 0, moov.end.toInt()) ?: return null
        val box = Mp4Boxes.boxes(front).firstOrNull { it.type == "moov" } ?: return null
        return Layout(front, box, moofs, tops.any { it.type == "sidx" }, size)
    }

    private fun index(source: FileChannel, layout: Layout): ByteArray? {
        val track = Mp4Sidx.track(layout.front, layout.moov) ?: return null
        var decodeTime = 0L
        val spans = layout.moofs.mapIndexed { i, moof ->
            val bytes = read(source, moof.offset, moof.size.toInt()) ?: return null
            val box = Mp4Boxes.boxes(bytes).firstOrNull() ?: return null
            if (i == 0) decodeTime = Mp4Sidx.decodeTime(bytes, box) ?: 0L
            val ticks = Mp4Boxes.duration(bytes, box, track.id, track.duration) ?: return null
            // Up to the next one, whatever lies between: see [Mp4Sidx].
            Mp4Sidx.Span((layout.moofs.getOrNull(i + 1)?.offset ?: layout.size) - moof.offset, ticks)
        }
        return Mp4Sidx.box(track, layout.moofs.first().offset - layout.moov.end, decodeTime, spans)
    }

    private fun read(source: FileChannel, at: Long, count: Int): ByteArray? {
        if (count < 0 || count > FRONT_MOST) return null
        val buffer = ByteBuffer.allocate(count)
        while (buffer.hasRemaining()) if (source.read(buffer, at + buffer.position()) < 0) return null
        return buffer.array()
    }

    /** `moov` of a file in fragments is some hundred bytes, of an ordinary song some hundred kilobytes. */
    private const val FRONT_MOST = 8L * 1024 * 1024
    private const val COPY = 1L * 1024 * 1024
}
