package com.music.bitchord.data.apple

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** What the listener's plan includes. Everything, unless the server says otherwise. */
internal data class PlanAccess(
    val plan: String = "",
    val dolby: Boolean = true,
    val radio: Boolean = true,
    val video: Boolean = true,
    /** `own`, `full`, `prelude` (the free days) or, without a plan, blank. */
    val tier: String = "",
    /** The free days are still open to this listener. */
    val trialAvailable: Boolean = false,
    /** The plan somebody wants to hear about when it opens, like `own:1`. */
    val wish: String = "",
    /** Another plan that is paid and starts when this one is over, and when (seconds). */
    val nextName: String = "",
    val nextStart: Long = 0L,
    /** Before this moment (seconds) the running plan is not renewed or changed for a smaller one, and the server's word for it. */
    val renewAt: Long = 0L,
    val renewNote: String = "",
    /** The plan pays for itself; null when it does not. */
    val autopay: RunningAutopay? = null,
)

/** An autopay that runs: which plan, what is taken and when next (seconds). */
data class RunningAutopay(val tier: String, val months: Int, val total: String, val next: Long, /** The last payment could not be taken. */ val failed: Boolean = false) {
    companion object {
        /** [me] is the whole account answer. */
        internal fun read(me: JSONObject): RunningAutopay? = me.optJSONObject("autopay")?.takeIf { it.optBoolean("on") }?.let {
            RunningAutopay(it.optString("tier"), it.optInt("months", 1), it.optString("total").ifBlank { it.optString("price") }, it.optLong("next"), it.optBoolean("failed"))
        }
    }
}

/**
 * The plan's limits for the whole app, from the account dashboard's answer.
 * The server enforces them by itself; this only keeps the app from offering
 * what would be refused.
 */
internal object PlanGate {
    private val _access = MutableStateFlow(PlanAccess())
    val access: StateFlow<PlanAccess> = _access.asStateFlow()

    val dolby: Boolean get() = _access.value.dolby
    val radio: Boolean get() = _access.value.radio
    val video: Boolean get() = _access.value.video

    /** [me] is `/account/api/me`, fresh or kept; null when nobody is signed in or nothing is known. */
    fun show(me: JSONObject?) {
        _access.value = me?.let(::read) ?: PlanAccess()
    }

    fun wished(plan: String) {
        _access.value = _access.value.copy(wish = plan)
    }

    fun read(me: JSONObject): PlanAccess {
        val wish = me.optString("wish")
        val autopay = RunningAutopay.read(me)
        val plan = me.optJSONObject("addon_plan") ?: return PlanAccess(wish = wish, autopay = autopay)
        // Without a running plan there are no limits to tell, only whether the free days are open.
        val may = plan.optJSONObject("access")
            ?: return PlanAccess(trialAvailable = plan.optBoolean("trial_available"), wish = wish, autopay = autopay)
        return PlanAccess(
            plan = plan.optString("name"),
            tier = plan.optString("tier"),
            trialAvailable = plan.optBoolean("trial_available"),
            dolby = may.optBoolean("dolby", true),
            radio = may.optBoolean("radio", true),
            video = may.optBoolean("video", true),
            wish = wish,
            nextName = plan.optString("next_name"),
            nextStart = plan.optLong("next_start"),
            renewAt = plan.optLong("renew_at"),
            renewNote = plan.optJSONObject("renew")?.optString("note").orEmpty(),
            autopay = autopay,
        )
    }

    private val VIDEO_KINDS = setOf(
        "music-video", "video-extra", "uploaded-video", "music-movie", "movie", "tv-show", "tv-season", "tv-episode",
    )

    /** Whether a catalogue row of this [type] is left out: a video, on a plan without videos. */
    fun hides(type: String): Boolean = !video && type.lowercase().removeSuffix("s") in VIDEO_KINDS
}
