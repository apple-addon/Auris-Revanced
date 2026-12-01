package com.music.bitchord.playback.reference

import android.content.Context
import android.util.Log
import dalvik.system.DexClassLoader
import java.io.File
import java.io.IOException

/** One strongly retained host class loader per engine for the entire process. */
internal class LoadedHost(
    val engineId: String,
    val apk: File,
    val classLoader: DexClassLoader,
    val bootstrapClass: Class<*>,
    val loaderIdentityHash: Int,
    val applicationBootstrap: HostApplicationBootstrap?,
) {
    var nativeLibrariesLoaded: Boolean = false
    val application: Any? get() = applicationBootstrap?.instance
}

internal object EngineClassLoaderHolder {
    private val lock = Any()
    private val hosts = mutableMapOf<String, LoadedHost>()

    @Synchronized
    fun load(context: Context, spec: ReferenceHostSpec, apk: File): LoadedHost = synchronized(lock) {
        requireReadOnlyApk(apk)
        val canonicalApk = apk.canonicalFile
        val host = hosts[spec.id]?.also { existing ->
            if (existing.apk.canonicalFile != canonicalApk) {
                throw IOException(
                    "${spec.id} host is already retained at ${existing.apk.absolutePath}, " +
                        "not ${apk.absolutePath}",
                )
            }
        } ?: createClassLoader(context, spec, canonicalApk).also { created ->
            // Insert before native loading: even a partial load must never encourage
            // loading the same native inode into a second host class loader.
            hosts[spec.id] = created
        }

        if (!host.nativeLibrariesLoaded) {
            val nativeDirectory = File(context.applicationInfo.nativeLibraryDir)
            val orderedPaths = spec.nativeLibraryOrder.map { libraryName ->
                File(nativeDirectory, libraryName).absoluteFile.also { library ->
                    if (!library.isFile) {
                        throw IOException("Missing ${spec.id} native library: ${library.absolutePath}")
                    }
                }.absolutePath
            }.toTypedArray()
            // PAWS JNI_OnLoad consumes the host Application context immediately.
            // Install the single Application and both Sync context fields first.
            host.applicationBootstrap?.prepare()
            val loadOrdered = host.bootstrapClass
                .getDeclaredMethod("loadOrdered", Array<String>::class.java)
            // The single reflection argument is itself String[]; do not spread it.
            loadOrdered.invoke(null, orderedPaths as Any)
            host.nativeLibrariesLoaded = true
            Log.i(
                "EngineClassLoaderHolder",
                "Loaded host '${host.engineId}' via NativeLoader (loaderId=${host.loaderIdentityHash})",
            )
        }
        host
    }

    private fun createClassLoader(
        context: Context,
        spec: ReferenceHostSpec,
        apk: File,
    ): LoadedHost {
        val optimizedDirectory = File(context.codeCacheDir, "reference-engines/${spec.id}-dex")
        if (!optimizedDirectory.isDirectory && !optimizedDirectory.mkdirs()) {
            throw IOException("Unable to create ${optimizedDirectory.absolutePath}")
        }
        val classLoader = HostFirstDexClassLoader(
            apk.absolutePath,
            optimizedDirectory.absolutePath,
            context.applicationInfo.nativeLibraryDir,
            checkNotNull(EngineClassLoaderHolder::class.java.classLoader),
        )
        val bootstrapClass = classLoader.loadClass(spec.nativeLoaderClassName)
        val applicationBootstrap = if (spec == ReferenceHostSpec.PAWS) {
            HostApplicationBootstrap.forPaws(context, classLoader)
        } else {
            null
        }
        return LoadedHost(
            engineId = spec.id,
            apk = apk,
            classLoader = classLoader,
            bootstrapClass = bootstrapClass,
            loaderIdentityHash = System.identityHashCode(classLoader),
            applicationBootstrap = applicationBootstrap,
        )
    }

    private fun requireReadOnlyApk(apk: File) {
        if (!apk.isFile) throw IOException("Reference host APK is not a file: ${apk.absolutePath}")
        if (apk.canWrite()) throw IOException("Writable reference host APK rejected: ${apk.absolutePath}")
    }
}
