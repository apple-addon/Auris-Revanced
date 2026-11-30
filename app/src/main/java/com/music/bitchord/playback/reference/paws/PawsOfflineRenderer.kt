package com.music.bitchord.playback.reference.paws

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Offline render harness for the PAWS reference path (Phase 3 step 58).
 *
 * Pure JVM: no Android classes, so unit tests drive a fake [PawsTransport]
 * against real WAV files. The transport mirrors the ReferenceNativeBridge PAWS
 * entry points being added in parallel; the bridge adapter can implement this
 * interface directly over the JNI calls.
 */

/** Harness exception carrying a [PawsErrorTable] code. */
class PawsOfflineException(val code: Int, message: String) : IllegalStateException(message)

/**
 * Injectable transport matching the bridge API:
 * - [prepare] ~ nativePawsPrepareOutput
 * - [open] ~ nativePawsOpenInput
 * - [write] ~ nativePawsWriteInput
 * - [read] ~ nativePawsReadOutput
 * - [close] ~ nativePawsClose
 * - [errorText] maps a negative code to its fixed [PawsErrorTable] text
 *
 * [generation] is bumped by every successful [open]; the renderer fences any
 * call observed from a stale generation so PCM from a retired graph can never
 * activate a new one.
 */
interface PawsTransport {
    val generation: Long
    fun prepare(): Int
    fun open(sampleRate: Int, channels: Int): Int
    fun write(buffer: ByteBuffer, byteOffset: Int, byteCount: Int): Int
    fun read(nativeRef: Long, destination: ByteBuffer): Int
    fun close()
    fun errorText(code: Int): String = PawsErrorTable.text(code)
}

/** Render parameters. The transport always carries interleaved Float32 (bridge pipe contract). */
data class PawsRenderConfig(
    val sampleRate: Int,
    val channels: Int,
    val inputFormat: Int = PawsAbi.PCM_FLOAT32,
    val outputFormat: Int = PawsAbi.PCM_FLOAT32,
    val framesPerWrite: Int = 2048,
    val framesPerPull: Int = 2048,
    val maxEmptyPulls: Int = 256,
    val outputRef: Long = 1L,
    val clock: () -> Long = System::nanoTime,
) {
    init {
        require(sampleRate > 0) { "sampleRate must be positive" }
        require(channels in 1..8) { "channels must be 1..8" }
        require(inputFormat in PawsOfflineRenderer.SUPPORTED_FORMATS) { "unsupported input format $inputFormat" }
        require(outputFormat in PawsOfflineRenderer.SUPPORTED_FORMATS) { "unsupported output format $outputFormat" }
        require(framesPerWrite > 0 && framesPerPull > 0) { "frame counts must be positive" }
        require(maxEmptyPulls > 0) { "maxEmptyPulls must be positive" }
    }

    val transportFrameBytes: Int get() = channels * Float.SIZE_BYTES
}

/** Counters collected during one render generation. */
data class PawsRenderTelemetry(
    val generation: Long = 0L,
    val bytesWritten: Long = 0L,
    val bytesRead: Long = 0L,
    val ringHighWaterBytes: Long = 0L,
    val xrunCount: Long = 0L,
    val pullCount: Long = 0L,
    val pullLatencyMsTotal: Long = 0L,
    val pullLatencyMsMax: Long = 0L,
)

/** Outcome of [PawsOfflineRenderer.renderToWav]. */
data class PawsRenderResult(
    val success: Boolean,
    val errorCode: Int,
    val errorText: String,
    val message: String,
    val inputFrames: Long,
    val outputFrames: Long,
    val telemetry: PawsRenderTelemetry,
    val inputSha256: String? = null,
    val outputSha256: String? = null,
) {
    /**
     * Derived only from the attached SHA-256 hashes: true iff both hashes are
     * present and equal. This harness never claims bit-exact output without the
     * hashes that back the claim.
     */
    val bitExact: Boolean
        get() = success && inputSha256 != null && outputSha256 != null && inputSha256 == outputSha256
}

/** Parsed WAV: whole frames only, bytes kept in the source [format]. */
class PawsWavBuffer(
    val sampleRate: Int,
    val channels: Int,
    val format: Int,
    val data: ByteArray,
) {
    val frameBytes: Int get() = PawsWavCodec.frameBytes(channels, format)
    val frames: Long get() = data.size.toLong() / frameBytes
}

/**
 * Deterministic canonical WAV codec (RIFF/WAVE, 44-byte header, little-endian)
 * for the four PAWS PCM formats: S16, packed S24, S32, Float32. Encoding is
 * byte-for-byte reproducible; parsing is strict and fails with
 * [PawsErrorTable.ERR_WAV_INVALID] on anything non-canonical.
 */
