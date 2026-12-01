package com.music.bitchord.playback.reference

/**
 * Locked identities and load order for the exact ARM64 reference payloads.
 * The PAWS host also contains a host-only com.maxmpz.audioplayer.Sync shape for
 * libauriscore's exact JNI descriptor lookup; it is not a DSP or playback path.
 */
internal enum class ReferenceHostSpec(
    val id: String,
    val assetName: String,
    val stagedFileName: String,
    val apkSha256: String,
    val nativeLoaderClassName: String,
    val nativeLibraryOrder: List<String>,
    val coreLibraryName: String,
    val coreLibrarySha256: String,
    val probeEngine: String,
) {
    PAWS(
        id = "paws",
        assetName = "reference/paws_host.apk",
        stagedFileName = "paws_host.apk",
        apkSha256 = "dcc17ff963f3eb566a929a90464c841e3d721a9fcecabebe3fbece33f2730bc9",
        nativeLoaderClassName = "com.auris.bridge.NativeLoader",
        nativeLibraryOrder = listOf("libffmpeg_neon.so", "libauriscore.so"),
        coreLibraryName = "libauriscore.so",
        coreLibrarySha256 = "adb518b7e83e01ee5365be49bb1eb43aa3364d3ee2d0d18af4058127da2469a6",
        probeEngine = "auriscore",
    ),
    HIBY(
        id = "hiby",
        assetName = "reference/hiby_host.apk",
        stagedFileName = "hiby_host.apk",
        apkSha256 = "0efb9a381ee3e003328d240c59d5b4e6ed15b872aae7d397e75b6b02baa077c3",
        nativeLoaderClassName = "com.hiby.music.sdk.bridge.NativeLoader",
        nativeLibraryOrder = listOf(
            "libusb.so",
            "libsmartusb_jni.so",
            "libhibyaudioutils.so",
            "libhibyservice.so",
        ),
        coreLibraryName = "libhibyservice.so",
        coreLibrarySha256 = "dce9a1a682dfc76b682a69eb75226019cbe2d1a827bad038b0a4c8ca81b931fe",
        probeEngine = "hibyservice",
    ),
}
