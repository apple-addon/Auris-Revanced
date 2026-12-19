package com.music.bitchord.data.apple

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Apple account's name and picture, for the profile button at the top right
 * of every page. Kept on the phone: Apple takes seconds to answer, and the
 * button is on the first frame the app draws.
 */
object AppleFace {
    data class Face(
        val name: String,
        val photoUrl: String?,
        /** Apple Music's user name, without the @. */
        val handle: String = "",
    )

    private val state = MutableStateFlow<Face?>(null)
    val face: StateFlow<Face?> = state.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = prefs(context)
        val name = prefs.getString(NAME, null) ?: return
        state.value = Face(name, prefs.getString(PHOTO, null), prefs.getString(HANDLE, null).orEmpty())
    }

    private var askedFor: String? = null

    /**
     * Asks Apple, once per run of the app and addon; a failed answer leaves the
     * kept one. With the addon taken out there is no face.
     */
    suspend fun refresh(context: Context) {
        val handle = AppleSources.handle()
        if (handle == null && AppleManifestLocator.access.value != AppleManifestLocator.Access.NONE) return
        val asking = handle?.configId ?: "none"
        if (asking == askedFor) return
        val fresh = if (handle == null) {
            null
        } else {
            val profile = AppleSources.socialProfile(handle).getOrNull()?.profile ?: return
            Face(
                name = profile.name.ifBlank { profile.handle.removePrefix("@") },
                photoUrl = profile.artworkURL?.takeIf { it.isNotBlank() }
                    ?.replace("{w}", "160")?.replace("{h}", "160")?.replace("{c}", "bb")?.replace("{f}", "jpg"),
                handle = profile.handle.removePrefix("@"),
            ).takeIf { it.name.isNotBlank() || it.photoUrl != null }
        }
        askedFor = asking
        loaded = true
        state.value = fresh
        prefs(context).edit().apply {
            if (fresh == null) clear() else putString(NAME, fresh.name).putString(PHOTO, fresh.photoUrl).putString(HANDLE, fresh.handle)
        }.apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("apple_face", Context.MODE_PRIVATE)

    private const val NAME = "name"
    private const val PHOTO = "photo"
    private const val HANDLE = "handle"
}
