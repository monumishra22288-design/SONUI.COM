
package com.aura.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.AudioFormat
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
            Log.i(TAG, "Wake service is already running")
            return START_NOT_STICKY
        }

        if (checkSelfPermission(
                android.Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.e(TAG, "Microphone permission missing")
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            startForeground(
                NOTIFICATION_ID,
                createNotification("Checking microphone...")
            )

            Log.i(TAG, "Checking microphone access")

            val microphoneWorks = testMicrophone()

            if (!microphoneWorks) {
                Log.e(TAG, "Microphone test failed")
                updateNotification("Microphone test failed")
                stopSelf()
                return START_NOT_STICKY
            }

            Log.i(TAG, "Microphone test successful")

            detected = false

            detector = OpenWakeWord.Builder(this)
                .setModel(OpenWakeWord.BuiltInModel.HEY_JARVIS)
                .setThreshold(0.35f)
                .setDebounceMs(2500L)
                .build()

            updateNotification(
                "Wake detector started. Say Hey Jarvis."
            )

            Log.i(TAG, "Starting Hey Jarvis detector")

            detector?.start { score ->

                if (detected) {
                    return@start
                }

                detected = true

                Log.i(
                    TAG,
                    "HEY JARVIS DETECTED. Score: $score"
                )

                updateNotification("Hey Jarvis detected!")

                stopDetector()

                val launchIntent = Intent(
                    this,
                    MainActivity::class.java
                ).apply {
                    flags =
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP

                    putExtra("AURA_START_LISTENING", true)
                }

                try {
                    startActivity(launchIntent)
                    Log.i(TAG, "AURA launch requested")
                } catch (e: Exception) {
                    Log.e(TAG, "Could not open AURA", e)
                }

                stopSelf()
            }

            Log.i(
                TAG,
                "Detector start method returned"
            )

        } catch (e: Exception) {
            Log.e(TAG, "Wake service startup failed", e)

            stopDetector()
            updateNotification("Wake detector failed to start")
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun testMicrophone(): Boolean {

        var recorder: AudioRecord? = null

        try {
            val sampleRate = 16000

            val minimumBuffer = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )

            if (minimumBuffer <= 0) {
                Log.e(TAG, "Invalid microphone buffer size")
                return false
            }

            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimumBuffer, 4096)
            )

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord initialization failed")
                return false
            }

            recorder.startRecording()

            if (recorder.recordingState !=
                AudioRecord.RECORDSTATE_RECORDING
            ) {
                Log.e(TAG, "Microphone did not enter recording state")
                return false
            }

            val buffer = ShortArray(1600)

            val result = recorder.read(
                buffer,
                0,
                buffer.size,
                AudioRecord.READ_BLOCKING
            )

            Log.i(TAG, "Microphone test read result: $result")

            return result > 0

        } catch (e: Exception) {
            Log.e(TAG, "Microphone test error", e)
            return false

        } finally {
            try {
                if (recorder?.recordingState ==
                    AudioRecord.RECORDSTATE_RECORDING
                ) {
                    recorder.stop()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Microphone stop error", e)
            }

            recorder?.release()
        }
    }

    private fun stopDetector() {
        try {
            detector?.stop()
            detector?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Detector cleanup error", e)
        }

        detector = null
    }

    private fun updateNotification(message: String) {
        try {
            val manager =
                getSystemService(NotificationManager::class.java)

            manager.notify(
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
            flags =
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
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
        private const val TAG = "AURA_WAKE"

        const val ACTION_STOP =
            "com.aura.assistant.STOP_WAKE"

        const val NOTIFICATION_ID = 8201

        const val CHANNEL_ID = "aura_voice_wake"
    }
}
