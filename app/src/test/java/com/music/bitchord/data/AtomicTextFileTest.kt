package com.music.bitchord.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AtomicTextFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `concurrent writers never expose a partial or corrupt file`() {
        val target = File(folder.root, "kept.json")
        val writers = 8
        val iterations = 30
        val payload = (0 until 2_000).joinToString(",") { "item-$it" }
        val pool = Executors.newFixedThreadPool(writers + 1)
        val start = CountDownLatch(1)
        val done = CountDownLatch(writers)
        val invalid = java.util.concurrent.atomic.AtomicInteger(0)
        repeat(writers) { writer ->
            pool.execute {
                start.await()
                repeat(iterations) {
                    val text = """{"writer":$writer,"body":"$payload"}"""
                    writeTextAtomically(target, text)
                }
                done.countDown()
            }
        }
        pool.execute {
            start.await()
            while (!done.await(1, TimeUnit.MILLISECONDS)) {
                if (!target.isFile) continue
                val text = runCatching { target.readText() }.getOrNull() ?: continue
                if (!text.startsWith("{\"writer\":") || !text.endsWith("\"}")) invalid.incrementAndGet()
                if (text.length < 2_000) invalid.incrementAndGet()
            }
        }
        start.countDown()
        assertTrue(done.await(30, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertEquals(0, invalid.get())
        assertTrue(target.readText().startsWith("{\"writer\":"))
        assertTrue(target.readText().contains("item-1999"))
        assertFalse(folder.root.listFiles().orEmpty().any { it.name.endsWith(".tmp") })
    }

    @Test
    fun `one writer leaves no temporary file behind`() {
        val target = File(File(folder.root, "nested"), "page.json")
        writeTextAtomically(target, """{"ok":true}""")
        assertEquals("""{"ok":true}""", target.readText())
        assertEquals(listOf("page.json"), target.parentFile?.list()?.toList())
    }
}
