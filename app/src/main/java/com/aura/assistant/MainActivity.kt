
package com.aura.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null

    private var status by mutableStateOf("SYSTEM STANDBY")
    private var pendingFloating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        textToSpeech = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {
                textToSpeech?.language = Locale.US
            }
        }

        setContent {
            AuraScreen(
                status = status,
                onListen = { startListening() },
                onAccessibility = { openAccessibilitySettings() },
                onFloating = { enableFloatingAura() },
                onWake = { startWakeWordService() }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWakeIntent(intent)
    }

    override fun onResume() {
        super.onResume()

        if (pendingFloating) {
            pendingFloating = false

            if (Settings.canDrawOverlays(this)) {
                startFloatingService()
            }
        }

        handleWakeIntent(intent)
    }

    private fun handleWakeIntent(source: Intent?) {
        if (source?.getBooleanExtra(
                "AURA_START_LISTENING",
                false
            ) == true
        ) {
            source.removeExtra("AURA_START_LISTENING")

            window.decorView.post {
                startListening()
            }
        }
    }

    // HEY JARVIS WAKE WORD SERVICE

    private fun startWakeWordService() {

        if (checkSelfPermission(
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            status = "MICROPHONE PERMISSION REQUIRED"

            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                103
            )

            return
        }

        try {
            val serviceIntent = Intent(
                this,
                AuraWakeWordService::class.java
            )

            if (android.os.Build.VERSION.SDK_INT >= 26) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            status = "HEY JARVIS STANDBY ACTIVE"

        } catch (e: Exception) {
            android.util.Log.e(
                "AURA_WAKE",
                "Could not start wake service",
                e
            )

            status = "WAKE SERVICE FAILED"
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == 103) {
            if (
                grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            ) {
                startWakeWordService()
            } else {
                status = "MICROPHONE PERMISSION DENIED"
            }
        }
    }

    // FLOATING AURA

    private fun enableFloatingAura() {
        if (Settings.canDrawOverlays(this)) {
            startFloatingService()
        } else {
            pendingFloating = true

            val overlayIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )

            startActivity(overlayIntent)
        }
    }

    private fun startFloatingService() {
        try {
            val serviceIntent = Intent(
                this,
                AuraFloatingService::class.java
            )

            if (android.os.Build.VERSION.SDK_INT >= 26) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            status = "FLOATING AURA ACTIVE"

        } catch (e: Exception) {
            android.util.Log.e(
                "AURA",
                "Floating service error",
                e
            )

            status = "COULD NOT START FLOATING AURA"
        }
    }

    // SPEECH RECOGNITION

    private fun startListening() {

        if (checkSelfPermission(
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                101
            )

            status = "MICROPHONE PERMISSION REQUIRED"
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "VOICE RECOGNITION UNAVAILABLE"
            speak("Voice recognition is unavailable.")
            return
        }

        status = "ACTIVATING..."

        try {
            speechRecognizer?.destroy()

            speechRecognizer =
                SpeechRecognizer.createSpeechRecognizer(this)

            speechRecognizer?.setRecognitionListener(
                object : RecognitionListener {

                    override fun onReadyForSpeech(params: Bundle?) {
                        status = "LISTENING..."
                    }

                    override fun onBeginningOfSpeech() {
                        status = "HEARING YOUR VOICE..."
                    }

                    override fun onRmsChanged(rmsdB: Float) {}

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        status = "PROCESSING..."
                    }

                    override fun onError(error: Int) {
                        status = "VOICE ERROR: $error"
                    }

                    override fun onResults(results: Bundle?) {
                        val command = results?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )?.firstOrNull()

                        if (!command.isNullOrBlank()) {
                            handleCommand(command)
                        } else {
                            status = "NO COMMAND DETECTED"
                        }
                    }

                    override fun onPartialResults(results: Bundle?) {}

                    override fun onEvent(
                        eventType: Int,
                        params: Bundle?
                    ) {}
                }
            )

            val speechIntent = Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            ).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )

                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE,
                    Locale.getDefault()
                )

                putExtra(
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                    false
                )
            }

            speechRecognizer?.startListening(speechIntent)

        } catch (e: Exception) {
            android.util.Log.e(
                "AURA",
                "Listening error",
                e
            )

            status = "LISTENING ERROR"
            speak("I couldn't start listening.")
        }
    }

    // COMMAND ENGINE

    private fun handleCommand(rawCommand: String) {
        status = "COMMAND: $rawCommand"

        val command = rawCommand.trim()
        val lower = command.lowercase(Locale.ROOT)

        if (
            lower.contains("flashlight") ||
            lower.contains("torch")
        ) {
            if (checkSelfPermission(
                    Manifest.permission.CAMERA
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(Manifest.permission.CAMERA),
                    102
                )

                status = "CAMERA PERMISSION REQUIRED"

                speak(
                    "Please grant camera permission and repeat your command."
                )

                return
            }
        }

        try {
            val action = AuraCommandEngine.execute(
                this,
                command
            )

            if (action != null) {
                status = "AURA ACTION: $action"
                speak(action)
                return
            }

        } catch (e: Exception) {
            android.util.Log.e(
                "AURA",
                "Command error",
                e
            )

            status = "PHONE COMMAND ERROR"

            speak("I couldn't complete that phone command.")
            return
        }

        askAura(command)
    }

    // GEMINI AI

    private fun askAura(question: String) {
        status = "CONNECTING TO GEMINI..."

        lifecycleScope.launch {
            try {
                val answer = withContext(Dispatchers.IO) {
                    AuraApi.ask(question)
                }

                status = "AURA RESPONDING"
                speak(answer)

            } catch (e: Exception) {
                android.util.Log.e(
                    "AURA",
                    "API error",
                    e
                )

                status = "AI CONNECTION ERROR"

                speak(
                    "Sorry, I couldn't connect to my AI service."
                )
            }
        }
    }

    // ACCESSIBILITY

    private fun openAccessibilitySettings() {
        startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        )
    }

    // TEXT TO SPEECH

    private fun speak(message: String) {
        textToSpeech?.speak(
            message,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "AURA_RESPONSE"
        )
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        textToSpeech?.shutdown()
        super.onDestroy()
    }
}

