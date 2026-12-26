package com.music.bitchord.playback

import com.music.bitchord.playback.smart.VersionShift
import com.music.bitchord.playback.smart.VersionShift.Sound
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same spot in a song's other version: from Apple's lyric file, and by ear. */
class VersionShiftTest {
    private val rate = 48_000.0

    /** Notes at uneven moments, bass and treble; [late] ms later, and with [tone] as another mix colours them. */
    private fun song(late: Int, tone: Double, seconds: Double = 6.0, seed: Int = 5): FloatArray {
        val out = FloatArray((seconds * rate).toInt())
        val random = Random(seed)
        var at = 0.05
        while (at < seconds) {
            val low = random.nextBoolean()
            val pitch = if (low) 60.0 + random.nextInt(90) else 1_500.0 + random.nextInt(3_000)
            val loud = 0.2 + random.nextDouble() * 0.5
            val first = ((at + late / 1000.0) * rate).toInt()
            for (i in 0 until (0.12 * rate).toInt()) {
                val k = first + i
                if (k in out.indices) out[k] += (loud * (if (low) tone else 1.0) * exp(-i / (0.03 * rate)) * sin(2 * PI * pitch * i / rate + tone)).toFloat()
            }
            at += 0.04 + random.nextDouble() * 0.16
        }
        return out
    }

    private fun find(late: Int, expected: Int, radius: Int): VersionShift.Match? = VersionShift.match(
        here = Sound(song(0, 1.0), rate, at = 0.0),
        there = Sound(song(late, 0.6), rate, at = 0.0),
        start = 2.0, seconds = 1.5, expected = expected, radius = radius,
    )

    @Test
    fun `finds the spot near what Apple names`() {
        for ((late, named) in listOf(411 to 417, -210 to -229, 61 to 46, 27 to 0, -157 to -163)) {
            val match = find(late, named, 120)
            assertNotNull("$late", match)
            assertEquals("$late", late.toDouble(), match!!.ms.toDouble(), 3.0)
            assertTrue("$late", match.convinces)
        }
    }

    @Test
    fun `finds it without a word from Apple`() {
        for (late in listOf(411, -210, 0)) assertEquals(late.toDouble(), find(late, 0, 600)!!.ms.toDouble(), 3.0)
    }

    @Test
    fun `another song does not convince`() {
        val match = VersionShift.match(
            Sound(song(0, 1.0), rate, 0.0), Sound(song(0, 1.0, seed = 77), rate, 0.0),
            start = 2.0, seconds = 1.5, expected = 0, radius = 600,
        )
        assertFalse("${match?.fit} ${match?.next}", match?.convinces == true)
    }

    @Test
    fun `too little sound is no answer`() {
        assertEquals(null, VersionShift.match(Sound(song(0, 1.0, 1.0), rate, 0.0), Sound(song(0, 1.0), rate, 0.0), 2.0, 1.5, 0, 120)?.ms)
    }

    @Test
    fun `reads Apple's lyric file`() {
        assertEquals(417, VersionShift.read("""<iTunesMetadata leadingSilence="0.020"><audio lyricOffset="0.417" role="spatial"/></iTunesMetadata>"""))
        assertEquals(-229, VersionShift.read("""<audio role="spatial" lyricOffset="-0.229"/>"""))
        assertEquals(0, VersionShift.read("""<iTunesMetadata leadingSilence="0.200"><translations/></iTunesMetadata>"""))
        assertEquals(0, VersionShift.read("""<audio lyricOffset="0.5" role="other"/>"""))
    }
}
