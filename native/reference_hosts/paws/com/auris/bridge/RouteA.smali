.class public final Lcom/auris/bridge/RouteA;
.super Ljava/lang/Object;
.source "RouteA.smali"

# Vendor-loader trampoline for ccoutput_init. The implementation is bound at
# runtime by ReferenceNativeBridge.nativeRegisterRouteA() via RegisterNatives.
# Because this class is loaded by the vendor host classloader, FindClass inside
# ccoutput_init resolves com.auris.audioplayer.output.cc.CcPluginService.

.method private constructor <init>()V
    .locals 0
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    return-void
.end method

.method public static native nativeInvokeCcOutputInit(JI)I
.end method
