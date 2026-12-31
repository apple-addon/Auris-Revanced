package com.music.bitchord.ui.components

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * "No Apple Music manifest installed" offers Add source beside Retry, and only
 * that message does: any other error keeps its Retry alone.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class AddSourceLinkTest {

    @get:Rule
    val compose = createComposeRule()

    @After
    fun clear() {
        AddSourceLink.target = null
    }

    @Test
    fun `the missing manifest message leads to Sources beside Retry`() {
        var opened = 0
        var retried = 0
        AddSourceLink.target = AddSourceLink.Target(MISSING, "Add source") { opened++ }
        compose.setContent { MessageState(MISSING, actionLabel = "Retry", onAction = { retried++ }) }
        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithText("Add source").performClick()
        assertEquals(1, retried)
        assertEquals(1, opened)
    }

    @Test
    fun `any other error keeps Retry alone`() {
        AddSourceLink.target = AddSourceLink.Target(MISSING, "Add source") {}
        compose.setContent { MessageState("No connection", actionLabel = "Retry", onAction = {}) }
        compose.onAllNodesWithText("Retry").assertCountEquals(1)
        compose.onAllNodesWithText("Add source").assertCountEquals(0)
    }

    @Test
    fun `without a link the message is unchanged`() {
        compose.setContent { MessageState(MISSING, actionLabel = "Retry", onAction = {}) }
        compose.onAllNodesWithText("Add source").assertCountEquals(0)
    }

    @Test
    fun `the old window going away leaves the button of the new one`() {
        val old = AddSourceLink.Target(MISSING, "Add source") {}
        val new = AddSourceLink.Target(MISSING, "Add source") {}
        AddSourceLink.target = old
        AddSourceLink.target = new
        AddSourceLink.remove(old)
        compose.setContent { MessageState(MISSING, actionLabel = "Retry", onAction = {}) }
        compose.onAllNodesWithText("Add source").assertCountEquals(1)
        compose.runOnIdle { AddSourceLink.remove(new) }
        compose.onAllNodesWithText("Add source").assertCountEquals(0)
    }

    private companion object {
        const val MISSING = "Install an Apple Music manifest on the Sources screen."
    }
}
