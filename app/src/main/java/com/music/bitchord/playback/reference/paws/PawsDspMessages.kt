package com.music.bitchord.playback.reference.paws

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Exact DSPI 0x14/0x15 payloads recovered from the original serializer. */
object PawsDspMessages {
    fun eqFlags(bands: List<PawsEqBand>): Int {
        val smooth = com.music.bitchord.data.settings.AppSettings.audiophileAudioState.value.equalizer.smoothGains
        return (if (smooth) 1 else 0) or (if (bands.any { it.parametric }) 2 else 0)
    }

    fun eqStructure(pluginId: Int, bands: List<PawsEqBand>): ByteBuffer {
        val buffer = ByteBuffer.allocate(40 + bands.size * 20).order(ByteOrder.nativeOrder())
        buffer.putInt(pluginId)
        buffer.putInt(0).putInt(0).putInt(0)
        buffer.putInt(PawsAbi.PA_PLUGIN_MSG_TAG)
        buffer.putInt(0x14)
        buffer.putInt(0)
        buffer.putInt(8 + bands.size * 20)
        // flags (vendor t11.s): bit0 = Smooth Equalizer/Tone Gains
        // (p20.l = "dsp_border_gain", default on); bit1 = parametric set.
        buffer.putInt(eqFlags(bands))
        buffer.putInt(bands.size)
        bands.forEachIndexed { index, band ->
            // The native DSPI validator rejects type >= 6 (cmp #6 / b.hs). The UI
            // has a seventh Band-pass shape; clamp it to the last native type
            // instead of letting the whole structure be dropped.
            buffer.putInt(band.type.coerceIn(0, 5))
            buffer.putInt(band.frequencyHz)
            buffer.putFloat(band.q)
            buffer.put(if (band.enabled) 1.toByte() else 0)
            // Vendor Band.channels defaults to 0 (linked/both); 3 was wrong.
            buffer.put(0)
            buffer.put(0).put(0)
            buffer.putInt(index)
        }
        return buffer
    }

    fun eqGains(pluginId: Int, bands: List<PawsEqBand>): IntArray {
        // Vendor qq0.y(IIII) builds: array = payloadInts + 8, msg[7] =
        // payloadInts * 4, payload starts at index 8. For 0x15 the payload is
        // [bandCount, (index, gainBits) * N], so msg[7] = (2N + 1) * 4 and the
        // total is 32 + msg[7] (116 B for 10 bands), exactly what
        // native_route_msg_intarr accepts.
        val result = IntArray(9 + bands.size * 2)
        result[0] = pluginId
        result[4] = PawsAbi.PA_PLUGIN_MSG_TAG
        result[5] = 0x15
        result[6] = 0
        result[7] = (bands.size * 2 + 1) * 4
        result[8] = bands.size
        bands.forEachIndexed { index, band ->
            result[9 + index * 2] = index
            // The native 0x15 handler scales the normalized value by 12.5 dB,
            // not by Band.y's 15 dB display divisor: +6 dB sent as 6/15 came
            // back +5.0 dB on the device. Send dB/12.5 so the measured boost
            // equals the requested boost exactly.
            result[10 + index * 2] = (band.gainDb / 12.5f).coerceIn(-1f, 1f).toRawBits()
        }
        return result
    }
}
