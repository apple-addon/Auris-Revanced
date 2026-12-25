package com.music.bitchord.ui.onboarding

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the first-run flow leaves behind, and the one way to see it again.
 *
 * Plain SharedPreferences rather than a setting in [com.music.bitchord.data.settings.AppSettings],
 * for the reason [com.music.bitchord.ui.components.SupportDonations] is shaped
 * the same way: this is a fact about a *screen* — has this install been
 * introduced to the app yet — rather than a preference, and it has to be
 * answerable from `onCreate` before anything else has been read.
 */
object OnboardingState {

    private const val FILE = "bitchord_onboarding"
    private const val KEY_COMPLETED = "onboarding_completed"

    /** True once the flow has been finished once — or deliberately skipped. */
    fun isCompleted(context: Context): Boolean =
        runCatching {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_COMPLETED, false)
        }
        // Fail closed, like SupportDonations: a preference store that cannot be
        // read is not a reason to make somebody sit through setup again.
            .getOrDefault(true)

    private const val KEY_LAST_VERSION_CODE = "last_version_code"

    fun markCompleted(context: Context) {
        runCatching {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_COMPLETED, true).apply()
        }
    }

    /**
     * Forgets the flow has been seen.
     *
     * Only ever called from the developer row; the next composition of the host
     * activity picks it up, because the flag is asked for on every look.
     */
    fun reset(context: Context) {
        runCatching {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_COMPLETED, false).apply()
        }
    }

    /**
     * Raised by the developer row and answered by the host activity.
     *
     * The shape [com.music.bitchord.playback.PlayerDeepLink] uses, and for the
     * same reason: settings are a Compose tree with no way to reach the activity
     * that owns it, and the activity is the only thing that can show a
     * full-screen flow.
     */
    private val _replay = MutableStateFlow(false)

    val replay: StateFlow<Boolean> = _replay.asStateFlow()

    fun requestReplay() {
        _replay.value = true
    }

    fun replayHandled() {
        _replay.value = false
    }
}
