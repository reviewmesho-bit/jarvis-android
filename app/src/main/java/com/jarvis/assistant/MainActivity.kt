package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.util.Locale

class MainActivity : Activity(), RecognitionListener, TextToSpeech.OnInitListener {

    private lateinit var reactor: ReactorView
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var scroll: ScrollView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val history = ArrayDeque<JSONObject>()

    private lateinit var recognizer: SpeechRecognizer
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var listening = false
    private var thinking = false
    private var speaking = false
    private var handsFree = false
    private var loopActive = false
    private lateinit var toggle: TextView
    private val transcript = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        reactor = findViewById(R.id.reactor)
        status = findViewById(R.id.status)
        logView = findViewById(R.id.log)
        scroll = findViewById(R.id.scroll)
        toggle = findViewById(R.id.toggle)

        reactor.setOnClickListener { onCoreTapped() }
        findViewById<View>(R.id.settings).setOnClickListener { showSettings() }
        toggle.setOnClickListener { onToggleHandsFree() }

        handsFree = prefs().getBoolean(KEY_HANDS_FREE, false)
        updateToggle()

        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer.setRecognitionListener(this)

        tts = TextToSpeech(this, this)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        recognizer.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onPause() {
        super.onPause()
        if (listening) {
            listening = false
            recognizer.cancel()
        }
        if (speaking) {
            speaking = false
            tts?.stop()
        }
        reactor.level = 0f
        thinking = false
        loopActive = false
        updateToggle()
        setStatus(ReactorView.State.IDLE, "STANDBY · TAP THE CORE")
    }

    // ---- interaction -------------------------------------------------------

    private fun onCoreTapped() {
        when {
            speaking -> stopSpeaking()
            listening -> stopListening()
            thinking -> {
                loopActive = false
                updateToggle()
                Toast.makeText(this, "Still working on it, sir.", Toast.LENGTH_SHORT).show()
            }
            else -> startListening()
        }
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            addMessage("SYSTEM", "No speech recognition service on this device. Install the Google app or Speech Services by Google.")
            setStatus(ReactorView.State.IDLE, "NO SPEECH SERVICE")
            return
        }
        if (!prefs().getString(KEY_API, "").orEmpty().startsWith("sk-")) {
            addMessage("SYSTEM", "No API key yet. Tap SETTINGS at the top right and paste your OpenAI key.")
            setStatus(ReactorView.State.IDLE, "NEED API KEY")
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        listening = true
        loopActive = handsFree
        updateToggle()
        reactor.level = 0f
        setStatus(ReactorView.State.LISTENING, "LISTENING…")
        recognizer.startListening(intent)
    }

    private fun stopListening() {
        listening = false
        loopActive = false
        updateToggle()
        reactor.level = 0f
        recognizer.cancel()
        setStatus(ReactorView.State.IDLE, "STANDBY · TAP THE CORE")
    }

    private fun ask(question: String) {
        val key = prefs().getString(KEY_API, "").orEmpty().trim()
        val model = prefs().getString(KEY_MODEL, DEFAULT_MODEL)?.ifBlank { DEFAULT_MODEL } ?: DEFAULT_MODEL

        addMessage("YOU", question)
        thinking = true
        setStatus(ReactorView.State.THINKING, "THINKING…")

        history.addLast(JSONObject().put("role", "user").put("content", question))
        while (history.size > MAX_HISTORY) history.removeFirst()

        val snapshot = history.toList()

        Thread {
            try {
                val reply = ChatClient.chat(key, model, snapshot)
                runOnUiThread {
                    if (!thinking) return@runOnUiThread
                    thinking = false
                    history.addLast(JSONObject().put("role", "assistant").put("content", reply))
                    while (history.size > MAX_HISTORY) history.removeFirst()
                    addMessage("JARVIS", reply)
                    say(reply)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    thinking = false
                    loopActive = false
                    updateToggle()
                    setStatus(ReactorView.State.IDLE, "STANDBY · TAP THE CORE")
                    addMessage("SYSTEM", "Error: ${e.message ?: "request failed"}")
                }
            }
        }.start()
    }

