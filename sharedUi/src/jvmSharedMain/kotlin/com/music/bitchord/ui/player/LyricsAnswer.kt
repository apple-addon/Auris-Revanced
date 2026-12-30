package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.lyrics_need_connection
import com.music.bitchord.sharedui.resources.no_lyrics_for_track
import org.jetbrains.compose.resources.stringResource

/** Whether the lyrics looked for last are missing because nobody could be asked. That is no finding about the song. */
object LyricsAnswer {
    var missing by mutableStateOf(false)
}

/** What stands in the place of lyrics that are not there. */
@Composable
internal fun noLyricsWords(): String =
    stringResource(if (LyricsAnswer.missing) Res.string.lyrics_need_connection else Res.string.no_lyrics_for_track)
