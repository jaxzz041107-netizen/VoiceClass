package com.example.voiceclass

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.voiceclass.stt.CommandParser
import com.example.voiceclass.stt.CommandResult
import java.util.Locale

class VoiceActivity : BaseActivity() {

    companion object {
        const val EXTRA_START_LISTENING = "EXTRA_START_LISTENING"
    }

    private lateinit var btnVoiceClose: ImageButton
    private lateinit var viewVoiceStatusDot: View
    private lateinit var tvVoiceStatus: TextView
    private lateinit var viewVoiceWaveRing: View
    private lateinit var tvVoiceTranscript: TextView
    private lateinit var tvVoiceHint: TextView
    private lateinit var layoutVoiceSuccess: View
    private lateinit var tvVoiceSuccessMessage: TextView
    private lateinit var layoutNotRecognised: View
    private lateinit var tvVoiceErrorTitle: TextView
    private lateinit var tvVoiceErrorMessage: TextView
    private lateinit var btnVoiceTryAgain: Button

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var pulseAnimator: ObjectAnimator? = null

    private val speechFallbackResult = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isListening = false
        stopWaveAnimation()
        val phrase = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (result.resultCode == RESULT_OK && phrase.isNotBlank()) {
            tvVoiceTranscript.text = "“$phrase”"
            tvVoiceTranscript.setTextColor(Color.parseColor("#1D1B24"))
            handleCommand(phrase)
        } else {
            showNotRecognised(
                "Didn't catch that",
                "I couldn't hear that clearly. Try again or tap an example below."
            )
        }
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startListening()
        } else {
            isListening = false
            stopWaveAnimation()
            showNotRecognised(
                "Microphone permission needed",
                "Allow microphone access to use voice commands, or choose an example below."
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_voice)

        bindViews()
        setupListeners()

        val bottomNav = findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)
        setupBottomNavigation(bottomNav, R.id.nav_voice)

        // Always open already listening
        requestAndStartListening()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Immediately start listening when brought to front
        requestAndStartListening()
    }

    private fun bindViews() {
        btnVoiceClose = findViewById(R.id.btnVoiceClose)
        viewVoiceStatusDot = findViewById(R.id.viewVoiceStatusDot)
        tvVoiceStatus = findViewById(R.id.tvVoiceStatus)
        viewVoiceWaveRing = findViewById(R.id.viewVoiceWaveRing)
        tvVoiceTranscript = findViewById(R.id.tvVoiceTranscript)
        tvVoiceHint = findViewById(R.id.tvVoiceHint)
        layoutVoiceSuccess = findViewById(R.id.layoutVoiceSuccess)
        tvVoiceSuccessMessage = findViewById(R.id.tvVoiceSuccessMessage)
        layoutNotRecognised = findViewById(R.id.layoutNotRecognised)
        tvVoiceErrorTitle = findViewById(R.id.tvVoiceErrorTitle)
        tvVoiceErrorMessage = findViewById(R.id.tvVoiceErrorMessage)
        btnVoiceTryAgain = findViewById(R.id.btnVoiceTryAgain)
    }

    private fun setupListeners() {
        btnVoiceClose.setOnClickListener {
            stopListening()
            finish()
        }

        btnVoiceTryAgain.setOnClickListener {
            requestAndStartListening()
        }

        // Clickable interactive examples that execute on tap
        findViewById<TextView>(R.id.exampleReminder).setOnClickListener {
            executeExample("Remind me to submit progress report on Friday at 9 PM")
        }
        findViewById<TextView>(R.id.exampleNotes).setOnClickListener {
            executeExample("Open CSP650 notes")
        }
        findViewById<TextView>(R.id.exampleRecording).setOnClickListener {
            executeExample("Play my lecture recording")
        }
        findViewById<TextView>(R.id.exampleSchedule).setOnClickListener {
            executeExample("Show my schedule")
        }
        findViewById<TextView>(R.id.exampleCourses).setOnClickListener {
            executeExample("Go to Courses")
        }
        findViewById<TextView>(R.id.exampleTasks).setOnClickListener {
            executeExample("Show my reminders")
        }
    }

    private fun executeExample(command: String) {
        stopListening()
        tvVoiceTranscript.text = "“$command”"
        tvVoiceTranscript.setTextColor(Color.parseColor("#1D1B24"))
        handleCommand(command)
    }

    fun toggleListening() {
        if (isListening) {
            stopListening()
            tvVoiceStatus.text = "Paused"
            viewVoiceStatusDot.setBackgroundColor(Color.parseColor("#6B6975"))
            tvVoiceHint.text = "Tap the Voice button or Try again to speak"
            Toast.makeText(this, "Voice listening paused", Toast.LENGTH_SHORT).show()
        } else {
            requestAndStartListening()
        }
    }

    fun requestAndStartListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startListening() {
        isListening = true
        layoutNotRecognised.visibility = View.GONE
        layoutVoiceSuccess.visibility = View.GONE
        tvVoiceStatus.text = "Listening…"
        viewVoiceStatusDot.setBackgroundColor(Color.parseColor("#2E7D32"))
        tvVoiceTranscript.text = "Listening for your command…"
        tvVoiceTranscript.setTextColor(Color.parseColor("#55535F"))
        tvVoiceHint.text = "Speak clearly into the microphone"

        startWaveAnimation()

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            // Fallback to external recognition intent if SpeechRecognizer service is unavailable
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-MY")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-MY")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a VoiceClass command")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try {
                speechFallbackResult.launch(intent)
            } catch (_: Exception) {
                isListening = false
                stopWaveAnimation()
                showNotRecognised(
                    "Speech recognition unavailable",
                    "No speech recognition service was found. Tap an example below to test."
                )
            }
            return
        }

        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {}

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    tvVoiceHint.text = "Listening… speak now"
                }

                override fun onBeginningOfSpeech() {
                    tvVoiceHint.text = "Hearing your voice…"
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val scale = 1f + (rmsdB / 10f).coerceIn(0f, 0.45f)
                    viewVoiceWaveRing.animate()
                        .scaleX(scale)
                        .scaleY(scale)
                        .setDuration(50)
                        .start()
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    tvVoiceStatus.text = "Processing…"
                    viewVoiceStatusDot.setBackgroundColor(Color.parseColor("#E65100"))
                    tvVoiceHint.text = "Interpreting command…"
                    stopWaveAnimation()
                }

                override fun onError(error: Int) {
                    isListening = false
                    stopWaveAnimation()
                    val (title, msg) = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            "Didn't catch that" to "I couldn't hear any speech clearly. Try speaking again or tap an example below."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Network issue" to "Please check your network connection and try again."
                        SpeechRecognizer.ERROR_AUDIO ->
                            "Microphone issue" to "Unable to record audio. Please try again."
                        else ->
                            "Command not recognised" to "I couldn't understand that command. Try again or tap an example below."
                    }
                    showNotRecognised(title, msg)
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    stopWaveAnimation()
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val phrase = matches?.firstOrNull()?.trim().orEmpty()
                    if (phrase.isNotBlank()) {
                        tvVoiceTranscript.text = "“$phrase”"
                        tvVoiceTranscript.setTextColor(Color.parseColor("#1D1B24"))
                        handleCommand(phrase)
                    } else {
                        showNotRecognised(
                            "Didn't catch that",
                            "I couldn't hear any speech clearly. Try speaking again or tap an example below."
                        )
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partialText = matches?.firstOrNull()?.trim()
                    if (!partialText.isNullOrBlank()) {
                        tvVoiceTranscript.text = "“$partialText”"
                        tvVoiceTranscript.setTextColor(Color.parseColor("#1D1B24"))
                        tvVoiceHint.text = "Listening…"
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-MY")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-MY")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }

        speechRecognizer?.startListening(intent)
    }

    private fun stopListening() {
        isListening = false
        stopWaveAnimation()
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {}
    }

    private fun handleCommand(phrase: String) {
        val normalized = phrase.lowercase(Locale.ROOT)

        // 1. Reminders
        if (normalized.contains("remind me to") || normalized.contains("create a reminder") || normalized.contains("set a reminder")) {
            showSuccess("Creating reminder…")
            val parsed = CommandParser.parse(phrase) as? CommandResult.CreateReminder
            val intent = Intent(this, VoiceConfirmReminderActivity::class.java).apply {
                putExtra("EXTRA_PHRASE", phrase)
                putExtra("EXTRA_TITLE", parsed?.title ?: parseReminderTitle(phrase))
                putExtra("EXTRA_SUBJECT", parsed?.subject ?: "CSP650")
                putExtra("EXTRA_DATE", parsed?.dateFormatted ?: "Fri, 20 Nov 2026")
                putExtra("EXTRA_TIME", parsed?.timeFormatted ?: "9:00 PM")
                putExtra("EXTRA_PRIORITY", parsed?.priority ?: "Medium")
            }
            startActivity(intent)
            finish()
            return
        }

        // 2. Notes
        if (normalized.contains("open csp650 notes") || normalized.contains("open notes") || normalized.contains("next note") || normalized.contains("lecture note")) {
            showSuccess("Opening lecture notes…")
            val intent = Intent(this, LectureNoteReaderActivity::class.java).apply {
                putExtra("EXTRA_TITLE", "Week 7: Sorting")
                putExtra("EXTRA_COURSE_HEADER", "CSP650 · Final Year Project")
            }
            startActivity(intent)
            finish()
            return
        }

        // 3. Audio Recording
        if (normalized.contains("play my lecture recording") || normalized.contains("play recording") || normalized.contains("lecture recording")) {
            showSuccess("Playing lecture recording…")
            val intent = Intent(this, AudioPlayerActivity::class.java).apply {
                putExtra("EXTRA_TITLE", "Lecture 5 recording")
                putExtra("EXTRA_SUBTITLE", "CSP650 · 12:30")
            }
            startActivity(intent)
            finish()
            return
        }

        // 4. Close / Dismiss commands
        if (normalized in listOf("close", "cancel", "go back", "exit", "stop", "back")) {
            Toast.makeText(this, "Closing voice command", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        // 5. App destinations
        val target = when {
            listOf("schedule", "class", "timetable", "classes").any(normalized::contains) -> ScheduleActivity::class.java
            listOf("course", "material", "subject", "courses").any(normalized::contains) -> CoursesActivity::class.java
            listOf("reminder", "assignment", "task", "deadline", "tasks", "reminders").any(normalized::contains) -> TasksActivity::class.java
            "home" in normalized || "dashboard" in normalized -> HomeActivity::class.java
            else -> null
        }

        if (target != null) {
            val destinationName = target.simpleName.removeSuffix("Activity")
            showSuccess("Opening $destinationName…")
            startActivity(Intent(this, target).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            })
            finish()
        } else {
            showNotRecognised(
                "Command not recognised",
                "“$phrase” didn't match any known command. Try again or tap an example below."
            )
        }
    }

    private fun showSuccess(message: String) {
        VibrationHelper.vibrate(this, 40L)
        layoutNotRecognised.visibility = View.GONE
        layoutVoiceSuccess.visibility = View.VISIBLE
        tvVoiceSuccessMessage.text = "✓ $message"
        tvVoiceStatus.text = "Recognized"
        viewVoiceStatusDot.setBackgroundColor(Color.parseColor("#2E7D32"))
    }

    private fun showNotRecognised(title: String, message: String) {
        layoutVoiceSuccess.visibility = View.GONE
        layoutNotRecognised.visibility = View.VISIBLE
        tvVoiceErrorTitle.text = title
        tvVoiceErrorMessage.text = message
        tvVoiceStatus.text = "Not recognised"
        viewVoiceStatusDot.setBackgroundColor(Color.parseColor("#A32A2A"))
        tvVoiceHint.text = "Tap Try again or pick an example below"
    }

    private fun parseReminderTitle(phrase: String): String {
        var clean = phrase
        listOf("remind me to", "create a reminder for", "set a reminder for").forEach { prefix ->
            val idx = clean.lowercase(Locale.ROOT).indexOf(prefix)
            if (idx >= 0) {
                clean = clean.substring(idx + prefix.length).trim()
            }
        }
        listOf("on friday", "tomorrow", "today", "at 9 pm", "at 9pm", "next week", "next monday").forEach { suffix ->
            val idx = clean.lowercase(Locale.ROOT).indexOf(suffix)
            if (idx >= 0) {
                clean = clean.substring(0, idx).trim()
            }
        }
        return clean.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
            .ifBlank { "Submit progress report" }
    }

    private fun startWaveAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = ObjectAnimator.ofFloat(viewVoiceWaveRing, "scaleX", 1f, 1.15f, 1f).apply {
            duration = 1200
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                viewVoiceWaveRing.scaleY = it.animatedValue as Float
            }
            start()
        }
    }

    private fun stopWaveAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        viewVoiceWaveRing.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(200)
            .start()
    }

    override fun onResume() {
        super.onResume()
        findViewById<VoiceClassBottomNavView>(R.id.bottomNavigation)?.selectedItemId = R.id.nav_voice
    }

    override fun onPause() {
        super.onPause()
        stopListening()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopWaveAnimation()
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
    }
}
