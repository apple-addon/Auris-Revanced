package com.music.bitchord.data.apple

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.playback.AppShortcuts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Tells the listener when their plan is about to end, and once when it has.
 *
 * The server decides when and in which words (`addon_plan.reminder` in the
 * account's answer); every notice has an id and is shown once. The account is
 * asked for whenever the dashboard is, and by [PlanReminderJob] in between.
 */
internal object PlanReminder {
    private const val CHANNEL = "plan"
    private const val NOTICE = 7301
    private const val JOB = 7301
    private const val PREFS = "plan_reminder"
    private const val SHOWN = "shown"
    private const val APPLE_ENDED = "apple_ended"
    private const val APPLE_NOTICE = 7302
    private const val MINUTES = "minutes"
    private const val DEFAULT_MINUTES = 360

    private var app: Context? = null

    fun install(context: Context) {
        app = context.applicationContext
        schedule(context, context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(MINUTES, DEFAULT_MINUTES))
    }

    /** [me] is a fresh `/account/api/me`. */
    fun offer(me: JSONObject) {
        val context = app ?: return
        offerAppleEnded(context, me)
        val plan = me.optJSONObject("addon_plan") ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val minutes = plan.optInt("reminder_minutes", DEFAULT_MINUTES).coerceIn(15, 1440)
        if (minutes != prefs.getInt(MINUTES, DEFAULT_MINUTES)) {
            prefs.edit().putInt(MINUTES, minutes).apply()
            schedule(context, minutes)
        }
        val notice = plan.optJSONObject("reminder") ?: run {
            // Renewed since: "ends tomorrow" must not stay in the notifications.
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTICE)
            return
        }
        val id = notice.optString("id")
        if (id.isBlank() || id == prefs.getString(SHOWN, null)) return
        if (show(context, notice.optString("title"), notice.optString("text"))) {
            prefs.edit().putString(SHOWN, id).apply()
        }
    }

    /**
     * Once for each time Apple says the member's own Apple Music has ended: their songs stop then,
     * and only Apple can start them again.
     */
    private fun offerAppleEnded(context: Context, me: JSONObject) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ended = me.optLong("apple_ended_at", 0L)
        if (ended <= 0L) {
            context.getSystemService(NotificationManager::class.java)?.cancel(APPLE_NOTICE)
            return
        }
        if (ended == prefs.getLong(APPLE_ENDED, 0L)) return
        val words = ContextCompat.getContextForLanguage(context)
        val day = com.music.bitchord.ui.screens.appleEndedDay(ended)
        if (show(context, words.getString(R.string.apple_music_ended), words.getString(R.string.apple_music_ended_text, day), APPLE_NOTICE)) {
            prefs.edit().putLong(APPLE_ENDED, ended).apply()
        }
    }

    /** False when the listener has notifications off: it is offered again later. */
    private fun show(context: Context, title: String, text: String, notice: Int = NOTICE): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                ContextCompat.getContextForLanguage(context).getString(R.string.plan_reminders),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        manager.notify(
            notice,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification_logo)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(AppShortcuts.open(context, AppShortcuts.PLANS))
                .setAutoCancel(true)
                .build(),
        )
        return true
    }

    private fun schedule(context: Context, minutes: Int) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        val period = minutes * 60_000L
        // Asking again for the same job would start its wait over.
        if (jobs.getPendingJob(JOB)?.intervalMillis == period) return
        runCatching {
            jobs.schedule(
                JobInfo.Builder(JOB, ComponentName(context, PlanReminderJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(period)
                    .build(),
            )
        }
    }
}

/** Asks for the account now and then, so a reminder comes without opening the app. */
class PlanReminderJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val token = AppAuth.session.value?.sessionToken?.takeIf { it.isNotBlank() } ?: return false
        work = CoroutineScope(Dispatchers.IO).launch {
            runCatching { AppleAddonDashboard.fetchState(token) } // Shows the reminder itself.
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false // The next turn asks again.
    }
}
