package com.music.bitchord.playback.reference

import java.nio.ByteBuffer

/** JNI entry points implemented by libauris_native_bridge.so. */
object ReferenceNativeBridge {
    private var loaded = false

    @Synchronized
    fun ensureLoaded() {
        if (!loaded) {
            System.loadLibrary("auris_native_bridge")
            loaded = true
        }
    }

    external fun nativeProbe(engine: String): String
    external fun nativeProbeLibrary(engine: String, absolutePath: String): String
    external fun nativeProbeHibyPlugins(pluginAbsolutePaths: Array<String>): String
    external fun nativePrepareHibyBuffer(capacityBytes: Int): Int
    external fun nativeCreateHibyTrack(sampleRate: Int, channels: Int, sampleBits: Int, formatType: Int): Int
    external fun nativeWriteHibyPcm(buffer: ByteBuffer, byteCount: Int): Int
    external fun nativeHibyStreamStart(): Int
    external fun nativeHibyStreamEnd(): Int
    external fun nativeHibyRelease(): Int
    external fun nativeHibyDestruct(): Int
    external fun nativeHibyLatency(): Int
    external fun nativeHibyNowConsumed(output: LongArray): Long
    external fun nativeCloseHiby()

    external fun nativePawsPrepareTap(absoluteCorePath: String, expectedSha256: String): Int
    external fun nativePawsOpenInput(sampleRate: Int, channels: Int, pcmFormat: Int): Int
    external fun nativePawsCurrentGeneration(): Long
    external fun nativePawsInputFd(): Int
    external fun nativePawsForceCcOutput(): Boolean
    external fun nativePawsReadGate(): Int
    external fun nativePawsReadDspConfig(): Int
    external fun nativePawsInvokeCcOutputInit(ccInitVaddr: Long, protoMode: Int): Int
    external fun nativeRegisterRouteA(routeAClass: Class<*>): Int
    external fun nativeNewPlayerCoreHandler(
        k21Class: Class<*>,
        ouClass: Class<*>,
        looper: android.os.Looper,
        core: Any,
    ): Any?
    external fun nativePawsWriteInput(buffer: ByteBuffer, byteOffset: Int, byteCount: Int, generation: Long): Int
    external fun nativePawsPrepareOutput(generation: Long, frameBytes: Int): Int
    external fun nativePawsReadOutput(generation: Long, nativeRef: Long, frameBytes: Int, destination: ByteBuffer): Int
    external fun nativePawsClose(generation: Long)
    external fun nativePawsErrorText(code: Int): String

    /**
     * Installs a `java.lang.Object` instance field through JNI. ART rejects
     * reflective writes to final fields; JNI field writes intentionally bypass
     * that access check. Used only for the PAWS host's private lock object.
     */
    external fun nativeSetObjectField(target: Any, name: String, signature: String, value: Any): Int
}
