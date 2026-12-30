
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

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
                onFloating = { enableFloatingAura() }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()

        if (pendingFloating) {
            pendingFloating = false

            if (Settings.canDrawOverlays(this)) {
                startFloatingService()
            }
        }

        if (intent?.getBooleanExtra(
                "AURA_START_LISTENING", false
            ) == true) {

            intent.removeExtra("AURA_START_LISTENING")

            window.decorView.post {
                startListening()
            }
        }
    }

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
            android.util.Log.e("AURA", "Floating service error", e)
            status = "COULD NOT START FLOATING AURA"
        }
    }

    private fun startListening() {

        if (checkSelfPermission(
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED) {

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
            android.util.Log.e("AURA", "Listening error", e)
            status = "LISTENING ERROR"
            speak("I couldn't start listening.")
        }
    }

    private fun handleCommand(rawCommand: String) {
        status = "COMMAND: $rawCommand"

        val command = rawCommand.trim()
        val lower = command.lowercase(Locale.ROOT)

        if (lower.contains("flashlight") ||
            lower.contains("torch")) {

            if (checkSelfPermission(
                    Manifest.permission.CAMERA
                ) != PackageManager.PERMISSION_GRANTED) {

                requestPermissions(
                    arrayOf(Manifest.permission.CAMERA),
                    102
                )

                status = "CAMERA PERMISSION REQUIRED"
                speak("Please grant camera permission and repeat your command.")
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
            android.util.Log.e("AURA", "Command error", e)
            status = "PHONE COMMAND ERROR"
            speak("I couldn't complete that phone command.")
            return
        }

        askAura(command)
    }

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
                android.util.Log.e("AURA", "API error", e)
                status = "AI CONNECTION ERROR"
                speak("Sorry, I couldn't connect to my AI service.")
            }
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        )
    }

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

@Composable
private fun AuraScreen(
    status: String,
    onListen: () -> Unit,
    onAccessibility: () -> Unit,
    onFloating: () -> Unit
) {
    val background = Color(0xFF030811)
    val blue = Color(0xFF28BFFF)

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = blue,
            background = background,
            surface = Color(0xFF0B1725)
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "A U R A",
                    color = blue,
                    fontSize = 32.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "PERSONAL AI COMMAND SYSTEM",
                    color = Color.LightGray,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(42.dp))

                Canvas(modifier = Modifier.size(220.dp)) {
                    drawCircle(
                        color = blue.copy(alpha = 0.12f),
                        radius = size.minDimension * 0.48f
                    )

                    drawCircle(
                        color = blue,
                        radius = size.minDimension * 0.43f,
                        style = Stroke(width = 3.dp.toPx())
                    )

                    drawCircle(
                        color = Color(0xFFB8E9FF),
                        radius = size.minDimension * 0.29f,
                        style = Stroke(width = 2.dp.toPx())
                    )

                    drawCircle(
                        color = blue.copy(alpha = 0.7f),
                        radius = size.minDimension * 0.14f
                    )
                }

                Spacer(modifier = Modifier.height(36.dp))

                Text(
                    text = status,
                    color = blue,
                    fontSize = 13.sp
                )

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = onListen,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF087FC0)
                    )
                ) {
                    Text("TALK TO AURA")
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onFloating,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Text("ENABLE FLOATING AURA")
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onAccessibility,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("ENABLE PHONE CONTROL")
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = "VOICE • INTELLIGENCE • CONTROL",
                    color = Color.Gray,
                    fontSize = 10.sp
                )
            }
        }
    }
}
