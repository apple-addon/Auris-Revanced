.class public final Lׅ/k21;
.super Lׅ/ou;
.source "_"

# Host compatibility patch: the minimal PlayerServiceCore does not build the
# full player core graph (k21.B expects core.e/p21 and other services). The
# pipeline loop only needs this handler to accept vendor callbacks; dropping
# them is correct for the PCM host.

# virtual methods
.method public final B(Landroid/os/Message;Lcom/auris/audioplayer/player/PlayerServiceCore;)V
    .locals 0

    return-void
.end method