// AURA MAIN SCREEN

@Composable
private fun AuraScreen(
    status: String,
    onListen: () -> Unit,
    onAccessibility: () -> Unit,
    onFloating: () -> Unit,
    onWake: () -> Unit
) {
    val background = Color(0xFF02050A)
    val blue = Color(0xFF16BFFF)
    val dimBlue = Color(0xFF31536B)

    val active =
        status == "ACTIVATING..." ||
        status == "LISTENING..." ||
        status == "HEARING YOUR VOICE..." ||
        status == "PROCESSING..." ||
        status == "CONNECTING TO GEMINI..." ||
        status == "AURA RESPONDING" ||
        status == "HEY JARVIS STANDBY ACTIVE" ||
        status.startsWith("COMMAND:") ||
        status.startsWith("AURA ACTION:")

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = blue,
            background = background,
            surface = Color(0xFF08111C)
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = 22.dp,
                        vertical = 28.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "A U R A",
                            color = Color(0xFFB8D9EE),
                            fontSize = 27.sp
                        )

                        Text(
                            "PERSONAL AI ASSISTANT",
                            color = Color(0xFF55768D),
                            fontSize = 9.sp,
                            letterSpacing = 2.sp
                        )
                    }

                    Text(
                        "● SYSTEM ONLINE",
                        color = if (active) {
                            Color(0xFF4DFFB2)
                        } else {
                            dimBlue
                        },
                        fontSize = 10.sp
                    )
                }

                Spacer(Modifier.height(28.dp))

                AuraReactor(active = active)

                Spacer(Modifier.height(12.dp))

                Text(
                    "AURA",
                    color = if (active) {
                        Color(0xFFBDEEFF)
                    } else {
                        Color(0xFF52677A)
                    },
                    fontSize = 34.sp,
                    letterSpacing = 6.sp
                )

                Text(
                    "VOICE  •  INTELLIGENCE  •  CONTROL",
                    color = Color(0xFF54748A),
                    fontSize = 9.sp,
                    letterSpacing = 1.5.sp
                )

                Spacer(Modifier.height(28.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF07111D))
                        .border(
                            1.dp,
                            if (active) {
                                blue.copy(alpha = 0.8f)
                            } else {
                                Color(0xFF203448)
                            },
                            RoundedCornerShape(18.dp)
                        )
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        status,
                        color = if (active) {
                            blue
                        } else {
                            Color(0xFF7892A5)
                        },
                        fontSize = 14.sp,
                        letterSpacing = 2.sp
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        if (active) {
                            "AURA IS ACTIVE"
                        } else {
                            "TAP TO SPEAK"
                        },
                        color = if (active) {
                            Color(0xFFBDEEFF)
                        } else {
                            Color(0xFF718DA3)
                        },
                        fontSize = 17.sp
                    )
                }

                Spacer(Modifier.height(18.dp))

                Button(
                    onClick = onListen,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF075B8B)
                    )
                ) {
                    Text(
                        "◉   TALK TO AURA",
                        fontSize = 15.sp,
                        letterSpacing = 2.sp
                    )
                }

                Spacer(Modifier.height(12.dp))

                // HEY JARVIS ACTIVATION BUTTON

                Button(
                    onClick = onWake,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF063D55)
                    )
                ) {
                    Text(
                        "✦   ACTIVATE HEY JARVIS",
                        fontSize = 14.sp,
                        letterSpacing = 1.5.sp
                    )
                }

                Spacer(Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onFloating,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        "ENABLE FLOATING AURA",
                        letterSpacing = 1.sp
                    )
                }

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onAccessibility,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        "ENABLE PHONE CONTROL",
                        letterSpacing = 1.sp
                    )
                }

                Spacer(Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatusItem(
                        title = "AI CORE",
                        value = if (active) {
                            "ACTIVE"
                        } else {
                            "STANDBY"
                        },
                        active = active
                    )

                    StatusItem(
                        title = "VOICE",
                        value = if (
                            status == "LISTENING..." ||
                            status == "HEARING YOUR VOICE..."
                        ) {
                            "LISTENING"
                        } else if (
                            status == "HEY JARVIS STANDBY ACTIVE"
                        ) {
                            "WAKE READY"
                        } else {
                            "READY"
                        },
                        active = active
                    )
                }

                Spacer(Modifier.height(24.dp))

                Text(
                    "AURA  /  POWERED BY GEMINI",
                    color = Color(0xFF526C80),
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp
                )
            }
        }
    }
}

