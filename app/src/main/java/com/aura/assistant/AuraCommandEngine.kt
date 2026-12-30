
package com.aura.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import java.util.Locale

object AuraCommandEngine {

    fun execute(context: Context, rawCommand: String): String? {

        val command = rawCommand
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Accessibility controls
        AuraAccessibilityService.runCommand(command)?.let {
            return it
        }

        // Flashlight
        if (command.contains("flashlight") ||
            command.contains("torch")) {
            return controlFlashlight(context, command)
        }

        // Camera
        if (command in listOf(
                "open camera",
                "launch camera",
                "take a photo",
                "start camera"
            )) {
            return try {
                context.startActivity(
                    Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                "Opening camera."
            } catch (e: Exception) {
                "I couldn't open the camera."
            }
        }

        // Alarm
        if (command.contains("set alarm") ||
            command.contains("create alarm")) {
            return setAlarm(context, command)
        }

        // Wi-Fi settings
        if (command.contains("wifi")) {
            return openSettings(
                context,
                Settings.ACTION_WIFI_SETTINGS,
                "Opening Wi-Fi settings."
            )
        }

        // Bluetooth settings
        if (command.contains("bluetooth")) {
            return openSettings(
                context,
                Settings.ACTION_BLUETOOTH_SETTINGS,
                "Opening Bluetooth settings."
            )
        }

        // Display settings
        if (command.contains("brightness") ||
            command.contains("display settings")) {
            return openSettings(
                context,
                Settings.ACTION_DISPLAY_SETTINGS,
                "Opening display settings."
            )
        }

        val audio = context.getSystemService(
            Context.AUDIO_SERVICE
        ) as AudioManager

        // Volume up
        if (command.contains("increase volume") ||
            command.contains("volume up")) {

            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_RAISE,
                AudioManager.FLAG_SHOW_UI
            )

            return "Increasing volume."
        }

        // Volume down
        if (command.contains("decrease volume") ||
            command.contains("volume down")) {

            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )

            return "Decreasing volume."
        }

        // Open installed apps
        val appName = when {
            command.startsWith("please open ") ->
                command.removePrefix("please open ")

            command.startsWith("can you open ") ->
                command.removePrefix("can you open ")

            command.startsWith("could you open ") ->
                command.removePrefix("could you open ")

            command.startsWith("open ") ->
                command.removePrefix("open ")

            command.startsWith("launch ") ->
                command.removePrefix("launch ")

            command.startsWith("start ") ->
                command.removePrefix("start ")

            else -> null
        }

        if (!appName.isNullOrBlank()) {
            return openApp(context, appName.trim())
        }

        return null
    }

    private fun openSettings(
        context: Context,
        action: String,
        message: String
    ): String {
        return try {
            context.startActivity(
                Intent(action).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                )
            )
            message
        } catch (e: Exception) {
            "I couldn't open that setting."
        }
    }

    private fun controlFlashlight(
        context: Context,
        command: String
    ): String {

        if (context.checkSelfPermission(
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED) {
            return "Please grant AURA camera permission first."
        }

        return try {
            val manager = context.getSystemService(
                Context.CAMERA_SERVICE
            ) as CameraManager

            val cameraId = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(
                    CameraCharacteristics.FLASH_INFO_AVAILABLE
                ) == true
            } ?: return "No flashlight was found."

            val turnOff = command.contains("off")

            manager.setTorchMode(cameraId, !turnOff)

            if (turnOff) {
                "Flashlight turned off."
            } else {
                "Flashlight turned on."
            }

        } catch (e: Exception) {
            "I couldn't control the flashlight."
        }
    }

    private fun setAlarm(
        context: Context,
        command: String
    ): String {

        val match = Regex(
            """(\d{1,2})(?::(\d{2}))?\s*(am|pm)?"""
        ).find(command)
            ?: return "Say a time, for example, set alarm for 6 AM."

        var hour = match.groupValues[1].toIntOrNull()
            ?: return "Invalid alarm time."

        val minute = match.groupValues[2]
            .ifBlank { "0" }.toIntOrNull()
            ?: return "Invalid alarm minutes."

        val period = match.groupValues[3]

        if (hour !in 1..12 || minute !in 0..59) {
            return "Please say a valid alarm time."
        }

        if (period == "pm" && hour != 12) hour += 12
        if (period == "am" && hour == 12) hour = 0

        return try {
            context.startActivity(
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )

            "Opening alarm creation. Please confirm the alarm."

        } catch (e: Exception) {
            "I couldn't open the alarm app."
        }
    }

    private fun openApp(
        context: Context,
        appName: String
    ): String {

        return try {
            val manager = context.packageManager

            val apps = manager.getInstalledApplications(
                PackageManager.GET_META_DATA
            )

            val app = apps.firstOrNull {
                manager.getApplicationLabel(it)
                    .toString()
                    .equals(appName, ignoreCase = true)
            } ?: apps.firstOrNull {
                manager.getApplicationLabel(it)
                    .toString()
                    .contains(appName, ignoreCase = true)
            } ?: return "I couldn't find $appName on your phone."

            val launchIntent =
                manager.getLaunchIntentForPackage(app.packageName)
                    ?: return "I couldn't launch $appName."

            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
            )

            context.startActivity(launchIntent)

            "Opening $appName."

        } catch (e: Exception) {
            "I couldn't open $appName."
        }
    }
}