object PawsWavCodec {
    private const val RIFF = 0x46464952 // "RIFF"
    private const val WAVE = 0x45564157 // "WAVE"
    private const val FMT = 0x20746D66 // "fmt "
    private const val DATA = 0x61746164 // "data"
    const val TAG_PCM = 0x0001
    const val TAG_IEEE_FLOAT = 0x0003
    const val TAG_EXTENSIBLE = 0xFFFE
    const val HEADER_BYTES = 44

    fun bitsPerSample(format: Int): Int = when (format) {
        PawsAbi.PCM_S16 -> 16
        PawsAbi.PCM_S24_PACKED -> 24
        PawsAbi.PCM_S32, PawsAbi.PCM_FLOAT32 -> 32
        else -> throw PawsOfflineException(PawsErrorTable.ERR_WAV_INVALID, "unsupported format $format")
    }

    fun tagFor(format: Int): Int = if (format == PawsAbi.PCM_FLOAT32) TAG_IEEE_FLOAT else TAG_PCM

    fun frameBytes(channels: Int, format: Int): Int = channels * PawsAbi.bytesPerSample(format)

    /** Whole-file canonical encoding; identical input always yields identical bytes. */
    fun encode(sampleRate: Int, channels: Int, format: Int, data: ByteArray): ByteArray {
        val blockAlign = frameBytes(channels, format)
        if (data.size % blockAlign != 0) {
            throw PawsOfflineException(
                PawsErrorTable.ERR_WAV_INVALID,
                "data is not whole frames: ${data.size} bytes, frame=$blockAlign",
            )
        }
        val header = headerBytes(sampleRate, channels, format, data.size.toLong())
        return header + data
    }

    /** Writes the canonical 44-byte header at offset 0 of [out]. */
    fun writeHeader(out: RandomAccessFile, sampleRate: Int, channels: Int, format: Int, dataBytes: Long) {
        out.seek(0)
        out.write(headerBytes(sampleRate, channels, format, dataBytes))
    }

    private fun headerBytes(sampleRate: Int, channels: Int, format: Int, dataBytes: Long): ByteArray {
        val blockAlign = frameBytes(channels, format)
        val h = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        h.putInt(RIFF)
        h.putInt((36 + dataBytes).toInt())
        h.putInt(WAVE)
        h.putInt(FMT)
        h.putInt(16)
        h.putShort(tagFor(format).toShort())
        h.putShort(channels.toShort())
        h.putInt(sampleRate)
        h.putInt((sampleRate.toLong() * blockAlign).toInt())
        h.putShort(blockAlign.toShort())
        h.putShort(bitsPerSample(format).toShort())
        h.putInt(DATA)
        h.putInt(dataBytes.toInt())
        return h.array()
    }

