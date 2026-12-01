package com.music.bitchord.playback.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class HostApplicationBootstrapTest {
    @Test
    fun `Sync context is installed before attach and the same application is reused`() {
        val events = mutableListOf<String>()
        val application = Any()
        val bootstrap = HostApplicationBootstrap(
            instantiate = {
                events += "instantiate"
                application
            },
            installSyncContext = { app ->
                assertSame(application, app)
                events += "installSyncContext"
            },
            clearSyncActiveContext = { events += "clearSyncActiveContext" },
            isBaseContextAttached = { false },
            attachBaseContext = { app ->
                assertSame(application, app)
                events += "attachBaseContext"
            },
        )

        assertSame(application, bootstrap.prepare())
        assertSame(application, bootstrap.prepare())
        assertSame(application, bootstrap.instance)
        assertEquals(
            listOf(
                "instantiate",
                "installSyncContext",
                "attachBaseContext",
                "installSyncContext",
            ),
            events,
        )
    }

    @Test
    fun `retry skips attach when the same base context was already installed`() {
        val events = mutableListOf<String>()
        val application = Any()
        var baseContextInstalled = false
        val bootstrap = HostApplicationBootstrap(
            instantiate = {
                events += "instantiate"
                application
            },
            installSyncContext = { events += "installSyncContext" },
            clearSyncActiveContext = { events += "clearSyncActiveContext" },
            isBaseContextAttached = { baseContextInstalled },
            attachBaseContext = {
                events += "attachBaseContext"
                baseContextInstalled = true
                error("host startup failed after attaching base context")
            },
        )

        assertThrows(IllegalStateException::class.java) { bootstrap.prepare() }
        assertSame(application, bootstrap.prepare())
        assertSame(application, bootstrap.instance)
        assertEquals(
            listOf(
                "instantiate",
                "installSyncContext",
                "attachBaseContext",
                "installSyncContext",
            ),
            events,
        )
    }

    @Test
    fun `failed attach before base context retries the same application`() {
        val events = mutableListOf<String>()
        val application = Any()
        var baseContextInstalled = false
        var attachAttempts = 0
        val bootstrap = HostApplicationBootstrap(
            instantiate = {
                events += "instantiate"
                application
            },
            installSyncContext = { events += "installSyncContext" },
            clearSyncActiveContext = { events += "clearSyncActiveContext" },
            isBaseContextAttached = { baseContextInstalled },
            attachBaseContext = {
                events += "attachBaseContext"
                if (attachAttempts++ == 0) error("attach failed before setting base context")
                baseContextInstalled = true
            },
        )

        assertThrows(IllegalStateException::class.java) { bootstrap.prepare() }
        assertSame(application, bootstrap.prepare())
        assertEquals(
            listOf(
                "instantiate",
                "installSyncContext",
                "attachBaseContext",
                "installSyncContext",
                "attachBaseContext",
            ),
            events,
        )
    }

    @Test
    fun `clearActiveContext clears only the retained application context`() {
        var cleared: Any? = null
        val application = Any()
        val bootstrap = HostApplicationBootstrap(
            instantiate = { application },
            installSyncContext = {},
            clearSyncActiveContext = { cleared = it },
            isBaseContextAttached = { true },
            attachBaseContext = { error("already attached") },
        )

        bootstrap.clearActiveContext()
        assertNull(cleared)

        bootstrap.prepare()
        bootstrap.clearActiveContext()
        assertSame(application, cleared)
    }

    @Test
    fun `PAWS binds context to packaged and exact legacy Sync classes`() {
        assertEquals("com.auris.audioplayer.Application", HostApplicationBootstrap.APPLICATION_CLASS)
        assertEquals(
            listOf("com.auris.audioplayer.Sync", "com.maxmpz.audioplayer.Sync"),
            HostApplicationBootstrap.SYNC_CLASSES,
        )
        assertEquals(listOf("B", "В"), HostApplicationBootstrap.SYNC_CONTEXT_FIELDS)
    }
}
