package com.music.bitchord.playback.audio.bluetooth

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Told when the listener allows "Nearby devices" while the player runs: the codec can be read from then on. */
internal object BluetoothCodecAccess {
    private val events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val changes: SharedFlow<Unit> = events.asSharedFlow()

    fun granted() {
        events.tryEmit(Unit)
    }
}
