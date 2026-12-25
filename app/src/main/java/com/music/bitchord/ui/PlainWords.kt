package com.music.bitchord.ui

import androidx.media3.common.PlaybackException
import com.music.bitchord.R
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.apple.AppleException
import com.music.bitchord.data.apple.AppleMissingException
import com.music.bitchord.data.apple.AppleTooLargeException
import java.io.IOException
import kotlinx.serialization.SerializationException

/**
 * What went wrong, for a listener. The words of the program ("Source error", a line of the
 * JSON reader) say nothing to them and may hold an address: those go to the log.
 */
internal fun Throwable.plainWords(fallback: Int = R.string.something_went_wrong): String {
    val app = AppTexts.app ?: return message.orEmpty()
    fun text(id: Int) = app.inAppLanguage().getString(id)
    val said = message.orEmpty()
    return when {
        this is AppleMissingException -> text(R.string.apple_page_missing)
        this is AppleTooLargeException -> text(R.string.cover_too_large)
        this is SerializationException -> text(R.string.apple_no_answer)
        said.contains("resolve host", true) || said.contains("Unable to resolve", true) -> text(R.string.no_internet_connection)
        this is PlaybackException -> {
            TrackLog.w("BitChord", "video: $errorCodeName ${cause?.message.orEmpty()}")
            text(if (lineBroke(errorCode)) R.string.connection_broken else fallback)
        }
        said.contains("401") || said.contains("403") ->
            text(if (this is AppleException) R.string.apple_request_rejected else R.string.youtube_request_rejected)
        // The number behind it means nothing to a listener; it is in the log.
        said.startsWith("Apple Music request failed") -> text(R.string.apple_no_answer)
        this is IOException -> text(R.string.connection_broken)
        else -> said.ifBlank { text(fallback) }
    }
}

internal fun lineBroke(code: Int): Boolean =
    code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
