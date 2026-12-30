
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

        // Remove wake phrase and assistant name
        val cleanCommand = command
            .removePrefix("hey aura ")
            .removePrefix("aura ")
            .trim()

        // App opening FIRST
        val prefixes = listOf(
            "please open ",
            "can you open ",
            "could you open ",
            "open ",
            "launch ",
            "start ",
            "run "
        )

        for (prefix in prefixes) {
            if (cleanCommand.startsWith(prefix)) {
                val appName = cleanCommand
                    .removePrefix(prefix)
                    .trim()

                if (appName.isNotBlank()) {
                    return openApp(context, appName)
                }
            }
        }

        // Accessibility commands
        AuraAccessibilityService.runCommand(cleanCommand)?.let {
            return it
        }

        // Flashlight
        if (cleanCommand.contains("flashlight") ||
            cleanCommand.contains("torch")) {
            return controlFlashlight(context, cleanCommand)
        }

        // Camera
        if (cleanCommand == "open camera" ||
            cleanCommand == "take a photo") {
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
        if (cleanCommand.contains("set alarm") ||
            cleanCommand.contains("create alarm")) {
            return setAlarm(context, cleanCommand)
        }

        // Wi-Fi
        if (cleanCommand.contains("wifi")) {
            return openSettings(
                context,
                Settings.ACTION_WIFI_SETTINGS,
                "Opening Wi-Fi settings."
            )
        }

        // Bluetooth
        if (cleanCommand.contains("bluetooth")) {
            return openSettings(
                context,
                Settings.ACTION_BLUETOOTH_SETTINGS,
                "Opening Bluetooth settings."
            )
        }

        // Display
        if (cleanCommand.contains("brightness") ||
            cleanCommand.contains("display settings")) {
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
        if (cleanCommand.contains("volume up") ||
            cleanCommand.contains("increase volume")) {

            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_RAISE,
                AudioManager.FLAG_SHOW_UI
            )

            return "Increasing volume."
        }

        // Volume down
        if (cleanCommand.contains("volume down") ||
            cleanCommand.contains("decrease volume")) {

            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )

            return "Decreasing volume."
        }

        return null
    }

    private fun openApp(
        context: Context,
        requestedName: String
    ): String {

        val manager = context.packageManager

        return try {
            val apps = manager.getInstalledApplications(
                PackageManager.GET_META_DATA
            )

            val app = apps.firstOrNull {
                manager.getApplicationLabel(it)
                    .toString()
                    .equals(requestedName, ignoreCase = true)
            } ?: apps.firstOrNull {
                manager.getApplicationLabel(it)
                    .toString()
                    .contains(requestedName, ignoreCase = true)
            }

            if (app == null) {
                return "I couldn't find $requestedName. Please check if it is installed."
            }

            val launchIntent =
                manager.getLaunchIntentForPackage(app.packageName)

            if (launchIntent == null) {
                return "I couldn't launch $requestedName."
            }

            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
            )

            context.startActivity(launchIntent)

            "Opening ${manager.getApplicationLabel(app)}."

        } catch (e: Exception) {
            android.util.Log.e(
                "AURA",
                "App opening error",
                e
            )

            "I couldn't open $requestedName."
        }
    }

    private fun controlFlashlight(
        context: Context,
        command: String
    ): String {

        if (context.checkSelfPermission(
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED) {
            return "Please grant camera permission first."
        }

        return try {
            val manager = context.getSystemService(
                Context.CAMERA_SERVICE
            ) as CameraManager

            val cameraId = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(
                    CameraCharacteristics.FLASH_INFO_AVAILABLE
                ) == true
            } ?: return "No flashlight found."

            val off = command.contains("off")

            manager.setTorchMode(cameraId, !off)

            if (off) {
                "Flashlight turned off."
            } else {
                "Flashlight turned on."
            }

        } catch (e: Exception) {
            "I couldn't control the flashlight."
        }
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
            "I couldn't open those settings."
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
            ?: return "Invalid minutes."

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

            "Opening alarm creation."

        } catch (e: Exception) {
            "I couldn't open the alarm app."
        }
    }
}
