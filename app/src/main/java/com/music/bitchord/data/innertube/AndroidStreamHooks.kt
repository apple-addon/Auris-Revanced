package com.music.bitchord.data.innertube

import kotlinx.coroutines.flow.first
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.SourceKind
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.music.bitchord.BuildConfig
import com.music.bitchord.data.MonotonicClock
import com.music.bitchord.data.TrackLog
import android.webkit.CookieManager
import com.music.bitchord.data.innertube.potoken.PoTokenGenerator
import com.music.bitchord.data.innertube.potoken.PoTokenWebView
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.SourceResolver

/**
 * The phone's answers to what the shared stream resolution asks of its
 * platform: the clock, logcat, the exported log's header, the quality
 * ceiling, and InnerTubeX's config store and BotGuard minter.
 */
object AndroidStreamHooks {

    /** Before anything logs or resolves. */
    fun installEarly(context: android.content.Context) {
        MonotonicClock.nowMs = SystemClock::elapsedRealtime
        // A release build can echo too, for timing on a phone at release
        // speed: `adb shell settings put global auris_tracklog 1`, then
        // restart the app. Log.println, because R8 strips every direct Log call.
        val forced = runCatching {
            android.provider.Settings.Global.getString(
                context.contentResolver,
                "auris_tracklog",
            )
        }.getOrNull() == "1"
        val logPrintln = if (forced) {
            runCatching {
                Log::class.java.getMethod(
                    "println",
                    Int::class.javaPrimitiveType,
                    String::class.java,
                    String::class.java,
                )
            }.getOrNull()
        } else {
            null
        }
        TrackLog.echo = { level, tag, message, error ->
            if (BuildConfig.DEBUG) {
                when (level) {
                    'D' -> Log.d(tag, message, error)
                    'I' -> Log.i(tag, message, error)
                    'W' -> Log.w(tag, message, error)
                    else -> Log.e(tag, message, error)
                }
            } else if (forced) {
                val priority = when (level) {
                    'D' -> Log.DEBUG
                    'I' -> Log.INFO
                    'W' -> Log.WARN
                    else -> Log.ERROR
                }
                // Through reflection: R8 strips direct Log calls, println too.
                runCatching {
                    logPrintln?.invoke(
                        null,
                        priority,
                        tag,
                        if (error == null) message else "$message\n${Log.getStackTraceString(error)}",
                    )
                }
            }
        }
        TrackLog.sourcesLine = {
            "sources: substitution=${SourceResolver.canSubstituteForYouTube()} " +
                "request=${SourceResolver.requestForNow()}"
        }
        TrackLog.headerLines = {
            listOf(
                "build: ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE})",
                "device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
            )
        }
        StreamResolver.maxKbps = { AppSettings.effectiveAudioQuality.maxKbps }
        InnerTubeXResolver.debugLogging = BuildConfig.DEBUG
    }

    /** What `InnerTubeXResolver.init(context)` did when it lived in the app. */
    fun initInnerTubeX(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("innertubex_player_config", Context.MODE_PRIVATE)
        // BotGuard PoTokens minted in a hidden WebView; what WEB_REMIX needs for age-restricted tracks.
        val webViewSupported by lazy { runCatching { CookieManager.getInstance() }.isSuccess }
        val poTokens = PoTokenGenerator(
            createMinter = { PoTokenWebView.getNewPoTokenGenerator(app) },
            available = { webViewSupported },
        )
        InnerTubeXResolver.init(
            filesDir = app.filesDir,
            store = object : InnerTubeXResolver.ConfigStore {
                override fun getString(key: String): String? = prefs.getString(key, null)
                override fun getLong(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0L) else null
                override fun putString(key: String, value: String) = prefs.edit().putString(key, value).apply()
                override fun putLong(key: String, value: Long) = prefs.edit().putLong(key, value).apply()
            },
            poTokenProvider = poTokens.asTokenProvider(),
            wanted = { SourceRegistry.configs.first { list -> list.any { it.kind == SourceKind.YOUTUBE && it.enabled } } },
        )
    }
}
