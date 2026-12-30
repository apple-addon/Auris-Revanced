package com.music.bitchord.download

import com.music.bitchord.data.lyrics.EmbeddedLyrics
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/** Songs over 32 MB were saved without lyrics and could not be jumped in (30 December 2026). */
class Mp4OnDiskTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val lyrics = "[00:01.00]First line\n[00:05.00]Second line"

    private fun u32(v: Long) = ByteArray(4) { (v shr (8 * (3 - it))).toByte() }

    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().also { o -> parts.forEach(o::write) }.toByteArray()
        return u32(8L + body.size) + type.toByteArray(Charsets.ISO_8859_1) + body
    }

    private val moovInFragments = box(
        "moov",
        box("trak", box("tkhd", u32(0), u32(0), u32(0), u32(1), u32(0), u32(0)), box("mdia", box("mdhd", u32(0), u32(0), u32(0), u32(48_000), u32(0), u32(0)))),
        box("mvex", box("trex", u32(0), u32(1), u32(1), u32(0), u32(0), u32(0))),
    )

    private fun moof(n: Int, samples: Int, ticks: Long, bytesEach: Int, flags: Long = 0x20000): ByteArray {
        val each = ByteArrayOutputStream().also { o -> repeat(samples) { o.write(u32(ticks)); o.write(u32(bytesEach.toLong())) } }.toByteArray()
        return box(
            "moof",
            box("traf", box("tfhd", u32(flags), u32(1)), box("tfdt", u32(0), u32(n * samples * ticks)), box("trun", u32(0x300), u32(samples.toLong()), each)),
        )
    }

    private fun inFragments(fragments: Int): ByteArray = ByteArrayOutputStream().also { out ->
        out.write(box("ftyp", "iso6".toByteArray(), u32(0)))
        out.write(moovInFragments)
        repeat(fragments) { n ->
            out.write(moof(n, samples = 4, ticks = 4096, bytesEach = 10))
            out.write(box("mdat", ByteArray(40) { (n + it).toByte() }))
        }
    }.toByteArray()

    private fun tag(front: ByteArray) =
        Mp4Tagger.tag(front, "Title", "Artist", "Album", lyrics, byteArrayOf(1, 2, 3), coverIsPng = false, wordLyrics = null)

    private fun onDisk(file: File): ByteArray? {
        val out = ByteArrayOutputStream()
        val done = file.inputStream().use { Mp4OnDisk.rewrite(it.channel, out, ::tag) }
        if (!done) assertEquals("nothing half written", 0, out.size())
        return out.toByteArray().takeIf { done }
    }

    private fun saved(bytes: ByteArray) = folder.newFile().apply { writeBytes(bytes) }

    @Test
    fun `finished on disk a file in fragments is what it was when finished in memory`() {
        val original = inFragments(5)
        val file = saved(original)
        assertTrue(file.inputStream().use { Mp4OnDisk.unfinished(it.channel) })

        val finished = onDisk(file)!!
        assertArrayEquals(tag(Mp4Sidx.ensure(original)), finished)
        assertEquals(lyrics, EmbeddedLyrics.fromBytes(finished))
        assertFalse(saved(finished).inputStream().use { Mp4OnDisk.unfinished(it.channel) })
    }

    @Test
    fun `an ordinary file with its table in front too`() {
        fun file(shift: Int) = box("ftyp", "M4A ".toByteArray(), u32(0)).let { ftyp ->
            fun moov(at: Long) = box(
                "moov",
                box("trak", box("mdia", box("minf", box("stbl", box("stco", u32(0), u32(2), u32(at), u32(at + 20)))))),
            )
            val sound = (ftyp.size + moov(0).size + 8 + shift).toLong()
            ftyp + moov(sound) + box("mdat", ByteArray(40) { it.toByte() })
        }
        val original = file(0)
        val finished = onDisk(saved(original))!!
        assertArrayEquals(tag(original), finished)
        // Apple's songs come like this: one saved over the old limit is known by its missing tag.
        assertTrue(saved(original).inputStream().use { Mp4OnDisk.unfinished(it.channel) })
        assertFalse(saved(finished).inputStream().use { Mp4OnDisk.unfinished(it.channel) })
    }

    @Test
    fun `a song far over the old limit gets its lyrics and its index`() {
        // 48 MB, as holes: what counts is that they are never read into memory.
        val file = folder.newFile()
        val each = 12 * 1024 * 1024
        RandomAccessFile(file, "rw").use { out ->
            out.write(box("ftyp", "iso6".toByteArray(), u32(0)))
            out.write(moovInFragments)
            repeat(4) { n ->
                out.write(moof(n, samples = 1, ticks = 48_000, bytesEach = each))
                out.write(u32(8L + each) + "mdat".toByteArray())
                out.setLength(out.length() + each)
                out.seek(out.length())
            }
        }
        val target = folder.newFile()
        assertTrue(target.outputStream().use { sink -> file.inputStream().use { Mp4OnDisk.rewrite(it.channel, sink, ::tag) } })

        val head = target.inputStream().use { it.readNBytes(64 * 1024) }
        assertEquals(lyrics, EmbeddedLyrics.fromBytes(head))
        val tops = Mp4Boxes.boxes(head).map { it.type }
        assertEquals(listOf("ftyp", "moov", "sidx"), tops.take(3))
        val sidx = Mp4Boxes.boxes(head).first { it.type == "sidx" }
        assertEquals("four seconds in four pieces", 4, sidx.size.minus(40) / 12)
        assertEquals(file.length() + (head.indexOfMoofAfter(sidx) - firstMoof(file)), target.length())
    }

    private fun ByteArray.indexOfMoofAfter(sidx: Mp4Boxes.Box): Long = sidx.end.toLong()

    private fun firstMoof(file: File): Long =
        file.inputStream().use { it.readNBytes(4096) }.let { head -> Mp4Boxes.boxes(head).first { it.type == "moof" }.offset.toLong() }

    @Test
    fun `what cannot be finished safely is left as it came`() {
        // The table behind the sound, and a fragment that names absolute places in the file.
        val behind = box("ftyp", u32(0)) + box("mdat", ByteArray(9 * 1024 * 1024)) + box("moov", box("trak"))
        assertEquals(null, onDisk(saved(behind)))
        val absolute = box("ftyp", u32(0)) + moovInFragments + moof(0, 4, 4096, 10, flags = 0x1) + box("mdat", ByteArray(40))
        assertEquals(null, onDisk(saved(absolute)))
        assertEquals(null, onDisk(saved("no mp4 at all".toByteArray())))
    }
}
