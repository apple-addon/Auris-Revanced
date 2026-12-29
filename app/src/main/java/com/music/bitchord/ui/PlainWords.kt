package com.music.bitchord.ui

import com.music.bitchord.ui.components.TriesAgain
import com.music.bitchord.words.word
import androidx.media3.datasource.HttpDataSource
import androidx.media3.common.PlaybackException
import com.music.bitchord.R
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.apple.AppleBusyException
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
    fun text(id: Int) = app.word(id)
    /** What passes by itself: a page with these words asks again on its own ([TriesAgain]). */
    fun passing(id: Int, waitMs: Long = 0L) = text(id).also { TriesAgain.passes(it, waitMs) }
    val said = message.orEmpty()
    return when {
        this is AppleMissingException -> text(R.string.apple_page_missing)
        this is AppleTooLargeException -> text(R.string.cover_too_large)
        this is AppleBusyException -> passing(R.string.apple_busy, retryAfterS * 1000L)
        this is SerializationException -> passing(R.string.apple_no_answer)
        said.contains("resolve host", true) || said.contains("Unable to resolve", true) -> passing(R.string.no_internet_connection)
        this is PlaybackException -> {
            TrackLog.w("BitChord", "video: $errorCodeName ${cause?.message.orEmpty()}")
            videoKeyHeld()?.let { return text(it) }
            text(if (lineBroke(errorCode)) R.string.connection_broken else fallback)
        }
        said.contains("401") || said.contains("403") ->
            text(if (this is AppleException) R.string.apple_request_rejected else R.string.youtube_request_rejected)
        // The number behind it means nothing to a listener; it is in the log.
        said.startsWith("Apple Music request failed") -> passing(R.string.apple_no_answer)
        this is IOException -> passing(R.string.connection_broken)
        else -> said.ifBlank { text(fallback) }
    }
}

/**
 * The server's own reason why a film gets no key, in our words, or null when it gave none. Apple keeps the picture back while
 * too many films run on the video account; without this the film stood there black with its sound, or the page said only that
 * it "could not be played". A lower quality does not help against any of these: see the player's `onLicenceRefused`.
 */
internal fun Throwable.videoKeyHeld(): Int? = generateSequence(this) { it.cause }.take(8)
    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    ?.let { videoKeyHeld(it.responseBody.decodeToString()) }

/** From the answer's body, `{"error": {"code": …}}`. */
internal fun videoKeyHeld(body: String): Int? = when (ERROR_CODE.find(body)?.groupValues?.get(1)) {
    "no_picture_key" -> R.string.video_picture_held
    "tvplus_pool_busy" -> R.string.video_all_busy
    "video_account_signed_out" -> R.string.video_account_out
    else -> null
}

private val ERROR_CODE = Regex(""""code"\s*:\s*"([a-z_]+)"""")

internal fun lineBroke(code: Int): Boolean =
    code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
