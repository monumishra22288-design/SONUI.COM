
package com.aura.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val DeepBlack = Color(0xFF03070D)
private val Neon = Color(0xFF20BFFF)
private val Silver = Color(0xFFB9C8D6)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null

    private var status by mutableStateOf("SYSTEM STANDBY")

    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                listen()
            } else {
                status = "MICROPHONE PERMISSION DENIED"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)

        setContent {
            AuraScreen(
                status = status,
                onListen = { listen() },
                onStartBackground = { startListeningService() }
            )
        }
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
        }
    }

    private fun speak(message: String) {
        tts?.speak(
            message,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "aura_reply"
        )
    }

    private fun listen() {

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "SPEECH RECOGNITION UNAVAILABLE"
            speak("Speech recognition is unavailable.")
            return
        }

        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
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

        status = "LISTENING..."

        recognizer?.setRecognitionListener(object : RecognitionListener {

            override fun onResults(results: Bundle?) {

                val question = results
                    ?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )
                    ?.firstOrNull()
                    .orEmpty()

                if (question.isBlank()) {
                    status = "NO SPEECH DETECTED"
                    return
                }

                askAura(question)
            }

            override fun onError(error: Int) {
                status = "LISTENING ERROR"
                speak("I couldn't hear you. Please try again.")
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        recognizer?.startListening(intent)
    }

    private fun askAura(question: String) {

        status = "THINKING..."

        lifecycleScope.launch {

            try {

                val answer = withContext(Dispatchers.IO) {
                    AuraApi.ask(question)
                }

                status = "AURA RESPONDING"
                speak(answer)

            } catch (e: Exception) {

                status = "CONNECTION ERROR"

                val errorMessage = e.message
                    ?: "Unknown error"

                speak("Sorry, I couldn't connect to my AI service.")

                android.util.Log.e(
                    "AURA",
                    "AI request failed",
                    e
                )
            }
        }
    }

    private fun startListeningService() {

        val intent = Intent(
            this,
            AuraListeningService::class.java
        )

        try {
            ContextCompat.startForegroundService(this, intent)
            status = "BACKGROUND SERVICE REQUESTED"
            speak("Background service requested.")
        } catch (e: Exception) {
            status = "SERVICE ERROR"
            speak("Background service could not start.")
        }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun AuraScreen(
    status: String,
    onListen: () -> Unit,
    onStartBackground: () -> Unit
) {

    val infinite = rememberInfiniteTransition(label = "reactor")

    val pulse by infinite.animateFloat(
        0.82f,
        1.08f,
        infiniteRepeatable(
            tween(1500, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "pulse"
    )

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = DeepBlack,
            surface = Color(0xFF091522),
            primary = Neon,
            onBackground = Color.White
        )
    ) {

        Column(
            Modifier
                .fillMaxSize()
                .background(DeepBlack)
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {

            Column(horizontalAlignment = Alignment.CenterHorizontally) {

                Text(
                    "A U R A",
                    color = Neon,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 9.sp
                )

                Text(
                    "PERSONAL INTELLIGENCE SYSTEM",
                    color = Silver,
                    fontSize = 10.sp,
                    letterSpacing = 2.sp
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {

                Canvas(Modifier.size(250.dp)) {

                    val c = center
                    val base = size.minDimension / 2

                    for (i in 0..4) {

                        val radius =
                            base * (0.34f + i * 0.13f) * pulse

                        drawCircle(
                            Neon.copy(alpha = 0.18f + i * 0.09f),
                            radius,
                            c,
                            style = Stroke(
                                width = if (i == 4) {
                                    2.dp.toPx()
                                } else {
                                    1.dp.toPx()
                                }
                            )
                        )
                    }

                    drawCircle(
                        Neon.copy(alpha = 0.13f),
                        base * 0.29f,
                        c
                    )

                    drawCircle(
                        Neon,
                        base * 0.22f,
                        c,
                        style = Stroke(3.dp.toPx())
                    )

                    drawCircle(
                        Color.White.copy(alpha = 0.8f),
                        base * 0.07f,
                        c
                    )

                    for (i in 0 until 12) {

                        val angle =
                            Math.toRadians((i * 30).toDouble())

                        val p1 = Offset(
                            c.x + (base * 0.79f *
                                kotlin.math.cos(angle)).toFloat(),
                            c.y + (base * 0.79f *
                                kotlin.math.sin(angle)).toFloat()
                        )

                        val p2 = Offset(
                            c.x + (base * 0.92f *
                                kotlin.math.cos(angle)).toFloat(),
                            c.y + (base * 0.92f *
                                kotlin.math.sin(angle)).toFloat()
                        )

                        drawLine(
                            Silver.copy(alpha = 0.75f),
                            p1,
                            p2,
                            2.dp.toPx(),
                            StrokeCap.Round
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    status,
                    color = Neon,
                    letterSpacing = 3.sp,
                    fontSize = 12.sp
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Button(
                    onClick = onListen,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("TAP TO SPEAK")
                }

                OutlinedButton(
                    onClick = onStartBackground,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "ENABLE BACKGROUND SERVICE",
                        color = Silver
                    )
                }

                Text(
                    "AURA AI • VOICE INTERACTION",
                    color = Silver,
                    fontSize = 10.sp
                )
            }
        }
    }
}
