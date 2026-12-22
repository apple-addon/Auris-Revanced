package com.music.bitchord.ui.audio

import com.music.bitchord.ui.audiophile.AudiophileAudioPage
import com.music.bitchord.ui.player.ReferenceAudioEditor
import com.music.bitchord.ui.reference.PowerampEqPage

/**
 * One editor selected from the Audio hub. The hub used to route every row to
 * the same Audiophile home page; the target now carries the exact page so the
 * host can open it directly and the back stack can treat it as the launch root.
 */
sealed interface AudioEditorTarget {
    data class Page(val page: AudiophileAudioPage) : AudioEditorTarget

    data class Reference(
        val editor: ReferenceAudioEditor,
        val powerampPage: PowerampEqPage = PowerampEqPage.EQUALIZER,
    ) : AudioEditorTarget
}
