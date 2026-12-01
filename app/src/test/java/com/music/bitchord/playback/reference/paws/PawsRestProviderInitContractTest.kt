package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source contract for the RestProvider crash fix: after PAWS host pipeline
 * construction the vendor u21 -> x8 (what=1) -> s.X() settings handler must
 * find a functionally initialized RestProvider, never a bare instance whose
 * `B` (DbAPI, ׅ/qs) is null. Source-only; no ART/JNI/Android claims.
 */
class PawsRestProviderInitContractTest {

    @Test
    fun `helper installs the real DbAPI RestLibrary and RestProvider fields`() {
        val helper = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/paws/PawsRestProviderInit.kt",
        ).readText()
        // Real objects, no proxy/stub/fallback for the DbAPI or RestLibrary.
        assertTrue(helper.contains("""loadClass("com.auris.audioplayer.rest.RestProvider")"""))
        assertTrue(helper.contains("""loadClass("ׅ/mg1")"""))
        assertTrue(helper.contains("""loadClass("ׅ/rs")"""))
        assertTrue(helper.contains("""loadClass("com.auris.app.base.BaseApplication")"""))
        // BaseApplication.l is final -> JNI write; C/p and RestProvider.A/B are
        // public non-final -> reflective writes.
        assertTrue(helper.contains("""nativeSetObjectField(app, "l", "Lׅ/rs;", dbApi)"""))
        assertTrue(helper.contains("""getField("С").set(app, restProvider)"""))
        assertTrue(helper.contains("""getField("p").set(app, restLibrary)"""))
        assertTrue(helper.contains("""getField("B").set(restProvider, dbApi)"""))
        assertTrue(helper.contains("""getField("A").set(restProvider, restLibrary)"""))
        // Read-back invariants: service names resolve to the real objects and
        // RestProvider.B is the installed DbAPI (getWritableDatabase cannot
        // hit the uninitialized-field throw).
        assertTrue(helper.contains("""app.getSystemService("__RestProvider") === restProvider"""))
        assertTrue(helper.contains("""app.getSystemService("__DbAPI") === dbApi"""))
        assertTrue(helper.contains("""app.getSystemService("RestLibrary") === restLibrary"""))
        assertTrue(helper.contains("""getField("B").get(restProvider) === dbApi"""))
        // No fake PCM and no silent fallback: no dynamic proxy for qs/mg1 and
        // no catch-and-continue around the install.
        assertFalse(helper.contains("Proxy"))
        assertFalse(helper.contains("runCatching"))
        assertFalse(helper.contains("try {"))
    }

    @Test
    fun `runtime installs the guard exactly once before Pipeline2 construction`() {
        val runtime = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/paws/PawsHostRuntime.kt",
        ).readText()
        val guardCalls = Regex("PawsRestProviderInit\\.install\\(").findAll(runtime).count()
        assertTrue("PawsHostRuntime must call the guard exactly once (found $guardCalls)", guardCalls == 1)
        // The old bare construction is gone.
        assertFalse(runtime.contains("""RestProvider")
            .getConstructor()"""))
        // Ordering invariant: the u21 controller is built inside the Pipeline2
        // constructor and posts the x8 message there, so the guard must run
        // before that constructor call.
        val guard = runtime.indexOf("PawsRestProviderInit.install(")
        val pipeline = runtime.indexOf("pipelineClass.getConstructor(")
        assertTrue("guard call missing", guard >= 0)
        assertTrue("Pipeline2 construction missing", pipeline >= 0)
        assertTrue("guard must run before Pipeline2 posts the u21/x8 message", guard < pipeline)
    }

    @Test
    fun `fix does not start PlayerServiceCore and keeps the real PCM path`() {
        val runtime = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/paws/PawsHostRuntime.kt",
        ).readText()
        // PlayerServiceCore is only allocated, never constructed: O() at the
        // front of its handler queue must never run.
        assertFalse(runtime.contains("playerCoreClass.getConstructor"))
        assertTrue(runtime.contains("allocate(playerCoreClass)"))
        // The real PAWS pipeline and the native_get_samples tap are untouched.
        // Route A registers output.cc; the host reads 0x1000/0x1001 directly and
        // never constructs CcPluginService (its CcWSServer/Cast init is
        // incompatible with this app's Play Services).
        assertTrue(runtime.contains("""loadClass("com.auris.audioplayer.processing.Pipeline2")"""))
        assertFalse(runtime.contains("""loadClass("com.auris.audioplayer.output.cc.CcPluginService")"""))
        assertFalse(runtime.contains("""pluginInfo("com.auris.audioplayer/output.cc")"""))
        assertTrue(runtime.contains("sessions.read(session, destination)"))
        assertTrue(runtime.contains("SINK_TAP"))
    }

    @Test
    fun `vendor settings sync is cancelled once for the classes-only host`() {
        val runtime = repoFile(
            "app/src/main/java/com/music/bitchord/playback/reference/paws/PawsHostRuntime.kt",
        ).readText()
        // u21 posts message 1 in its constructor; that sync opens folders.db and
        // needs vendor resources the classes-only host does not have. It must be
        // removed on the main thread before initialize() returns to the looper.
        assertTrue(runtime.contains("suppressVendorSettingsSync(checkNotNull(pipeline))"))
        assertTrue(runtime.contains("handler.removeMessages(1)"))
        assertTrue(runtime.contains("""getField("с")"""))
    }

    private fun repoFile(relativePath: String): File {
        val root = generateSequence(File(System.getProperty("user.dir") ?: ".").canonicalFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "app").isDirectory }
            ?: error("Unable to locate repository root from ${System.getProperty("user.dir")}")
        return File(root, relativePath)
    }
}
