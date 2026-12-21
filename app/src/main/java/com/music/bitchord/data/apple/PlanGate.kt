package com.music.bitchord.data.apple

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** A bigger plan for the days already paid; [rupees] is only the difference. */
internal data class PlanUpgrade(
    val tier: String,
    val name: String,
    val rupees: Int,
    val days: Int,
    val onSale: Boolean,
    val radio: Boolean = true,
    val video: Boolean = true,
    val pitch: String = "",
)

/** What the listener's plan includes. Everything, unless the server says otherwise. */
internal data class PlanAccess(
    val plan: String = "",
    val dolby: Boolean = true,
    val radio: Boolean = true,
    val video: Boolean = true,
    val upgrades: List<PlanUpgrade> = emptyList(),
    /** The upgrade section's words, from the server; blank without a running plan. */
    val title: String = "",
    val text: String = "",
)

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

    fun read(me: JSONObject): PlanAccess {
        val plan = me.optJSONObject("addon_plan") ?: return PlanAccess()
        val may = plan.optJSONObject("access") ?: return PlanAccess()
        val offers = plan.optJSONArray("upgrades")
        return PlanAccess(
            plan = plan.optString("name"),
            title = plan.optString("upgrade_title"),
            text = plan.optString("upgrade_text"),
            dolby = may.optBoolean("dolby", true),
            radio = may.optBoolean("radio", true),
            video = may.optBoolean("video", true),
            upgrades = List(offers?.length() ?: 0) { index ->
                val offer = offers!!.getJSONObject(index)
                val adds = offer.optJSONObject("access")
                PlanUpgrade(
                    tier = offer.getString("tier"),
                    name = offer.getString("name"),
                    rupees = offer.getInt("rupees"),
                    pitch = offer.optString("pitch"),
                    days = offer.getInt("days"),
                    onSale = offer.optBoolean("on_sale"),
                    radio = adds?.optBoolean("radio", true) ?: true,
                    video = adds?.optBoolean("video", true) ?: true,
                )
            },
        )
    }

    private val VIDEO_KINDS = setOf(
        "music-video", "video-extra", "uploaded-video", "music-movie", "movie", "tv-show", "tv-season", "tv-episode",
    )

    /** Whether a catalogue row of this [type] is left out: a video, on a plan without videos. */
    fun hides(type: String): Boolean = !video && type.lowercase().removeSuffix("s") in VIDEO_KINDS
}
