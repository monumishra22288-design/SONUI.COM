package com.aura.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.openwakeword.OpenWakeWord

class AuraWakeWordService : Service() {

    private var detector: OpenWakeWord? = null
    private var detected = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (intent?.action == ACTION_STOP) {
            stopDetector()
            stopSelf()
            return START_NOT_STICKY
        }

        if (detector != null) {
            return START_STICKY
        }

        if (checkSelfPermission(
                android.Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.e("AURA_WAKE", "Microphone permission missing")
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(
            NOTIFICATION_ID,
            createNotification("Listening for Hey Jarvis")
        )

        try {
            detected = false

            detector = OpenWakeWord.Builder(this)
                .setModel(OpenWakeWord.BuiltInModel.HEY_JARVIS)
                .setThreshold(0.5f)
                .setDebounceMs(3000L)
                .build()

            detector?.start { score ->

                if (detected) {
                    return@start
                }

                detected = true

                Log.i(
                    "AURA_WAKE",
                    "Hey Jarvis detected: $score"
                )

                // Release microphone before speech recognition.
                stopDetector()

                val launchIntent = Intent(
                    this,
                    MainActivity::class.java
                ).apply {
                    setFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                    )

                    putExtra("AURA_START_LISTENING", true)
                }

                try {
                    startActivity(launchIntent)
                } catch (e: Exception) {
                    Log.e(
                        "AURA_WAKE",
                        "Could not open AURA",
                        e
                    )
                }

                stopSelf()
            }

            Log.i(
                "AURA_WAKE",
                "Wake-word detector started"
            )

        } catch (e: Exception) {
            Log.e(
                "AURA_WAKE",
                "Detector failed",
                e
            )

            stopDetector()
            stopSelf()
        }

        return START_STICKY
    }

    private fun stopDetector() {
        try {
            detector?.stop()
            detector?.release()
        } catch (e: Exception) {
            Log.e(
                "AURA_WAKE",
                "Detector cleanup error",
                e
            )
        }

        detector = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val channel = NotificationChannel(
                CHANNEL_ID,
                "AURA Voice Wake",
                NotificationManager.IMPORTANCE_LOW
            )

            channel.description =
                "Keeps AURA ready for the Hey Jarvis wake phrase"

            val manager =
                getSystemService(NotificationManager::class.java)

            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(
        message: String
    ): Notification {

        val openIntent = Intent(
            this,
            MainActivity::class.java
        ).apply {
            setFlags(
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            501,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val builder =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }

        return builder
            .setContentTitle("AURA Voice Standby")
            .setContentText(message)
            .setContentIntent(pendingIntent)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        stopDetector()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    companion object {
        const val ACTION_STOP =
            "com.aura.assistant.STOP_WAKE"

        const val NOTIFICATION_ID = 8201

        const val CHANNEL_ID = "aura_voice_wake"
    }
}
