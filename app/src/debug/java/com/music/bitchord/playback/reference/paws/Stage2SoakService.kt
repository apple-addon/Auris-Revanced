package com.music.bitchord.playback.reference.paws

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log

/** Debug-only long-running USB soak host; a broadcast receiver is killed after ~60 s. */
class Stage2SoakService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = "stage2_soak"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(
                NotificationChannel(channel, "Stage 2 soak", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channel)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Stage 2 USB soak")
                .setContentText("USB DAC continuous playback")
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Stage 2 USB soak")
                .build()
        }
        startForeground(991, notification)
        val token = intent?.getStringExtra("token") ?: ""
        val seconds = intent?.getIntExtra("seconds", 600) ?: 600
        val scenario = intent?.getStringExtra("scenario") ?: "usb_soak"
        val copy = Intent().putExtra("token", token).putExtra("seconds", seconds)
        Thread({
            val result = runCatching {
                if (scenario == "usb_yank") Stage2UsbProbe(this).yank(copy)
                else Stage2UsbProbe(this).soak(copy)
            }
            Log.i("Stage2Soak", result.fold({ "PASS $it" }, { "FAIL ${it.javaClass.simpleName}: ${it.message}" }))
            stopSelf()
        }, "Stage2Soak").start()
        return START_NOT_STICKY
    }
}
