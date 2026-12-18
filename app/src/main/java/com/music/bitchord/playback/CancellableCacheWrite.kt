package com.music.bitchord.playback

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs a blocking cache write so that cancelling its coroutine promptly calls
 * [cancel] on the writer.
 *
 * A blocking read loop never suspends, so a completion handler registered on
 * the same job only runs after the write has already returned. A sibling
 * watcher is cancelled as soon as the caller's job is, and its finally runs
 * immediately on the cancellation path even while the blocking write is still
 * in progress, letting the writer stop its next read and return.
 */
internal suspend fun runCancellableCacheWrite(
    write: () -> Unit,
    cancel: () -> Unit,
) {
    coroutineScope {
        val finished = AtomicBoolean(false)
        val watcher = launch {
            try {
                awaitCancellation()
            } finally {
                if (!finished.get()) cancel()
            }
        }
        try {
            withContext(Dispatchers.IO) {
                write()
                finished.set(true)
            }
        } finally {
            watcher.cancel()
        }
    }
}
