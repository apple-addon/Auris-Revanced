package com.music.bitchord.data.account

import java.util.EnumSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * An account plays on one device at a time, as Apple Music does (the user's decision, 2026-12-26):
 * whoever presses play has it, and the other one stops.
 *
 * - While something of the account sounds here, [ask] is kept open at the server; it answers the
 *   moment somebody presses play elsewhere, and this device stops and shows the question.
 * - Whoever starts music here ([pressed]) tells the server beside it ([take]), so the other one
 *   stops at once. The sound waits for none of it.
 *
 * An answer to a question from before a press is about the past and counts for nothing.
 *
 * After Apple's PlaybackLeaseManagerImpl and PushNotificationsService: only a person's play, tap or
 * skip takes the turn; a queue restored at the start asks for nothing; the music stops first and the
 * question comes after it.
 */
internal class TurnKeeper(
    private val scope: CoroutineScope,
    /** Is it still this device's turn? Answers after a while, or at once when it is not. */
    private val ask: suspend () -> Answer,
    /** It is this device's turn from now on. */
    private val take: suspend () -> Taken,
    /** Somebody pressed play elsewhere: what was sounding here is to stop. */
    private val stop: (Set<Source>) -> Unit,
    private val now: () -> Long,
) {
    enum class Source { MUSIC, VIDEO }

    enum class Answer { MINE, THEIRS, FAILED }

    sealed interface Taken {
        data object Done : Taken
        /** Taken from here a moment ago: not again before [seconds] have gone. */
        data class Wait(val seconds: Int) : Taken
        data object Failed : Taken
    }

    private val playing = EnumSet.noneOf(Source::class.java)
    private var watch: Job? = null
    private var claim: Deferred<Boolean>? = null
    private var claimWaits = false
    private var presses = 0
    private var pressedAt = LONG_AGO
    private var lostAt = LONG_AGO
    private val lock = Object()

    /** Somebody else has it and nobody has pressed play here since. */
    @Volatile
    var isLost = false
        private set

    /** What sounded here last, and goes on with [Source] when the listener switches back. */
    @Volatile
    var last = Source.MUSIC
        private set

    private val _question = MutableStateFlow(false)
    val question: StateFlow<Boolean> = _question.asStateFlow()

    /** Something sounds here, or somebody has just pressed play: what is asked for now is for listening. */
    val here: Boolean
        get() = synchronized(lock) { !isLost && (playing.isNotEmpty() || now() - pressedAt < FRESH_MS || claim?.isActive == true) }

    /** A person started music here: play, a tap on a song, the button of the headphones. */
    fun pressed(source: Source) = synchronized(lock) {
        presses++
        pressedAt = now()
        last = source
        isLost = false
        _question.value = false
        if (claim?.isActive != true) claim = scope.async { claimIt() }
        lock.notifyAll()
    }

    private suspend fun claimIt(): Boolean {
        repeat(CLAIM_TRIES) { round ->
            when (val taken = take()) {
                Taken.Done -> return true
                is Taken.Wait -> {
                    claimWaits = true
                    delay(taken.seconds.coerceIn(1, 60) * 1_000L + 200L)
                    claimWaits = false
                }
                Taken.Failed -> delay((round + 1) * 1_000L)
            }
        }
        return false
    }

    /** [source] sounds here now ([on]), or no longer. Said as often as anybody likes. */
    fun playing(source: Source, on: Boolean) = synchronized(lock) {
        if (!on) {
            if (playing.remove(source) && playing.isEmpty()) {
                watch?.cancel()
                watch = null
                // Paused before the turn could be had: nobody here wants it any more.
                if (claimWaits) claim?.cancel()
                claimWaits = false
            }
            return@synchronized
        }
        // The fade of the pause still counts as playing.
        if (isLost && now() - lostAt < SETTLE_MS) return@synchronized
        isLost = false
        // What waits for somebody to listen need not wait for the next look.
        if (playing.add(source)) lock.notifyAll()
        last = source
        if (watch?.isActive != true) watch = scope.launch { keepAsking() }
    }

    /** Another way to the internet: the question under way hangs on the old one. */
    fun networkChanged() = synchronized(lock) {
        if (watch?.isActive == true) {
            watch?.cancel()
            watch = scope.launch { keepAsking() }
        }
    }

    private suspend fun keepAsking() {
        var failures = 0
        while (true) {
            claimed()
            val before = synchronized(lock) { presses }
            val began = now()
            val answer = ask()
            if (synchronized(lock) { presses } != before) continue
            when (answer) {
                Answer.THEIRS -> {
                    lose()
                    return
                }
                Answer.MINE -> {
                    failures = 0
                    // A server that does not wait with its answer would be asked without end.
                    val took = now() - began
                    if (took < SOON_MS) delay(CALM_MS - took)
                }
                Answer.FAILED -> {
                    delay((FAILED_MS shl failures).coerceAtMost(CALM_MS))
                    if (failures < 4) failures++
                }
            }
        }
    }

    /** The server refused a song that is to be heard now: it is somebody else's turn. */
    fun refused() {
        val settling = synchronized(lock) { claim?.isActive == true || now() - pressedAt < SETTLING_MS }
        if (!settling) lose()
    }

    private fun lose() {
        val stopped = synchronized(lock) {
            if (isLost || playing.isEmpty()) return
            isLost = true
            lostAt = now()
            watch = null
            _question.value = true
            playing.toSet().also { playing.clear() }
        }
        stop(stopped)
    }

    /** The app is opened again: a question from longer ago than Apple keeps its own is not asked any more. */
    fun appOpened() {
        if (synchronized(lock) { now() - lostAt } >= QUESTION_KEEPS_MS) putAway()
    }

    /** Closed without switching: the music stays paused. */
    fun putAway() {
        _question.value = false
    }

    /** Whether the turn asked for by the last press has been had; waits for the answer while it is under way. */
    private suspend fun claimed(): Boolean {
        val current = synchronized(lock) { claim?.takeIf { it.isActive || now() - pressedAt < CLAIM_COUNTS_MS } } ?: return false
        current.join()
        return runCatching { !current.isCancelled && current.await() }.getOrDefault(false)
    }

    /** [claimed] for the threads that fetch the sound. */
    fun claimedBlocking(): Boolean = runBlocking { withTimeoutOrNull(CLAIM_COUNTS_MS) { claimed() } } == true

    /** Holds a request for sound until somebody presses play here; false when [cancelled] meanwhile. */
    fun waitForPress(cancelled: () -> Boolean): Boolean = synchronized(lock) {
        while (!here) {
            if (cancelled()) return@synchronized false
            lock.wait(WAKE_MS)
        }
        !cancelled()
    }

    private companion object {
        const val LONG_AGO = Long.MIN_VALUE / 2
        /** A press counts as "about to sound" for so long, while the song is looked up. */
        const val FRESH_MS = 10_000L
        /** A refusal this soon after a press is from before the server knew of it. */
        const val SETTLING_MS = 3_000L
        const val SETTLE_MS = 1_000L
        const val CLAIM_TRIES = 4
        const val CLAIM_COUNTS_MS = 20_000L
        const val SOON_MS = 5_000L
        const val CALM_MS = 60_000L
        const val FAILED_MS = 5_000L
        const val WAKE_MS = 3_000L
        /** PushNotificationsHandler: 600000. */
        const val QUESTION_KEEPS_MS = 10 * 60_000L
    }
}