    /** Strict parse; throws [PawsOfflineException] with code -30 on any deviation. */
    fun parse(bytes: ByteArray): PawsWavBuffer {
        fun fail(message: String): Nothing =
            throw PawsOfflineException(PawsErrorTable.ERR_WAV_INVALID, message)
        if (bytes.size < 12) fail("file shorter than the RIFF header")
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.getInt(0) != RIFF) fail("missing RIFF tag")
        if (buf.getInt(8) != WAVE) fail("missing WAVE tag")
        var pos = 12
        var haveFmt = false
        var sampleRate = 0
        var channels = 0
        var format = 0
        var blockAlign = 0
        var data: ByteArray? = null
        while (pos + 8 <= bytes.size) {
            val id = buf.getInt(pos)
            val size = buf.getInt(pos + 4).toLong() and 0xFFFFFFFFL
            val body = pos + 8L
            if (body + size > bytes.size) fail("chunk ${tagName(id)} is truncated")
            when (id) {
                FMT -> {
                    if (size < 16) fail("fmt chunk too small: $size")
                    val fmtBody = body.toInt()
                    var tag = buf.getShort(fmtBody).toInt() and 0xFFFF
                    if (tag == TAG_EXTENSIBLE) {
                        if (size < 40) fail("extensible fmt chunk too small: $size")
                        tag = buf.getShort(fmtBody + 24).toInt() and 0xFFFF
                    }
                    channels = buf.getShort(fmtBody + 2).toInt() and 0xFFFF
                    sampleRate = buf.getInt(fmtBody + 4)
                    blockAlign = buf.getShort(fmtBody + 12).toInt() and 0xFFFF
                    val bits = buf.getShort(fmtBody + 14).toInt() and 0xFFFF
                    format = when (tag) {
                        TAG_PCM -> when (bits) {
                            16 -> PawsAbi.PCM_S16
                            24 -> PawsAbi.PCM_S24_PACKED
                            32 -> PawsAbi.PCM_S32
                            else -> fail("unsupported PCM bits $bits")
                        }
                        TAG_IEEE_FLOAT -> if (bits == 32) {
                            PawsAbi.PCM_FLOAT32
                        } else {
                            fail("unsupported float bits $bits")
                        }
                        else -> fail("unsupported format tag $tag")
                    }
                    haveFmt = true
                }
                DATA -> data = bytes.copyOfRange(body.toInt(), (body + size).toInt())
            }
            pos = (body + size + (size and 1L)).toInt()
        }
        if (!haveFmt) fail("missing fmt chunk")
        if (data == null) fail("missing data chunk")
        if (sampleRate <= 0 || channels <= 0) fail("invalid fmt values: rate=$sampleRate channels=$channels")
        val frameBytes = frameBytes(channels, format)
        if (blockAlign != frameBytes) fail("blockAlign $blockAlign != channels*sampleBytes $frameBytes")
        if (data.size % frameBytes != 0) {
            fail("data chunk is not whole frames: ${data.size} bytes, frame=$frameBytes")
        }
        return PawsWavBuffer(sampleRate, channels, format, data)
    }

    private fun tagName(id: Int): String = buildString {
        for (i in 0 until 4) append(((id shr (8 * i)) and 0xFF).toChar())
    }

    /**
     * Deterministic decode to interleaved Float32. Float32 input is returned
     * as-is (bit-identical, NaN payloads included).
     */
    fun toFloat32(format: Int, data: ByteArray): ByteArray {
        if (format == PawsAbi.PCM_FLOAT32) return data
        val sampleBytes = PawsAbi.bytesPerSample(format)
        if (sampleBytes <= 0 || data.size % sampleBytes != 0) {
            throw PawsOfflineException(
                PawsErrorTable.ERR_WAV_INVALID,
                "bad format $format data: ${data.size} bytes",
            )
        }
        val src = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val out = ByteArray(data.size / sampleBytes * Float.SIZE_BYTES)
        val dst = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        while (src.hasRemaining()) {
            val sample = when (format) {
                PawsAbi.PCM_S16 -> src.short.toInt()
                PawsAbi.PCM_S24_PACKED -> readS24(src)
                PawsAbi.PCM_S32 -> src.int
                else -> throw PawsOfflineException(PawsErrorTable.ERR_WAV_INVALID, "unsupported format $format")
            }
            val f = when (format) {
                PawsAbi.PCM_S16 -> sample / 32768f
                PawsAbi.PCM_S24_PACKED -> sample / 8388608f
                else -> sample / 2147483648f
            }
            dst.putFloat(f)
        }
        return out
    }

    /**
     * Deterministic encode from interleaved Float32. Input is clamped to
     * [-1, 1] and NaN becomes 0 for integer targets; Float32 output is a
     * bit-identical pass-through.
     */
    fun fromFloat32(format: Int, data: ByteArray): ByteArray {
        if (format == PawsAbi.PCM_FLOAT32) return data
        if (data.size % Float.SIZE_BYTES != 0) {
            throw PawsOfflineException(
                PawsErrorTable.ERR_WAV_INVALID,
                "float32 data not aligned: ${data.size} bytes",
            )
        }
        val sampleBytes = PawsAbi.bytesPerSample(format)
        val src = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val out = ByteArray(data.size / Float.SIZE_BYTES * sampleBytes)
        val dst = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        while (src.hasRemaining()) {
            val f = src.float
            val x = if (f.isNaN()) 0f else f.coerceIn(-1f, 1f)
            when (format) {
                PawsAbi.PCM_S16 -> dst.putShort(scaled(x, 32767.0, -32768L, 32767L).toShort())
                PawsAbi.PCM_S24_PACKED -> {
                    val v = scaled(x, 8388607.0, -8388608L, 8388607L).toInt()
                    dst.put((v and 0xFF).toByte())
                    dst.put((v shr 8 and 0xFF).toByte())
                    dst.put((v shr 16 and 0xFF).toByte())
                }
                PawsAbi.PCM_S32 -> dst.putInt(scaled(x, 2147483647.0, -2147483648L, 2147483647L).toInt())
                else -> throw PawsOfflineException(PawsErrorTable.ERR_WAV_INVALID, "unsupported format $format")
            }
        }
        return out
    }

    private fun scaled(x: Float, scale: Double, min: Long, max: Long): Long =
        Math.round(x.toDouble() * scale).coerceIn(min, max)

    /** Reads one packed little-endian 24-bit sample; the top byte carries the sign. */
    private fun readS24(src: ByteBuffer): Int {
        val b0 = src.get().toInt() and 0xFF
        val b1 = src.get().toInt() and 0xFF
        val b2 = src.get().toInt()
        return b0 or (b1 shl 8) or (b2 shl 16)
    }
}

