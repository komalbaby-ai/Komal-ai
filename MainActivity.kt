package com.komal.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.komal.ai.databinding.ActivityMainBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var binding: ActivityMainBinding
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isListening = false
    private var isTorchOn = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.RECORD_AUDIO] == true) {
            Toast.makeText(this, "માઈક પરમિશન મળી ગઈ છે!", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        tts = TextToSpeech(this, this)
        setupSpeechRecognizer()
        requestSafePermissions()
        updateBatteryDisplay()
        setupListeners()
    }

    private fun requestSafePermissions() {
        val needed = mutableListOf<String>()
        val candidates = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            candidates.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        for (perm in candidates) {
            if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
                needed.add(perm)
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val guLocale = Locale("gu", "IN")
            val result = tts?.setLanguage(guLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale("en", "IN"))
            }
        }
    }

    private fun speak(text: String) {
        binding.tvKomalReply.text = "કોમલ: $text"
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "komal_reply")
    }

    private fun setupSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            binding.btnSpeak.isEnabled = false
            binding.btnSpeak.text = "વોઇસ ઉપલબ્ધ નથી"
            return
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    binding.btnSpeak.text = getString(R.string.listening)
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    isListening = false
                    binding.btnSpeak.text = "🎤 ${getString(R.string.tap_to_speak)}"
                }

                override fun onError(error: Int) {
                    isListening = false
                    binding.btnSpeak.text = "🎤 ${getString(R.string.tap_to_speak)}"
                    Toast.makeText(this@MainActivity, "અવાજ ઓળખી શકાયો નહીં, ફરી પ્રયત્ન કરો.", Toast.LENGTH_SHORT).show()
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val heard = matches?.firstOrNull() ?: return
                    binding.tvTranscript.text = "તમે: $heard"
                    handleCommand(heard)
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private fun startListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestSafePermissions()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "gu-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "કોમલને કમાન્ડ આપો...")
        }
        speechRecognizer?.startListening(intent)
    }

    private fun setupListeners() {
        binding.btnSpeak.setOnClickListener {
            if (isListening) {
                speechRecognizer?.stopListening()
            } else {
                startListening()
            }
        }

        binding.btnSend.setOnClickListener {
            val text = binding.etCommand.text.toString().trim()
            if (text.isNotEmpty()) {
                binding.tvTranscript.text = "તમે: $text"
                binding.etCommand.setText("")
                handleCommand(text)
            }
        }

        binding.btnTorch.setOnClickListener { toggleTorch(!isTorchOn) }
        binding.btnDialer.setOnClickListener { openDialer() }
        binding.btnWhatsApp.setOnClickListener { openWhatsApp() }
        binding.btnMaps.setOnClickListener { openMaps() }
        binding.btnYouTube.setOnClickListener { openYouTube() }
        binding.btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "અહીંથી Komal AI ચાલુ કરો", Toast.LENGTH_LONG).show()
        }
    }

    private fun handleCommand(raw: String) {
        val clean = raw.replace(Regex("^(કોમલ|komal)[,\s]+", RegexOption.IGNORE_CASE), "").trim()
        val lower = clean.lowercase(Locale.getDefault())

        when {
            lower.contains("ટોર્ચ") && lower.contains("બંધ") || lower.contains("torch off") -> {
                toggleTorch(false)
            }
            lower.contains("ટોર્ચ") || lower.contains("ફ્લેશ") || lower.contains("torch") -> {
                toggleTorch(true)
            }
            lower.contains("કોલ કરો") || lower.contains("ફોન કરો") || lower.contains("call ") -> {
                val number = clean.replace(Regex("[^+0-9]"), "")
                if (number.length >= 5) {
                    makeCall(number)
                } else {
                    openDialer()
                }
            }
            lower.contains("વોટ્સએપ") || lower.contains("whatsapp") -> openWhatsApp()
            lower.contains("યુટ્યુબ") || lower.contains("youtube") -> openYouTube()
            lower.contains("મેપ્સ") || lower.contains("maps") -> openMaps()
            lower.contains("બેટરી") || lower.contains("battery") -> {
                val pct = getBatteryPercent()
                updateBatteryDisplay()
                speak("તમારા ફોનની બેટરી $pct ટકા છે.")
            }
            lower.contains("વાઇબ્રેટ") || lower.contains("vibrate") -> {
                vibratePhone()
                speak("ફોન વાઇબ્રેટ કર્યો.")
            }
            lower.contains("સમય") || lower.contains("time") -> {
                val now = SimpleDateFormat("hh:mm a", Locale("gu", "IN")).format(Date())
                speak("અત્યારે સમય $now છે.")
            }
            lower.contains("હોમ") || lower.contains("home") -> {
                val ok = KomalAccessibilityService.instance?.goHome() ?: false
                if (ok) speak("હોમ સ્ક્રીન પર જઈ રહી છું.")
                else speak("હોમ બટન દબાવવા માટે કૃપા કરીને Accessibility માંથી કોમલ AI ચાલુ કરો.")
            }
            lower.contains("બેક") || lower.contains("back") -> {
                val ok = KomalAccessibilityService.instance?.goBack() ?: false
                if (ok) speak("પાછળ જઈ રહી છું.")
                else speak("બેક જવા માટે કૃપા કરીને Accessibility માંથી કોમલ AI ચાલુ કરો.")
            }
            lower.contains("નોટિફિકેશન") || lower.contains("notification") -> {
                val ok = KomalAccessibilityService.instance?.openNotifications() ?: false
                if (ok) speak("નોટિફિકેશન પેનલ ખોલી રહી છું.")
                else speak("આ કામ માટે Accessibility માંથી કોમલ AI ચાલુ કરો.")
            }
            else -> {
                speak("મેં સાંભળ્યું: $clean. તમે 'ટોર્ચ ચાલુ કરો', 'વોટ્સએપ ખોલો', 'બેટરી કેટલી છે?' અથવા 'કોલ કરો' કહી શકો છો.")
            }
        }
    }

    private fun toggleTorch(turnOn: Boolean) {
        try {
            val cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull() ?: return
            cameraManager.setTorchMode(cameraId, turnOn)
            isTorchOn = turnOn
            speak(if (turnOn) "ટોર્ચ ચાલુ કરી દીધી છે." else "ટોર્ચ બંધ કરી દીધી છે.")
        } catch (e: Exception) {
            speak("આ ફોન પર ટોર્ચ ચાલુ ન થઈ શકી.")
        }
    }

    private fun makeCall(number: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")))
            speak("$number પર કોલ કરી રહી છું.")
        } else {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
            speak("કોલ કરવા માટે ડાયલર ખોલી રહી છું.")
        }
    }

    private fun openDialer() {
        startActivity(Intent(Intent.ACTION_DIAL))
        speak("ફોન ડાયલર ખોલી રહી છું.")
    }

    private fun openWhatsApp() {
        val intent = packageManager.getLaunchIntentForPackage("com.whatsapp")
        if (intent != null) {
            startActivity(intent)
            speak("WhatsApp ખોલી રહી છું.")
        } else {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/")))
        }
    }

    private fun openYouTube() {
        val intent = packageManager.getLaunchIntentForPackage("com.google.android.youtube")
        if (intent != null) {
            startActivity(intent)
            speak("YouTube ખોલી રહી છું.")
        } else {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")))
        }
    }

    private fun openMaps() {
        val intent = packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
        if (intent != null) {
            startActivity(intent)
            speak("Google Maps ખોલી રહી છું.")
        } else {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com")))
        }
    }

    private fun getBatteryPercent(): Int {
        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }

    private fun updateBatteryDisplay() {
        val pct = getBatteryPercent()
        binding.tvBatteryStatus.text = "🔋 બેટરી: $pct%"
    }

    private fun vibratePhone() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(250)
            }
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
