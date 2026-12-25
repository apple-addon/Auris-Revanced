package com.music.bitchord.data.stats

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale
import okio.ByteString.Companion.encodeUtf8

/**
 * Songs the listener took out of the listening history. One stays out until it is
 * played again; the minutes in Replay are not touched, for they were heard.
 *
 * Known by name, as the history itself puts them together: the same song has another
 * id on every phone. Only a fingerprint of the name is kept, and it goes along with
 * the account (see `SavedHidden`).
 */
object HiddenHistory {
    internal const val STORE = "history_hidden"

    /** The history goes back three months; what was hidden before that is not in it any more. */
    private const val KEPT_MS = 120 * 24 * 60 * 60 * 1_000L

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
    }

    /** By fingerprint: up to when what was heard is hidden. */
    fun all(): Map<String, Long> = prefs?.all.orEmpty().mapNotNull { (key, value) -> (value as? Long)?.let { key to it } }.toMap()

    fun hide(title: String, artist: String, now: Long = System.currentTimeMillis()) = put(fingerprint(title, artist), now, now)

    /** Null brings it back. */
    fun put(fingerprint: String, until: Long?, now: Long = System.currentTimeMillis()) {
        val edit = prefs?.edit() ?: return
        if (until == null) edit.remove(fingerprint) else edit.putLong(fingerprint, until)
        all().forEach { (key, at) -> if (key != fingerprint && now - at > KEPT_MS) edit.remove(key) }
        edit.commit()
    }

    fun fingerprint(title: String, artist: String): String =
        "${title.lowercase(Locale.ROOT)}\n${artist.lowercase(Locale.ROOT)}".encodeUtf8().sha256().hex().take(24)

    internal fun hides(hidden: Map<String, Long>, track: TrackEntry): Boolean =
        hidden.isNotEmpty() && track.last <= (hidden[fingerprint(track.title, track.artist)] ?: 0L)
}
