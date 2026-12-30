package com.music.bitchord.data.apple

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * The pictures of the Apple TV titles seen so far, for the page one opens: it begins with the tall picture and the drawn name
 * the row already had, instead of changing its shape when its own answer comes.
 */
object TvArt {
    private val known = ConcurrentHashMap<String, AppleTvPlusItem>()

    /** Whether this addon sends posters at all; an older one does not, and its pages keep the wide picture. */
    @Volatile
    private var posters: Boolean? = null

    fun of(id: String): AppleTvPlusItem? = known[id]

    fun learn(context: Context, titles: List<AppleTvPlusItem>) {
        for (title in titles) {
            if (title.posterURL == null && title.heroURL == null) continue
            val before = known[title.id]
            known[title.id] = if (before == null) title else title.copy(
                posterURL = title.posterURL ?: before.posterURL,
                heroURL = title.heroURL ?: before.heroURL,
                heroWideURL = title.heroWideURL ?: before.heroWideURL,
                previewTallURL = title.previewTallURL ?: before.previewTallURL,
                previewWideURL = title.previewWideURL ?: before.previewWideURL,
                logoURL = title.logoURL ?: before.logoURL,
                logoWidth = if (title.logoURL != null) title.logoWidth else before.logoWidth,
                logoHeight = if (title.logoURL != null) title.logoHeight else before.logoHeight,
            )
            if (posters != true) {
                posters = true
                prefs(context).edit().putBoolean("posters", true).apply()
            }
        }
    }

    fun learn(context: Context, page: AppleTvPlusPage) {
        page.stage?.let { learn(context, it.items) }
        page.shelves.forEach { learn(context, it.items) }
    }

    fun hasPosters(context: Context): Boolean =
        posters ?: prefs(context).getBoolean("posters", false).also { posters = it }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("tv_art", Context.MODE_PRIVATE)
}
