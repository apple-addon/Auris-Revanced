package com.music.bitchord.playback.reference.paws

import android.content.Context
import com.music.bitchord.playback.reference.ReferenceNativeBridge

/**
 * Functionally initializes the vendor RestProvider graph on the manually
 * attached host Application.
 *
 * Crash being fixed: Pipeline2's constructor builds the u21 controller, which
 * posts message 1 to its x8 handler; on the main looper that runs
 * u21.С() -> u21.о() -> s.В()/s.Х() -> s.X(), and s.X() dereferences
 * `getApplicationContext().getSystemService("__RestProvider")` followed by
 * `RestProvider.getWritableDatabase()`. A bare `RestProvider()` has a null
 * `B` (the `ׅ/qs` DbAPI), so the app dies with an NPE inside
 * `RestProvider.getWritableDatabase` (or with "null cannot be cast to non-null
 * type com.auris.audioplayer.rest.RestProvider" when `BaseApplication.С` is
 * still null).
 *
 * Instead of suppressing the vendor message, this installs the real minimal
 * dependencies, exactly as RestProvider.onCreate() would resolve them:
 *   - `__DbAPI`     -> BaseApplication.l  = real `ׅ/rs` (SQLiteOpenHelper,
 *                      "folders.db", implements `ׅ/qs`)
 *   - `RestLibrary` -> BaseApplication.p  = real `ׅ/mg1`
 *   - `__RestProvider` -> BaseApplication.С = the RestProvider itself, with
 *                      its own public fields B (DbAPI) and A (RestLibrary) set
 *
 * No proxy, stub, or silent fallback: getWritableDatabase() returns the real
 * SQLiteDatabase of the real DbAPI. This touches only settings-handler state;
 * it never constructs or starts PlayerServiceCore.O.
 */
internal object PawsRestProviderInit {

    fun install(loader: ClassLoader, app: Context) {
        val restProviderClass = loader.loadClass("com.auris.audioplayer.rest.RestProvider")
        val restProvider = restProviderClass.getConstructor().newInstance()
        val restLibrary = loader.loadClass("ׅ/mg1").getConstructor().newInstance()
        // Real DbAPI: ׅ/rs extends SQLiteOpenHelper and implements ׅ/qs.
        val dbApi = loader.loadClass("ׅ/rs").getConstructor(
            loader.loadClass("com.auris.app.base.BaseApplication"),
        ).newInstance(app)

        // BaseApplication.l is `public final`; ART rejects reflective writes to
        // final fields, so it goes through the JNI access-check-free write.
        // JNI GetFieldID walks superclasses, so the subclass instance works.
        check(
            ReferenceNativeBridge.nativeSetObjectField(app, "l", "Lׅ/rs;", dbApi) == 0,
        ) { "PAWS BaseApplication.l (DbAPI) could not be installed" }
        // С/p and RestProvider.A/B are public non-final: plain reflection.
        app.javaClass.getField("С").set(app, restProvider)
        app.javaClass.getField("p").set(app, restLibrary)
        restProviderClass.getField("B").set(restProvider, dbApi)
        restProviderClass.getField("A").set(restProvider, restLibrary)

        // Read-back contract: every service name the vendor handlers resolve
        // must now return the real object, and RestProvider.B must be non-null
        // so getWritableDatabase() cannot hit the uninitialized-field throw.
        check(app.getSystemService("__RestProvider") === restProvider) {
            "__RestProvider did not resolve to the installed RestProvider"
        }
        check(app.getSystemService("__DbAPI") === dbApi) {
            "__DbAPI did not resolve to the installed ׅ/qs DbAPI"
        }
        check(app.getSystemService("RestLibrary") === restLibrary) {
            "RestLibrary did not resolve to the installed ׅ/mg1"
        }
        check(restProviderClass.getField("B").get(restProvider) === dbApi) {
            "RestProvider.B (dbHelper) is not the installed DbAPI"
        }
        check(restProviderClass.getField("A").get(restProvider) === restLibrary) {
            "RestProvider.A (restLibrary) is not the installed RestLibrary"
        }
    }
}
