.class public final synthetic Lׅ/bk;
.super Ljava/lang/Object;
.source "_"

# Host compatibility patch: output.cc only needs its native pull context.
# The original runnable starts CcWSServer/CastContext, which is incompatible
# with this app's Play Services (Status.<init> IllegalAccessError). Keep the
# constructor/fields for existing references, but make the runnable inert.

# interfaces
.implements Ljava/lang/Runnable;


# instance fields
.field public final synthetic A:Lcom/auris/audioplayer/output/cc/CcPluginService;

.field public final synthetic B:I


# direct methods
.method public synthetic constructor <init>(Lcom/auris/audioplayer/output/cc/CcPluginService;I)V
    .locals 0

    iput p2, p0, Lׅ/bk;->B:I

    iput-object p1, p0, Lׅ/bk;->A:Lcom/auris/audioplayer/output/cc/CcPluginService;

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method


# virtual methods
.method public final run()V
    .locals 0

    return-void
.end method
