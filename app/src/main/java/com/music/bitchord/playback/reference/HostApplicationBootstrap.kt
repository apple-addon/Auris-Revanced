package com.music.bitchord.playback.reference

import android.content.Context
import android.content.ContextWrapper

/**
 * Prepares the one PAWS host Application before any native load. The vendor
 * core reads its application context from Sync.B/Sync.В during JNI_OnLoad, so
 * those fields and the attached base context must exist first.
 */
internal class HostApplicationBootstrap(
    private val instantiate: () -> Any,
    private val installSyncContext: (Any) -> Unit,
    private val clearSyncActiveContext: (Any) -> Unit,
    private val isBaseContextAttached: (Any) -> Boolean,
    private val attachBaseContext: (Any) -> Unit,
) {
    @Volatile
    private var application: Any? = null
    private var contextAttached = false

    @Synchronized
    fun prepare(): Any {
        val app = application ?: instantiate().also { application = it }
        // Reassert after every retry; host startup must never observe a stale
        // or cleared Sync.B/Sync.В even when a previous attach failed later.
        installSyncContext(app)
        if (!contextAttached) {
            if (!isBaseContextAttached(app)) {
                attachBaseContext(app)
            }
            contextAttached = true
        }
        return app
    }

    val instance: Any?
        get() = application

    /** Clears only Sync.В, the vendor's active native-context slot. */
    fun clearActiveContext() {
        application?.let(clearSyncActiveContext)
    }

    companion object {
        const val APPLICATION_CLASS = "com.auris.audioplayer.Application"
        val SYNC_CLASSES = listOf(
            "com.auris.audioplayer.Sync",
            "com.maxmpz.audioplayer.Sync",
        )
        val SYNC_CONTEXT_FIELDS = listOf("B", "В")

        fun forPaws(context: Context, loader: ClassLoader): HostApplicationBootstrap {
            val baseContext = context.applicationContext
            return HostApplicationBootstrap(
                instantiate = {
                    loader.loadClass(APPLICATION_CLASS).getConstructor().newInstance()
                },
                installSyncContext = { application ->
                    SYNC_CLASSES.forEach { className ->
                        // Reflective static-field writes do not initialize the class
                        // on ART. Initialize first; otherwise the first bytecode read
                        // of Sync.В zeroes the field during class initialization.
                        val sync = Class.forName(className, true, loader)
                        SYNC_CONTEXT_FIELDS.forEach { fieldName ->
                            sync.getField(fieldName).set(null, application)
                        }
                    }
                },
                clearSyncActiveContext = {
                    SYNC_CLASSES.forEach { className ->
                        Class.forName(className, true, loader)
                            .getField("В")
                            .set(null, null)
                    }
                },
                isBaseContextAttached = { application ->
                    (application as? ContextWrapper)?.baseContext is HostApplicationBaseContext
                },
                attachBaseContext = { application ->
                    ContextWrapper::class.java
                        .getDeclaredMethod("attachBaseContext", Context::class.java)
                        .apply { isAccessible = true }
                        .invoke(
                            application,
                            HostApplicationBaseContext(baseContext, application as Context),
                        )
                },
            )
        }
    }
}

/**
 * Keeps the manually attached vendor Application as the application context.
 * Unknown service names fall through to the real BitChord base; the thread
 * local guard breaks the ContextWrapper loop when the vendor Application
 * itself falls back to its base context.
 */
private class HostApplicationBaseContext(
    base: Context,
    private val host: Context,
) : ContextWrapper(base) {
    private val insideHost = ThreadLocal<Boolean>()
    // The classes-only host APK carries no vendor resources. Vendor code calls
    // Context.getString() with vendor IDs (e.g. the folders.db upgrade path), so
    // missing vendor IDs must resolve to empty values instead of throwing
    // Resources.NotFoundException and killing the main looper.
    private val safeResources by lazy {
        com.music.bitchord.playback.reference.paws.SafeResources(super.getResources())
    }

    override fun getApplicationContext(): Context = this

    override fun getResources(): android.content.res.Resources = safeResources

    // Vendor plugin services live in the host DEX, not the BitChord base APK.
    override fun getClassLoader(): ClassLoader = checkNotNull(host.javaClass.classLoader)

    override fun getSystemService(name: String): Any? {
        if (insideHost.get() == true) return super.getSystemService(name)
        insideHost.set(true)
        return try {
            host.getSystemService(name) ?: super.getSystemService(name)
        } finally {
            insideHost.set(false)
        }
    }
}
