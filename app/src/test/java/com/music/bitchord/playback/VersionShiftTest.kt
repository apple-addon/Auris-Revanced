package com.music.bitchord.playback

import androidx.media3.common.C
import com.music.bitchord.playback.audio.SoundGate
import com.music.bitchord.playback.audio.SoundTrail
import com.music.bitchord.playback.smart.VersionShift
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same spot in a song's other version: from Apple's lyric file, and by the sound of both players. */
class VersionShiftTest {
    /** Notes at uneven moments, bass and treble; [late] ms later, and with [tone] as another mix colours them. */
    private fun song(rate: Int, late: Int, tone: Double, seconds: Double = 8.0, seed: Int = 5): FloatArray {
        val out = FloatArray((seconds * rate).toInt())
        val random = Random(seed)
        var at = 0.05
        while (at < seconds) {
            val low = random.nextBoolean()
            val pitch = if (low) 60.0 + random.nextInt(90) else 1_500.0 + random.nextInt(3_000)
            val loud = 0.2 + random.nextDouble() * 0.4
            val first = ((at + late / 1000.0) * rate).toInt()
            for (i in 0 until (0.12 * rate).toInt()) {
                val k = first + i
                if (k in out.indices) {
                    out[k] += (loud * (if (low) tone else 1.0) * exp(-i / (0.03 * rate)) * sin(2 * PI * pitch * i / rate + tone)).toFloat()
                }
            }
            at += 0.04 + random.nextDouble() * 0.16
        }
        return out
    }

    /** As a decoder hands it over: in blocks of [block] frames, from [fromMs] on, named [bias] ms earlier than it is. */
    private fun trail(sound: FloatArray, rate: Int, block: Int, encoding: Int, fromMs: Int = 0, bias: Int = 0): SoundTrail {
        val trail = SoundTrail()
        var frame = fromMs * rate / 1000
        while (frame + block <= sound.size) {
            val bytes = if (encoding == C.ENCODING_PCM_FLOAT) 4 else if (encoding == C.ENCODING_PCM_24BIT) 3 else 2
            val buffer = ByteBuffer.allocateDirect(block * 2 * bytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until block) repeat(2) {
                val x = sound[frame + i].coerceIn(-1f, 0.9999f)
                when (encoding) {
                    C.ENCODING_PCM_FLOAT -> buffer.putFloat(x)
                    C.ENCODING_PCM_24BIT -> (x * 8_388_607).roundToInt().let {
                        buffer.put(it.toByte()).put((it shr 8).toByte()).put((it shr 16).toByte())
                    }
                    else -> buffer.putShort((x * 32_767).roundToInt().toShort())
                }
            }
            buffer.flip()
            trail.write(buffer, frame * 1000.0 / rate - bias, rate, 2, encoding)
            assertEquals("left as it was", 0, buffer.position())
            frame += block
        }
        return trail
    }

    private val stereo = trail(song(44_100, 0, 1.0), 44_100, 4_096, C.ENCODING_PCM_24BIT)

    private fun dolby(late: Int, bias: Int = 0, seed: Int = 5) =
        trail(song(48_000, late, 0.6, seed = seed), 48_000, 1_536, C.ENCODING_PCM_16BIT, bias = bias)

    @Test
    fun `finds the spot near what Apple names`() {
        for ((late, named) in listOf(411 to 417, -210 to -229, 61 to 46, 27 to 0, -157 to -163)) {
            val match = VersionShift.compare(stereo, dolby(late), 3_000, 1_600, named, 450)
            assertNotNull("$late", match)
            assertEquals("$late", late.toDouble(), match!!.ms.toDouble(), 4.0)
            assertTrue("$late ${match.fit} ${match.next}", match.convinces)
        }
    }

    /** The POCO's Dolby decoder: its sound is up to 0.3 s further on than the time it gives it. */
    @Test
    fun `finds what a decoder gives out under a wrong time`() {
        for (bias in listOf(280, 158, -32)) {
            val match = VersionShift.compare(stereo, dolby(-84, bias), 3_000, 1_600, -93, 450)!!
            assertEquals(-84.0 - bias, match.ms.toDouble(), 4.0)
        }
    }

    @Test
    fun `another song does not convince, and too little of it is no answer`() {
        assertFalse(VersionShift.compare(stereo, dolby(0, seed = 77), 3_000, 1_600, 0, 450)?.convinces == true)
        assertNull(VersionShift.compare(stereo, dolby(0), 7_500, 1_600, 0, 450))
        assertNull(VersionShift.compare(SoundTrail(), dolby(0), 3_000, 1_600, 0, 450))
    }

    @Test
    fun `a trail begins anew after a seek and forgets what is long past`() {
        val trail = trail(song(48_000, 0, 1.0, seconds = 12.0), 48_000, 1_024, C.ENCODING_PCM_FLOAT)
        assertTrue(trail.holds(9_000, 11_500))
        assertFalse("over eight seconds ago", trail.holds(1_000, 2_600))
        val piece = ByteBuffer.allocateDirect(48_000 * 4).order(ByteOrder.LITTLE_ENDIAN)
        trail.write(piece, 60_000.0, 48_000, 1, C.ENCODING_PCM_FLOAT)
        assertFalse(trail.holds(9_000, 11_500))
        assertTrue(trail.holds(60_100, 60_900))
    }

    @Test
    fun `the gate takes in what is asked for, waits, and lets the sound through from the spot it is told`() {
        val gate = SoundGate()
        assertEquals(SoundGate.Say.THROUGH, gate.ask(10.0))
        assertFalse(gate.midSong)
        gate.close(untilMs = 5_000.0)
        assertTrue("its lead-in is music here", gate.midSong)
        assertEquals(SoundGate.Say.SWALLOW, gate.ask(4_960.0))
        assertFalse(gate.waiting)
        assertEquals(SoundGate.Say.WAIT, gate.ask(5_024.0))
        assertTrue(gate.waiting)
        gate.open(fromMs = 5_300.0)
        assertEquals(SoundGate.Say.SWALLOW, gate.ask(5_024.0))
        assertEquals(SoundGate.Say.THROUGH, gate.ask(5_312.0))
        assertEquals("open for good", SoundGate.Say.THROUGH, gate.ask(100.0))
        assertFalse("the next song begins at its beginning", gate.midSong)
    }

    @Test
    fun `reads Apple's lyric file`() {
        assertEquals(417, VersionShift.read("""<iTunesMetadata leadingSilence="0.020"><audio lyricOffset="0.417" role="spatial"/></iTunesMetadata>"""))
        assertEquals(-229, VersionShift.read("""<audio role="spatial" lyricOffset="-0.229"/>"""))
        assertEquals(0, VersionShift.read("""<iTunesMetadata leadingSilence="0.200"><translations/></iTunesMetadata>"""))
        assertEquals(0, VersionShift.read("""<audio lyricOffset="0.5" role="other"/>"""))
    }
}
