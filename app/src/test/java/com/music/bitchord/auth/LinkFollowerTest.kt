package com.music.bitchord.auth

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A new link made on one phone of the account, met by another phone that still has the old one. */
class LinkFollowerTest {
    private val one = "https://music.alac.in/a/one"
    private val two = "https://music.alac.in/a/two"
    private val three = "https://music.alac.in/a/three"

    @Volatile
    private var has: String? = one
    private var answer: String? = two
    private val asked = AtomicInteger()
    private var clock = 1_000_000L
    private val links = LinkFollower(has = { has }, ask = { asked.incrementAndGet(); has = answer }, now = { clock })

    @Test
    fun `twenty requests at once ask one time and all get the new link`() {
        val slow = LinkFollower(has = { has }, ask = { asked.incrementAndGet(); Thread.sleep(150); has = two })
        val pool = Executors.newFixedThreadPool(20)
        val start = CountDownLatch(1)
        val said = List(20) { pool.submit<String?> { start.await(); slow.successorOf(one) } }
        start.countDown()
        assertEquals(List(20) { two }, said.map { it.get(5, TimeUnit.SECONDS) })
        assertEquals(1, asked.get())
        pool.shutdownNow()
    }

    @Test
    fun `a second new link right after the first is found too`() {
        assertEquals(two, links.successorOf(one))
        answer = three
        clock += 5_000
        assertEquals(three, links.successorOf(two))
        assertEquals(three, links.successorOf(one))
        assertEquals(2, asked.get())
    }

    @Test
    fun `a link somebody typed in is nobody else's to change`() {
        assertNull(links.successorOf("https://music.alac.in/a/friend"))
        assertEquals(0, asked.get())
    }

    @Test
    fun `an account with no other link is asked once a minute`() {
        answer = one
        repeat(30) { assertNull(links.successorOf(one)); clock += 1_000 }
        assertEquals(1, asked.get())
        clock += 60_000
        answer = two
        assertEquals(two, links.successorOf(one))
    }

    @Test
    fun `signed out or without a plan nothing is asked for`() {
        has = null
        assertNull(links.successorOf(one))
        assertEquals(0, asked.get())
    }

    @Test
    fun `the same link under the server's old name is the account's own`() {
        has = "https://music.alac.in/legacy/a/one"
        assertEquals(two, links.successorOf("https://music.csproject.org/legacy/a/one"))
        has = one; answer = three; clock += 90_000
        assertEquals(three, links.successorOf("https://music.alac.in/legacy/a/one"))
    }
}
