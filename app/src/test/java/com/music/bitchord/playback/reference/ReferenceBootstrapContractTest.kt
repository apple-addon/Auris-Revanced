package com.music.bitchord.playback.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

/** Source contracts only; these tests do not claim ART, JNI, or Android scanner success. */
class ReferenceBootstrapContractTest {
    @Test
    fun `provenance locks host identities and native load order`() {
        assertEquals(
            "3e39095d3aa14486bc0396bbf6aeb7aa6d1f30874a80252a20a0259af227c730",
            ReferenceHostSpec.PAWS.apkSha256,
        )
        assertEquals(
            "0efb9a381ee3e003328d240c59d5b4e6ed15b872aae7d397e75b6b02baa077c3",
            ReferenceHostSpec.HIBY.apkSha256,
        )
        assertEquals(
            listOf("libffmpeg_neon.so", "libauriscore.so"),
            ReferenceHostSpec.PAWS.nativeLibraryOrder,
        )
        assertEquals(
            listOf("libusb.so", "libsmartusb_jni.so", "libhibyaudioutils.so", "libhibyservice.so"),
            ReferenceHostSpec.HIBY.nativeLibraryOrder,
        )
        assertEquals(
            "adb518b7e83e01ee5365be49bb1eb43aa3364d3ee2d0d18af4058127da2469a6",
            ReferenceHostSpec.PAWS.coreLibrarySha256,
        )
        assertEquals(
            "dce9a1a682dfc76b682a69eb75226019cbe2d1a827bad038b0a4c8ca81b931fe",
            ReferenceHostSpec.HIBY.coreLibrarySha256,
        )
    }

