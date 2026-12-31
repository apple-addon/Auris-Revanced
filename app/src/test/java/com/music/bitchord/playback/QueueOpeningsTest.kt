package com.music.bitchord.playback

import com.music.bitchord.data.sources.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every song a quick run of skips can land on has its opening read ahead, the second one too. */
class QueueOpeningsTest {

    private val queue = (1..14).map { AudioCache.Upcoming("s$it", TrackMatcher.Target("song $it", "artist")) }

    private fun covered(saved: Set<String>): List<String> {
        val head = AudioCache.headOf(queue.take(AudioCache.QUEUE_DEPTH)) { it in saved }
        return listOfNotNull(head?.mediaId) + AudioCache.openingsOf(queue) { it in saved }.map { it.mediaId }
    }

    @Test
    fun `the next song is read ahead and the eight after it get their opening`() {
        assertEquals((1..9).map { "s$it" }, covered(emptySet()))
    }

    @Test
    fun `with the next song saved on the phone the second is read ahead, and none is asked for twice`() {
        val all = covered(setOf("s1"))
        assertEquals("s2", all.first())
        assertEquals((1..9).map { "s$it" }, all.sortedBy { it.drop(1).toInt() })
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun `the end of the queue is no trouble`() {
        assertEquals(emptyList<AudioCache.Upcoming>(), AudioCache.openingsOf(emptyList()) { false })
        assertEquals(emptyList<AudioCache.Upcoming>(), AudioCache.openingsOf(queue.take(1)) { false })
        assertEquals(listOf("s2"), AudioCache.openingsOf(queue.take(2)) { false }.map { it.mediaId })
    }
}
