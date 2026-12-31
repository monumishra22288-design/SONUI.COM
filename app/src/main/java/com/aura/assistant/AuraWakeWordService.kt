
package com.aura.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.openwakeword.OpenWakeWord

class AuraWakeWordService : Service() {

    private var detector: OpenWakeWord? = null

    @Volatile
    private var detected = false

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        when (intent?.action) {

            ACTION_STOP -> {
                stopDetector()
                sendStatus("HEY JARVIS OFF")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_PAUSE -> {
                stopDetector()
                sendStatus("AURA PROCESSING COMMAND...")
                return START_STICKY
            }

            ACTION_REARM -> {
                if (detector == null) {
                    startDetector()
                }
                return START_STICKY
            }
        }

        startForeground(
            NOTIFICATION_ID,
            createNotification("Starting Hey Jarvis...")
        )

        if (detector == null) {
            startDetector()
        } else {
            sendStatus("HEY JARVIS ALREADY RUNNING")
        }

        return START_STICKY
    }

    private fun startDetector() {

        if (detector != null) return

        if (
            checkSelfPermission(
                android.Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            sendStatus("MICROPHONE PERMISSION MISSING")
            stopSelf()
            return
        }

        try {

            sendStatus("STARTING WAKE DETECTION...")

            detected = false

            val wakeDetector = OpenWakeWord.Builder(this)
                .setModel(OpenWakeWord.BuiltInModel.HEY_JARVIS)
                .setThreshold(0.35f)
                .setDebounceMs(2500L)
                .build()

            detector = wakeDetector

            wakeDetector.start(
                listener = { score ->

                    if (detected) return@start

                    detected = true

                    Log.i(TAG, "HEY JARVIS DETECTED: $score")

                    handler.post {

                        // Release the microphone before speech recognition.
                        stopDetector()

                        sendStatus("HEY JARVIS DETECTED!")

                        val launchIntent = Intent(
                            this,
                            MainActivity::class.java
                        ).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                            )
                            putExtra(
                                "AURA_START_LISTENING",
                                true
                            )
                        }

                        try {
                            startActivity(launchIntent)
                        } catch (e: Exception) {
                            Log.e(TAG, "Could not open AURA", e)
                            sendStatus("COULD NOT OPEN AURA")
                        }

                        // IMPORTANT:
                        // Do not call stopSelf().
                        // MainActivity will request ACTION_REARM
                        // after finishing the conversation.
                    }
                },

                onStatus = { message ->
                    Log.i(TAG, "OpenWakeWord: $message")
                    sendStatus(message)
                }
            )

            sendStatus("HEY JARVIS STANDBY ACTIVE")

        } catch (e: Exception) {

            Log.e(TAG, "Wake detection failed", e)

            stopDetector()

            sendStatus(
                "WAKE START FAILED: ${e.message ?: "UNKNOWN ERROR"}"
            )
        }
    }

    private fun stopDetector() {

        try {
            detector?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Detector stop error", e)
        }

        try {
            detector?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Detector release error", e)
        }

        detector = null
    }

    private fun sendStatus(message: String) {

        Log.i(TAG, message)

        updateNotification(message)

        val statusIntent = Intent(ACTION_STATUS).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATUS, message)
        }

        sendBroadcast(statusIntent)
    }

    private fun updateNotification(message: String) {
        try {
            getSystemService(NotificationManager::class.java)
                .notify(
                    NOTIFICATION_ID,
                    createNotification(message)
                )
        } catch (e: Exception) {
            Log.e(TAG, "Notification update failed", e)
        }
    }

    private fun createNotificationChannel() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val channel = NotificationChannel(
                CHANNEL_ID,
                "AURA Voice Wake",
                NotificationManager.IMPORTANCE_LOW
            )

            channel.description =
                "Keeps AURA ready for Hey Jarvis"

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun createNotification(
        message: String
    ): Notification {

        val openIntent = Intent(
            this,
            MainActivity::class.java
        ).apply {
            addFlags(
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
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {

        private const val TAG = "AURA_WAKE"

        const val ACTION_STOP =
            "com.aura.assistant.STOP_WAKE"

        const val ACTION_PAUSE =
            "com.aura.assistant.PAUSE_WAKE"

        const val ACTION_REARM =
            "com.aura.assistant.REARM_WAKE"

        const val ACTION_STATUS =
            "com.aura.assistant.WAKE_STATUS"

        const val EXTRA_STATUS = "wake_status"

        const val NOTIFICATION_ID = 8201

        const val CHANNEL_ID = "aura_voice_wake"
    }
}
