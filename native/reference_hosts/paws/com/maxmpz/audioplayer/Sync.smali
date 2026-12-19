# Host-only compatibility shape generated from com/auris/audioplayer/Sync.smali.
# Only this class's self-references are renamed. It satisfies libauriscore's
# exact legacy descriptor lookup; it is not a DSP, playback path, or separate
# binary. All other references remain com.auris.*.
.class public final Lcom/maxmpz/audioplayer/Sync;
.super Ljava/lang/Object;
.source "_"


# annotations
.annotation build Landroid/annotation/SuppressLint;
    value = {
        "StaticFieldLeak"
    }
.end annotation


# static fields
.field public static B:Lcom/auris/app/base/BaseApplication;

.field public static volatile В:Lcom/auris/app/base/BaseApplication;


# direct methods
.method public static A()V
    .locals 4

    .line 1
    sget-object v0, Lcom/maxmpz/audioplayer/Sync;->В:Lcom/auris/app/base/BaseApplication;

    .line 2
    .line 3
    if-nez v0, :cond_0

    .line 4
    .line 5
    return-void

    .line 6
    :cond_0
    const/4 v1, 0x0

    .line 7
    :try_start_0
    sget-object v2, Lׅ/dj0;->В:Ljava/nio/ByteBuffer;

    .line 8
    .line 9
    const-class v3, Lcom/maxmpz/audioplayer/Sync;

    .line 10
    .line 11
    invoke-static {v0, v3, v2}, Lcom/maxmpz/audioplayer/Sync;->native_process(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/Object;)I

    .line 12
    .line 13
    .line 14
    move-result v0

    .line 15
    if-eqz v0, :cond_1

    .line 16
    .line 17
    const/4 v0, 0x1

    .line 18
    invoke-static {v0}, Lcom/maxmpz/audioplayer/Sync;->native_close(I)V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 19
    .line 20
    .line 21
    sput-object v1, Lcom/maxmpz/audioplayer/Sync;->В:Lcom/auris/app/base/BaseApplication;

    .line 22
    .line 23
    return-void

    .line 24
    :catchall_0
    move-exception v0

    .line 25
    goto :goto_0

    .line 26
    :cond_1
    sput-object v1, Lcom/maxmpz/audioplayer/Sync;->В:Lcom/auris/app/base/BaseApplication;

    .line 27
    .line 28
    return-void

    .line 29
    :goto_0
    sput-object v1, Lcom/maxmpz/audioplayer/Sync;->В:Lcom/auris/app/base/BaseApplication;

    .line 30
    .line 31
    throw v0
.end method

.method public static final B(Ljava/lang/String;)V
    .locals 0

    .line 1
    invoke-static {}, Lcom/maxmpz/audioplayer/Sync;->A()V

    .line 2
    .line 3
    .line 4
    invoke-static {p0}, Lcom/maxmpz/audioplayer/Sync;->native_acquire(Ljava/lang/String;)V

    .line 5
    .line 6
    .line 7
    return-void
.end method

.method public static final native native_acquire(Ljava/lang/String;)V
.end method

.method public static final native native_close(I)V
.end method

.method public static final native native_lock(I)Ljava/lang/String;
.end method

.method public static final native native_process(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/Object;)I
.end method

.method public static final native native_release(Ljava/lang/Object;I)I
.end method

.method public static final native native_release(Ljava/lang/Object;Ljava/lang/Object;I)I
.end method

.method public static final native native_release(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;I)I
.end method

.method public static final native native_release(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;I)I
.end method

.method public static final native native_relock(I)Ljava/lang/Object;
.end method

.method public static final native native_unlock(I)I
.end method

.method public static final А()V
    .locals 2

    .line 1
    const-class v0, Lcom/maxmpz/audioplayer/Sync;

    .line 2
    .line 3
    monitor-enter v0

    .line 4
    :try_start_0
    invoke-static {}, Lcom/maxmpz/audioplayer/Sync;->A()V
    :try_end_0
    .catchall {:try_start_0 .. :try_end_0} :catchall_0

    .line 5
    .line 6
    .line 7
    monitor-exit v0

    .line 8
    return-void

    .line 9
    :catchall_0
    move-exception v1

    .line 10
    monitor-exit v0

    .line 11
    throw v1
.end method

.method public static final В(ILjava/lang/Object;)I
    .locals 0

    .line 1
    invoke-static {p1, p0}, Lcom/maxmpz/audioplayer/Sync;->native_release(Ljava/lang/Object;I)I

    .line 2
    .line 3
    .line 4
    move-result p0

    .line 5
    if-eqz p0, :cond_0

    .line 6
    .line 7
    const/4 p1, 0x1

    .line 8
    invoke-static {p1}, Lcom/maxmpz/audioplayer/Sync;->native_close(I)V

    .line 9
    .line 10
    .line 11
    :cond_0
    return p0
.end method
