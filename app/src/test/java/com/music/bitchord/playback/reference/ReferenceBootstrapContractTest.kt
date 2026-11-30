package com.music.bitchord.playback.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Source contracts only; these tests do not claim ART, JNI, or Android scanner success. */
class ReferenceBootstrapContractTest {
    @Test
    fun `provenance locks host identities and native load order`() {
        assertEquals(
            "94b419babea5ad7bf6b94803bc7fb2a595e7d5dff52ccb7e3ca6be73a96cc69a",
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
            "b48e094d1f2adb371e3d461b62fe75bfc21656a1157c29126ceebaa7ac5d1524",
            ReferenceHostSpec.PAWS.coreLibrarySha256,
        )
        assertEquals(
            "dce9a1a682dfc76b682a69eb75226019cbe2d1a827bad038b0a4c8ca81b931fe",
            ReferenceHostSpec.HIBY.coreLibrarySha256,
        )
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

    private fun repoFile(relativePath: String): File {
        val root = generateSequence(File(System.getProperty("user.dir") ?: ".").canonicalFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "app").isDirectory }
            ?: error("Unable to locate repository root from ${System.getProperty("user.dir")}")
        return File(root, relativePath)
    }
}
