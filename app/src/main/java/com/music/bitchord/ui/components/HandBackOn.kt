package com.music.bitchord.ui.components

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity

/**
 * Hands a Back on to the app's own window. A page that is a window of its own
 * (a full-screen Dialog) and slides away on Back keeps that window, and with it
 * every Back, until its slide is over: a second Back in quick succession was
 * swallowed there and did nothing (2026-12-22, user). Such a page finishes
 * closing at once on the second Back and passes it on with this, so it lands on
 * the page underneath as it does everywhere else in the app.
 */
internal fun handBackToApp(context: Context) {
    var c: Context? = context
    while (c != null && c !is ComponentActivity) c = (c as? ContextWrapper)?.baseContext
    (c as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed()
}
