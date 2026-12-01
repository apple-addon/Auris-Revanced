package com.music.bitchord.playback.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HostFirstClassLoaderTest {
    @Test
    fun `host-first selection is limited to complete bundled runtime libraries`() {
        assertEquals(
            listOf("kotlin.", "okio.", "okhttp3.", "android.support.v4.media.session."),
            HostFirstClassLoading.HOST_FIRST_PREFIXES,
        )
        listOf(
            "kotlin.LazyKt",
            "kotlin.jvm.internal.Intrinsics",
            "okio.Buffer",
            "okhttp3.Request",
            "android.support.v4.media.session.MediaSessionCompat\$Token",
        ).forEach { name -> assertTrue(name, HostFirstClassLoading.isHostFirst(name)) }

        listOf(
            "com.auris.audioplayer.Sync",
            "com.maxmpz.audioplayer.Sync",
            "com.music.bitchord.MainActivity",
            "android.content.Context",
            "androidx.annotation.Keep",
            "kotlinx.coroutines.CoroutineScope",
            "java.util.List",
        ).forEach { name -> assertFalse(name, HostFirstClassLoading.isHostFirst(name)) }
    }

    @Test
    fun `host Kotlin class wins without consulting parent`() {
        val hostClass = HostRuntimeMarker::class.java
        val parentClass = ParentRuntimeMarker::class.java
        var parentLoads = 0
        var resolved = false

        val result = HostFirstClassLoading.load(
            name = "kotlin.LazyKt",
            resolve = true,
            findLoaded = { null },
            findHostOrNull = { hostClass },
            loadParent = { _, _ ->
                parentLoads++
                parentClass
            },
            resolveClass = { resolved = true },
        )

        assertSame(hostClass, result)
        assertEquals(0, parentLoads)
        assertTrue(resolved)
    }

    @Test
    fun `missing host library class falls back to parent`() {
        val parentClass = ParentRuntimeMarker::class.java
        val result = HostFirstClassLoading.load(
            name = "kotlin.LazyKt",
            resolve = false,
            findLoaded = { null },
            findHostOrNull = { null },
            loadParent = { _, _ -> parentClass },
            resolveClass = { error("resolve=false must not resolve") },
        )

        assertSame(parentClass, result)
    }

    @Test
    fun `non-host classes always use parent-first loading`() {
        val hostClass = HostRuntimeMarker::class.java
        val parentClass = ParentRuntimeMarker::class.java
        var hostLoads = 0
        val result = HostFirstClassLoading.load(
            name = "com.auris.audioplayer.Sync",
            resolve = false,
            findLoaded = { null },
            findHostOrNull = {
                hostLoads++
                hostClass
            },
            loadParent = { _, _ -> parentClass },
            resolveClass = { error("resolve=false must not resolve") },
        )

        assertSame(parentClass, result)
        assertEquals(0, hostLoads)
    }

    private class HostRuntimeMarker
    private class ParentRuntimeMarker
}