    // ---- speech output -----------------------------------------------------

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        ttsReady = true
        val engine = tts ?: return
        engine.language = Locale.UK
        engine.setSpeechRate(0.95f)
        engine.setPitch(0.9f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) {
                runOnUiThread { finishSpeaking() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                runOnUiThread { finishSpeaking() }
            }
        })
        say("All systems online, sir.")
    }

    private fun say(text: String) {
        val engine = tts
        if (engine == null || !ttsReady) {
            loopActive = false
            updateToggle()
            setStatus(ReactorView.State.IDLE, "STANDBY · TAP THE CORE")
            return
        }
        speaking = true
        reactor.level = 0f
        setStatus(ReactorView.State.SPEAKING, "SPEAKING…")
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-reply")
    }

    private fun finishSpeaking() {
        if (!speaking) return
        speaking = false
        reactor.level = 0f
        if (handsFree && loopActive) {
            setStatus(ReactorView.State.LISTENING, "LISTENING…")
            mainHandler.postDelayed({
                if (handsFree && loopActive && !speaking && !listening && !thinking) startListening()
            }, 300L)
        } else {
            setStatus(ReactorView.State.IDLE, "STANDBY · TAP THE CORE")
        }
    }

    private fun stopSpeaking() {
        speaking = false
        loopActive = false
        updateToggle()
        tts?.stop()
        reactor.level = 0f
        setStatus(ReactorView.State.IDLE, "STANDBY · TAP THE CORE")
    }

    // ---- RecognitionListener ----------------------------------------------

    override fun onReadyForSpeech(params: Bundle?) {
        if (listening) setStatus(ReactorView.State.LISTENING, "LISTENING…")
    }

    override fun onBeginningOfSpeech() {
        if (listening) setStatus(ReactorView.State.LISTENING, "HEARING YOU…")
    }

    override fun onRmsChanged(rmsdB: Float) {
        if (listening) reactor.level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
    }

    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        if (listening) setStatus(ReactorView.State.THINKING, "PROCESSING…")
    }

    override fun onError(error: Int) {
        if (!listening) return
        listening = false
        reactor.level = 0f
        if (error != SpeechRecognizer.ERROR_NO_MATCH &&
            error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT &&
            error != SpeechRecognizer.ERROR_CLIENT
        ) {
            addMessage("SYSTEM", "Speech input problem: ${errorName(error)}")
        }
        loopActive = false
        updateToggle()
        setStatus(ReactorView.State.IDLE, "STANDBY · TAP THE CORE")
    }

    override fun onResults(results: Bundle?) {
        if (!listening) return
        listening = false
        reactor.level = 0f
        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim().orEmpty()
        if (text.isEmpty()) {
            loopActive = false
            updateToggle()
            setStatus(ReactorView.State.IDLE, "STANDBY · TAP THE CORE")
            return
        }
        ask(text)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        if (!listening) return
        val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim().orEmpty()
        if (text.isNotEmpty()) setStatus(ReactorView.State.LISTENING, "“$text”")
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    // ---- permission --------------------------------------------------------

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_AUDIO) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startListening()
            } else {
                Toast.makeText(this, "Microphone access is needed to hear you.", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---- settings ----------------------------------------------------------

    private fun showSettings(message: String? = null) {
        val store = prefs()
        val pad = (16 * resources.displayMetrics.density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }

        val keyField = EditText(this).apply {
            hint = "sk-…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(store.getString(KEY_API, ""))
            isSingleLine = true
        }
        val modelField = EditText(this).apply {
            hint = DEFAULT_MODEL
            inputType = InputType.TYPE_CLASS_TEXT
            setText(store.getString(KEY_MODEL, DEFAULT_MODEL))
            isSingleLine = true
        }

        container.addView(TextView(this).apply {
            text = "OpenAI API key"
            textSize = 12f
            alpha = 0.7f
        })
        container.addView(keyField)
        container.addView(TextView(this).apply {
            text = "Model"
            textSize = 12f
            alpha = 0.7f
            setPadding(0, pad / 2, 0, 0)
        })
        container.addView(modelField)

        val dialog = AlertDialog.Builder(this)
            .setTitle("JARVIS Settings")
            .setView(container)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                store.edit()
                    .putString(KEY_API, keyField.text.toString().trim())
                    .putString(KEY_MODEL, modelField.text.toString().trim().ifBlank { DEFAULT_MODEL })
                    .apply()
                Toast.makeText(this, "Saved.", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }
        dialog.show()

        if (message != null) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun onToggleHandsFree() {
        handsFree = !handsFree
        prefs().edit().putBoolean(KEY_HANDS_FREE, handsFree).apply()
        if (!handsFree) {
            loopActive = false
            if (listening) {
                listening = false
                recognizer.cancel()
            }
            if (speaking) {
                speaking = false
                tts?.stop()
            }
            reactor.level = 0f
            if (!thinking) setStatus(ReactorView.State.IDLE, "STANDBY · TAP THE CORE")
        }
        updateToggle()
    }

    private fun updateToggle() {
        toggle.text = when {
            !handsFree -> getString(R.string.hands_free_off)
            loopActive -> getString(R.string.hands_free_active)
            else -> getString(R.string.hands_free_on)
        }
        toggle.setTextColor(
            if (handsFree && loopActive) 0xFF29D3FF.toInt() else 0xFF6FA3BD.toInt()
        )
    }

    private fun prefs() = getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    // ---- ui helpers --------------------------------------------------------

    private fun setStatus(state: ReactorView.State, text: String) {
        reactor.state = state
        status.text = text
    }

    private fun addMessage(speaker: String, text: String) {
        if (transcript.isNotEmpty()) transcript.append("\n\n")
        transcript.append(speaker).append("\n").append(text)
        logView.text = transcript.toString()
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun errorName(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "audio"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "permission denied"
        SpeechRecognizer.ERROR_NETWORK -> "network"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "no match"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "recognizer busy"
        SpeechRecognizer.ERROR_SERVER -> "server"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "speech timeout"
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "language not supported"
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "language unavailable"
        else -> "code $error"
    }

    companion object {
        private const val REQ_AUDIO = 1001
        private const val KEY_API = "openai_api_key"
        private const val KEY_MODEL = "openai_model"
        private const val KEY_HANDS_FREE = "hands_free"
        private const val DEFAULT_MODEL = "gpt-4o-mini"
        private const val MAX_HISTORY = 20
    }
}
