
package com.aura.assistant

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

object ShizukuManager {

    private const val REQUEST_CODE = 1001

    private var initialized = false
    private var statusCallback: ((String) -> Unit)? = null

    private fun updateStatus(message: String) {
        statusCallback?.invoke(message)
    }

    private val binderReceivedListener =
        Shizuku.OnBinderReceivedListener {
            updateStatus("Shizuku connected")

            checkPermission()
        }

    private val binderDeadListener =
        Shizuku.OnBinderDeadListener {
            updateStatus("Shizuku disconnected")
        }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener {
                requestCode, grantResult ->

            if (requestCode != REQUEST_CODE) return@OnRequestPermissionResultListener

            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                updateStatus("Shizuku permission granted")
            } else {
                updateStatus("Shizuku permission denied")
            }
        }

    /**
     * Initialize Shizuku connection.
     * Call this from MainActivity.
     */
    fun connect(onStatusChanged: (String) -> Unit) {

        statusCallback = onStatusChanged

        if (!initialized) {
            initialized = true

            Shizuku.addBinderReceivedListenerSticky(
                binderReceivedListener
            )

            Shizuku.addBinderDeadListener(
                binderDeadListener
            )

            Shizuku.addRequestPermissionResultListener(
                permissionResultListener
            )
        }

        if (Shizuku.pingBinder()) {
            updateStatus("Shizuku connected")
            checkPermission()
        } else {
            updateStatus("Waiting for Shizuku...")
        }
    }

    /**
     * Check whether AURA has Shizuku permission.
     */
    fun checkPermission() {

        if (!Shizuku.pingBinder()) {
            updateStatus("Shizuku is not running")
            return
        }

        try {
            if (Shizuku.isPreV11()) {
                updateStatus("Shizuku version unsupported")
                return
            }

            if (
                Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED
            ) {
                updateStatus("Shizuku permission granted")
            } else {
                updateStatus("Shizuku connected - permission needed")
            }

        } catch (e: Exception) {
            updateStatus("Permission check failed: ${e.message}")
        }
    }

    /**
     * Ask the user to grant AURA Shizuku permission.
     */
    fun requestPermission() {

        if (!Shizuku.pingBinder()) {
            updateStatus("Start Shizuku first")
            return
        }

        try {
            if (
                Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED
            ) {
                updateStatus("Shizuku permission already granted")
                return
            }

            Shizuku.requestPermission(REQUEST_CODE)

            updateStatus("Waiting for Shizuku approval...")

        } catch (e: Exception) {
            updateStatus("Permission request failed: ${e.message}")
        }
    }

    /**
     * Check whether AURA can use Shizuku.
     */
    fun isConnected(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (e: Exception) {
            false
        }
    }

    fun hasPermission(): Boolean {
        return try {
            Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Remove listeners when no longer needed.
     */
    fun release() {
        if (initialized) {
            Shizuku.removeBinderReceivedListener(
                binderReceivedListener
            )

            Shizuku.removeBinderDeadListener(
                binderDeadListener
            )

            Shizuku.removeRequestPermissionResultListener(
                permissionResultListener
            )

            initialized = false
        }

        statusCallback = null
    }
}
