package com.music.bitchord.playback.reference.paws

import java.nio.ByteBuffer

/** Lifecycle of one PAWS PCM generation. READY alone never means ACTIVE. */
internal enum class PawsSessionState { READY, ACTIVE, CLOSED, FAILED }

/**
 * One immutable (generation, nativeRef) pair. A nativeRef is captured per generation
 * and is never reused across generations; closing always passes the session's own
 * generation token back to the bridge.
 */
internal class PawsPcmSession(
    val generation: Long,
    val nativeRef: Long,
    val frameBytes: Int,
    val pcmFormat: Int,
    val sinkMode: PawsSinkMode,
) {
    var state: PawsSessionState = PawsSessionState.READY
        internal set
}

/**
 * Owns the per-generation PCM lifecycle against a [PawsBridgeBackend].
 *
 * Rules enforced here:
 *  - SINK_TAP vs SINK_DIRECT is explicit; direct fails unsupported until Phase 2.
 *  - Only PCM_FLOAT32/PCM_S32 may enter the WAV pipe; Float64/raw DSD fail explicitly.
 *  - `openInput` and `currentGeneration` run under this controller's single lock so a
 *    rapid track change cannot observe mismatched generation tokens.
 *  - The old input generation is closed before a replacement opens.
 *  - READY -> ACTIVE happens only on positive whole-frame bytes of the current
 *    generation; partial frames fail instead of being promoted.
 */
internal class PawsPcmSessionController(private val bridge: PawsBridgeBackend) {
    private companion object {
        const val TAP_BUFFER_BYTES = 64 * 1024
    }

    private var session: PawsPcmSession? = null

    @Synchronized
    fun current(): PawsPcmSession? = session

    @Synchronized
    fun open(
        sampleRate: Int,
        channels: Int,
        pcmFormat: Int,
        sinkMode: PawsSinkMode,
        pipeline64Requested: Boolean,
        nativeRefSupplier: () -> Long,
    ): PawsPcmSession {
        sinkMode.requireSupported()
        PawsPcmPipeFormat.requireWavPipeFormat(pcmFormat)
        if (pipeline64Requested) {
            throw PawsReferenceException(
                "UNRESOLVED: 64-bit pipeline — the PAWS WAV pipe carries PCM_FLOAT32/PCM_S32 " +
                    "only and output.cc rejects PCM_FLOAT64; no Float64 path is faked",
            )
        }
        require(sampleRate > 0 && channels > 0) { "PAWS PCM needs positive rate/channels" }
        PawsTrace.event(
            "PAWS.SESSION",
            "controller open rate=$sampleRate ch=$channels fmt=${PawsPcmPipeFormat.name(pcmFormat)} sink=$sinkMode",
        )
        closeCurrent()
        // One lock for open + generation capture: no interleaved open can mismatch tokens.
        // nativePawsOpenInput returns a status code (0 = PAWS_OK), not an fd: the bridge
        // owns the input pipe internally; feeding the graph directly (SINK_DIRECT) is
        // the Phase-2 path and stays explicitly unsupported.
        val status = bridge.openInput(sampleRate, channels, pcmFormat)
        val generation = bridge.currentGeneration()
        if (status < 0) {
            throw PawsReferenceException("nativePawsOpenInput=$status ${bridge.errorText(status)}")
        }
        if (bridge.currentGeneration() != generation) {
            bridge.close(generation)
            throw PawsReferenceException(
                "PAWS generation fence violated: open saw $generation but current is ${bridge.currentGeneration()}",
            )
        }
        val frameBytes = PawsPcmPipeFormat.frameBytes(pcmFormat, channels)
        require(frameBytes > 0) { "PAWS frameBytes must be positive for ${PawsPcmPipeFormat.name(pcmFormat)} x $channels" }
        // Fresh nativeRef for THIS generation only; never carried over from an old one.
        val nativeRef = nativeRefSupplier()
        // Cc output refs are tagged pointers (negative jlong values). The vendor
        // only rejects 0 and Long.MIN_VALUE.
        check(nativeRef != 0L && nativeRef != Long.MIN_VALUE) {
            "PAWS output native reference is unavailable for generation $generation"
        }
        // ccoutput_get_long_param/native_get_samples asserts
        // buf_total_len >= ctx->bytes_per_packet. At 48 kHz stereo s16 that is
        // 28800 B; at 192 kHz it is 115200 B, so the buffer must scale with the
        // source rate or hires taps fail before the first packet.
        val tapBytesPerPacket = if (sinkMode == PawsSinkMode.SINK_TAP) {
            val framesPerPacket = (sampleRate.toLong() * 150L / 1000L).toInt()
            framesPerPacket * channels * 2
        } else {
            0
        }
        val outputBytes = maxOf(frameBytes, TAP_BUFFER_BYTES, tapBytesPerPacket * 2)
        val prepared = bridge.prepareOutput(generation, outputBytes)
        if (prepared < 0) {
            bridge.close(generation)
            throw PawsReferenceException("nativePawsPrepareOutput=$prepared ${bridge.errorText(prepared)}")
        }
        val created = PawsPcmSession(
            generation = generation,
            nativeRef = nativeRef,
            frameBytes = frameBytes,
            pcmFormat = pcmFormat,
            sinkMode = sinkMode,
        )
        session = created
        return created
    }

