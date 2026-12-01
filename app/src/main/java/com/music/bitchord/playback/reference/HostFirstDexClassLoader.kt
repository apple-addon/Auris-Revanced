package com.music.bitchord.playback.reference

import dalvik.system.DexClassLoader

/**
 * Host-owned runtime libraries must match the host DEX, not the app's newer
 * copies. Names outside these complete, self-contained library namespaces stay
 * parent-first so application, bridge, Android, AndroidX, and Kotlin coroutine
 * types keep their process-wide identity.
 */
internal object HostFirstClassLoading {
    val HOST_FIRST_PREFIXES = listOf(
        "kotlin.",
        "okio.",
        "okhttp3.",
        // The vendor host carries its own patched support-media session shape;
        // the app's AndroidX copy has a different Token constructor.
        "android.support.v4.media.session.",
    )

    fun isHostFirst(name: String): Boolean =
        HOST_FIRST_PREFIXES.any { prefix -> name.startsWith(prefix) }

    fun load(
        name: String,
        resolve: Boolean,
        findLoaded: (String) -> Class<*>?,
        findHostOrNull: (String) -> Class<*>?,
        loadParent: (String, Boolean) -> Class<*>,
        resolveClass: (Class<*>) -> Unit,
    ): Class<*> {
        if (!isHostFirst(name)) return loadParent(name, resolve)
        findLoaded(name)?.let { loaded ->
            if (resolve) resolveClass(loaded)
            return loaded
        }
        findHostOrNull(name)?.let { hostClass ->
            if (resolve) resolveClass(hostClass)
            return hostClass
        }
        return loadParent(name, resolve)
    }
}

internal class HostFirstDexClassLoader(
    dexPath: String,
    optimizedDirectory: String,
    librarySearchPath: String?,
    parent: ClassLoader,
) : DexClassLoader(dexPath, optimizedDirectory, librarySearchPath, parent) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        if (!HostFirstClassLoading.isHostFirst(name)) return super.loadClass(name, resolve)
        synchronized(this) {
            return HostFirstClassLoading.load(
                name = name,
                resolve = resolve,
                findLoaded = ::findLoadedClass,
                findHostOrNull = { className ->
                    try {
                        findClass(className)
                    } catch (_: ClassNotFoundException) {
                        null
                    }
                },
                loadParent = ::loadFromParent,
                resolveClass = ::resolveLoadedClass,
            )
        }
    }

    private fun loadFromParent(name: String, resolve: Boolean): Class<*> =
        super.loadClass(name, resolve)

    private fun resolveLoadedClass(type: Class<*>) = resolveClass(type)
}
