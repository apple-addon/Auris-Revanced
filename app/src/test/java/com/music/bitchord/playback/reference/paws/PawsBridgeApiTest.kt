package com.music.bitchord.playback.reference.paws

import com.music.bitchord.playback.reference.ReferenceNativeBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/**
 * Contract test for the Phase-3 generation bridge API. It only inspects the declared
 * `external` methods on [ReferenceNativeBridge] (never calls them, so it runs on the
 * JVM without the native library) and checks the Kotlin-side entry-point list.
 */
class PawsBridgeApiTest {
    @Test
    fun `required entry points are the exact Phase-3 names plus the direct pipe fd`() {
        assertEquals(
            listOf(
                "nativePawsPrepareTap",
                "nativePawsOpenInput",
                "nativePawsCurrentGeneration",
                "nativePawsInputFd",
                "nativePawsWriteInput",
                "nativePawsPrepareOutput",
                "nativePawsReadOutput",
                "nativePawsClose",
                "nativePawsErrorText",
            ),
            PawsBridgeApi.REQUIRED_ENTRY_POINTS,
        )
    }

    @Test
    fun `ReferenceNativeBridge declares the exact new signatures`() {
        val bridge = ReferenceNativeBridge::class.java
        val int = Int::class.javaPrimitiveType!!
        val long = Long::class.javaPrimitiveType!!

        assertEquals(int, bridge.getMethod("nativePawsPrepareTap", String::class.java, String::class.java).returnType)
        assertEquals(int, bridge.getMethod("nativePawsOpenInput", int, int, int).returnType)
        assertEquals(long, bridge.getMethod("nativePawsCurrentGeneration").returnType)
        assertEquals(int, bridge.getMethod("nativePawsInputFd").returnType)
        assertEquals(
            int,
            bridge.getMethod("nativePawsWriteInput", ByteBuffer::class.java, int, int, long).returnType,
        )
        assertEquals(int, bridge.getMethod("nativePawsPrepareOutput", long, int).returnType)
        assertEquals(
            int,
            bridge.getMethod("nativePawsReadOutput", long, long, int, ByteBuffer::class.java).returnType,
        )
        assertEquals(Void.TYPE, bridge.getMethod("nativePawsClose", long).returnType)
        assertEquals(String::class.java, bridge.getMethod("nativePawsErrorText", int).returnType)
    }

    @Test
    fun `production backend is the direct native bridge and not a fallback`() {
        assertTrue(PawsBridgeApi.backend is NativeBridgeBackend)
    }

    @Test
    fun `each entry point has exactly one declaration with the Phase-3 arity`() {
        val bridge = ReferenceNativeBridge::class.java
        val expectedArity = mapOf(
            "nativePawsPrepareTap" to 2,
            "nativePawsOpenInput" to 3,
            "nativePawsCurrentGeneration" to 0,
            "nativePawsInputFd" to 0,
            "nativePawsWriteInput" to 4,
            "nativePawsPrepareOutput" to 2,
            "nativePawsReadOutput" to 4,
            "nativePawsClose" to 1,
            "nativePawsErrorText" to 1,
        )
        assertEquals(expectedArity.keys.sorted(), PawsBridgeApi.REQUIRED_ENTRY_POINTS.sorted())
        expectedArity.forEach { (name, arity) ->
            val overloads = bridge.methods.filter { it.name == name }
            assertEquals("$name must have exactly one declaration", 1, overloads.size)
            assertEquals("$name arity", arity, overloads.single().parameterCount)
        }
    }
}
