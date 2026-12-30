package com.music.bitchord.ui.components

import com.music.bitchord.ui.observeScrollActivity
import androidx.compose.ui.Modifier
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView

/** Back, for a [PageOverApp] that may have to let one go to the page beneath it. */
internal class PageBack {
    /** False from the moment the page is done with Back; takes effect at once, not at the next frame. */
    internal val callback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() = onBack()
    }
    internal var onBack: () -> Unit = {}

    /** The page is closing: a finger that comes down now is for the page beneath it. */
    var leaving = false

    fun letGo() {
        callback.isEnabled = false
    }
}

/** Holds the page, and lets new touches through to what lies beneath once it is on its way out. */
internal class PageHolder(context: Context, private val leaving: () -> Boolean) : android.widget.FrameLayout(context) {
    private var passing = false

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        // Decided as the finger comes down: a touch that began on the page stays with it.
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) passing = leaving()
        return if (passing) false else super.dispatchTouchEvent(ev)
    }
}

/**
 * Lays [content] over everything in the activity's window: the page, the mini
 * player and the tabs.
 *
 * A full-screen Dialog does the same with a window of its own, and that window
 * is what made the equalizer stick on opening (S22, 2026-12-23): its decor's
 * resources read from storage and two trips to the system, 60 to 90 ms in the
 * frame of the tap. This is one more view in the window that is already there.
 */
@Composable
internal fun PageOverApp(back: PageBack, onBack: () -> Unit, content: @Composable () -> Unit) {
    val view = LocalView.current
    val parent = rememberCompositionContext()
    val latest by rememberUpdatedState(content)
    val latestBack by rememberUpdatedState(onBack)
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val root = remember(view) { view.context.activity()?.findViewById<ViewGroup>(android.R.id.content) }
    DisposableEffect(root) {
        if (root == null) return@DisposableEffect onDispose {}
        back.onBack = { latestBack() }
        back.leaving = false
        // Before the page's own handlers, which are asked first for being later.
        dispatcher?.addCallback(back.callback)
        // What lies beneath is out of reach for a screen reader too, as it is under a window.
        val beneath = (0 until root.childCount).map { root.getChildAt(it) }
            .map { it to it.importantForAccessibility }
        val page = ComposeView(view.context).apply {
            // An id of its own, or its saved state would be filed under the app's.
            id = View.generateViewId()
            // A touch nothing here wants must not fall through to the page beneath.
            isClickable = true
            setParentCompositionContext(parent)
            setContent {
                com.music.bitchord.ui.performance.EasyScrolling()
                val scrolls = androidx.compose.runtime.rememberCoroutineScope()
                androidx.compose.foundation.layout.Box(
                    Modifier.observeScrollActivity(scrolls),
                    propagateMinConstraints = true,
                ) { latest() }
            }
        }
        val holder = PageHolder(view.context) { back.leaving }.apply { addView(page) }
        root.addView(holder, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        beneath.forEach { (it, _) -> it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        onDispose {
            back.callback.remove()
            beneath.forEach { (it, was) -> it.importantForAccessibility = was }
            root.removeView(holder)
        }
    }
}

private fun Context.activity(): Activity? {
    var c: Context? = this
    while (c != null && c !is Activity) c = (c as? ContextWrapper)?.baseContext
    return c as? Activity
}
