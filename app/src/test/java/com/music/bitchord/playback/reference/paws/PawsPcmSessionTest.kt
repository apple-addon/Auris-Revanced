package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PawsPcmSessionTest {
    private lateinit var bridge: FakeBackend
    private lateinit var controller: PawsPcmSessionController

    @Before
    fun setUp() {
        bridge = FakeBackend()
        controller = PawsPcmSessionController(bridge)
    }

    private fun open(
        format: Int = PawsAbi.PCM_FLOAT32,
        sinkMode: PawsSinkMode = PawsSinkMode.SINK_TAP,
        pipeline64: Boolean = false,
    ): PawsPcmSession = controller.open(
        sampleRate = 48_000,
        channels = 2,
        pcmFormat = format,
        sinkMode = sinkMode,
        pipeline64Requested = pipeline64,
        nativeRefSupplier = { 1_000L + bridge.generation },
    )

    @Test
    fun `open captures the current generation under one lock and starts READY`() {
        val session = open()
        assertEquals(1L, session.generation)
        assertEquals(1_001L, session.nativeRef)
        assertEquals(PawsSessionState.READY, session.state)
        assertEquals(8, session.frameBytes) // 2ch * 4 bytes Float32
        assertEquals(PawsAbi.PCM_FLOAT32, session.pcmFormat)
        assertEquals(PawsSinkMode.SINK_TAP, session.sinkMode)
        assertEquals(listOf(1L), bridge.prepareOutputCalls.map { it.first })
        assertSame(session, controller.current())
    }

    @Test
    fun `SINK_DIRECT open owns the bridge pipe and does not depend on the tap ref`() {
        val session = open(sinkMode = PawsSinkMode.SINK_DIRECT)
        assertEquals(PawsSinkMode.SINK_DIRECT, session.sinkMode)
        assertEquals(listOf(Triple(48_000, 2, PawsAbi.PCM_FLOAT32)), bridge.openInputCalls)
        assertEquals(1L, session.generation)
        assertEquals(1_001L, session.nativeRef)
    }

    @Test
    fun `Float64 and raw DSD open fail explicit without touching the bridge`() {
        for (format in listOf(PawsAbi.PCM_FLOAT64, 999)) {
            try {
                open(format = format)
                fail("format $format must fail explicit")
            } catch (error: PawsReferenceException) {
                assertTrue(error.message!!.contains("WAV pipe"))
            }
        }
        assertTrue(bridge.openInputCalls.isEmpty())
    }

    @Test
    fun `64-bit pipeline request fails as honestly UNRESOLVED`() {
        try {
            open(pipeline64 = true)
            fail("64-bit pipeline must not be faked")
        } catch (error: PawsReferenceException) {
            assertTrue(error.message!!.contains("UNRESOLVED"))
            assertTrue(error.message!!.contains("64-bit"))
        }
        assertTrue(bridge.openInputCalls.isEmpty())
    }

    @Test
    fun `openInput error code surfaces with bridge error text`() {
        bridge.failOpenWith = -40
        try {
            open()
            fail("openInput -40 must throw")
        } catch (error: PawsReferenceException) {
            assertTrue(error.message!!.contains("nativePawsOpenInput=-40"))
            assertTrue(error.message!!.contains("err-40"))
        }
    }

    @Test
    fun `a second open closes the old generation first and never reuses its nativeRef`() {
        val first = open()
        val second = open(format = PawsAbi.PCM_S32)
        assertEquals(listOf(1L), bridge.closedGenerations)
        assertEquals(2L, second.generation)
        assertEquals(1_002L, second.nativeRef)
        assertTrue(first.nativeRef != second.nativeRef)
        assertEquals(PawsSessionState.CLOSED, first.state)
        // Reading through the new session passes the new generation and new nativeRef.
        bridge.readResults.add(16)
        val dst = ByteBuffer.allocateDirect(64)
        assertEquals(16, controller.read(second, dst))
        assertEquals(listOf(2L), bridge.readGenerations)
        assertEquals(listOf(1_002L), bridge.readNativeRefs)
        // The retired session can no longer be used at all.
        try {
            controller.read(first, dst)
            fail("retired session must not be readable")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun `READY promotes to ACTIVE only on positive whole-frame current-generation bytes`() {
        val session = open()
        val dst = ByteBuffer.allocateDirect(64)
        // Zero bytes: still READY, no promotion.
        bridge.readResults.add(0)
        assertEquals(0, controller.read(session, dst))
        assertEquals(PawsSessionState.READY, session.state)
        // Partial frame (frameBytes=8, got 4): fail, never ACTIVE.
        bridge.readResults.add(4)
        try {
            controller.read(session, dst)
            fail("partial frame must fail")
        } catch (error: PawsReferenceException) {
            assertTrue(error.message!!.contains("whole"))
        }
        assertEquals(PawsSessionState.FAILED, session.state)
        // Fresh session: positive whole frame promotes READY -> ACTIVE.
        val fresh = open()
        bridge.readResults.add(24) // 3 whole 8-byte frames
        assertEquals(24, controller.read(fresh, dst))
        assertEquals(PawsSessionState.ACTIVE, fresh.state)
        bridge.readResults.add(8)
        assertEquals(8, controller.read(fresh, dst))
        assertEquals(PawsSessionState.ACTIVE, fresh.state)
    }

    @Test
    fun `write and read carry the session generation and fail on stale generation`() {
        val session = open()
        val buf = ByteBuffer.allocateDirect(16).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16, controller.write(session, buf, 0, 16))
        assertEquals(listOf(1L), bridge.writtenGenerations)
        // External generation bump (e.g. another open elsewhere): fence rejects.
        bridge.generation += 100
        try {
            controller.read(session, ByteBuffer.allocateDirect(64))
            fail("stale generation must be rejected")
        } catch (error: PawsReferenceException) {
            assertTrue(error.message!!.contains("stale"))
            assertTrue(error.message!!.contains("never reused across generations"))
        }
        assertEquals(PawsSessionState.FAILED, session.state)
    }

    @Test
    fun `native error codes from write and read carry the bridge error text`() {
        val session = open()
        bridge.writeResults.add(-30)
        try {
            controller.write(session, ByteBuffer.allocateDirect(8), 0, 8)
            fail("write -30 must throw")
        } catch (error: PawsReferenceException) {
            assertTrue(error.message!!.contains("nativePawsWriteInput=-30"))
            assertTrue(error.message!!.contains("err-30"))
        }
        val fresh = open()
        bridge.readResults.add(-31)
        try {
            controller.read(fresh, ByteBuffer.allocateDirect(64))
            fail("read -31 must throw")
        } catch (error: PawsReferenceException) {
            assertTrue(error.message!!.contains("nativePawsReadOutput=-31"))
            assertTrue(error.message!!.contains("err-31"))
        }
    }

    @Test
    fun `prepareOutput failure closes exactly that generation and throws`() {
        bridge.failPrepareOutput = true
        try {
            open()
            fail("prepareOutput failure must throw")
        } catch (error: PawsReferenceException) {
            assertTrue(error.message!!.contains("nativePawsPrepareOutput=-30"))
        }
        assertEquals(listOf(1L), bridge.closedGenerations)
        assertEquals(null, controller.current())
    }

    @Test
    fun `close passes the session generation and is idempotent`() {
        val session = open()
        controller.close(session)
        controller.close(session)
        assertEquals(listOf(1L), bridge.closedGenerations)
        assertEquals(PawsSessionState.CLOSED, session.state)
        assertEquals(null, controller.current())
    }

    @Test
    fun `fail closes the generation and marks FAILED`() {
        val session = open()
        controller.fail(session)
        assertEquals(PawsSessionState.FAILED, session.state)
        assertEquals(listOf(1L), bridge.closedGenerations)
        assertEquals(null, controller.current())
    }

    private fun assertSame(expected: Any?, actual: Any?) {
        assertTrue("expected same instance", expected === actual)
    }

    private class FakeBackend : PawsBridgeBackend {
        var generation = 0L
        var failOpenWith = 0
        var failPrepareOutput = false
        val openInputCalls = mutableListOf<Triple<Int, Int, Int>>()
        val prepareOutputCalls = mutableListOf<Pair<Long, Int>>()
        val writtenGenerations = mutableListOf<Long>()
        val readGenerations = mutableListOf<Long>()
        val readNativeRefs = mutableListOf<Long>()
        val closedGenerations = mutableListOf<Long>()
        val writeResults = ArrayDeque<Int>()
        val readResults = ArrayDeque<Int>()

        override fun prepareTap(path: String, sha256: String) {}

        override fun openInput(sampleRate: Int, channels: Int, pcmFormat: Int): Int {
            openInputCalls += Triple(sampleRate, channels, pcmFormat)
            if (failOpenWith != 0) return failOpenWith
            generation += 1
            return 0
        }

        override fun currentGeneration(): Long = generation

        override fun inputFd(): Int = 7

        override fun writeInput(buffer: ByteBuffer, byteOffset: Int, byteCount: Int, generation: Long): Int {
            writtenGenerations += generation
            return writeResults.removeFirstOrNull() ?: byteCount
        }

        override fun prepareOutput(generation: Long, frameBytes: Int): Int {
            prepareOutputCalls += generation to frameBytes
            return if (failPrepareOutput || generation != this.generation) -30 else 0
        }

        override fun readOutput(generation: Long, nativeRef: Long, frameBytes: Int, destination: ByteBuffer): Int {
            readGenerations += generation
            readNativeRefs += nativeRef
            return readResults.removeFirstOrNull() ?: 0
        }

        override fun close(generation: Long) {
            closedGenerations += generation
        }

        override fun errorText(code: Int): String = "err$code"
    }
}
