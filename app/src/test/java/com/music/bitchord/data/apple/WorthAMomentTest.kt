package com.music.bitchord.data.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorthAMomentTest {
    @Test
    fun `a server that is just starting again, and one that asks for a second, are asked once more`() {
        assertEquals(700L, AppleAwayException(502).worthAMoment())
        assertEquals(2_000L, AppleBusyException(2).worthAMoment())
        assertEquals(500L, AppleBusyException(0).worthAMoment())
    }

    @Test
    fun `a long wait is the page's to tell, and what is not there is not asked for again`() {
        assertNull(AppleBusyException(5).worthAMoment())
        assertNull(AppleMissingException().worthAMoment())
        assertNull(AppleException("Apple Music request failed (500)").worthAMoment())
    }
}