/**
 * Drives one offline render through an injected [PawsTransport]:
 * read WAV → validate against config → prepare/open (new generation) →
 * stream Float32 into the transport ring → pull whole Float32 frames back →
 * write the output WAV. Every render is fenced to the generation its [PawsTransport.open]
 * created, and all counters are per generation, so stale PCM cannot leak
 * across renders.
 */
class PawsOfflineRenderer(private val transport: PawsTransport) {

    fun renderToWav(inWav: File, outWav: File, config: PawsRenderConfig): PawsRenderResult {
        val input = try {
            PawsWavCodec.parse(inWav.readBytes())
        } catch (error: PawsOfflineException) {
            return failure(error.code, error.message ?: "PAWS offline error ${error.code}", PawsRenderTelemetry(), null, null)
        }
        val inputHash = sha256Hex(input.data)
        if (input.sampleRate != config.sampleRate || input.channels != config.channels) {
            return failure(
                PawsErrorTable.ERR_CONFIG_MISMATCH,
                "WAV is ${input.sampleRate} Hz / ${input.channels} ch, config is " +
                    "${config.sampleRate} Hz / ${config.channels} ch",
                PawsRenderTelemetry(),
                inputHash,
                null,
            )
        }
        if (input.format != config.inputFormat) {
            return failure(
                PawsErrorTable.ERR_CONFIG_MISMATCH,
                "WAV format ${input.format} != config input format ${config.inputFormat}",
                PawsRenderTelemetry(),
                inputHash,
                null,
            )
        }
        val prepared = transport.prepare()
        if (prepared < 0) {
            return failure(prepared, "prepare=$prepared", PawsRenderTelemetry(), inputHash, null)
        }
        val handle = transport.open(config.sampleRate, config.channels)
        if (handle < 0) {
            return failure(handle, "open=$handle", PawsRenderTelemetry(), inputHash, null)
        }
        // Generation fence: the transport bumped its generation on open. Any
        // later observation of a different generation fails closed with -50.
        val fence = transport.generation
        val telemetry = TelemetryBuilder(fence)
        return try {
            val result = renderLoop(input, outWav, config, fence, telemetry)
            transport.close()
            result
        } catch (error: PawsOfflineException) {
            runCatching { transport.close() }
            failure(error.code, error.message ?: "PAWS offline error ${error.code}", telemetry.snapshot(), inputHash, null)
        }
    }

    private fun failure(
        code: Int,
        message: String,
        telemetry: PawsRenderTelemetry,
        inputHash: String?,
        outputHash: String?,
    ): PawsRenderResult = PawsRenderResult(
        success = false,
        errorCode = code,
        errorText = transport.errorText(code),
        message = message,
        inputFrames = 0,
        outputFrames = 0,
        telemetry = telemetry,
        inputSha256 = inputHash,
        outputSha256 = outputHash,
    )

