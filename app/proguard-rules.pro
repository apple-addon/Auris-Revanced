# R8 is on for release for speed, not size — see the note on isMinifyEnabled in
# build.gradle.kts. These rules keep it away from everything that finds classes
# by name at runtime, where a missing class shows up as a crash on a device
# rather than as a build error.

# Nothing is renamed. Stack traces stay readable, and every lookup by name —
# enum names in preferences, Media3 custom commands, library reflection — keeps
# working without a rule of its own.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,Exceptions,*Annotation*

# ---- Logging ------------------------------------------------------------------
# A release build writes nothing to logcat. Every call is removed, ours and every
# library's that goes through android.util.Log — Media3's included — and with it
# the string each one built, on threads like playback's and the analyzer's that
# log several times a second. Nobody reads logcat on a user's phone: what a bug
# report needs is Copy Log in the player, which reads TrackLog's own buffer and
# never touched logcat to begin with (see TrackLog's class doc).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static int println(...);
}

# ---- Script engines and extractors ------------------------------------------
# Rhino runs YouTube's player JavaScript as an interpreter and finds its own parts by name. The compiler to Java bytecode,
# which Android can't run, and the module loader and object store stay only as far as something calls them.
-keep class !org.mozilla.javascript.optimizer.**,!org.mozilla.javascript.commonjs.**,!org.mozilla.javascript.serialize.**,org.mozilla.javascript.** { *; }
# NewPipe picks the words for "2 days ago" by the language's name; the app asks in English alone. The rest of it, nanojson,
# jsoup and InnerTubeX is ordinary code that R8 follows by itself (2026-12-29; kept whole it was 1.4 MB of the APK).
-keep class org.schabi.newpipe.extractor.timeago.patterns.en { *; }
-keep class org.schabi.newpipe.extractor.timeago.patterns.en_GB { *; }

# ---- Native and crypto --------------------------------------------------------
# Vendor services and their USB/native callbacks are reached through JNI or
# reflection (the Cast options provider by name), so they survive R8 whole.
-keep class com.auris.** { *; }
-keep class com.decent.** { *; }
# Native DSP/bootstrap entry points and the USB terminal that calls them.
-keep class com.music.bitchord.playback.audio.AurisDspNative { *; }
-keep class com.music.bitchord.playback.usb.DecentUsbAudioOutput { *; }
-keep class com.music.bitchord.playback.usb.ExclusiveUsbOutput { *; }
# SMBJ's event bus finds its handlers by their annotation. Its default
# security provider builds BouncyCastle's digests, MACs and ciphers with plain `new`, so R8 finds those by itself and leaves the
# other 1.3 MB of BouncyCastle out.
-keepclassmembers class com.hierynomus.** { @net.engio.mbassy.listener.Handler <methods>; }
-keep class net.engio.mbassy.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
# The vendored FFmpeg extension's JNI calls back into this by name to grow
# its output buffer (native/ffmpeg/ffmpeg_jni.cc, JNI_OnLoad).
-keep,includedescriptorclasses class androidx.media3.decoder.ffmpeg.FfmpegAudioDecoder {
    private java.nio.ByteBuffer growOutputBuffer(androidx.media3.decoder.SimpleDecoderOutputBuffer, int);
}

# ---- Serialization --------------------------------------------------------------
# protobuf-lite reads its generated messages' fields reflectively.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
# Ktor and kotlinx.serialization bring rules of their own: the engine and the JSON converter are named in META-INF/services, a
# model's serializer is found through its companion. Ktor's queues reach their counters by field name.
-keepclassmembers class io.ktor.** { volatile <fields>; }

# ---- Compose --------------------------------------------------------------------
# AccessibilityCare reaches these by name; EasyScrollingTest tells when an update has moved them.
-keepclassmembers class androidx.compose.ui.platform.AndroidComposeView {
    *** composeAccessibilityDelegate;
    public void onSemanticsChange();
}
-keepclassmembers class androidx.compose.ui.platform.AndroidComposeViewAccessibilityDelegateCompat {
    *** _enabledServices;
    *** scrollObservationScopes;
}

# ---- WebView bridges ------------------------------------------------------------
# PoToken minting and the Spotify token page call back into these from JavaScript.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# ---- JVM-only APIs ------------------------------------------------------------
# Referenced by desktop-only paths in Rhino (JSR-223, java.beans, dynalink),
# mbassy's EL filters, SMBJ's Kerberos and Ktor's IntelliJ debugger probe. None
# of them exist on Android and none of those paths run here — the debug build,
# which R8 never touches, has always lived without them.
-dontwarn java.beans.**
-dontwarn java.lang.management.**
-dontwarn javax.el.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn org.ietf.jgss.**
