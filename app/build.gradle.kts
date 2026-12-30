import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/** The app's languages besides English: one file each in `src/main/words`, see [PackWords]. */
val wordTags: List<String> = file("src/main/words").listFiles().orEmpty().filter { it.extension == "xml" }.map { it.nameWithoutExtension }.sorted()

fun androidTag(tag: String) = when (tag) {
    "he" -> "iw"
    "id" -> "in"
    "zh-Hant" -> "zh-rTW"
    else -> tag
}

/**
 * Signing details, kept out of the repository in `keystore.properties`
 * (see keystore.properties.example). Absent on a fresh checkout, in which case
 * the release build still runs and simply comes out unsigned rather than
 * failing — only whoever holds the key can produce a shippable APK.
 */
val signing = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

/**
 * The Appix release key (created 2026-12-13). Kept outside the repository, in
 * a private folder on the build machine: `appixSigningFile` in
 * local.properties or the APPIX_SIGNING env var can point elsewhere. Every
 * public release must be signed with this key, or installed copies cannot
 * update to it.
 */
val appixSigning = Properties().apply {
    val path = System.getenv("APPIX_SIGNING") ?: "/root/.appix-signing/appix-signing.properties"
    val file = File(path)
    if (file.exists()) file.inputStream().use { load(it) }
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
/*
 * Where Listen Together's party server lives. Not a credential — it is a public
 * URL, and every device in a party has to be pointed at the same one — but it is
 * deployment-specific rather than a property of the source, which is what puts
 * it here beside the others instead of in a constant.
 *
 * Empty is a supported state, not a broken build: the field below is only the
 * *default* the address box on the Listen Together screen starts with, and
 * anything typed there wins and persists. So a fresh checkout without this line
 * builds and runs, and simply asks for an address the first time somebody opens
 * the screen. See ListenTogether.DEFAULT_SERVER.
 */
val listenTogetherServer: String = (
    localProps.getProperty("LISTEN_TOGETHER_SERVER")
        ?: System.getenv("LISTEN_TOGETHER_SERVER")
        ?: "https://alac.in/party"
    ).trim().trimEnd('/')

/*
 * Bump this by hand before cutting each sideloaded test build ("beta2",
 * "beta3", ...) and blank it out before cutting the real release. Marks the
 * versionName below as a pre-release: AppUpdateChecker.isNewer() treats any
 * "-suffix" as older than a clean release of the same number, so testers
 * still get the update prompt once the matching tag is actually published.
 *
 * Applied to release builds as well as debug ones, and that is the whole
 * point of it. A sideloaded beta is a *release* build — signed with the real
 * key, installed over the real package — so leaving the marker off it is
 * exactly the case that strands a tester: their build calls itself 1.6.1,
 * the published 1.6.1 then matches it, isNewer() says no, and no prompt ever
 * comes. Blanking this line is the one step that turns a beta into a release,
 * so it is the one place to get right.
 */
val betaSuffix = ""

/*
 * The PAWS/HiBy reference engines and plugins are verified on ARM64 only.
 * Do not accept ABI/universal overrides: an unverified split could otherwise
 * re-enable native payloads whose contracts have never been audited.
 */
val targetAbis = listOf("arm64-v8a")
val universalApk = false

/* Optional compile-time shortcut; release builds are optimized by default. */
val fastApk = providers.gradleProperty("auris.fastApk").orNull == "true"
/*
 * Set by the APK workflows' build job only. Fatal-severity lint (lintVital)
 * still runs in their required parallel `lint` job. Keeping this separate from
 * [fastApk] means an optimized APK does not run the same gate twice. Local
 * builds and every other lane retain AGP's normal lintVital wiring.
 */
val skipLintVital = providers.gradleProperty("auris.skipLintVital").orNull == "true"
// Audio-probe tracing is only useful in the fast test build; it stays out of
// the shipping build's BuildConfig.
val audioProbe = fastApk

android {
    namespace = "com.music.bitchord"
    // InnerTubeX's AAR requires compiling against 37; targetSdk (runtime behaviour) stays 36.
    compileSdk = 37

    lint {
        // The workflow gate itself still runs in its required `lint` job.
        checkReleaseBuilds = !(fastApk || skipLintVital)
    }

    defaultConfig {
        applicationId = "com.music.bitchord"
        // The verified ARM64 native packaging contract starts at API 29.
        minSdk = 29
        targetSdk = 36
        versionCode = 167
        versionName = "1.0"

        buildConfigField("boolean", "AUDIO_PROBE", audioProbe.toString())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Strip symbol tables from our own CMake-built .so (ffmpeg/
        // analysis/dsd/usb). The big prebuilt libs arrive already stripped.
        ndk {
            debugSymbolLevel = "none"
        }

        // Last.fm credentials are supplied locally and never committed.
        buildConfigField(
            "String",
            "LISTEN_TOGETHER_SERVER",
            "\"${listenTogetherServer.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
    }

    splits {
        abi {
            isEnable = true
            reset()
            include(*targetAbis.toTypedArray())
            isUniversalApk = universalApk
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // applicationId can only be overridden per flavor, not per build type, so a
    // dev/prod dimension exists purely to let both sit installed side by side
    // on the same device instead of the dev build overwriting the prod one.
    //
    // The dev id carries this fork's own name. `com.dev.bitchord` alone is the
    // id every fork of Auris uses for its dev flavour, so two of them — this
    // one and Appix, say — are the same app to the package manager: installing
    // the second replaces the first. The suffix gives this build a slot of its
    // own, beside the prod app and beside the other forks' dev builds.
    flavorDimensions += "env"
    productFlavors {
        create("dev") {
            dimension = "env"
            // Renamed at the owner's request on 2026-12-13 (was
            // com.android.appix, before that com.dev.bitchord.revanced): the
            // com.android prefix belongs to the platform's own apps. A new id
            // is a new app to Android: it installs beside the old one and
            // starts with fresh data.
            applicationId = "app.appix.music"
            // The dev build wears the same name as the app it is: the label
            // is what the launcher shows, and "Auris" on a build of Appix is
            // somebody else's name on our icon.
            resValue("string", "app_name", "Appix")
        }
        create("prod") {
            dimension = "env"
            // Matches defaultConfig — this is the package already shipped/installed.
        }
    }

    signingConfigs {
        // Both halves have to be there, not just the properties file: it *names*
        // the keystore rather than containing it, and both are gitignored
        // separately, so a checkout can easily end up with the one and not the
        // other. A signing config pointing at a keystore that is not on disk
        // fails the release build outright at validateSigningRelease — which is
        // exactly the failure the unsigned fallback above exists to avoid, so
        // the keystore has to be looked for rather than assumed.
        val store = signing.getProperty("storeFile")?.let { rootProject.file(it) }
        if (store != null && store.exists()) {
            create("release") {
                storeFile = store
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
        val appixStore = appixSigning.getProperty("storeFile")?.let { File(it) }
        if (appixStore != null && appixStore.exists()) {
            create("appix") {
                storeFile = appixStore
                storePassword = appixSigning.getProperty("storePassword")
                keyAlias = appixSigning.getProperty("keyAlias")
                keyPassword = appixSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (betaSuffix.isNotEmpty()) versionNameSuffix = "-$betaSuffix"
        }
        release {
            // Carried here too — see [betaSuffix]. A sideloaded beta is a
            // release build, and it is the one that most needs the marker.
            if (betaSuffix.isNotEmpty()) versionNameSuffix = "-$betaSuffix"
            /*
             * On by default, for what it does to speed, not size. Compose is written to be
             * run through R8 — without it every composable keeps the debug-era
             * shape the compiler emits, and the whole UI runs measurably slower.
             *
             * Nothing is renamed (-dontobfuscate), and every library that reaches
             * for classes by name — Rhino running YouTube's player JavaScript,
             * NewPipe, InnerTubeX, SMBJ and BouncyCastle, ONNX's JNI,
             * protobuf-lite, Ktor — is kept whole: see proguard-rules.pro. What R8
             * is left to optimise is Compose, Media3, coroutines and our own
             * code, which is where the time goes. Checked on a device through the
             * `benchmark` build type below before it ships.
             */
            // [fastApk] is the APK workflow's fast lane: R8 and the resource
            // shrinker are the ~6 minutes that separate it from a full build,
            // so it turns both off. The cost is a bigger APK and Compose
            // running unoptimized; the lint gate, package/version/signature
            // checks and the class guards are unaffected. Default (no
            // property) keeps the full build.
            isMinifyEnabled = !fastApk
            // Drop resources no code references (dead drawables, unused locale
            // variants of drawables, etc.) — pairs with R8 above.
            isShrinkResources = !fastApk
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Null without a keystore to sign with: the build then produces
            // app-release-unsigned.apk instead of failing outright.
            signingConfig = signingConfigs.findByName("release")
        }
        /*
         * The release build, installable next to the dev and prod apps: same R8,
         * same non-debuggable runtime, signed with the debug key under its own
         * package so it never replaces either. For measuring startup the way
         * users get it and for checking that shrinking broke nothing — a debug
         * build is interpreted and verified at runtime and says little about
         * either. `./gradlew installDevBenchmark`.
         */
        /*
         * The everyday install: the release build's runtime (R8, not
         * debuggable, so ART compiles it fully) signed with the debug key under
         * the debug app's own package, so it installs over a debug build and
         * keeps its data. A debuggable app runs with ART's optimisations held
         * back, and on a Snapdragon 680 that alone was most of a scroll's
         * missed frames (trace, 2026-12-11). `./gradlew assembleDevFast`.
         */
        create("fast") {
            initWith(getByName("release"))
            // The public Appix releases are this build: signed with the Appix
            // key where the build machine has it, the debug key elsewhere.
            signingConfig = signingConfigs.findByName("appix") ?: signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".benchmark"
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources {
            // SMBJ's BouncyCastle and jspecify both ship this descriptor.
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            // BouncyCastle's post-quantum (Picnic) tables and certificate-path
            // messages, ~1.2 MB. Only its pqc and x509 code reads them, and
            // R8 drops that code: SMBJ uses org.bouncycastle.crypto alone
            // (see proguard-rules.pro).
            excludes += "org/bouncycastle/pqc/**"
            excludes += "org/bouncycastle/x509/**"
            // Rhino's error messages in other languages and protobuf's own
            // definitions: nothing in the app reads either.
            excludes += "org/mozilla/javascript/resources/Messages_*.properties"
            excludes += "google/protobuf/**"
            excludes += "core/java_features_proto-descriptor-set.proto.bin"
            // Kotlin's tables for full reflection and the debugger's probes, and notes of the libraries' own builds.
            excludes += "kotlin/*.kotlin_builtins"
            excludes += "kotlin/**/*.kotlin_builtins"
            excludes += "DebugProbesKt.bin"
            excludes += "kotlin-tooling-metadata.json"
            excludes += "play-services-*.properties"
            excludes += "firebase-encoders*.properties"
            excludes += "transport-*.properties"
            excludes += "META-INF/*.version"
            excludes += "META-INF/*.kotlin_module"
        }
        jniLibs {
            // Compress .so inside the APK (extractNativeLibs=true) so the
            // download is far smaller; they are extracted once at install.
            useLegacyPackaging = true
        }
    }
    androidResources {
        // Of the libraries' eighty languages only the app's own. Android asks for Hebrew and Indonesian by their old codes.
        localeFilters += "en"
        localeFilters += wordTags.map(::androidTag)
        // The libraries have Chinese by country only.
        localeFilters += "zh-rCN"
        // Compress everything aapt would otherwise store raw (fonts,
        // ONNX models). resources.arsc stays aligned/uncompressed
        // automatically; jniLibs are governed by packaging.jniLibs above.
        noCompress.clear()
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            // Robolectric needs merged resources and the manifest to inflate a
            // composable.
            isIncludeAndroidResources = true

            all {
                // What tests put down stays in the build folder: thousands of folders lay in /tmp.
                // Several at once: with 12 workers three, with half the machine (gbuild) two. One process took 100 s (2026-12-30).
                it.maxParallelForks = (gradle.startParameter.maxWorkerCount / 4).coerceIn(1, 3)
                val scratch = layout.buildDirectory.dir("tmp/tests").get().asFile
                it.systemProperty("java.io.tmpdir", scratch.path)
                it.doFirst { scratch.deleteRecursively(); scratch.mkdirs() }
                // LIVE_TESTS changes whether the Genius network test runs.
                // Track it as a task input so Gradle cannot reuse a cached
                // result when the environment changes.
                it.inputs.property("liveTests", System.getenv("LIVE_TESTS") ?: "")
                // Likewise for the pictures ScreenLab draws when it is given a folder.
                it.inputs.property("screenLab", (System.getenv("SCREEN_LAB") ?: "") + (System.getenv("SCREEN_LAB_ONLY") ?: "") + (System.getenv("SCREEN_LAB_LOOKS") ?: ""))

                // Conscrypt, which Robolectric loads by JNI during sandbox
                // setup, publishes no linux-aarch64 build, so on this host the
                // interaction tests die with UnsatisfiedLinkError before
                // reaching an assertion. CI is x86_64 and runs them for real.
                if (System.getProperty("os.arch") in setOf("aarch64", "arm64")) {
                    it.filter.excludeTestsMatching("com.music.bitchord.ui.apple.*InteractionTest")
                    it.filter.excludeTestsMatching("com.music.bitchord.data.HomeFeedCacheTest")
                    it.filter.excludeTestsMatching("com.music.bitchord.data.canvas.SpotifyTokenSessionTest")
                }
            }

            // Unit tests run against a stub android.jar whose methods throw
            // rather than return. That is the right default for anything whose
            // behaviour depends on the framework, and wrong for android.util.Log
            // — which [TrackLog] calls on every decision the source layer makes,
            // so a test of that layer fails on the logging rather than on the
            // logic it was written to check.
            isReturnDefaultValues = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        // Lambdas as classes, not invokedynamic.
        //
        // Kotlin 2.3 compiles a lambda literal into an invokedynamic whose
        // call site carries every captured value as a stack argument. The
        // AppRootBox content lambda inside MainActivity.kt captures 252
        // values, so the call site has 255 arguments and dex has to encode
        // them as one invoke-direct/range — a register window of 256 words.
        // The window's size lives in one byte, 256 wraps to 0, and ART reads
        // that as "no arguments at all" and rejects the whole class:
        //
        //   VerifyError: Verifier rejected class com.music.bitchord.MainActivityKt
        //   [0xFFFFFFFF] invalid arg count (0) in invoke-direct/range
        //
        // A class-based lambda keeps the captured values in a constructor
        // (252 arguments) and passes the lambda's own parameters to invoke()
        // instead, so the widest call is 253 words and fits. The flag costs a
        // little indirection and buys back the crash.
        freeCompilerArgs.add("-Xlambdas=class")
    }
}

/*
 * Two guards on the compiled classes, run after every Kotlin compile of every
 * variant (dev and prod; debug, release and benchmark), so the shipping
 * prodRelease and the devDebug that pull-request CI builds are both checked.
 * The wiring is gradle/class-checks.gradle.kts, shared with :sharedUi and
 * :desktopApp.
 *
 * dex keeps the size of a call's register window in one byte, so a call
 * cannot pass more than 255 words. A constructor with 254 arguments needs
 * 255 of them — the object itself and the arguments — and is the most a
 * dex can carry. One argument more and the count wraps to zero, the class
 * is refused at launch, and nothing in the build says so. Kotlin does not
 * object: the limit is dex's, and dex is not the compiler. The lambdas that
 * capture the most are the ones to watch, and a capture set grows by one
 * every time a local is added to a big composable.
 *
 * The JVM's own limit is the other one a big composable runs into: 65,535
 * bytes of bytecode per method. A composable is one method however long its
 * source is, so it creeps up on an ordinary change and then the compiler
 * stops with a MethodTooLargeException (OVERHAUL_PLAN.md has one, in
 * BitChordApp). A method over 32,000 bytes — about half the limit, the target
 * issue #5 set — fails the build while there is still room to split it calmly.
 */
extra["classChecks"] = listOf("dev", "prod").flatMap { flavor ->
    listOf("debug", "release", "benchmark").map { type ->
        val variant = flavor + type.replaceFirstChar { it.uppercase() }
        "compile${variant.replaceFirstChar { it.uppercase() }}Kotlin" to "tmp/kotlin-classes/$variant"
    }
}.toMap()
apply(from = rootProject.file("gradle/class-checks.gradle.kts"))
// The names these checks have always had: the dev release classes.
tasks.register("checkConstructorWidths") {
    group = "verification"
    description = "Fails if a constructor in the dev release classes is wider than dex can call."
    dependsOn("checkConstructorWidthsDevReleaseKotlin")
}
tasks.register("checkMethodSizes") {
    group = "verification"
    description = "Fails if a method in the dev release classes is over 32,000 bytes."
    dependsOn("checkMethodSizesDevReleaseKotlin")
}

/*
 * NewPipeExtractor ships its own org.schabi.newpipe.extractor.utils.Utils, and
 * app/src/main/java carries a patched copy at the same package path (see that
 * file for why it exists). A debug build keeps project and library dex separate,
 * so the project copy simply wins at class-load time and the two coexist; a
 * release build merges every input into one dex set, where D8 rejects the
 * duplicate type outright ("Utils is defined multiple times"). So the library's
 * copy is stripped from its jar before it reaches dexing, leaving exactly one
 * definition of the class in the build.
 *
 * The artifact is resolved on its own and non-transitive purely to re-jar it;
 * the transitive dependencies it would otherwise have carried are declared by
 * hand in the dependencies block below, since dropping the module drops them too.
 */
val newPipeExtractorRaw: Configuration by configurations.creating {
    isTransitive = false
    isCanBeConsumed = false
}
dependencies {
    newPipeExtractorRaw("com.github.TeamNewPipe:NewPipeExtractor:v0.26.3")
}
val newPipeExtractorStripped = tasks.register<org.gradle.api.tasks.bundling.Jar>(
    "stripNewPipeExtractorUtils"
) {
    archiveFileName.set("NewPipeExtractor-v0.26.3-noutils.jar")
    destinationDirectory.set(layout.buildDirectory.dir("stripped-libs"))
    // Gradle does not see a change of the lists below by itself.
    inputs.property("left out", "Utils, ServiceList")
    from(provider { newPipeExtractorRaw.map { zipTree(it) } }) {
        // The class itself, plus any nested or synthetic siblings the upstream
        // compiler emitted alongside it, so nothing from the jar's Utils survives.
        exclude("org/schabi/newpipe/extractor/utils/Utils.class")
        exclude("org/schabi/newpipe/extractor/utils/Utils\$*.class")
        // Its list of services: ours has YouTube alone (ServiceList.java).
        exclude("org/schabi/newpipe/extractor/ServiceList.class")
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":sharedUi"))
    implementation(project(":audio:decent-usb-audio-driver"))

    // ---- Compose (Material 3) ----
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    // Pinned above the BOM's 1.7.6: [IosOverscroll] uses OverscrollFactory,
    // which that version doesn't have. Newer foundation alongside the BOM's
    // older ui/material3 is a combination Compose supports deliberately —
    // foundation depends on ui, not the reverse — and this exact pairing was
    // already in effect (foundation was reaching 1.10.0 transitively through
    // the liquid-glass library before that dependency was removed).
    implementation("androidx.compose.foundation:foundation:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    // ProcessLifecycleOwner: whether the app is on screen, for the open-app count.
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    // Names each composable in system traces (Perfetto), debug builds only.
    debugImplementation("androidx.compose.runtime:runtime-tracing:1.10.5")
    debugImplementation("androidx.tracing:tracing-perfetto-binary:1.0.0")

    // ---- Media playback: Media3 / ExoPlayer ----
    implementation("androidx.media3:media3-exoplayer:1.11.0")
    implementation("androidx.media3:media3-session:1.11.0")
    implementation("androidx.media3:media3-common:1.11.0")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.0")
    // Audio is progressive, but Apple serves its motion artwork as HLS — this
    // is what lets the animated sleeve play it. See CanvasArtworkPlayer.
    implementation("androidx.media3:media3-exoplayer-hls:1.11.0")
    // AspectRatioFrameLayout and SubtitleView for the video player.
    implementation("androidx.media3:media3-ui:1.11.0")
    // Source modules hand back manifests rather than files, and which kind is
    // the backend's choice, not ours: the Tidal one served `.m3u8` until
    // September 2026 and `.mpd` after it, for the same track and the same
    // request. Without this artifact a DASH manifest is not merely unplayed —
    // DefaultMediaSourceFactory cannot build a source for it, falls back to
    // progressive, and the extractors try to sniff XML as audio
    // (ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED). See withResolvedStreamType.
    implementation("androidx.media3:media3-exoplayer-dash:1.11.0")
    // FFmpeg audio decoding for what the phone has no decoder of its own for:
    // ALAC on every phone, and AC-4, E-AC-3 / AC-3 (Dolby Atmos music),
    // TrueHD and DTS on phones without Dolby or DTS licensed in. Added as the
    // *last* audio renderer in silenceSkippingRenderers, so a platform decoder
    // still wins wherever one exists. No artifact: the extension's Java half is
    // vendored under app/src/main/java/androidx/media3/decoder/ffmpeg, and
    // libffmpegJNI.so under src/main/jniLibs is built from librempeg (the only
    // FFmpeg line with an AC-4 decoder) by native/ffmpeg/build.sh. It needs
    // media3-decoder, which media3-exoplayer already brings.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0")

    // ---- Images: Coil 3 + Palette (dominant colors for the mesh gradient) ----
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    implementation("androidx.palette:palette-ktx:1.0.0")

    // ---- Frosted glass / progressive blur (Telegram-style bars) ----
    implementation("dev.chrisbanes.haze:haze:1.3.1")
    implementation("dev.chrisbanes.haze:haze-materials:1.3.1")

    // ---- QR encoding, for the party invite ----
    // `core` only: the `android-core`/`zxing-android-embedded` artifacts bring
    // a camera scanner and an Activity with it, and nothing here reads a code —
    // a party is joined by tapping somebody else's link or typing six
    // characters. This produces the bit matrix; the drawing is ours, in
    // [com.music.bitchord.ui.components.QrCode], so the result is styled like
    // the rest of the app rather than a stock black-and-white bitmap.
    implementation("com.google.zxing:core:3.5.3")

    // ---- Innertube (YouTube Music) client: Ktor + kotlinx.serialization ----
    // Ktor and serialization are held at InnerTubeX's versions (below) so the
    // upgrade it forces is explicit rather than resolved behind our backs.
    implementation("io.ktor:ktor-client-core:3.5.2")
    implementation("io.ktor:ktor-client-okhttp:3.5.2")
    implementation("io.ktor:ktor-client-content-negotiation:3.5.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.5.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    // ---- Discord Rich Presence: the gateway is a WebSocket, so Ktor needs the plugin ----
    implementation("io.ktor:ktor-client-websockets:3.5.2")

    // ---- YouTube stream extraction: live-benchmarked client catalog + cipher tiers ----
    implementation("com.github.MetrolistGroup.innertubex:innertubex-android:v0.13.2")

    // ---- Stream resolution: NewPipe solves YouTube's signature + `n` throttling ----
    // Pinned to v0.26.3, not the newer v0.26.4: v0.26.4's player-JS parser fails with
    // "Could not parse deobfuscation function" on the current player build, which blocks
    // WEB_REMIX's ciphered formats entirely. v0.26.3 solves the same signatures cleanly
    // against the same player JS — confirmed side by side against PixelMusic-ref, which
    // pins v0.26.3 and doesn't hit the parse failure.
    //
    // Consumed as a stripped jar rather than as the module, so its own
    // Utils.class does not reach dexing. See newPipeExtractorStripped above; the
    // transitive dependencies the module would have brought are listed here
    // because dropping its artifact drops them too. If the version changes,
    // re-derive this list with
    //   ./gradlew :app:dependencies --configuration prodReleaseRuntimeClasspath
    implementation(files(newPipeExtractorStripped))
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("com.google.code.findbugs:jsr305:3.0.2")
    implementation("com.google.protobuf:protobuf-javalite:4.35.0")
    implementation("org.mozilla:rhino:1.8.1")

    // ---- Auth/session storage ----
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // ---- SMB file shares: pure-Java SMB2/3 client (listing + streaming) ----
    implementation("com.hierynomus:smbj:0.15.0")

    // ---- Casting: Google Cast sender + the route discovery it sits on ----
    // The framework and the router only. media3-cast is left out on purpose:
    // its CastPlayer hands the receiver whatever URI a MediaItem carries, and
    // ours are `bitchord://` addresses that only the service's resolver can
    // turn into a real stream — see [com.music.bitchord.playback.cast.CastPlayback].
    implementation("com.google.android.gms:play-services-cast-framework:22.2.0")
    implementation("androidx.mediarouter:mediarouter:1.8.1")

    testImplementation("junit:junit:4.13.2")
    // A real HTTP server for the addon tests. The addon protocol is entirely
    // "what does this app send, and what does it do with what comes back", and
    // a hand-rolled fake of the client would be a test of the fake. Pinned to
    // the OkHttp version already on the runtime classpath.
    testImplementation("com.squareup.okhttp3:mockwebserver:5.3.2")
    // Compose interaction tests. Every other test in this module is pure JVM
    // logic, which cannot render a composable at all — so a UI whose callbacks
    // were dead shipped twice before anything noticed. Robolectric runs the
    // real tree on the JVM; it needs Conscrypt's native lib, which is x86_64
    // only, so these are skipped on aarch64 hosts (see testOptions).
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

/*
 * A debug APK lands on the device uncompiled — `dumpsys package dexopt` reports
 * it as run-from-apk — so every launch verifies the whole app's classes at
 * runtime before a line of our code runs. Measured on the BlueStacks box, that
 * was about two seconds of every cold start and most of why the dev build felt
 * so much slower than a release one. `verify` is the cheapest filter that
 * removes it (~15s once per install), and unlike `speed` it leaves the debug
 * build debuggable exactly as before.
 *
 * Runs after `installDevDebug` from the command line. Android Studio's Run
 * button deploys on its own and never reaches this task, so from there run
 * `./gradlew verifyDevInstall` after installing.
 */
val verifyDevInstall = tasks.register("verifyDevInstall") {
    group = "install"
    description = "Pre-verifies the installed dev build on every connected device."
    val adb = androidComponents.sdkComponents.adb
    doLast {
        val adbPath = adb.get().asFile.absolutePath
        val serials = ProcessBuilder(adbPath, "devices").start()
            .inputStream.bufferedReader().readLines()
            .drop(1)
            .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[1] == "device" }?.get(0) }
        serials.forEach { serial ->
            logger.lifecycle("verifyDevInstall: compiling app.appix.music on $serial")
            ProcessBuilder(
                adbPath, "-s", serial, "shell", "cmd", "package", "compile",
                "-m", "verify", "-f", "app.appix.music",
            ).inheritIO().start().waitFor()
        }
    }
}
tasks.matching { it.name == "installDevDebug" }.configureEach { finalizedBy(verifyDevInstall) }

/*
 * Host-only native contract audit. The script parses ELF/APK structures with the
 * Python standard library, so the default python3 works without pyelftools and
 * without a venv; no ARM .so is ever loaded or executed. The source audit needs
 * no APK and no clean native rebuild.
 */
val verifyNativeContracts = tasks.register<org.gradle.api.tasks.Exec>("verifyNativeContracts") {
    group = "verification"
    description = "Audits checked-in ARM64 native prebuilts, filenames and provenance without packaging an APK."
    val script = rootProject.file("scripts/verify_native_packaging.py")
    val report = layout.buildDirectory.file("reports/native_packaging/source-contracts.json")
    workingDir = rootProject.projectDir
    environment("PYTHONDONTWRITEBYTECODE", "1")
    inputs.file(script)
    inputs.files(rootProject.fileTree("app/src/main/jniLibs") { include("**/*.so") })
    inputs.files(rootProject.fileTree("app/src/main/assets") { include("Plugins/**/*.so") })
    inputs.files(rootProject.fileTree("app/src/main/cpp") { include("**/CMakeLists.txt") })
    inputs.file(rootProject.file("audio/decent-usb-audio-driver/src/main/jni/CMakeLists.txt"))
    inputs.file(rootProject.file("docs/native_audit/provenance.json"))
    outputs.file(report)
    commandLine(
        "python3",
        script.absolutePath,
        "--project",
        rootProject.projectDir.absolutePath,
        "--output",
        report.get().asFile.absolutePath,
    )
}

/*
 * APK-side audit after the dev/debug package variant exists. This is separate
 * from verifyNativeContracts so a source-only check never requires packaging.
 */
tasks.register("verifyDevDebugNativePackaging") {
    group = "verification"
    description = "Audits the packaged devDebug APK, merged manifest, provenance and zip alignment."
    dependsOn("packageDevDebug")
    doLast {
        val script = rootProject.file("scripts/verify_native_packaging.py")
        val apkDir = layout.buildDirectory.dir("outputs/apk/dev/debug").get().asFile
        val apks = apkDir.walkTopDown()
            .filter { it.isFile && it.extension == "apk" && !it.name.endsWith(".idsig") }
            .sortedBy { it.name }
            .toList()
        val candidates = apks.filter { "arm64-v8a" in it.name }.ifEmpty { apks }
        if (candidates.size != 1) {
            throw GradleException("expected exactly one devDebug ARM64 APK, found: ${candidates.map { it.name }}")
        }
        val apk = candidates.single()
        val report = layout.buildDirectory.file("reports/native_packaging/dev-debug-apk.json").get().asFile
        report.parentFile.mkdirs()
        logger.lifecycle("verifyDevDebugNativePackaging: auditing ${apk.name}")
        val process = ProcessBuilder(
            "python3",
            script.absolutePath,
            "--project",
            rootProject.projectDir.absolutePath,
            "--apk",
            apk.absolutePath,
            "--output",
            report.absolutePath,
        ).apply { environment()["PYTHONDONTWRITEBYTECODE"] = "1" }.inheritIO().start()
        if (process.waitFor() != 0) {
            throw GradleException("APK native packaging audit failed; see $report")
        }
    }
}

/**
 * The app's texts in every language but English, packed. Android's own table of texts lies unpacked in the APK, so sixteen
 * languages there would cost more than two megabytes; here each is one asset of about 25 KB, which `words/Words.kt` reads.
 * It holds the texts in the order of their names, one NUL after each, empty where the English one serves; a text that changes
 * with a number holds its forms, each behind the letter `Words.plural` asks for. The names' ids go into a generated class.
 * Texts that XML asks for (`@string/…`, the widgets) are written as Android resources too: nobody but Android can read those.
 */
abstract class PackWords : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val english: RegularFileProperty

    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val languages: ConfigurableFileCollection

    /** The shared screens' texts: English and the rest, by name only. */
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val sharedEnglish: RegularFileProperty

    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val sharedLanguages: ConfigurableFileCollection

    /** Where XML asks for texts. */
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val askers: ConfigurableFileCollection

    @get:OutputDirectory abstract val assets: DirectoryProperty
    @get:OutputDirectory abstract val res: DirectoryProperty
    @get:OutputDirectory abstract val java: DirectoryProperty

    @TaskAction
    fun pack() {
        val (texts, counted) = read(english.get().asFile)
        val names = texts.keys.sorted()
        val plurals = counted.keys.sorted()
        val asked = askers.flatMap { Regex("@string/(\\w+)").findAll(it.readText()).map { m -> m.groupValues[1] }.toList() }.toSortedSet()
        listOf(assets, res, java).forEach { it.get().asFile.deleteRecursively() }
        val packs = assets.get().dir("words").asFile.apply { mkdirs() }
        val sharedTexts = lists(sharedEnglish.get().asFile)
        val sharedNames = sharedTexts.keys.sorted()
        fun shared(own: Map<String, String>) = sharedNames.joinToString("") { (own[it] ?: sharedTexts.getValue(it)) + '\u0000' }
        packs.resolve("en").writeText("\u0000".repeat(names.size + plurals.size) + shared(sharedTexts))
        for (file in languages.files.sortedBy { it.name }) {
            val tag = file.nameWithoutExtension
            val (own, ownCounted) = read(file)
            val strange = own.keys - texts.keys + (ownCounted.keys - counted.keys)
            check(strange.isEmpty()) { "${file.name} has texts the English file does not: $strange" }
            val out = StringBuilder()
            for (name in names) out.append(own[name].takeIf { it != texts[name] }.orEmpty()).append('\u0000')
            for (name in plurals) out.append(ownCounted[name].orEmpty().map { (form, text) -> LETTERS.getValue(form) + text }.joinToString("\u0001")).append('\u0000')
            out.append(shared(lists(sharedLanguages.files.first { it.name == file.name })))
            packs.resolve(tag).writeText(out.toString())
            val folder = when (tag) { "he" -> "iw"; "id" -> "in"; "zh-Hant" -> "zh-rTW"; else -> tag }
            res.get().dir("values-$folder").asFile.apply { mkdirs() }.resolve("words.xml").writeText(
                asked.filter { it in own }.joinToString("\n", "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n", "\n</resources>\n") { "    <string name=\"$it\">${escaped(own.getValue(it))}</string>" },
            )
        }
        java.get().dir("com/music/bitchord/words").asFile.apply { mkdirs() }.resolve("WordIds.java").writeText(
            "package com.music.bitchord.words;\n\nimport com.music.bitchord.R;\n\n/** Written by PackWords in app/build.gradle.kts. */\nfinal class WordIds {\n" +
                "    static final int[] STRINGS = {\n" + names.joinToString("") { "        R.string.$it,\n" } + "    };\n" +
                "    static final int[] PLURALS = {\n" + plurals.joinToString("") { "        R.plurals.$it,\n" } + "    };\n" +
                "    static final String[] SHARED = {\n" + sharedNames.joinToString("") { "        \"$it\",\n" } + "    };\n\n    private WordIds() {}\n}\n",
        )
    }

    /** The shared screens' texts by name; a list of them is one text with a mark between its lines. */
    private fun lists(file: File): Map<String, String> {
        val root = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        return (0 until root.childNodes.length).map { root.childNodes.item(it) }.filterIsInstance<org.w3c.dom.Element>().associate { element ->
            val items = element.getElementsByTagName("item")
            val name = element.getAttribute("name")
            name to if (element.tagName == "string") plain(element.textContent, file, name)
            else (0 until items.length).joinToString("\u0001") { plain(items.item(it).textContent, file, name) }
        }
    }

    private fun read(file: File): Pair<Map<String, String>, Map<String, Map<String, String>>> {
        val root = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val all = (0 until root.childNodes.length).map { root.childNodes.item(it) }.filterIsInstance<org.w3c.dom.Element>()
        val texts = all.filter { it.tagName == "string" && it.getAttribute("translatable") != "false" }
            .associate { it.getAttribute("name") to plain(it.textContent, file, it.getAttribute("name")) }
        val counted = all.filter { it.tagName == "plurals" }.associate { group ->
            val items = group.getElementsByTagName("item")
            group.getAttribute("name") to (0 until items.length).map { items.item(it) as org.w3c.dom.Element }
                .associate { it.getAttribute("quantity") to plain(it.textContent, file, group.getAttribute("name")) }
        }
        return texts to counted
    }

    /** What Android makes of a text in a resource file. */
    private fun plain(text: String, file: File, name: String): String {
        val given = text.trim(' ', '\t', '\n', '\r').replace(Regex("[ \t\n\r]+"), " ")
        check(!Regex("(?<!\\\\)\"").containsMatchIn(given)) { "${file.name}: a bare quotation mark in $name" }
        return Regex("\\\\(u[0-9a-fA-F]{4}|.)").replace(given) { found ->
            when (val what = found.groupValues[1]) {
                "n" -> "\n"
                "t" -> "\t"
                else -> if (what.length == 5) what.drop(1).toInt(16).toChar().toString() else what
            }
        }
    }

    private fun escaped(text: String) = text.replace("\\", "\\\\").replace("&", "&amp;").replace("<", "&lt;").replace("'", "\\'").replace("\"", "\\\"").replace("\n", "\\n")

    private companion object {
        val LETTERS = mapOf("one" to "o", "two" to "t", "few" to "f", "many" to "m", "zero" to "z", "other" to "x")
    }
}

androidComponents {
    onVariants { variant ->
        val words = tasks.register<PackWords>("pack${variant.name.replaceFirstChar(Char::uppercase)}Words") {
            english = file("src/main/res/values/strings.xml")
            languages.from(wordTags.map { "src/main/words/$it.xml" })
            sharedEnglish = rootProject.file("sharedUi/src/commonMain/composeResources/values/strings.xml")
            sharedLanguages.from(wordTags.map { "src/main/words/shared/$it.xml" })
            askers.from(fileTree("src/main/res") { include("layout*/*.xml", "xml*/*.xml") }, "src/main/AndroidManifest.xml")
        }
        variant.sources.assets?.addGeneratedSourceDirectory(words, PackWords::assets)
        variant.sources.res?.addGeneratedSourceDirectory(words, PackWords::res)
        variant.sources.java?.addGeneratedSourceDirectory(words, PackWords::java)
    }
}
