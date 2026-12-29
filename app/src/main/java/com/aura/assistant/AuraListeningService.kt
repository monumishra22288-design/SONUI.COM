package com.aura.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * Foreground-service shell only. It intentionally does NOT pretend to detect wake words.
 * Add a licensed wake-word SDK, its access key, and the two custom keyword model files
 * before enabling actual continuous detection.
 */
class AuraListeningService : Service() {
    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(
                "aura_listener", "AURA background listener", NotificationManager.IMPORTANCE_LOW
            ))
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, "aura_listener")
                .setContentTitle("AURA is active")
                .setContentText("Background listening service is running; wake-word engine needs setup.")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setContentTitle("AURA is active")
                .setContentText("Wake-word engine setup required.")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        }
        startForeground(41, notification)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null
}
