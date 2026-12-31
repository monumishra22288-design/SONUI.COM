
package com.aura.assistant

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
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
import androidx.compose.ui.graphics.*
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

    companion object {
        private const val TAG = "AURA"
        private const val PREFS = "aura_preferences"
        private const val KEY_WAKE_ENABLED = "wake_mode_enabled"
        private const val EXTRA_WAKE_LISTENING = "AURA_START_LISTENING"
        private const val REARM_DELAY = 1200L
    }

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null

    private var listening = false
    private var ttsReady = false
    private var wakeModeEnabled = false
    private var pendingFloating = false
    private var speechSession = 0

    private val mainHandler = Handler(Looper.getMainLooper())

    private var status by mutableStateOf("SYSTEM STANDBY")

    private val preferences by lazy {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    private val wakeStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val message = intent?.getStringExtra(
                AuraWakeWordService.EXTRA_STATUS
            ) ?: return

            Log.i("AURA_WAKE", "Service status: $message")
            status = message
        }
    }

    private val wakeMicPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                startWakeWordService()
            } else {
                status = "MICROPHONE PERMISSION DENIED"
            }
        }

    private val speechMicPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                startListening()
            } else {
                status = "MICROPHONE PERMISSION DENIED"
                rearmWakeWord()
            }
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                status = "CAMERA PERMISSION GRANTED"
                speak("Camera permission granted. Please repeat your command.")
            } else {
                status = "CAMERA PERMISSION DENIED"
                speak("Camera permission is required for flashlight control.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        wakeModeEnabled = preferences.getBoolean(
            KEY_WAKE_ENABLED,
            false
        )

        if (wakeModeEnabled) {
            status = "WAKE MODE SAVED - TAP ACTIVATE"
        }

        textToSpeech = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {

                val languageResult =
                    textToSpeech?.setLanguage(Locale.US)

                ttsReady =
                    languageResult != TextToSpeech.LANG_MISSING_DATA &&
                    languageResult != TextToSpeech.LANG_NOT_SUPPORTED

                if (ttsReady) {
                    textToSpeech?.setOnUtteranceProgressListener(
                        object : UtteranceProgressListener() {

                            override fun onStart(utteranceId: String?) {
                                if (utteranceId == "AURA_RESPONSE") {
                                    runOnUiThread {
                                        status = "AURA SPEAKING..."
                                    }
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                if (utteranceId == "AURA_RESPONSE") {
                                    runOnUiThread {
                                        status = "HEY JARVIS STANDBY ACTIVE"
                                        rearmWakeWord()
                                    }
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                if (utteranceId == "AURA_RESPONSE") {
                                    runOnUiThread {
                                        status = "VOICE RESPONSE ERROR"
                                        rearmWakeWord()
                                    }
                                }
                            }
                        }
                    )
                } else {
                    Log.e(TAG, "English TTS voice unavailable")
                }
            } else {
                Log.e(TAG, "TTS initialization failed")
            }
        }

        setContent {
            AuraScreen(
                status = status,
                onListen = { startListening() },
                onAccessibility = { openAccessibilitySettings() },
                onFloating = { enableFloatingAura() },
                onWake = { startWakeWordService() },
                onStopWake = { stopWakeMode() }
            )
        }

        handleWakeIntent(intent)
    }

    override fun onStart() {
        super.onStart()

        val filter = IntentFilter(
            AuraWakeWordService.ACTION_STATUS
        )

        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(
                    wakeStatusReceiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED
                )
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(wakeStatusReceiver, filter)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Receiver registration failed", e)
        }
    }

    override fun onStop() {
        try {
            unregisterReceiver(wakeStatusReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Receiver cleanup error", e)
        }

        super.onStop()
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
        if (
            source?.getBooleanExtra(
                EXTRA_WAKE_LISTENING,
                false
            ) == true
        ) {
            source.removeExtra(EXTRA_WAKE_LISTENING)

            mainHandler.postDelayed({
                startListening()
            }, 350L)
        }
    }

    // START CONTINUOUS WAKE MODE

    private fun startWakeWordService() {

        if (
            checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            status = "MICROPHONE PERMISSION REQUIRED"
            wakeMicPermissionLauncher.launch(
                Manifest.permission.RECORD_AUDIO
            )
            return
        }

        stopListening()

        try {
            speechRecognizer?.destroy()
            speechRecognizer = null

            wakeModeEnabled = true

            preferences.edit()
                .putBoolean(KEY_WAKE_ENABLED, true)
                .apply()

            status = "STARTING HEY JARVIS..."

            val serviceIntent = Intent(
                this,
                AuraWakeWordService::class.java
            )

            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

        } catch (e: Exception) {
            Log.e(TAG, "Could not start wake service", e)
            status = "WAKE SERVICE FAILED"
        }
    }

    private fun pauseWakeWord() {
        if (!wakeModeEnabled) return

        try {
            val intent = Intent(
                this,
                AuraWakeWordService::class.java
            ).apply {
                action = AuraWakeWordService.ACTION_PAUSE
            }

            startService(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Could not pause wake service", e)
        }
    }

    private fun rearmWakeWord() {
        if (!wakeModeEnabled) return

        mainHandler.removeCallbacksAndMessages(
            REARM_TOKEN
        )

        mainHandler.postAtTime(
            {
                if (wakeModeEnabled && !listening) {
                    try {
                        val intent = Intent(
                            this,
                            AuraWakeWordService::class.java
                        ).apply {
                            action = AuraWakeWordService.ACTION_REARM
                        }

                        if (Build.VERSION.SDK_INT >= 26) {
                            startForegroundService(intent)
                        } else {
                            startService(intent)
                        }

                        status = "HEY JARVIS STANDBY ACTIVE"

                    } catch (e: Exception) {
                        Log.e(TAG, "Wake rearm failed", e)
                        status = "WAKE RESTART FAILED"
                    }
                }
            },
            REARM_TOKEN,
            android.os.SystemClock.uptimeMillis() + REARM_DELAY
        )
    }

    private val REARM_TOKEN = Any()

    private fun stopWakeMode() {
        wakeModeEnabled = false

        preferences.edit()
            .putBoolean(KEY_WAKE_ENABLED, false)
            .apply()

        mainHandler.removeCallbacksAndMessages(REARM_TOKEN)

        try {
            val intent = Intent(
                this,
                AuraWakeWordService::class.java
            ).apply {
                action = AuraWakeWordService.ACTION_STOP
            }

            startService(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Could not stop wake service", e)
            stopService(
                Intent(this, AuraWakeWordService::class.java)
            )
        }

        status = "WAKE MODE OFF"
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

            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            status = "FLOATING AURA ACTIVE"

        } catch (e: Exception) {
            Log.e(TAG, "Floating service error", e)
            status = "COULD NOT START FLOATING AURA"
        }
    }

    // SPEECH RECOGNITION

    private fun startListening() {

        if (
            checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            status = "MICROPHONE PERMISSION REQUIRED"
            speechMicPermissionLauncher.launch(
                Manifest.permission.RECORD_AUDIO
            )
            return
        }

        mainHandler.removeCallbacksAndMessages(REARM_TOKEN)

        // Pause wake detection but keep its foreground service alive.
        pauseWakeWord()

        stopListening()

        speechSession++
        val thisSession = speechSession

        status = "PREPARING MICROPHONE..."

        mainHandler.postDelayed({
            if (thisSession == speechSession) {
                startSpeechRecognition(thisSession)
            }
        }, 650L)
    }

    private fun startSpeechRecognition(session: Int) {

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "VOICE RECOGNITION UNAVAILABLE"
            speak("Voice recognition is unavailable.")
            return
        }

        status = "ACTIVATING..."

        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)

            speechRecognizer?.setRecognitionListener(
                object : RecognitionListener {

                    override fun onReadyForSpeech(params: Bundle?) {
                        if (session != speechSession) return
                        listening = true
                        status = "LISTENING..."
                    }

                    override fun onBeginningOfSpeech() {
                        if (session != speechSession) return
                        status = "HEARING YOUR VOICE..."
                    }

                    override fun onRmsChanged(rmsdB: Float) {}

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        if (session != speechSession) return
                        status = "PROCESSING..."
                    }

                    override fun onError(error: Int) {
                        if (session != speechSession) return

                        listening = false

                        Log.e(TAG, "Speech error: $error")

                        status = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH ->
                                "NO MATCH - SPEAK CLEARLY"

                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                "NO SPEECH DETECTED"

                            SpeechRecognizer.ERROR_AUDIO ->
                                "AUDIO RECORDING ERROR"

                            SpeechRecognizer.ERROR_NETWORK ->
                                "NETWORK ERROR"

                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "NETWORK TIMEOUT"

                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                "VOICE SERVICE BUSY"

                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                "MICROPHONE PERMISSION ERROR"

                            SpeechRecognizer.ERROR_SERVER ->
                                "VOICE SERVER ERROR"

                            else -> "VOICE ERROR: $error"
                        }

                        // Return to wake mode if recognition fails.
                        rearmWakeWord()
                    }

                    override fun onResults(results: Bundle?) {
                        if (session != speechSession) return

                        listening = false

                        val command =
                            results?.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            )?.firstOrNull()

                        if (!command.isNullOrBlank()) {
                            handleCommand(command)
                        } else {
                            status = "NO COMMAND DETECTED"
                            rearmWakeWord()
                        }
                    }

                    override fun onPartialResults(results: Bundle?) {
                        if (session != speechSession) return

                        val partial =
                            results?.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            )?.firstOrNull()

                        if (!partial.isNullOrBlank()) {
                            status = "HEARING: $partial"
                        }
                    }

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
                    "en-US"
                )

                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,
                    "en-US"
                )

                putExtra(
                    RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE,
                    false
                )

                putExtra(
                    RecognizerIntent.EXTRA_MAX_RESULTS,
                    3
                )

                putExtra(
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                    true
                )

                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    3000L
                )

                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    2000L
                )

                putExtra(
                    RecognizerIntent.EXTRA_CALLING_PACKAGE,
                    packageName
                )
            }

            listening = true
            speechRecognizer?.startListening(speechIntent)

        } catch (e: Exception) {
            listening = false
            Log.e(TAG, "Listening error", e)

            status = "LISTENING ERROR"
            speak("I couldn't start listening.")
        }
    }

    private fun stopListening() {
        speechSession++

        try {
            speechRecognizer?.cancel()
        } catch (e: Exception) {
            Log.e(TAG, "Cancel listening error", e)
        }

        listening = false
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
            if (
                checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED
            ) {
                status = "CAMERA PERMISSION REQUIRED"

                cameraPermissionLauncher.launch(
                    Manifest.permission.CAMERA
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
            Log.e(TAG, "Command error", e)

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
                Log.e(TAG, "API error", e)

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
        if (message.isBlank()) {
            rearmWakeWord()
            return
        }

        if (!ttsReady || textToSpeech == null) {
            Log.e(TAG, "TTS not ready")
            status = "VOICE OUTPUT UNAVAILABLE"
            rearmWakeWord()
            return
        }

        val result = textToSpeech?.speak(
            message,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "AURA_RESPONSE"
        )

        if (result == TextToSpeech.ERROR) {
            status = "VOICE OUTPUT ERROR"
            rearmWakeWord()
        }
    }

    // CLEANUP

    override fun onDestroy() {

        mainHandler.removeCallbacksAndMessages(null)

        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            speechRecognizer = null

            textToSpeech?.stop()
            textToSpeech?.shutdown()
            textToSpeech = null

        } catch (e: Exception) {
            Log.e(TAG, "Cleanup error", e)
        }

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
    onWake: () -> Unit,
    onStopWake: () -> Unit
) {

    val background = Color(0xFF02050A)
    val blue = Color(0xFF16BFFF)
    val dimBlue = Color(0xFF31536B)

    val active =
        status == "ACTIVATING..." ||
        status == "LISTENING..." ||
        status == "HEARING YOUR VOICE..." ||
        status.startsWith("HEARING:") ||
        status == "PROCESSING..." ||
        status == "CONNECTING TO GEMINI..." ||
        status == "AURA RESPONDING" ||
        status == "AURA SPEAKING..." ||
        status == "HEY JARVIS STANDBY ACTIVE" ||
        status == "STARTING HEY JARVIS..." ||
        status == "CHECKING MICROPHONE..." ||
        status == "MICROPHONE OK - STARTING MODEL..." ||
        status == "WAKE MODEL START REQUESTED" ||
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
                        color = if (active)
                            Color(0xFF4DFFB2)
                        else dimBlue,
                        fontSize = 10.sp
                    )
                }

                Spacer(Modifier.height(28.dp))

                AuraReactor(active = active)

                Spacer(Modifier.height(12.dp))

                Text(
                    "AURA",
                    color = if (active)
                        Color(0xFFBDEEFF)
                    else Color(0xFF52677A),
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
                            if (active)
                                blue.copy(alpha = 0.8f)
                            else Color(0xFF203448),
                            RoundedCornerShape(18.dp)
                        )
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {

                    Text(
                        status,
                        color = if (active)
                            blue
                        else Color(0xFF7892A5),
                        fontSize = 14.sp,
                        letterSpacing = 2.sp
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        if (active)
                            "AURA IS ACTIVE"
                        else "TAP TO SPEAK",
                        color = if (active)
                            Color(0xFFBDEEFF)
                        else Color(0xFF718DA3),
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

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onStopWake,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color(0xFFFF8290)
                    )
                ) {
                    Text(
                        "■   STOP WAKE MODE",
                        letterSpacing = 1.sp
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
                        value = if (active) "ACTIVE" else "STANDBY",
                        active = active
                    )

                    StatusItem(
                        title = "VOICE",
                        value = when {
                            status == "LISTENING..." ||
                            status == "HEARING YOUR VOICE..." ||
                            status.startsWith("HEARING:") -> "LISTENING"

                            status == "WAKE MODEL START REQUESTED" ->
                                "WAKE STARTING"

                            status == "HEY JARVIS STANDBY ACTIVE" ->
                                "WAKE READY"

                            else -> "READY"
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

// STATUS ITEM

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
            color = if (active)
                Color(0xFF42DFFF)
            else Color(0xFF60788B),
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

    Canvas(modifier = Modifier.size(290.dp)) {

        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = size.minDimension * 0.46f

        val glowAlpha = if (active) 0.8f * pulse else 0.10f
        val veinAlpha = if (active) 0.9f * pulse else 0.07f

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
                cx + cos(angle + sign * 0.12).toFloat()
                    * radius * 0.78f,
                cy + sin(angle + sign * 0.12).toFloat()
                    * radius * 0.78f
            )

            val p3 = Offset(
                cx + cos(angle + sign * 0.05).toFloat()
                    * radius,
                cy + sin(angle + sign * 0.05).toFloat()
                    * radius
            )

            val vein = Path().apply {
                moveTo(start.x, start.y)
                lineTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
            }

            drawPath(
                path = vein,
                color = blue.copy(alpha = veinAlpha * 0.35f),
                style = Stroke(
                    width = if (active) 7.dp.toPx() else 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            )

            drawPath(
                path = vein,
                color = blue.copy(alpha = veinAlpha),
                style = Stroke(
                    width = if (active) 1.8.dp.toPx() else 0.7.dp.toPx(),
                    cap = StrokeCap.Round
                )
            )

            val branch = Path().apply {
                moveTo(p1.x, p1.y)
                lineTo(
                    cx + cos(angle + sign * 0.55).toFloat()
                        * radius * 0.85f,
                    cy + sin(angle + sign * 0.55).toFloat()
                        * radius * 0.85f
                )
            }

            drawPath(
                path = branch,
                color = blue.copy(alpha = veinAlpha * 0.8f),
                style = Stroke(
                    width = 1.3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            )
        }

        drawCircle(
            color = blue.copy(alpha = glowAlpha),
            radius = radius * 0.91f,
            style = Stroke(width = 2.dp.toPx())
        )

        for (i in 0 until 4) {

            drawArc(
                color = blue.copy(
                    alpha = if (active) 0.9f * pulse else 0.18f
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
