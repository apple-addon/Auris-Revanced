package com.music.bitchord.data

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class TransitionLogTest {
    @AfterTest
    fun off() {
        TransitionLog.sink = null
    }

    @Test
    fun nothingIsPutTogetherWhileNobodyListens() {
        TransitionLog.note { fail("a line was built with the log off") }
        TransitionLog.open { fail("a line was built with the log off") }
    }

    @Test
    fun aListenerGetsTheLinesAndWhichOnesOpenSomething() {
        val got = mutableListOf<Pair<String, Boolean>>()
        TransitionLog.sink = TransitionLog.Sink { text, opens -> got += text to opens }
        TransitionLog.open { "player opens" }
        TransitionLog.note { "clip colour " + TransitionLog.hex(0xFF00120F.toInt()) }
        assertEquals(listOf("player opens" to true, "clip colour #00120f" to false), got)
    }
}
