package com.music.bitchord.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/**
 * Restarts the app, for the settings whose change cannot be half-applied.
 *
 * Used by the content-provider switch. Flow and Autoplay each keep learning
 * state — skips, bans, an hourly snapshot, a ranking model — and every part of it
 * was trained against whichever provider built it. Switching the provider inside
 * a live process means deciding, per cache and per model, whether it still
 * describes the feed it came from; the honest answer is "no" for all of them, and
 * the cheapest way to be sure of that is to start over.
 *
 * ## Why an alarm and not a direct launch
 *
 * A process cannot start an activity and then reliably kill itself: whatever the
 * app does between the two lines can win the race, and the half-dead result is a
 * blank task. The launch is handed to the alarm clock far enough in the future
 * that [Runtime.exit] has finished, then the process goes.
 *
 * The launch intent is the package's own — whatever the launcher would send —
 * with the task cleared, so the listener comes back to the app's normal start
 * rather than to the settings screen they were in.
 */
object AppRelaunch {

    /** The restart helper's process: `<package>:relaunch` (see the manifest). */
    const val PROCESS_SUFFIX = ":relaunch"

    internal const val EXTRA_PID = "relaunch.pid"

    /**
     * Restarts the app.
     *
     * Android 14 and later refuse an activity start from an app that is no
     * longer on screen, and that included the alarm this used to hand the
     * launch to after killing the process: the app closed and never came
     * back (seen 2026-12-15, "BAL_BLOCK" in the log). So the order is
     * turned round: while the app is still in front, it opens
     * [RelaunchActivity] in a process of its own; that one, itself in front,
     * ends this process and opens the app fresh.
     *
     * Does nothing when the package has no launch intent: there would be
     * nothing to come back to.
     */
    fun relaunch(context: Context) {
        val application = context.applicationContext
        application.packageManager.getLaunchIntentForPackage(application.packageName) ?: return
        val helper = Intent(application, RelaunchActivity::class.java)
            .putExtra(EXTRA_PID, android.os.Process.myPid())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { (context as? android.app.Activity ?: application).startActivity(helper) }
            .onFailure { legacyRelaunch(application); return }
    }

    /** The old way, kept for when the helper cannot be opened. */
    private fun legacyRelaunch(application: Context) {
        val launch = application.packageManager.getLaunchIntentForPackage(application.packageName)
            ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val alarm = application.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getActivity(
            application,
            REQUEST_CODE,
            launch,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarm.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + RESTART_DELAY_MS, pending)
        Thread {
            runCatching { Thread.sleep(RESTART_DELAY_MS) }
            android.os.Process.killProcess(android.os.Process.myPid())
        }.start()
    }

    /** Roughly how long the old restart waits, so the kill lands first. */
    private const val RESTART_DELAY_MS = 250L

    private const val REQUEST_CODE = 1
}

/**
 * The restart helper: runs in its own process, ends the app's main process,
 * and opens the app again from its normal start. Shows nothing.
 */
class RelaunchActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra(AppRelaunch.EXTRA_PID, -1)
        if (pid > 0 && pid != android.os.Process.myPid()) android.os.Process.killProcess(pid)
        // Give the old process a moment to be gone, so the new launch starts
        // a fresh one rather than landing in the dying one.
        window.decorView.postDelayed({
            packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(launch)
            }
            finish()
            window.decorView.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 300)
        }, 300)
    }
}