    private fun renderLoop(
        input: PawsWavBuffer,
        outWav: File,
        config: PawsRenderConfig,
        fence: Long,
        telemetry: TelemetryBuilder,
    ): PawsRenderResult {
        val frameBytes = config.transportFrameBytes
        val inputFloat32 = PawsWavCodec.toFloat32(input.format, input.data)
        val total = inputFloat32.size
        val writeBuffer = ByteBuffer.allocate(config.framesPerWrite * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
        val readBuffer = ByteBuffer.allocate(config.framesPerPull * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
        val outputDigest = MessageDigest.getInstance("SHA-256")
        var written = 0L
        var read = 0L
        var emptyPulls = 0

        fun checkFence() {
            if (transport.generation != fence) {
                throw PawsOfflineException(
                    PawsErrorTable.ERR_GENERATION_FENCED,
                    "transport generation ${transport.generation} is not the render fence $fence",
                )
            }
        }

        fun stall(): Nothing = throw PawsOfflineException(
            PawsErrorTable.ERR_OUTPUT_STALL,
            "output stalled: $emptyPulls empty pulls, limit ${config.maxEmptyPulls}",
        )

        fun pull(out: RandomAccessFile): Int {
            checkFence()
            readBuffer.clear() // the bridge copies to the buffer base, ignoring position
            val start = config.clock()
            val count = transport.read(config.outputRef, readBuffer)
            val latencyMs = (config.clock() - start) / 1_000_000
            telemetry.pullCount++
            telemetry.pullLatencyMsTotal += latencyMs
            if (latencyMs > telemetry.pullLatencyMsMax) telemetry.pullLatencyMsMax = latencyMs
            if (count < 0) throw PawsOfflineException(count, transport.errorText(count))
            if (count == 0) {
                telemetry.xrunCount++
                return 0
            }
            if (count % frameBytes != 0) {
                throw PawsOfflineException(
                    PawsErrorTable.ERR_OUTPUT_COPY_OR_FRAME,
                    "read returned $count bytes, not a whole Float32 frame of $frameBytes bytes",
                )
            }
            readBuffer.position(0).limit(count)
            val raw = ByteArray(count)
            readBuffer.get(raw)
            val encoded = PawsWavCodec.fromFloat32(config.outputFormat, raw)
            out.write(encoded)
            outputDigest.update(encoded)
            read += count
            telemetry.noteHighWater(written - read)
            return count
        }

        RandomAccessFile(outWav, "rw").use { out ->
            out.setLength(0)
            val outputDataBytes =
                (total.toLong() / frameBytes) * config.channels * PawsAbi.bytesPerSample(config.outputFormat)
            PawsWavCodec.writeHeader(out, config.sampleRate, config.channels, config.outputFormat, outputDataBytes)
            var pos = 0
            while (pos < total) {
                val count = minOf(writeBuffer.capacity(), total - pos)
                writeBuffer.clear()
                writeBuffer.put(inputFloat32, pos, count)
                writeBuffer.flip()
                var offset = 0
                while (offset < count) {
                    checkFence()
                    val accepted = transport.write(writeBuffer, offset, count - offset)
                    checkFence()
                    if (accepted < 0) throw PawsOfflineException(accepted, transport.errorText(accepted))
                    if (accepted == 0) {
                        // Ring full: pull processed output to make room.
                        if (pull(out) == 0) {
                            if (++emptyPulls > config.maxEmptyPulls) stall()
                        } else {
                            emptyPulls = 0
                        }
                        continue
                    }
                    offset += accepted
                    written += accepted
                    telemetry.noteHighWater(written - read)
                }
                pos += count
            }
            while (read < written) {
                if (pull(out) == 0) {
                    if (++emptyPulls > config.maxEmptyPulls) stall()
                    continue
                }
                emptyPulls = 0
            }
        }
        telemetry.bytesWritten = written
        telemetry.bytesRead = read
        return PawsRenderResult(
            success = true,
            errorCode = 0,
            errorText = PawsErrorTable.text(0),
            message = "rendered ${input.frames} frames through generation $fence",
            inputFrames = input.frames,
            outputFrames = read / frameBytes,
            telemetry = telemetry.snapshot(),
            inputSha256 = sha256Hex(input.data),
            outputSha256 = hex(outputDigest.digest()),
        )
    }

    companion object {
        val SUPPORTED_FORMATS: Set<Int> = setOf(
            PawsAbi.PCM_S16,
            PawsAbi.PCM_S24_PACKED,
            PawsAbi.PCM_S32,
            PawsAbi.PCM_FLOAT32,
        )
    }
}

private class TelemetryBuilder(val generation: Long) {
    var bytesWritten = 0L
    var bytesRead = 0L
    var ringHighWaterBytes = 0L
    var xrunCount = 0L
    var pullCount = 0L
    var pullLatencyMsTotal = 0L
    var pullLatencyMsMax = 0L

    fun noteHighWater(inFlight: Long) {
        if (inFlight > ringHighWaterBytes) ringHighWaterBytes = inFlight
    }

    fun snapshot() = PawsRenderTelemetry(
        generation = generation,
        bytesWritten = bytesWritten,
        bytesRead = bytesRead,
        ringHighWaterBytes = ringHighWaterBytes,
        xrunCount = xrunCount,
        pullCount = pullCount,
        pullLatencyMsTotal = pullLatencyMsTotal,
        pullLatencyMsMax = pullLatencyMsMax,
    )
}

private val HEX = "0123456789abcdef".toCharArray()

private fun sha256Hex(data: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(data))

private fun hex(bytes: ByteArray): String {
    val sb = StringBuilder(bytes.size * 2)
    for (b in bytes) {
        sb.append(HEX[(b.toInt() shr 4) and 0xF]).append(HEX[b.toInt() and 0xF])
    }
    return sb.toString()
}
