
package com.aura.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import android.net.Uri
import android.provider.Settings
import kotlin.math.abs

class AuraFloatingService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubble: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onCreate() {
        super.onCreate()

        createNotificationChannel()
        startForeground(7001, createNotification())

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        showBubble()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "aura_floating",
                "AURA Floating Assistant",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, "aura_floating")
        } else {
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("AURA is ready")
            .setContentText("Tap the floating AURA icon to speak.")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
    }

    private fun showBubble() {
        if (bubble != null) return

        val view = TextView(this).apply {
            text = "A"
            textSize = 27f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER

            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(0, 91, 160))
                setStroke(3, Color.rgb(40, 191, 255))
            }

            elevation = 12f
        }

        val layoutParams = WindowManager.LayoutParams(
            dp(64),
            dp(64),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(220)
        }

        view.setOnTouchListener(object :
            android.view.View.OnTouchListener {

            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var moved = false

            override fun onTouch(
                v: android.view.View?,
                event: MotionEvent
            ): Boolean {

                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = layoutParams.x
                        startY = layoutParams.y
                        touchX = event.rawX
                        touchY = event.rawY
                        moved = false
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()

                        if (abs(dx) > dp(5) || abs(dy) > dp(5)) {
                            moved = true
                        }

                        if (moved) {
                            layoutParams.x = startX + dx
                            layoutParams.y = startY + dy

                            try {
                                windowManager.updateViewLayout(
                                    view,
                                    layoutParams
                                )
                            } catch (_: Exception) {}
                        }

                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            openAura()
                        }
                        return true
                    }
                }

                return true
            }
        })

        try {
            windowManager.addView(view, layoutParams)
            bubble = view
            params = layoutParams
        } catch (e: Exception) {
            android.util.Log.e("AURA", "Bubble error", e)
        }
    }

    private fun openAura() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra("AURA_START_LISTENING", true)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }

        startActivity(intent)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        bubble?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
        }

        bubble = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
