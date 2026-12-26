package com.music.bitchord.ui.components

import kotlinx.coroutines.flow.MutableSharedFlow

/** A line at the foot of the screen for a few seconds, over the bars; see [QueueActionNoticeHost]. */
internal object AppNotice {
    val said = MutableSharedFlow<String>(extraBufferCapacity = 4)

    fun say(text: String) {
        said.tryEmit(text)
    }
}
