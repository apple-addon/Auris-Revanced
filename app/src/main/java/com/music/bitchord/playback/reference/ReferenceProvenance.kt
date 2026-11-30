package com.music.bitchord.playback.reference

/** Phase-0 identities and load order for the exact ARM64 reference payloads. */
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
        apkSha256 = "94b419babea5ad7bf6b94803bc7fb2a595e7d5dff52ccb7e3ca6be73a96cc69a",
        nativeLoaderClassName = "com.auris.bridge.NativeLoader",
        nativeLibraryOrder = listOf("libffmpeg_neon.so", "libauriscore.so"),
        coreLibraryName = "libauriscore.so",
        coreLibrarySha256 = "b48e094d1f2adb371e3d461b62fe75bfc21656a1157c29126ceebaa7ac5d1524",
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
