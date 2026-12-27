package com.music.bitchord.data.support

import java.util.zip.GZIPInputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The system log on its way to our inbox: at most 3 MB, and 1 MB packed. */
class PackedLogTest {
    private fun open(bytes: ByteArray) = GZIPInputStream(bytes.inputStream()).readBytes().toString(Charsets.UTF_8)

    @Test
    fun `an ordinary log arrives whole`() {
        val log = (1..5_000).joinToString("\n") { "line $it, with a ▶ and पाँच" }
        assertEquals(log, open(SupportInbox.packed(log)))
    }

    @Test
    fun `too long a log loses its beginning, never its end nor half a character`() {
        val log = "पाँच".repeat(1_000) + "the fault"
        for (whole in 3_000..3_004) {
            val sent = open(SupportInbox.packed(log, whole = whole))
            assertTrue(log.endsWith(sent))
            assertTrue(sent.endsWith("the fault"))
            assertTrue(sent.toByteArray().size in whole - 3..whole)
        }
    }

    @Test
    fun `what packs badly is cut until it fits`() {
        val random = Random(4)
        val log = String(CharArray(200_000) { (33 + random.nextInt(90)).toChar() })
        val sent = SupportInbox.packed(log, most = 50_000)
        assertTrue(sent.size <= 50_000)
        assertTrue(log.endsWith(open(sent)))
    }
}
