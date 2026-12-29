package com.music.bitchord.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.BandwidthMeter
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Counts every byte a player reads, cache or network, progressive or DASH. */
@UnstableApi
internal class CountingBandwidthMeter(private val delegate: BandwidthMeter) : BandwidthMeter by delegate {
    val bytes = AtomicLong()

    /** How many reads were asked for, answered or not. */
    val asked = AtomicInteger()

    private val counter = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            asked.incrementAndGet()
            delegate.transferListener?.onTransferInitializing(source, dataSpec, isNetwork)
        }

        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            delegate.transferListener?.onTransferStart(source, dataSpec, isNetwork)
        }

        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            bytes.addAndGet(bytesTransferred.toLong())
            delegate.transferListener?.onBytesTransferred(source, dataSpec, isNetwork, bytesTransferred)
        }

        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            delegate.transferListener?.onTransferEnd(source, dataSpec, isNetwork)
        }
    }

    override fun getTransferListener(): TransferListener = counter
}
