package com.music.bitchord.data.account

import java.util.EnumSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** A device that plays on the account now: its name, or that of the player on it, "" for neither; the [nth] of its kind. */
internal data class PlayingDevice(val id: String, val name: String, val app: String = "", val nth: Int = 1)

/** Why it is quiet here, and what the listener can do about it. */
internal sealed interface TurnQuestion {
    /** As many devices play as may at once; one of [playing] can be stopped for this one. */
    data class Full(val playing: List<PlayingDevice>, /** the one to be stopped was gone */ val again: Boolean = false) : TurnQuestion

    /** Stopped from the device [by], which plays now in place of this one; "" when the server does not say. */
    data class Over(val by: String) : TurnQuestion

    /** The account plays on another network. Whoever switches stops everything that plays there. */
    data object Elsewhere : TurnQuestion

    /** Stopped, because somebody switched to a device on another network. */
    data object Moved : TurnQuestion
}

/**
 * Three devices of an account play at the same time in one place, whatever app they use (the user's
 * decision, 2026-12-26). A fourth is shown the three and may stop one of them. On another network
 * nothing plays beside them: a device there may switch, and then all of them stop.
 *
 * - Whoever starts music here ([pressed]) tells the server beside it ([take]). The sound waits for
 *   none of it; when there is no room it stops again and the question comes.
 * - While something of the account sounds here, [ask] is kept open at the server; it answers the
 *   moment this device is stopped from another one. Open, it also says that this device plays.
 *
 * An answer to a question from before a press is about the past and counts for nothing.
 *
 * After Apple's PlaybackLeaseManagerImpl and PushNotificationsService: only a person's play, tap or
 * skip takes a turn; a queue restored at the start asks for nothing; the music stops first and the
 * question comes after it.
 */
internal class TurnKeeper(
    private val scope: CoroutineScope,
    /** May this device go on? Answers after a while, or at once when it may not. */
    private val ask: suspend () -> Answer,
    /** This device plays from now on, in place of somebody else if told so. */
    private val take: suspend (Instead?) -> Taken,
    /** No turn, or not any more: what sounds here is to stop. */
    private val stop: (Set<Source>, TurnQuestion) -> Unit,
    private val now: () -> Long,
) {
    enum class Source { MUSIC, VIDEO }

    sealed interface Answer {
        data object Mine : Answer
        data class Theirs(val why: TurnQuestion) : Answer
        /** The server does not know this phone: it has a link, but is signed in to another account or to none. */
        data object Stranger : Answer
        data object Failed : Answer
    }

    /** Who stops for this device: one of the three beside it, or everything on the other network. */
    sealed interface Instead {
        data class Device(val id: String) : Instead
        data object OtherPlace : Instead
    }

    sealed interface Taken {
        data object Done : Taken
        data class Refused(val why: TurnQuestion) : Taken
        /** See [Answer.Stranger]. */
        data object Stranger : Taken
        /** Not again before [seconds] have gone. */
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

    /** Stopped or refused, and nobody has pressed play here since. */
    @Volatile
    var isLost = false
        private set

    /**
     * The server takes this phone's word: it may stop others and play in their place. A phone that only
     * has the link is counted by what it fetches, and is told no more than yes or no.
     */
    @Volatile
    var isKnown = true
        private set

    /** What sounded here last, and goes on with [Source] when the listener switches back. */
    @Volatile
    var last = Source.MUSIC
        private set

    private val _question = MutableStateFlow<TurnQuestion?>(null)
    val question: StateFlow<TurnQuestion?> = _question.asStateFlow()

    /** Something sounds here, or somebody has just pressed play: what is asked for now is for listening. */
    val here: Boolean
        get() = synchronized(lock) { !isLost && (playing.isNotEmpty() || now() - pressedAt < FRESH_MS || claim?.isActive == true) }

    /** A person started music here: play, a tap on a song, a skip, the button of the headphones. */
    fun pressed(source: Source) = synchronized(lock) {
        press(source)
        if (claim?.isActive != true) claim = scope.async { claimIt(null) }
    }

    /** A person stopped somebody to play here; what sounded [last] goes on in the same moment. */
    fun pressedInstead(of: Instead) = synchronized(lock) {
        press(last)
        claim?.cancel()
        claim = scope.async { claimIt(of) }
    }

    private fun press(source: Source) {
        presses++
        pressedAt = now()
        last = source
        isLost = false
        claimWaits = false
        _question.value = null
        lock.notifyAll()
    }

    private suspend fun claimIt(instead: Instead?): Boolean {
        repeat(CLAIM_TRIES) { round ->
            when (val taken = take(instead)) {
                Taken.Done -> {
                    isKnown = true
                    return true
                }
                Taken.Stranger -> {
                    isKnown = false
                    return false
                }
                is Taken.Refused -> {
                    isKnown = true
                    // Another one was chosen meanwhile: this answer is about the press before.
                    currentCoroutineContext().ensureActive()
                    // Pressed for, so it is asked about even if the player had not begun yet.
                    lose(taken.why, always = true)
                    return false
                }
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
        if (watch?.isActive != true && isKnown) watch = scope.launch { keepAsking() }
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
                is Answer.Theirs -> {
                    lose(answer.why)
                    return
                }
                Answer.Mine -> {
                    failures = 0
                    // A server that does not wait with its answer would be asked without end.
                    val took = now() - began
                    if (took < SOON_MS) delay(CALM_MS - took)
                }
                Answer.Stranger -> {
                    isKnown = false
                    return
                }
                Answer.Failed -> {
                    delay((FAILED_MS shl failures).coerceAtMost(CALM_MS))
                    if (failures < 4) failures++
                }
            }
        }
    }

    /**
     * The server refused a song that is to be heard now, for this reason. [sure]: the last press is
     * through and has not helped, so this is no refusal from before it.
     */
    fun refused(why: TurnQuestion, sure: Boolean = false) {
        val settling = synchronized(lock) { claim?.isActive == true || now() - pressedAt < SETTLING_MS }
        if (sure || !settling) lose(why)
    }

    private fun lose(why: TurnQuestion, always: Boolean = false) {
        val stopped = synchronized(lock) {
            if (isLost || (playing.isEmpty() && !always)) return
            isLost = true
            lostAt = now()
            watch?.takeIf { always }?.cancel()
            watch = null
            _question.value = why
            (playing.toSet() + last).also { playing.clear() }
        }
        stop(stopped, why)
    }

    /** The list of an open question again: somebody may have stopped by now, or another one begun. */
    fun nowPlaying(playing: List<PlayingDevice>) = synchronized(lock) {
        (_question.value as? TurnQuestion.Full)?.let { _question.value = it.copy(playing = playing) }
    }

    /** The app is opened again: a question from longer ago than Apple keeps its own is not asked any more. */
    fun appOpened() {
        if (synchronized(lock) { now() - lostAt } >= QUESTION_KEEPS_MS) putAway()
    }

    /** Closed without choosing: the music stays paused. */
    fun putAway() {
        _question.value = null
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
