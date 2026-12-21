package com.music.bitchord

import com.music.bitchord.data.support.HelpTopics
import com.music.bitchord.data.support.SupportInbox
import com.music.bitchord.ui.screens.SupportPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SupportPagesTest {
    @Test
    fun backReturnsToWhereThePageWasOpened() {
        val dashboard = SupportPages.CONTACT + SupportPages.FROM_DASHBOARD
        assertEquals(dashboard, SupportPages.back(SupportPages.messageFrom(dashboard)))
        assertEquals("addon_dashboard", SupportPages.back(dashboard))
        val accounts = SupportPages.CONTACT + SupportPages.FROM_ACCOUNTS
        assertEquals(accounts, SupportPages.back(SupportPages.messageFrom(accounts)))
        assertNull(SupportPages.back(accounts))
        val settings = SupportPages.CONTACT + SupportPages.FROM_SETTINGS
        assertEquals(settings, SupportPages.back(SupportPages.messageFrom(settings)))
        assertNull(SupportPages.back(settings))
    }

    @Test
    fun fixesPageGoesBackToSupport() {
        val settings = SupportPages.CONTACT + SupportPages.FROM_SETTINGS
        assertEquals(settings, SupportPages.back(SupportPages.helpFrom(settings)))
        assertTrue(SupportPages.isSupport(SupportPages.helpFrom(settings)))
    }

    @Test
    fun readsTheConversationOldestFirst() {
        val read = SupportInbox.parse(
            """{"messages": [], "unread": 1, "thread": [
            {"id": 4, "from": "me", "text": "Songs stop", "at": 100, "edited_at": 0},
            {"id": 2, "from": "owner", "text": "Which phone?", "at": 160, "edited_at": 170},
            {"id": 5, "from": "me", "text": "Samsung", "at": 200}]}""",
        )
        assertEquals(listOf(true, false, true), read.map { it.fromMe })
        assertEquals(listOf("Songs stop", "Which phone?", "Samsung"), read.map { it.text })
        assertEquals(listOf(100_000L, 160_000L, 200_000L), read.map { it.sentAt })
        assertEquals(170_000L, read[1].editedAt)
    }

    @Test
    fun anOlderServersRepliesBecomeOurMessages() {
        val read = SupportInbox.parse(
            """{"messages":[{"id":2,"created_at":10,"text":"Hi\nthere","reply":"Hello","replied_at":12},""" +
                """{"id":1,"created_at":9,"text":"First","reply":"","replied_at":0}]}""",
        )
        assertEquals(listOf("First" to true, "Hi\nthere" to true, "Hello" to false), read.map { it.text to it.fromMe })
        assertEquals(12_000L, read[2].sentAt)
    }

    @Test
    fun commonFixesKeepTheirOrder() {
        val read = HelpTopics.parse(
            """{"items": [{"id": 3, "title": "No sound", "text": "Turn it off."},
            {"id": 1, "title": "Login", "text": "Sign in again."}]}""",
        )
        assertEquals(listOf("No sound", "Login"), read.map { it.title })
        assertEquals("Sign in again.", read[1].text)
    }
}