    /** Bytes accepted by the native input ring for [session]. Throws on error/stale generation. */
    @Synchronized
    fun write(session: PawsPcmSession, buffer: ByteBuffer, byteOffset: Int, byteCount: Int): Int {
        requireOpen(session)
        fence(session)
        val result = bridge.writeInput(buffer, byteOffset, byteCount, session.generation)
        if (result < 0) {
            session.state = PawsSessionState.FAILED
            throw PawsReferenceException("nativePawsWriteInput=$result ${bridge.errorText(result)}")
        }
        return result
    }

    /**
     * Reads processed PCM for [session]. Returns 0 when nothing is ready; positive
     * whole-frame byte counts promote READY -> ACTIVE. Anything else throws.
     */
    @Synchronized
    fun read(session: PawsPcmSession, destination: ByteBuffer): Int {
        requireOpen(session)
        fence(session)
        val result = bridge.readOutput(session.generation, session.nativeRef, session.frameBytes, destination)
        if (result < 0) {
            session.state = PawsSessionState.FAILED
            throw PawsReferenceException("nativePawsReadOutput=$result ${bridge.errorText(result)}")
        }
        if (result == 0) return 0
        if (result % session.frameBytes != 0) {
            session.state = PawsSessionState.FAILED
            throw PawsReferenceException(
                "PAWS output is not a whole ${session.frameBytes}-byte frame: $result bytes " +
                    "(generation ${session.generation}); refusing to promote ACTIVE",
            )
        }
        if (session.state == PawsSessionState.READY) session.state = PawsSessionState.ACTIVE
        return result
    }

    /** Closes exactly [session]'s generation; later calls for it are no-ops. */
    @Synchronized
    fun close(session: PawsPcmSession) {
        if (session.state == PawsSessionState.CLOSED) return
        PawsTrace.event(
            "PAWS.SESSION",
            "controller close gen=${session.generation} state=${session.state}",
        )
        bridge.close(session.generation)
        session.state = PawsSessionState.CLOSED
        if (this.session === session) this.session = null
    }

    @Synchronized
    fun fail(session: PawsPcmSession) {
        if (session.state == PawsSessionState.CLOSED || session.state == PawsSessionState.FAILED) return
        session.state = PawsSessionState.FAILED
        runCatching { bridge.close(session.generation) }
        if (this.session === session) this.session = null
    }

    private fun closeCurrent() {
        session?.let { close(it) }
    }

    private fun requireOpen(session: PawsPcmSession) {
        check(this.session === session && session.state.let { it == PawsSessionState.READY || it == PawsSessionState.ACTIVE }) {
            "PAWS pipeline is not open for this sink (generation ${session.generation} is ${session.state})"
        }
    }

    private fun fence(session: PawsPcmSession) {
        val current = bridge.currentGeneration()
        if (current != session.generation) {
            session.state = PawsSessionState.FAILED
            throw PawsReferenceException(
                "stale PAWS generation ${session.generation} != current $current; " +
                    "a nativeRef is never reused across generations",
            )
        }
    }
}
