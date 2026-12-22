package com.music.bitchord.data.lyrics

import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LyricsGraceTest {
    @Test
    fun aSlowSourceIsNotWaitedForOnceTheExactAnswerIsIn() = runBlocking {
        val slow = async { delay(5_000); "slow" }
        val ready = readyAfterGrace(async { "apple" }, 20) { true }
        assertNull(firstOf(slow, ready))
        coroutineContext.cancelChildren()
    }

    @Test
    fun aQuickSourceSetBeforeItStillWins() = runBlocking {
        val quick = async { delay(10); "quick" }
        val ready = readyAfterGrace(async { "apple" }, 2_000) { true }
        assertEquals("quick", firstOf(quick, ready)?.await())
        coroutineContext.cancelChildren()
    }

    @Test
    fun withoutAnExactAnswerEverySourceGetsItsTime() = runBlocking {
        val slow = async { delay(100); "slow" }
        val ready = readyAfterGrace<String>(async { null }, 1) { true }
        assertEquals("slow", firstOf(slow, ready)?.await())
        coroutineContext.cancelChildren()
    }

    @Test
    fun aSourceThatStartsLazilyIsStarted() = runBlocking {
        val lazy = async(start = kotlinx.coroutines.CoroutineStart.LAZY) { "lazy" }
        val ready = readyAfterGrace<String>(async { null }, 1) { true }
        assertEquals("lazy", firstOf(lazy, ready)?.await())
        coroutineContext.cancelChildren()
    }

    @Test
    fun aSourceStuckInItsRequestHoldsNobodyUp() = runBlocking {
        val at = System.nanoTime()
        assertNull(withinDeadline(50) { Thread.sleep(3_000); "late" })
        val loser = async(kotlinx.coroutines.Dispatchers.IO) { withinDeadline(5_000) { Thread.sleep(3_000); "late" } }
        delay(50)
        loser.cancel()
        loser.join()
        kotlin.test.assertTrue((System.nanoTime() - at) / 1_000_000 < 1_500)
    }
}
