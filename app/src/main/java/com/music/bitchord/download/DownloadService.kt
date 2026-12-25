package com.music.bitchord.download

import kotlinx.coroutines.flow.collectLatest
import com.music.bitchord.playback.AppShortcuts
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Keeps the process alive while the download queue drains, and says so.
 *
 * A download is the one thing this app does that a user starts and then leaves:
 * they tap it and put the phone in a pocket. A coroutine on a ViewModel scope
 * would be killed the moment the activity goes, and a plain background service
 * on a modern Android is killed almost as fast — so this is a foreground
 * service, which is also the only honest arrangement, since a notification is
 * exactly what the user should get for work happening out of sight.
 *
 * It owns no state. The queue and everything known about it live in
 * [Downloads]; this drives that queue and reflects it into a notification, and
 * stops itself the moment there is nothing left to do.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())

    private var drain: Job? = null
    private var notifier: Job? = null
    private var watcher: Job? = null

    /** Android did not let this service run; trying again at once would only repeat that. */
    private var refused = false

    /** What the notification is currently about. */
    @Volatile
    private var current: Song? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Must happen within a few seconds of the start request whatever the
        // intent turns out to be, the cancel below included — a service started
        // with startForegroundService and never promoted takes the app down
        // with it.
        if (!promote()) return START_NOT_STICKY

        if (intent?.action == ACTION_CANCEL_ALL) {
            Downloads.active.value.keys.toList().forEach(Downloads::cancel)
            shutdown(stopWork = true)
            return START_NOT_STICKY
        }

        if (drain == null) {
            drain = scope.launch {
                drainQueue()
                // Not shutdown(stopWork = true): this is the drain coroutine,
                // and cancelling its own job here would be cancelling itself.
                shutdown(stopWork = false)
            }
            notifier = scope.launch { reflectProgress() }
            watcher = scope.launch { followGate() }
        }
        // Not sticky: a queue is a list of things asked for in a session, and
        // reviving the service without one would put up a notification about
        // nothing.
        return START_NOT_STICKY
    }

    /**
     * The listener's own number of tracks at a time, each pulling from the
     * same queue — see [AppSettings.concurrentDownloads].
     *
     * This used to be one, on the reasoning that these are ranged fetches
     * already served at line rate and two at once would finish neither sooner.
     * That reasoning was about the *transfer*, and the transfer turned out to
     * be the small half. Working out where a lossless track's bytes come from
     * — a search across every module in the index, then a stream endpoint
     * opened against the winner, then another when that one answers with a
     * lossy copy — is tens of seconds a track, and none of it is bandwidth. On
     * a 300-track queue drained one at a time, that is a connection sitting
     * idle for the great majority of the run: measured at ~19s a track against
     * a few seconds of actual transfer.
     *
     * It is latency, so the answer is overlap. Four in flight means four
     * lookups outstanding at once, and the module engines they land on are
     * pooled to match — see `QuickJsExecutor.ENGINES_PER_MODULE`, without which
     * this would be four workers taking turns on one interpreter and no faster
     * than one.
     *
     * A worker that finds the queue empty waits [IDLE_GRACE_MS] before giving
     * up rather than exiting on the spot. The queue is filled by a loop of
     * [Downloads.enqueue] calls and the first of them is what starts this
     * service, so at the moment the workers spin up there may be exactly one
     * track in it — and workers that took "empty" for "finished" would leave a
     * 300-track download being drained by however many happened to win that
     * race.
     */
    private suspend fun drainQueue() = coroutineScope {
        // The listener's own width, 1 to 6. Four is the default and the value
        // this was built for; the rest is theirs to choose, and the module
        // engines are pooled per module rather than per worker, so a wider
        // queue spreads over the modules in the index instead of piling onto
        // one.
        val workers = AppSettings.concurrentDownloads.value
            .coerceIn(AppSettings.MIN_CONCURRENT_DOWNLOADS, AppSettings.MAX_CONCURRENT_DOWNLOADS)
        repeat(workers) { launch { work() } }
    }

    private suspend fun work() {
        var idleFor = 0L
        while (true) {
            if (Downloads.gate.value != DownloadGate.OPEN) {
                delay(GATE_POLL_MS)
                continue
            }
            val song = Downloads.takeNext()
            if (song == null) {
                // Nothing to take, but something may still be arriving — or
                // another worker may fail a track back into view. Only a queue
                // that stays empty, with nothing else in flight, is finished.
                if (idleFor >= IDLE_GRACE_MS && !Downloads.busy()) return
                delay(IDLE_POLL_MS)
                idleFor += IDLE_POLL_MS
                continue
            }
            idleFor = 0L
            // The title the notification should carry; the post itself comes
            // from [reflectProgress] when the track's running state lands, so
            // starting one is not an extra update of its own.
            current = song

            // Its own job, so one track can be cancelled out from under the
            // loop without taking the rest of the queue with it.
            val job = scope.launch { Downloads.run(this@DownloadService, song) }
            Downloads.onRunning(song.videoId, job)
            job.join()
            delay(Downloads.onIdle(song.videoId))
        }
    }

    /**
     * Stops at once when only mobile data is left and the listener wants Wi-Fi,
     * and gives the notification up when the connection stays away for a while:
     * [DownloadWaitJob] brings the queue back.
     */
    private suspend fun followGate() {
        Downloads.gate.collectLatest { gate ->
            if (gate == DownloadGate.WAIT_FOR_WIFI || gate == DownloadGate.OFFLINE_MODE) Downloads.putBackRunning()
            postNotification()
            if (gate == DownloadGate.OPEN) return@collectLatest
            delay(GATE_PATIENCE_MS)
            stopForNow()
        }
    }

    /** Leaves the queue as it is and lets it go on later. */
    private fun stopForNow() {
        Downloads.putBackRunning()
        shutdown(stopWork = true)
    }

    /** Android's six hours a day are used up; not stopping now would crash the app. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Downloads.outOfTime()
        stopForNow()
    }

    /**
     * Repost as the queue advances, but only when there is something new to say.
     *
     * A chunk written is not news: several tracks report progress four times a
     * second each, and reposting for every one of those redraws the shade for a
     * bar that has moved a fraction of a percent. So a progress update is
     * posted once the average has moved [PROGRESS_NOTIFICATION_STEP] points, or
     * once [PROGRESS_NOTIFICATION_INTERVAL_MS] has gone by — whichever comes
     * first, so a slow queue still looks alive.
     *
     * A track starting, finishing or failing is news, and is never held back:
     * the shape of [Downloads.active] changes when one of those happens, and
     * the update goes out at once so the count and the title can't lag behind
     * the work. Completion and failure in particular must not wait for the
     * next 5% or two seconds.
     */
    private suspend fun reflectProgress() {
        var lastPostAt = 0L
        var lastPercent = -1
        var lastShape: List<Pair<String, String>>? = null
        Downloads.active.collect { active ->
            val percent = progressPercent(active.values.filterIsInstance<DownloadState.Running>())
            val shape = notificationShape(active)
            val now = SystemClock.elapsedRealtime()
            val changed = shape != lastShape
            val moved = abs(percent - lastPercent) >= PROGRESS_NOTIFICATION_STEP
            val due = lastShape == null || changed || moved ||
                now - lastPostAt >= PROGRESS_NOTIFICATION_INTERVAL_MS
            if (!due) return@collect
            postNotification()
            lastPostAt = now
            lastPercent = percent
            lastShape = shape
        }
    }

    /**
     * The two halves of the notification that are not progress: which tracks
     * are in the queue and what each is doing.
     *
     * Fractions are deliberately left out — those are what the 5%/2s gate is
     * for. A change in this list is a start, a finish, or a failure.
     */
    private fun notificationShape(active: Map<String, DownloadState>): List<Pair<String, String>> =
        active.entries
            .map { (id, state) ->
                id to when (state) {
                    DownloadState.Queued -> "queued"
                    is DownloadState.Running -> "running"
                    is DownloadState.Failed -> "failed"
                }
            }
            .sortedBy { it.first }

    /** The aggregate bar: the average of the tracks currently in flight. */
    private fun progressPercent(running: List<DownloadState.Running>): Int =
        running
            .takeIf { it.isNotEmpty() }
            ?.let { states -> states.sumOf { it.fraction.toDouble() } / states.size }
            ?.times(100)?.toInt()
            ?: 0

    private fun shutdown(stopWork: Boolean) {
        if (stopWork) drain?.cancel()
        notifier?.cancel()
        watcher?.cancel()
        watcher = null
        drain = null
        notifier = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        Downloads.onStopped()
        // What is left goes on when it may; nothing to do when the queue is through.
        if (!refused) Downloads.goOn(this)
        super.onDestroy()
    }

    // ---- Notification -------------------------------------------------------

    /** False when Android does not allow it now: the queue then goes on when the app is opened. */
    private fun promote(): Boolean = runCatching {
        startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }.onFailure {
        android.util.Log.w("BitChord", "downloads may not run now: ${it.message}")
        refused = true
        Downloads.outOfTime()
        stopSelf()
    }.isSuccess

    private fun postNotification() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification()) }
    }

    private fun buildNotification(): Notification {
        val active = Downloads.active.value
        val runningStates = active.values.filterIsInstance<DownloadState.Running>()
        val waiting = active.count { it.value is DownloadState.Queued }

        // Several tracks are in flight, so the bar is the average across them
        // rather than any one track's — a bar that jumped backwards every time
        // a different worker happened to report last would be worse than no bar.
        val percent = progressPercent(runningStates)

        val song = current
        val gate = Downloads.gate.value
        val held = gate != DownloadGate.OPEN && runningStates.isEmpty()
        val title = when {
            held -> getString(if (gate == DownloadGate.WAIT_FOR_WIFI) R.string.waiting_for_wifi else R.string.waiting_for_connection)
            runningStates.size > 1 -> resources.getQuantityString(R.plurals.downloading_song_count, runningStates.size, runningStates.size)
            else -> song?.title ?: getString(R.string.downloads_running)
        }
        val text = when {
            held -> getString(R.string.downloads_more_waiting, waiting)
            runningStates.size > 1 && waiting > 0 -> getString(R.string.downloads_more_waiting, waiting)
            runningStates.size > 1 -> song?.title.orEmpty()
            song == null -> getString(R.string.downloads_starting)
            waiting > 0 -> "${song.artist} · " + getString(R.string.downloads_more_waiting, waiting)
            else -> song.artist
        }

        val cancel = PendingIntent.getService(
            this,
            0,
            Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setContentTitle(title)
            .setContentText(text)
            // Indeterminate until something has a length to measure against.
            .setProgress(if (held) 0 else 100, percent, runningStates.isEmpty() && !held)
            .setContentIntent(AppShortcuts.open(this, AppShortcuts.DOWNLOADS))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, getString(R.string.cancel), cancel)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.downloads),
                // Progress, not news. It belongs in the shade without a sound
                // or a heads-up every time a track finishes.
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.downloads_channel_about)
                setShowBadge(false)
            },
        )
    }

    private companion object {
        const val CHANNEL_ID = "downloads"

        /** Distinct from playback's, which Media3 owns. */
        const val NOTIFICATION_ID = 0x8175

        const val ACTION_CANCEL_ALL = "com.music.bitchord.download.CANCEL_ALL"

        /**
         * How far the average has to move before the notification is reposted.
         *
         * A bar that moves in 5% steps reads as moving; one that moves a
         * fraction of a percent per chunk reads as a notification that is
         * updating for no reason.
         */
        const val PROGRESS_NOTIFICATION_STEP = 5

        /**
         * The longest the notification is left alone while work continues.
         *
         * The other half of the gate: a queue of long tracks can take a while
         * to cross a 5% line even though it is making progress, and a
         * notification that has not changed in two seconds looks stuck.
         */
        const val PROGRESS_NOTIFICATION_INTERVAL_MS = 2_000L

        /**
         * How long a worker keeps looking at an empty queue before it accepts
         * the queue is empty.
         *
         * The window this covers is the start: the first [Downloads.enqueue] is
         * what starts this service, and the other 371 land over the following
         * moments. Workers that spun up in that gap and took an empty queue for
         * a finished one would leave the whole batch to whoever won the race.
         */
        const val IDLE_GRACE_MS = 2_000L

        const val IDLE_POLL_MS = 100L

        const val GATE_POLL_MS = 500L

        /** How long the notification stays while the connection is away. */
        const val GATE_PATIENCE_MS = 60_000L
    }
}
