.class public final Lcom/hiby/music/sdk/bridge/NativeLoader;
.super Ljava/lang/Object;
.source "NativeLoader.smali"

.method private constructor <init>()V
    .locals 0
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    return-void
.end method

.method public static loadOrdered([Ljava/lang/String;)V
    .locals 2
    const/4 v0, 0x0
    :goto_0
    array-length v1, p0
    if-ge v0, v1, :cond_0
    aget-object v1, p0, v0
    invoke-static {v1}, Ljava/lang/System;->load(Ljava/lang/String;)V
    add-int/lit8 v0, v0, 0x1
    goto :goto_0
    :cond_0
    return-void
.end method