    @Test
    fun `host staging uses exact octal 0444 and verifies Android stat`() {
        val stager = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/HostApkStager.kt",
        ).readText()
        assertTrue(stager.contains("const val READ_ONLY_MODE = 0x124 // 0444 octal = 292 decimal"))
        assertTrue(stager.contains("const val PERMISSION_MASK = 0x1ff // 0777 octal"))
        assertTrue(stager.contains("Os.chmod(path, mode)"))
        assertTrue(stager.contains("Os.stat(path).st_mode and PERMISSION_MASK"))
        assertTrue(stager.contains("if (actualMode != READ_ONLY_MODE)"))
        assertTrue(stager.contains("if (canWrite(file))"))
        assertFalse(stager.contains("0x1a4"))
    }

    @Test
    fun `packaged host APKs match their locked identities`() {
        ReferenceHostSpec.entries.forEach { spec ->
            val apk = repoFile("app/src/main/assets/${spec.assetName}")
            assertEquals(spec.id, spec.apkSha256, sha256Hex(apk))
        }
    }

    @Test
    fun `host smali loads each absolute path with System load in caller order`() {
        val paws = repoFile("native/reference_hosts/paws/com/auris/bridge/NativeLoader.smali").readText()
        val hiby = repoFile("native/reference_hosts/hiby/com/hiby/music/sdk/bridge/NativeLoader.smali").readText()
        assertTrue(paws.contains(".class public final Lcom/auris/bridge/NativeLoader;"))
        assertTrue(hiby.contains(".class public final Lcom/hiby/music/sdk/bridge/NativeLoader;"))
        listOf(paws, hiby).forEach { smali ->
            assertTrue(smali.contains(".method public static loadOrdered([Ljava/lang/String;)V"))
            assertTrue(smali.contains("invoke-static {v1}, Ljava/lang/System;->load(Ljava/lang/String;)V"))
            assertFalse(smali.contains("Ljava/lang/System;->loadLibrary"))
            assertFalse(smali.contains(".method public static load()V"))
        }
    }

    @Test
    fun `legacy Sync is a host-only exact descriptor shape not a playback path`() {
        val shimFile = repoFile(
            "native/reference_hosts/paws/com/maxmpz/audioplayer/Sync.smali",
        )
        assertTrue(shimFile.isFile)
        val shim = shimFile.readText()
        assertTrue(shim.contains(".class public final Lcom/maxmpz/audioplayer/Sync;"))
        assertTrue(shim.contains("Lcom/auris/app/base/BaseApplication;"))
        assertTrue(shim.contains(".method public static final native native_process("))
        assertFalse("Only the class's own references are renamed", shim.contains("Lcom/auris/audioplayer/Sync;"))
        assertEquals(1, shim.lineSequence().count { it.startsWith(".class ") })
        assertFalse("No app-side legacy source tree", repoFile("app/src/main/java/com/maxmpz").exists())
        assertFalse(
            "No legacy DSP binary",
            repoFile("app/src/main/jniLibs/arm64-v8a/libpowerampcore.so").exists(),
        )

        val holder = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/EngineClassLoaderHolder.kt",
        ).readText()
        assertTrue(holder.contains("val classLoader = HostFirstDexClassLoader("))
        assertFalse("ART rejects renamed classloader aliases", holder.contains("LegacyMappingDexClassLoader"))

        val buildScript = repoFile("scripts/build_reference_hosts.sh").readText()
        val shimCopy = buildScript.indexOf("paws/com/maxmpz/audioplayer/Sync.smali")
        val pawsBuild = buildScript.indexOf("b -f -j 1 \"\$WORK/paws\"")
        assertTrue("Shim must be copied before apktool builds PAWS", shimCopy in 0..<pawsBuild)

        val pawsHost = repoFile("app/src/main/assets/reference/paws_host.apk")
        var aurisSyncFound = false
        var maxmpzSyncFound = false
        ZipFile(pawsHost).use { apk ->
            apk.entries().asSequence()
                .filter { it.name.matches(Regex("classes(\\d*)\\.dex")) }
                .forEach { entry ->
                    val dex = apk.getInputStream(entry).use { it.readBytes() }
                    if (dex.containsAscii("Lcom/auris/audioplayer/Sync;")) aurisSyncFound = true
                    if (dex.containsAscii("Lcom/maxmpz/audioplayer/Sync;")) maxmpzSyncFound = true
                }
        }
        assertTrue("Packaged Auris Sync must remain", aurisSyncFound)
        assertTrue("Packaged exact legacy Sync descriptor must exist", maxmpzSyncFound)
    }

    @Test
    fun `PAWS application context is installed before native load and reused`() {
        val holder = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/EngineClassLoaderHolder.kt",
        ).readText()
        val loader = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/ReferenceEngineLoader.kt",
        ).readText()
        val runtime = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/paws/PawsHostRuntime.kt",
        ).readText()
        val bootstrap = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/HostApplicationBootstrap.kt",
        ).readText()

        val prepare = holder.indexOf("host.applicationBootstrap?.prepare()")
        val nativeLoad = holder.indexOf("loadOrdered.invoke(null, orderedPaths as Any)")
        assertTrue("Application preparation must precede native load", prepare in 0..<nativeLoad)
        assertTrue(holder.contains("val applicationBootstrap = if (spec == ReferenceHostSpec.PAWS)"))
        assertTrue(holder.contains("val application: Any? get() = applicationBootstrap?.instance"))

        assertTrue(bootstrap.contains("const val APPLICATION_CLASS = \"com.auris.audioplayer.Application\""))
        assertTrue(bootstrap.contains("\"com.auris.audioplayer.Sync\""))
        assertTrue(bootstrap.contains("\"com.maxmpz.audioplayer.Sync\""))
        assertTrue(bootstrap.contains("installSyncContext(app)"))
        assertTrue(bootstrap.contains("isBaseContextAttached(app)"))
        assertTrue(bootstrap.contains("attachBaseContext(app)"))
        assertTrue(bootstrap.contains("(application as? ContextWrapper)?.baseContext is HostApplicationBaseContext"))

        assertTrue(loader.contains("PawsHostRuntime("))
        assertTrue(loader.contains("checkNotNull(host.application)"))
        assertTrue(runtime.contains("hostApplication: Any"))
        assertTrue(runtime.contains("private var application: Any? = hostApplication"))
        assertFalse(
            "Runtime must not construct a second host Application",
            runtime.contains("loadClass(\"com.auris.audioplayer.Application\")"),
        )
        assertTrue(
            "PlayerService base context is attached explicitly",
            runtime.contains("attachBaseContext"),
        )
    }

    @Test
    fun `PAWS host builds only the minimal core graph and routes a real output`() {
        val runtime = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/paws/PawsHostRuntime.kt",
        ).readText()
        // The full PlayerServiceCore constructor schedules the entire vendor
        // player service; the PCM host must assemble only c21/v11/w11.
        assertFalse(runtime.contains("playerCoreClass.getConstructor"))
        assertTrue(runtime.contains("c21Class.getConstructor"))
        assertTrue(runtime.contains("yf0Class.getConstructor"))
        assertTrue(runtime.contains("w11Class.getConstructor"))
        // The build route is a real registered internal output (usbx/aa/osl/at),
        // resolved from the native manager map. output.cc is signature-gated off
        // in this core, so the host must not fabricate a descriptor for it.
        assertTrue(runtime.contains("PawsAbi.PAWS_ROUTE_DEVICE_ID"))
        assertTrue(runtime.contains("resolveOutputPlugin(manager)"))
        assertTrue(runtime.contains("applyOutputConfig(checkNotNull(outputInfo))"))
        assertFalse(runtime.contains("pluginMap[outputCc] ="))
        assertFalse(runtime.contains("newInstance(5, \"Chromecast\""))
    }

    @Test
    fun `loader keeps process lifetime holders and exposes runtimes only when active`() {
        val holder = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/EngineClassLoaderHolder.kt",
        ).readText()
        val loader = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/ReferenceEngineLoader.kt",
        ).readText()
        assertTrue(holder.contains("private val hosts = mutableMapOf<String, LoadedHost>()"))
        assertTrue(holder.contains("getDeclaredMethod(\"loadOrdered\", Array<String>::class.java)"))
        assertTrue(holder.contains("loadOrdered.invoke(null, orderedPaths as Any)"))
        assertFalse(holder.contains("hosts.clear"))
        assertFalse(holder.contains("hosts.remove"))
        assertFalse(loader.contains("pawsLoader"))
        assertTrue(loader.contains("LOADED_ACTIVE, LOADED_DEGRADED, FAILED, BYPASSED"))
        assertEquals(2, Regex("takeIf \\{ mutableStatus\\.value\\.(paws|hiby)\\.state == NativeLoadState\\.LOADED_ACTIVE \\}")
            .findAll(loader).count())
    }

    @Test
    fun `active gates include exact native probes and declared JNI methods`() {
        val loader = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/ReferenceEngineLoader.kt",
        ).readText()
        listOf(
            "nativeProbeLibrary",
            "nativeProbeHibyPlugins",
            "\"com.auris.audioplayer.processing.Pipeline2\"",
            "\"native_create\"",
            "\"com.auris.equalizer.eq.PeqNativeUtils\"",
            "\"setParameter\"",
            "\"com.hiby.music.sdk.SmartAv\"",
            "\"native_setObjectAttr\"",
            "\"com.hiby.music.sdk.util.OtHiByTrackUtils\"",
            "\"createTrack\"",
            "getDeclaredMethod(methodName, *parameterTypes)",
        ).forEach { contract -> assertTrue("Missing $contract", loader.contains(contract)) }
        assertFalse(loader.contains("copyAssetAtomic"))
        assertFalse(loader.contains("Plugins/\$abi"))
    }

    private fun ByteArray.containsAscii(text: String): Boolean {
        val needle = text.toByteArray(Charsets.US_ASCII)
        if (needle.isEmpty() || needle.size > size) return false
        return (0..size - needle.size).any { offset ->
            needle.indices.all { index -> this[offset + index] == needle[index] }
        }
    }

    private fun repoFile(relativePath: String): File {
        val root = generateSequence(File(System.getProperty("user.dir") ?: ".").canonicalFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "app").isDirectory }
            ?: error("Unable to locate repository root from ${System.getProperty("user.dir")}")
        return File(root, relativePath)
    }
}