// STATUS DISPLAY

@Composable
private fun StatusItem(
    title: String,
    value: String,
    active: Boolean
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF08131F))
            .border(
                1.dp,
                Color(0xFF1C3448),
                RoundedCornerShape(10.dp)
            )
            .padding(
                horizontal = 18.dp,
                vertical = 12.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            title,
            color = Color(0xFF7894A9),
            fontSize = 10.sp
        )

        Text(
            value,
            color = if (active) {
                Color(0xFF42DFFF)
            } else {
                Color(0xFF60788B)
            },
            fontSize = 12.sp
        )
    }
}

// HOLOGRAPHIC ARC REACTOR

@Composable
private fun AuraReactor(active: Boolean) {

    val transition = rememberInfiniteTransition(
        label = "aura reactor"
    )

    val pulse by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (active) 650 else 1800,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "reactor pulse"
    )

    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (active) 2500 else 10000,
                easing = LinearEasing
            )
        ),
        label = "reactor rotation"
    )

    val blue = Color(0xFF16BFFF)
    val bright = Color(0xFFBDEFFF)

    Canvas(
        modifier = Modifier.size(290.dp)
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = size.minDimension * 0.46f

        val glowAlpha = if (active) {
            0.8f * pulse
        } else {
            0.10f
        }

        val veinAlpha = if (active) {
            0.9f * pulse
        } else {
            0.07f
        }

        // Soft reactor glow

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    blue.copy(
                        alpha = if (active) 0.30f else 0.035f
                    ),
                    blue.copy(
                        alpha = if (active) 0.10f else 0.015f
                    ),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = radius * 1.25f
            ),
            radius = radius * 1.25f,
            center = Offset(cx, cy)
        )

        // Branching electric veins

        for (i in 0 until 12) {

            val angle = Math.toRadians(
                (i * 30.0) + rotation / 5.0
            )

            val sign = if (i % 2 == 0) 1f else -1f

            val start = Offset(cx, cy)

            val p1 = Offset(
                cx + cos(angle).toFloat() * radius * 0.55f,
                cy + sin(angle).toFloat() * radius * 0.55f
            )

            val p2 = Offset(
                cx + cos(angle + sign * 0.12).toFloat() * radius * 0.78f,
                cy + sin(angle + sign * 0.12).toFloat() * radius * 0.78f
            )

            val p3 = Offset(
                cx + cos(angle + sign * 0.05).toFloat() * radius,
                cy + sin(angle + sign * 0.05).toFloat() * radius
            )

            val vein = Path().apply {
                moveTo(start.x, start.y)
                lineTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
            }

            drawPath(
                path = vein,
                color = blue.copy(
                    alpha = veinAlpha * 0.35f
                ),
                style = Stroke(
                    width = if (active) {
                        7.dp.toPx()
                    } else {
                        3.dp.toPx()
                    },
                    cap = StrokeCap.Round
                )
            )

            drawPath(
                path = vein,
                color = blue.copy(alpha = veinAlpha),
                style = Stroke(
                    width = if (active) {
                        1.8.dp.toPx()
                    } else {
                        0.7.dp.toPx()
                    },
                    cap = StrokeCap.Round
                )
            )

            // Small electric branches

            val branch = Path().apply {
                moveTo(p1.x, p1.y)

                lineTo(
                    cx + cos(angle + sign * 0.55).toFloat() * radius * 0.85f,
                    cy + sin(angle + sign * 0.55).toFloat() * radius * 0.85f
                )
            }

            drawPath(
                path = branch,
                color = blue.copy(
                    alpha = veinAlpha * 0.8f
                ),
                style = Stroke(
                    width = 1.3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            )
        }

        // Outer reactor ring

        drawCircle(
            color = blue.copy(alpha = glowAlpha),
            radius = radius * 0.91f,
            style = Stroke(width = 2.dp.toPx())
        )

        // Rotating segmented rings

        for (i in 0 until 4) {
            drawArc(
                color = blue.copy(
                    alpha = if (active) {
                        0.9f * pulse
                    } else {
                        0.18f
                    }
                ),
                startAngle = rotation + i * 90f,
                sweepAngle = 55f,
                useCenter = false,
                topLeft = Offset(
                    cx - radius * (0.78f - i * 0.12f),
                    cy - radius * (0.78f - i * 0.12f)
                ),
                size = androidx.compose.ui.geometry.Size(
                    radius * (1.56f - i * 0.24f),
                    radius * (1.56f - i * 0.24f)
                ),
                style = Stroke(width = 3.dp.toPx())
            )
        }

        // Inner metallic ring

        drawCircle(
            color = Color(0xFF54778C).copy(
                alpha = if (active) 0.8f else 0.35f
            ),
            radius = radius * 0.48f,
            style = Stroke(width = 5.dp.toPx())
        )

        drawCircle(
            color = blue.copy(alpha = glowAlpha),
            radius = radius * 0.34f,
            style = Stroke(width = 3.dp.toPx())
        )

        // Bright central core

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(
                        alpha = if (active) 1f else 0.25f
                    ),
                    bright.copy(
                        alpha = if (active) 0.95f else 0.12f
                    ),
                    blue.copy(alpha = glowAlpha),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = radius * 0.4f
            ),
            radius = radius * 0.4f,
            center = Offset(cx, cy)
        )

        drawCircle(
            color = bright.copy(
                alpha = if (active) 0.95f else 0.18f
            ),
            radius = radius * 0.13f * pulse,
            center = Offset(cx, cy)
        )
    }
}
