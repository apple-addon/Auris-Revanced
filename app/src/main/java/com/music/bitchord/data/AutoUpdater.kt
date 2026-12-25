package com.music.bitchord.data

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.music.bitchord.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Keeps the app on the newest release without asking anyone.
 *
 * There is no prompt and no button. The newest release on the public
 * releases repository is looked up at launch and every few hours, its APK is
 * downloaded quietly and checked (this package, a newer or equal build, the
 * same signing key), and it is installed at a moment nobody is using the
 * app: off screen for a while and nothing playing. Installing replaces the
 * running app, so it is never done while the app is on screen or making
 * sound.
 *
 * The install is the platform's self-update: an app updating itself through
 * [PackageInstaller] with [PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED]
 * (Android 12+) goes through without a confirmation screen. Where Android
 * still insists on one (older versions, or the phone not allowing this app
 * to install apps), nothing is shown: the APK stays ready and the next idle
 * moment tries again.
 */
object AutoUpdater {
    private const val TAG = "AutoUpdater"
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/Ekanshe110/Appix-releases/releases/latest"
    private const val DIR = "auto_update"
    private const val PREFS = "auto_update"
    private const val KEY_STAGED_FILE = "staged_file"
    private const val KEY_STAGED_TAG = "staged_tag"
    private const val KEY_LAST_ATTEMPT = "last_attempt_ms"
    private const val KEY_PROFILE_REFUSED = "profile_refused"
    /** Put there after the build by appix-fast-install. */
    private const val PROFILE_ENTRY = "assets/dexopt/install.dm"
    private const val MAX_PROFILE_BYTES = 4L * 1024 * 1024
    /** This update's install was refused (Play Protect's "Don't install"): offered by the pop-up until it lands. */
    private const val KEY_DECLINED = "declined"
    private const val KEY_LAST_STATUS = "last_status"
    /** 0: silent works. 1: Android asked for a tap while "install unknown apps" was off. 2: asked with it on. */
    private const val KEY_NEEDS_TAP = "needs_tap_state"

