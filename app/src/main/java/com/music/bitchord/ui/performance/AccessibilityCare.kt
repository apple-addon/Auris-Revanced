package com.music.bitchord.ui.performance

import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Build
import android.util.Log
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import com.music.bitchord.ui.ScrollActivity
import java.lang.reflect.Field
import java.lang.reflect.Method

/** When the accessibility services of the phone are told what changed on the page. */
internal enum class Telling { ALWAYS, AT_REST, NEVER }

/** What one service asks for: [AccessibilityServiceInfo.feedbackType] and [AccessibilityServiceInfo.eventTypes]. */
internal data class ServiceWish(val feedback: Int, val events: Int)

/**
 * With any accessibility service on, Compose walks through every element of the app again for each picture of a scroll. A
 * floating island, a button app or a password manager is enough: a fifth of all drawing work on a Snapdragon 680 and half of
 * its late pictures (measured 2026-12-30).
 *
 * A screen reader gets everything at once, as ever. The others get it when the list has come to rest, and one that asks only
 * which window is open gets nothing it never asked for. Reading the page is possible for all of them at any time.
 */
internal fun tellingFor(touchExploration: Boolean, services: List<ServiceWish>): Telling = when {
    services.isEmpty() || touchExploration || services.any { it.feedback and READS_ALOUD != 0 } -> Telling.ALWAYS
    services.all { it.events and ABOUT_WINDOWS.inv() == 0 } -> Telling.NEVER
    else -> Telling.AT_REST
}

private const val READS_ALOUD = AccessibilityServiceInfo.FEEDBACK_SPOKEN or AccessibilityServiceInfo.FEEDBACK_BRAILLE
private const val ABOUT_WINDOWS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
    AccessibilityEvent.TYPE_WINDOWS_CHANGED or
    AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED

/** Holds back what Compose tells the services about [view], by [tellingFor]. */
internal class AccessibilityCare private constructor(
    private val view: View,
    private val delegate: Any,
    private val services: Field,
    private val scrolls: Field,
    private val look: Method,
) {
    private val manager = view.context.getSystemService(AccessibilityManager::class.java)
    private var telling = Telling.ALWAYS
    private var silent = false

    var moving = false
        set(value) {
            field = value
            apply()
        }

    // Compose hears of the change by a listener of its own and forgets what was set here, hence after it.
    private val stateChanged = AccessibilityManager.AccessibilityStateChangeListener { view.post(::read) }
    private val touchChanged = AccessibilityManager.TouchExplorationStateChangeListener { view.post(::read) }
    private val servicesChanged: Any? =
        if (Build.VERSION.SDK_INT >= 33) AccessibilityManager.AccessibilityServicesStateChangeListener { view.post(::read) } else null
    private val shown = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { view.post(::read) }
        override fun onViewDetachedFromWindow(v: View) = Unit
    }

    fun start() {
        manager.addAccessibilityStateChangeListener(stateChanged)
        manager.addTouchExplorationStateChangeListener(touchChanged)
        if (Build.VERSION.SDK_INT >= 33) {
            manager.addAccessibilityServicesStateChangeListener(
                servicesChanged as AccessibilityManager.AccessibilityServicesStateChangeListener,
            )
        }
        view.addOnAttachStateChangeListener(shown)
        read()
    }

    fun stop() {
        manager.removeAccessibilityStateChangeListener(stateChanged)
        manager.removeTouchExplorationStateChangeListener(touchChanged)
        if (Build.VERSION.SDK_INT >= 33) {
            manager.removeAccessibilityServicesStateChangeListener(
                servicesChanged as AccessibilityManager.AccessibilityServicesStateChangeListener,
            )
        }
        view.removeOnAttachStateChangeListener(shown)
        telling = Telling.ALWAYS
        apply()
    }

    private fun read() {
        val on = if (manager.isEnabled) {
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).orEmpty()
        } else {
            emptyList()
        }
        telling = tellingFor(manager.isTouchExplorationEnabled, on.map { ServiceWish(it.feedbackType, it.eventTypes) })
        apply()
    }

    private fun apply() {
        val quiet = telling == Telling.NEVER || telling == Telling.AT_REST && moving
        runCatching {
            if (quiet) {
                services.set(delegate, emptyList<AccessibilityServiceInfo>())
                (scrolls.get(delegate) as MutableList<*>).clear()
                silent = true
            } else if (silent) {
                silent = false
                services.set(delegate, null)
                look.invoke(view)
                if (manager.isEnabled) {
                    view.parent?.notifySubtreeAccessibilityStateChanged(view, view, AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE)
                }
            }
        }
    }

    companion object {
        /** Null where Compose no longer keeps these where 1.10 does: then it goes on telling everything, as it always did. */
        fun of(view: View): AccessibilityCare? = runCatching {
            val delegate = view.javaClass.getDeclaredField("composeAccessibilityDelegate").apply { isAccessible = true }.get(view)!!
            fun held(name: String) = delegate.javaClass.getDeclaredField(name).apply { isAccessible = true }
            AccessibilityCare(
                view = view,
                delegate = delegate,
                services = held("_enabledServices"),
                scrolls = held("scrollObservationScopes").also { check(it.get(delegate) is MutableList<*>) },
                look = view.javaClass.getMethod("onSemanticsChange"),
            )
        }.onFailure { Log.w("AccessibilityCare", "not available: $it") }.getOrNull()
    }
}

/** Both for the view this is composed in; the first thing in it, before any list. */
@Composable
internal fun EasyScrolling() {
    val view = LocalView.current
    remember(view) { RowsAhead.install(view) }
    val care = remember(view) { AccessibilityCare.of(view) } ?: return
    DisposableEffect(care) {
        care.start()
        onDispose(care::stop)
    }
    LaunchedEffect(care) { snapshotFlow { ScrollActivity.active }.collect { care.moving = it } }
}
