package com.music.bitchord.data.apple

import android.content.Context
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.words.word
import java.io.IOException
import java.net.UnknownHostException

/** What the dashboard and plans pages say when a button needs the internet. */
internal object AddonOffline {
    /** Why a button cannot work right now, or null when it can. */
    fun reason(context: Context): String? = when {
        AppSettings.offlineMode.value -> context.word(R.string.addon_offline_mode)
        // No network at all is known at once; one without internet after the detector's wait.
        AppSettings.meteredConnection.value == null || AppSettings.effectiveOffline.value ->
            context.word(R.string.addon_offline)
        else -> null
    }

    /** [otherwise] is the text for an error that says nothing itself. */
    fun explain(context: Context, error: Throwable, otherwise: Int): String = when (error) {
        is UnknownHostException -> reason(context) ?: context.word(R.string.addon_offline)
        is IOException -> reason(context) ?: context.word(R.string.addon_unreachable)
        is AddonDashboardException -> error.text?.let { context.word(it) } ?: error.message ?: context.word(otherwise)
        // Anything else is a program's own sentence, never one for a listener.
        else -> context.word(otherwise)
    }
}
