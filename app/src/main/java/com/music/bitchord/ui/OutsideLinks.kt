package com.music.bitchord.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.music.bitchord.R
import com.music.bitchord.words.word

/**
 * Opens a web address that came with a catalogue, an addon or the server. Nothing but a
 * web address is opened, and a phone without a browser is told so instead of closing the app.
 */
internal fun Context.openOutside(url: String?) {
    val address = webAddress(url)
    val opened = address != null && runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) }.isSuccess
    if (!opened) Toast.makeText(this, this.word(R.string.addon_link_failed), Toast.LENGTH_SHORT).show()
}

/** [url] when it leads to the web, else null. */
internal fun webAddress(url: String?): String? =
    url?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
