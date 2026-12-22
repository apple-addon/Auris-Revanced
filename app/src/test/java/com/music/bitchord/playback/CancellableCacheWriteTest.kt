package com.music.bitchord.playback

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class CancellableCacheWriteTest {
    @Test
    fun `cancelling the job cancels a blocking writer before it returns`() = runBlocking {
        repeat(10) {
            val cancelCalled = CountDownLatch(1)
            val releaseWrite = CountDownLatch(1)
            val writeEntered = CountDownLatch(1)
            val writerCanceled = AtomicBoolean(false)
            val job = launch(Dispatchers.Default) {
                runCancellableCacheWrite(
                    write = {
                        writeEntered.countDown()
                        releaseWrite.await(5, TimeUnit.SECONDS)
                    },
                    cancel = {
                        writerCanceled.set(true)
                        cancelCalled.countDown()
                    },
                )
            }
            assertTrue("write did not start", writeEntered.await(1, TimeUnit.SECONDS))
            job.cancel()
            assertTrue(
                "writer.cancel() was not called while the write was blocked",
                cancelCalled.await(1, TimeUnit.SECONDS),
            )
            assertTrue(writerCanceled.get())
            releaseWrite.countDown()
            job.join()
        }
    }

    @Test
    fun `a completed write does not cancel the writer`() = runBlocking {
        val cancelCalled = AtomicBoolean(false)
        runCancellableCacheWrite(
            write = { /* completed */ },
            cancel = { cancelCalled.set(true) },
        )
        Thread.sleep(50)
        assertFalse(cancelCalled.get())
    }
}