    /**
     * Whether this phone updates the app on its own. Android 12 and later
     * let an app replace itself without a confirmation screen; on older
     * phones, or where Android has asked for a tap anyway, the update is
     * offered the old way instead: the pop-up and its update button.
     */
    fun silentSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val prefs = prefs(context)
        // Without "install unknown apps" Android always asks for a tap, so
        // such a phone is a pop-up phone from the start, not after a failed try.
        if (!canInstall(context)) return false
        if (prefs.getBoolean(KEY_DECLINED, false)) return false
        return when (prefs.getInt(KEY_NEEDS_TAP, 0)) {
            0 -> true
            // The tap was asked for while this app was not allowed to
            // install apps. Once someone allows it, silent updates are tried again.
            1 -> canInstall(context).also { if (it) prefs.edit().putInt(KEY_NEEDS_TAP, 0).apply() }
            else -> false
        }
    }

    private fun canInstall(context: Context): Boolean =
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    /** Off screen this long, silent, before the app replaces itself. */
    private const val IDLE_BEFORE_INSTALL_MS = 90_000L

    /** How often a backgrounded app looks again for its moment to install. */
    private const val IDLE_RECHECK_MS = 60_000L

    /** One install attempt per release in this window, so a refusal never loops. */
    private const val RETRY_AFTER_MS = 6L * 60 * 60 * 1000

    private const val JOB_ID = 0x0A5517
    /** Every 15 minutes was a hundred wake-ups a day for something that happens a few times a month. */
    private const val JOB_PERIOD_MS = 2L * 60 * 60 * 1000

    /** While the app's process is alive (playing in the background, say), it looks this often. */
    private const val ALIVE_POLL_MS = 30L * 60 * 1000
    private const val KEY_ETAG = "release_etag"
    internal const val IDLE_JOB_ID = 0x0A5518

    internal const val ACTION_INSTALL_STATUS = "com.music.bitchord.AUTO_UPDATE_STATUS"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    /** At app start: watch for the app going idle, schedule the periodic check, and check now. */
    fun start(context: Context) {
        val app = context.applicationContext
        cleanUpInstalled(app)
        // Phones that cannot update silently get the pop-up instead; see
        // [silentSupported] and MainViewModel.
        if (!silentSupported(app)) return
        schedule(app)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                // A job, not a timer in this process: phones (One UI above
                // all) kill a backgrounded app within seconds, and a timer
                // would die with it. The job runs whether or not the
                // process is still there.
                if (hasStaged(app)) {
                    scheduleIdleInstall(app, IDLE_BEFORE_INSTALL_MS)
                } else {
                    // Leaving the app is a good moment to look: a release
                    // found now is staged and installed 90 s later.
                    scope.launch { checkAndStage(app) }
                }
            }

            override fun onStart(owner: LifecycleOwner) {
                cancelIdleInstall(app)
            }
        })
        scope.launch {
            // The first feed is the reason the app was opened; it has the
            // network to itself first.
            delay(8_000)
            while (true) {
                checkAndStage(app)
                delay(ALIVE_POLL_MS)
            }
        }
    }

    /** Looks up the newest release and, if it is newer, downloads and verifies its APK. */
    suspend fun checkAndStage(context: Context): Unit = lock.withLock {
        runCatching {
            val prefs = prefs(context)
            val answer = latestRelease(prefs.getString(KEY_ETAG, null))
            if (answer === Unchanged) return@runCatching
            val (release, etag) = (answer as? Fresh) ?: run {
                note(context, "release lookup gave no answer")
                return@runCatching
            }
            // Remembered only once this answer has been dealt with, so a
            // failed download is tried again instead of being taken as "seen".
            val settled = { if (etag != null) prefs.edit().putString(KEY_ETAG, etag).apply() }
            val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@runCatching
            val latest = tag.removePrefix("v")
            // Newer by number, or the same number published after this copy
            // was installed: the version is held while builds keep coming,
            // so a rebuild under the same number is still an update. Once it
            // is installed, the install is the newer of the two and this
            // stops answering yes.
            val order = AppUpdateChecker.compareVersions(latest, BuildConfig.VERSION_NAME)
            val publishedAt = release["published_at"]?.jsonPrimitive?.contentOrNull
                ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
            val installedAt = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            }.getOrNull()
            val rebuilt = order == 0 && publishedAt != null && installedAt != null && publishedAt > installedAt
            if (order < 0 || (order == 0 && !rebuilt)) {
                note(context, "up to date: release $tag, running ${BuildConfig.VERSION_NAME}")
                settled()
                return@runCatching
            }
            val staged = prefs.getString(KEY_STAGED_FILE, null)?.let(::File)
            if (prefs.getString(KEY_STAGED_TAG, null) == tag && staged?.isFile == true) {
                settled()
                return@runCatching
            }
            val apkUrl = apkAssetUrl(release) ?: run {
                note(context, "release $tag has no APK")
                return@runCatching
            }
            val dir = File(context.filesDir, DIR).apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val target = File(dir, "appix-$latest.apk")
            val partial = File(dir, "appix-$latest.apk.part")
            download(apkUrl, partial)
            if (!verify(context, partial)) {
                partial.delete()
                note(context, "release $tag rejected: not a newer build of this app signed by the same key")
                return@runCatching
            }
            if (!partial.renameTo(target)) return@runCatching
            // Optional: an update without it installs just the same.
            runCatching { extractProfile(target) }.onFailure {
                profileOf(target).delete()
                note(context, "compile profile left out: $it")
            }
            prefs.edit()
                .remove(KEY_PROFILE_REFUSED)
                .putString(KEY_STAGED_FILE, target.absolutePath)
                .putString(KEY_STAGED_TAG, tag)
                .remove(KEY_LAST_ATTEMPT)
                .apply()
            settled()
            note(context, "release $tag downloaded and ready (${target.length()} bytes)")
            // Downloaded while nobody was looking: the idle moment may already be here.
            if (!com.music.bitchord.perf.AppAwake.isOnScreen()) scheduleIdleInstall(context, IDLE_RECHECK_MS)
        }.onFailure { note(context, "check failed: $it") }
    }

    /**
     * Installs the staged release if the app is off screen and nothing is
     * playing. True when there is nothing more to wait for: an install was
     * started, nothing is staged, or this release was already tried recently.
     */
    fun installIfIdle(context: Context): Boolean {
        val prefs = prefs(context)
        val file = prefs.getString(KEY_STAGED_FILE, null)?.let(::File)?.takeIf { it.isFile } ?: return true
        if (!silentSupported(context)) return true
        if (System.currentTimeMillis() - prefs.getLong(KEY_LAST_ATTEMPT, 0L) < RETRY_AFTER_MS) return true
        if (com.music.bitchord.perf.AppAwake.isOnScreen()) {
            note(context, "ready, waiting: app on screen")
            return false
        }
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio?.isMusicActive == true) {
            note(context, "ready, waiting: audio playing")
            return false
        }
        install(context, file)
        return true
    }

    private fun install(context: Context, file: File) {
        if (!silentSupported(context)) return
        val prefs = prefs(context)
        val now = System.currentTimeMillis()
        // Checked again right before: a file is only installed as what it was verified to be.
        if (!verify(context, file)) {
            note(context, "staged file failed its second check; deleted")
            file.delete()
            prefs.edit().remove(KEY_STAGED_FILE).remove(KEY_STAGED_TAG).apply()
            return
        }
        prefs.edit().putLong(KEY_LAST_ATTEMPT, now).apply()
        runCatching {
            val installer = context.packageManager.packageInstaller
            // A session left over from an attempt that never finished.
            installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setInstallReason(PackageManager.INSTALL_REASON_USER)
                }
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out, 256 * 1024) }
                    session.fsync(out)
                }
                val profile = profileOf(file)
                if (profile.isFile && !prefs.getBoolean(KEY_PROFILE_REFUSED, false)) {
                    session.openWrite("base.dm", 0, profile.length()).use { out ->
                        profile.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                }
                // Named by class: a manifest receiver without an intent
                // filter only receives intents addressed to it directly.
                val intent = Intent(context, AutoUpdateStatusReceiver::class.java).setAction(ACTION_INSTALL_STATUS)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                session.commit(pending.intentSender)
            }
            note(context, "installing ${file.name} (session $sessionId)")
        }.onFailure { note(context, "install failed to start: $it") }
    }

    /** The outcome of an install. Nothing is shown either way. */
    internal fun onStatus(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        prefs(context).edit().putString(KEY_LAST_STATUS, "$status $message").apply()
        note(context, "install status $status $message")
        if (status == PackageInstaller.STATUS_FAILURE || status == PackageInstaller.STATUS_FAILURE_INVALID) {
            // Should it be the compile profile this phone will not take, the
            // next attempt goes without it, and goes soon.
            val staged = prefs(context).getString(KEY_STAGED_FILE, null)?.let(::File)
            if (staged != null && profileOf(staged).isFile && !prefs(context).getBoolean(KEY_PROFILE_REFUSED, false)) {
                prefs(context).edit().putBoolean(KEY_PROFILE_REFUSED, true).remove(KEY_LAST_ATTEMPT).apply()
                scheduleIdleInstall(context, IDLE_RECHECK_MS)
            }
        }
        if (status == PackageInstaller.STATUS_FAILURE_ABORTED || status == PackageInstaller.STATUS_FAILURE_BLOCKED) {
            // Someone, or Play Protect, said no. Trying again every few hours
            // would only put the same question up again and again.
            prefs(context).edit().putBoolean(KEY_DECLINED, true).apply()
        }
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Android wants a tap on this phone. No screen is put up now, in
            // the background: the session is abandoned, and from the next
            // launch this phone is offered updates with the pop-up instead.
            val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
            if (sessionId >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
            prefs(context).edit().putInt(KEY_NEEDS_TAP, if (canInstall(context)) 2 else 1).apply()
        }
    }

    /** After an update has landed, the staged copy is no longer needed. */
    private fun cleanUpInstalled(context: Context) {
        val prefs = prefs(context)
        val tag = prefs.getString(KEY_STAGED_TAG, null) ?: return
        val file = prefs.getString(KEY_STAGED_FILE, null)?.let(::File)
        val stagedCode = file?.takeIf { it.isFile }?.let { archiveInfo(context.packageManager, it) }?.let(::versionCode)
        val installedCode = installedInfo(context.packageManager, context.packageName)?.let(::versionCode)
        val landed = AppUpdateChecker.compareVersions(tag.removePrefix("v"), BuildConfig.VERSION_NAME) < 0 ||
            stagedCode == null ||
            // Same number: the staged copy has landed once this install is newer than the file.
            (installedCode != null && stagedCode <= installedCode &&
                (context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime > file.lastModified()))
        if (landed) {
            File(context.filesDir, DIR).listFiles()?.forEach { it.delete() }
            prefs.edit().remove(KEY_STAGED_FILE).remove(KEY_STAGED_TAG).remove(KEY_LAST_ATTEMPT).remove(KEY_DECLINED).apply()
        }
    }

    private fun hasStaged(context: Context): Boolean =
        prefs(context).getString(KEY_STAGED_FILE, null)?.let(::File)?.isFile == true

    /** One look for the idle moment, [delayMs] from now; it books the next look itself if needed. */
    internal fun scheduleIdleInstall(context: Context, delayMs: Long) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        val job = JobInfo.Builder(IDLE_JOB_ID, ComponentName(context, AutoUpdateJob::class.java))
            .setMinimumLatency(delayMs)
            .setOverrideDeadline(delayMs + 30_000L)
            .build()
        runCatching { scheduler.schedule(job) }
    }

    private fun cancelIdleInstall(context: Context) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        runCatching { scheduler.cancel(IDLE_JOB_ID) }
    }

    /** Run by the idle job: install now if idle, else look again in a minute while something is staged. */
    internal fun idleTick(context: Context) {
        if (!installIfIdle(context) && hasStaged(context)) scheduleIdleInstall(context, IDLE_RECHECK_MS)
    }

    private fun schedule(context: Context) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        // Kept if already booked at this period; a copy from an older build
        // with another period is replaced.
        if (scheduler.getPendingJob(JOB_ID)?.intervalMillis == JOB_PERIOD_MS) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, AutoUpdateJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(JOB_PERIOD_MS)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(job) }
    }

    private sealed interface Lookup
    private data object Unchanged : Lookup
    private data class Fresh(val release: JsonObject, val etag: String?) : Lookup

    /**
     * The newest release, asked with the last answer's ETag: GitHub answers
     * 304 when nothing changed, and a 304 does not count against its
     * per-address request limit, so frequent looks stay cheap.
     */
    private fun latestRelease(etag: String?): Lookup? {
        val request = Request.Builder()
            .url(LATEST_RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .apply { if (etag != null) header("If-None-Match", etag) }
            // Always the live answer, never a copy from the HTTP cache.
            .cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
            .build()
        return Http.client.newCall(request).execute().use { response ->
            when {
                response.code == 304 -> Unchanged
                !response.isSuccessful -> null
                else -> {
                    val body = response.body?.string() ?: return@use null
                    val release = json.parseToJsonElement(body) as? JsonObject ?: return@use null
                    Fresh(release, response.header("ETag"))
                }
            }
        }
    }

    /**
     * The compile profile kept beside a staged APK. Handed to Android with the
     * APK it has the app compiled as it is installed; without it an updated
     * app runs uncompiled, and slower, until the phone's next night on charge.
     */
    private fun profileOf(apk: File) = File(apk.path.removeSuffix(".apk") + ".dm")

    /** Takes the compile profile out of the APK, which carries its own. */
    private fun extractProfile(apk: File) {
        val profile = profileOf(apk)
        java.util.zip.ZipFile(apk).use { zip ->
            val entry = zip.getEntry(PROFILE_ENTRY) ?: return
            zip.getInputStream(entry).use { input -> profile.outputStream().use { input.copyTo(it) } }
        }
        check(isCompileProfile(profile)) { "not a compile profile" }
    }

    private fun isCompileProfile(file: File): Boolean =
        file.length() in 1..MAX_PROFILE_BYTES &&
            runCatching {
                java.util.zip.ZipFile(file).use { it.getEntry("primary.prof") != null }
            }.getOrDefault(false)

    private fun apkAssetUrl(release: JsonObject): String? = runCatching {
        release["assets"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { asset ->
                asset["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true &&
                    asset["state"]?.jsonPrimitive?.contentOrNull == "uploaded"
            }
            ?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    private fun download(url: String, target: File) {
        val request = Request.Builder().url(url).build()
        Http.client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "download answered ${response.code}" }
            val body = response.body ?: error("empty download")
            target.outputStream().use { out -> body.byteStream().use { it.copyTo(out, 256 * 1024) } }
        }
    }

    /** This package, a build at least as new as the running one, signed with the running app's key. */
    internal fun verify(context: Context, file: File): Boolean = runCatching {
        val pm = context.packageManager
        val archive = archiveInfo(pm, file) ?: return false
        if (archive.packageName != context.packageName) return false
        val installed = installedInfo(pm, context.packageName) ?: return false
        if (versionCode(archive) < versionCode(installed)) return false
        val theirs = signers(archive)
        val ours = signers(installed)
        theirs.isNotEmpty() && theirs == ours
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun archiveInfo(pm: PackageManager, file: File): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return pm.getPackageArchiveInfo(file.absolutePath, flags)
    }

    @Suppress("DEPRECATION")
    private fun installedInfo(pm: PackageManager, name: String): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return runCatching { pm.getPackageInfo(name, flags) }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        } ?: return emptySet()
        val sha = MessageDigest.getInstance("SHA-256")
        return raw.map { sig -> sha.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Records a step in the app's log and in a short status file in the
     * app's external files folder, which `adb shell` can read on a release
     * build where nothing reaches logcat.
     */
    private fun note(context: Context, line: String) {
        TrackLog.d(TAG, line)
        runCatching {
            val dir = context.getExternalFilesDir(null) ?: return
            val file = File(dir, "auto_update_status.txt")
            val stamp = java.time.Instant.now().toString()
            val kept = if (file.isFile) file.readLines().takeLast(40) else emptyList()
            file.writeText((kept + "$stamp $line").joinToString("\n", postfix = "\n"))
        }
    }
}

/** Where the installer reports back. */
class AutoUpdateStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AutoUpdater.ACTION_INSTALL_STATUS) AutoUpdater.onStatus(context, intent)
    }
}

/** The periodic check: looks for a release, and installs one if the app is idle. */
class AutoUpdateJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            if (params.jobId == AutoUpdater.IDLE_JOB_ID) {
                AutoUpdater.idleTick(applicationContext)
            } else {
                AutoUpdater.checkAndStage(applicationContext)
                AutoUpdater.idleTick(applicationContext)
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
