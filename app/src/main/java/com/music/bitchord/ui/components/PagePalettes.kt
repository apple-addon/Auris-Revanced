package com.music.bitchord.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.music.bitchord.ui.theme.ArtworkPalette

/**
 * The colours each open release page is painted in, by browse id, so a sheet
 * raised from that page's own ⋯ wears the page's colour rather than one read
 * afresh off a cover (a mosaic's first cover is not the page's colour).
 */
object PagePalettes {
    val byBrowseId = mutableStateMapOf<String, ArtworkPalette>()

    /** The fill an open page is showing this frame, mid-fade included. */
    val liveFill = mutableStateMapOf<String, androidx.compose.ui.graphics.Color>()

    /**
     * The fill each page seen settled on, [Color.Unspecified] for the app's own:
     * the floating bars take a shade of it. Kept after the page is gone, and by
     * the same key as [PageColourMemory]: dropped with the page, Back drew the
     * bars in the app's colours for the frame before the page said its own.
     */
    val barFill = mutableStateMapOf<String, Color>()

    /** The fill of the page on screen, for the menus over it; null over one in the app's own colours. */
    var underMenus by androidx.compose.runtime.mutableStateOf<Color?>(null)

    fun colourKey(browseId: String, darkTheme: Boolean) = if (darkTheme) browseId else "light:$browseId"

    /** The fill under the bars for [browseId]: what it said, else what it wore last time, else null for the app's own. */
    fun barFillFor(context: Context, browseId: String, darkTheme: Boolean, appBackground: Color): Color? {
        val key = colourKey(browseId, darkTheme)
        val fill = barFill[key] ?: PageColourMemory.get(context, key)?.second ?: return null
        return fill.takeIf { it != Color.Unspecified && it != appBackground }
    }

    /** The colour the page under [pageKey] shows now, when it has one of its own. */
    fun ownFill(pageKey: String): Color = liveFill.entries.firstOrNull { pageKey.endsWith(it.key) }?.value ?: Color.Unspecified

    /** Open pages whose fill is dark while the app is in light mode. */
    val darkUnderBar = mutableStateMapOf<String, Boolean>()
}

/**
 * The fill colours a page settled on last time it was opened, kept on the
 * device, so opening it again starts in its own colour on the first frame
 * instead of on black and fading in once the artwork has been read.
 */
object PageColourMemory {
    private const val PREFS = "page_colours"
    private const val MAX = 400
    private val memory = HashMap<String, Pair<Color, Color>>()
    private var loaded = false

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.all.forEach { (key, value) ->
            val parts = (value as? String)?.split(',') ?: return@forEach
            val bg = parts.getOrNull(0)?.toLongOrNull() ?: return@forEach
            val wash = parts.getOrNull(1)?.toLongOrNull() ?: return@forEach
            memory[key] = Color(bg.toInt()) to Color(wash.toInt())
        }
    }

    /** Background and wash the page last settled on, or null. */
    fun get(context: Context, browseId: String): Pair<Color, Color>? {
        load(context)
        return memory[browseId]
    }

    fun put(context: Context, browseId: String, background: Color, wash: Color) {
        load(context)
        val value = background to wash
        if (memory[browseId] == value) return
        memory[browseId] = value
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        if (memory.size > MAX) {
            // Forget an arbitrary half rather than track ages: a forgotten page
            // only costs one fade the next time it is opened.
            memory.keys.take(MAX / 2).filter { it != browseId }.forEach {
                memory.remove(it)
                editor.remove(it)
            }
        }
        editor.putString(browseId, "${background.toArgb().toLong()},${wash.toArgb().toLong()}").apply()
    }
}
