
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
            sendStatus("WAKE SERVICE STOPPED")
            stopDetector()
            stopSelf()
            return START_NOT_STICKY
        }

        if (detector != null) {
            sendStatus("HEY JARVIS ALREADY RUNNING")
            return START_NOT_STICKY
        }

        if (checkSelfPermission(
                android.Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            sendStatus("MICROPHONE PERMISSION MISSING")
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            startForeground(
                NOTIFICATION_ID,
                createNotification("Checking microphone...")
            )

            sendStatus("CHECKING MICROPHONE...")

            if (!testMicrophone()) {
                sendStatus("MICROPHONE TEST FAILED")
                stopSelf()
                return START_NOT_STICKY
            }

            sendStatus("MICROPHONE OK - STARTING MODEL...")

            detected = false

            val wakeDetector = OpenWakeWord.Builder(this)
                .setModel(OpenWakeWord.BuiltInModel.HEY_JARVIS)
                .setThreshold(0.35f)
                .setDebounceMs(2500L)
                .build()

            detector = wakeDetector

            sendStatus("WAKE MODEL START REQUESTED")

            Log.i(TAG, "Calling detector.start()")

            // IMPORTANT: Pass both named parameters.
            wakeDetector.start(
                listener = { score ->

                    if (detected) return@start

                    detected = true

                    Log.i(TAG, "HEY JARVIS DETECTED: $score")

                    sendStatus("HEY JARVIS DETECTED!")

                    // Run cleanup and UI launch on the main thread.
                    Handler(Looper.getMainLooper()).post {

                        stopDetector()

                        val launchIntent = Intent(
                            this,
                            MainActivity::class.java
                        ).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                            )
                            putExtra("AURA_START_LISTENING", true)
                        }

                        try {
                            startActivity(launchIntent)
                        } catch (e: Exception) {
                            Log.e(TAG, "Could not open AURA", e)
                            sendStatus("COULD NOT OPEN AURA")
                        }

                        stopSelf()
                    }
                },

                onStatus = { message ->
                    Log.i(TAG, "OpenWakeWord: $message")
                    sendStatus(message)
                }
            )

            Log.i(TAG, "Detector start() returned")

        } catch (e: Exception) {
            Log.e(TAG, "Wake service startup failed", e)
            stopDetector()
            sendStatus(
                "WAKE START FAILED: ${e.message ?: "UNKNOWN ERROR"}"
            )
            stopSelf()
        }

        return START_NOT_STICKY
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
                Log.e(TAG, "Microphone did not start recording")
                return false
            }

            val buffer = ShortArray(1600)

            val result = recorder.read(
                buffer,
                0,
                buffer.size,
                AudioRecord.READ_BLOCKING
            )

            Log.i(TAG, "Microphone read result: $result")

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

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun createNotification(message: String): Notification {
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
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "AURA_WAKE"

        const val ACTION_STOP =
            "com.aura.assistant.STOP_WAKE"

        const val ACTION_STATUS =
            "com.aura.assistant.WAKE_STATUS"

        const val EXTRA_STATUS = "wake_status"

        const val NOTIFICATION_ID = 8201

        const val CHANNEL_ID = "aura_voice_wake"
    }
}
