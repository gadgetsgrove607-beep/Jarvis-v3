package com.faishal.jarvis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.PorcupineManager
import ai.picovoice.porcupine.PorcupineManagerCallback
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors

class JarvisService : Service(), TextToSpeech.OnInitListener {
    companion object {
        const val CHANNEL = "jarvis_listen"
        const val NOTIF_ID = 1
        const val ACTION_STOP = "com.faishal.jarvis.STOP"
        @Volatile var instance: JarvisService? = null
        @Volatile var modelStatus = "Model not loaded"
        private val WAKE_JOINED = listOf("jarvis", "jarvas", "jarvice", "jarvish", "jarves", "jervis", "jarwis", "jarvic", "javis", "charvis", "gervais", "jarvi s", "jarvik")
        private val WAKE_TOKENS = setOf("travis", "jarvis", "jervis", "jarvas", "jarvik")
        private fun dist(a: String, b: String): Int {
            val dp = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                var prev = dp[0]
                dp[0] = i
                for (j in 1..b.length) {
                    val tmp = dp[j]
                    dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1,
                        prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                    prev = tmp
                }
            }
            return dp[b.length]
        }

        fun isWake(text: String): Boolean {
            if (text.isBlank()) return false
            val t = text.lowercase().trim()
            val words = t.split(" ").filter { it.isNotEmpty() }
            val joined = t.replace(" ", "")
            if (WAKE_JOINED.any { joined.contains(it.replace(" ", "")) }) return true
            if (words.any { it in WAKE_TOKENS }) return true
            val cands = words + words.zipWithNext { a, b -> a + b }
            return cands.any { it.length in 5..8 && dist(it, "jarvis") <= 2 }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()
    private lateinit var processor: CommandProcessor
    private lateinit var prefs: Prefs
    private var model: Model? = null
    private var voskRecognizer: Recognizer? = null
    private var voskService: SpeechService? = null
    private var porcupine: PorcupineManager? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var cmdRecognizer: SpeechRecognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var wakeActive = false
    @Volatile private var busy = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        processor = CommandProcessor(this)
        prefs = Prefs(this)
        tts = TextToSpeech(this, this)
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:listen").apply { setReferenceCounted(false) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground()
        wakeLock?.acquire()
        Bus.log("JARVIS service started")
        exec.execute {
            if (prefs.picoKey.isBlank()) loadModel()
            main.post { startWake() }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        instance = null
        wakeActive = false
        main.removeCallbacksAndMessages(null)
        cmdRecognizer?.destroy()
        cmdRecognizer = null
        exec.execute { stopWake(); model?.close(); model = null }
        tts?.shutdown()
        if (wakeLock?.isHeld == true) wakeLock?.release()
        Bus.log("JARVIS service stopped")
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "JARVIS listening", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, JarvisService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("JARVIS is listening").setContentText("Say \"Hey Jarvis\"").setContentIntent(open).addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause, "Stop", stop).build()).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(NOTIF_ID, n)
    }

    private fun loadModel(): Boolean {
        if (model != null) return true
        return try {
            val dir = File(filesDir, "model-en")
            val marker = File(dir, ".ready")
            if (!marker.exists()) {
                modelStatus = "Preparing voice model (first run)…"
                Bus.log(modelStatus)
                if (assets.list("model-en").isNullOrEmpty()) {
                    modelStatus = "Voice model missing in APK (build with the GitHub workflow)"
                    Bus.log(modelStatus)
                    return false
                }
                dir.deleteRecursively()
                copyAsset("model-en", dir)
                marker.writeText("ok")
            }
            model = Model(dir.absolutePath)
            modelStatus = "Voice model ready"
            true
        } catch (e: Exception) {
            modelStatus = "Model error: ${e.message}"
            Bus.log(modelStatus)
            false
        }
    }

    private fun copyAsset(path: String, dest: File) {
        val list = assets.list(path) ?: emptyArray()
        if (list.isEmpty()) {
            dest.parentFile?.mkdirs()
            assets.open(path).use { i -> FileOutputStream(dest).use { o -> i.copyTo(o) } }
        } else {
            dest.mkdirs()
            for (name in list) copyAsset("$path/$name", File(dest, name))
        }
    }

    private fun startWake() {
        if (busy || wakeActive) return

        if (prefs.picoKey.isNotBlank()) {
            if (startPorcupine()) return
            Bus.log("Picovoice failed, falling back to offline model")
            if (model == null) {
                exec.execute {
                    loadModel()
                    main.post { startWake() }
                }
            }
        }

        if (model == null) return

        try {
            val rec = Recognizer(model!!, 16000f)
            val svc = SpeechService(rec, 16000f)
            voskRecognizer = rec
            voskService = svc
            wakeActive = true
            svc.startListening(object : VoskListener {
                override fun onPartialResult(h: String?) = checkWake(h, "partial")
                override fun onResult(h: String?) = checkWake(h, "text")
                override fun onFinalResult(h: String?) = checkWake(h, "text")
                override fun onError(e: Exception?) {
                    Bus.log("Wake error: ${e?.message}")
                    restartWakeLater(1500)
                }
                override fun onTimeout() { restartWakeLater(300) }
            })
            Bus.log("Listening for \"Jarvis\"…")
        } catch (e: Exception) {
            wakeActive = false
            Bus.log("Could not start wake listening: ${e.message}")
            restartWakeLater(3000)
        }
    }

    private fun startPorcupine(): Boolean {
        return try {
            val pm = PorcupineManager.Builder()
                .setAccessKey(prefs.picoKey)
                .setKeyword(Porcupine.BuiltInKeyword.JARVIS)
                .setSensitivity(0.7f)
                .build(applicationContext, PorcupineManagerCallback { _ ->
                    main.post {
                        if (wakeActive && !busy) onWake("Jarvis")
                    }
                })
            pm.start()
            porcupine = pm
            wakeActive = true
            modelStatus = "Wake engine: Picovoice Porcupine"
            Bus.log("Listening for \"Jarvis\" (Porcupine)…")
            true
        } catch (e: Exception) {
            Bus.log("Porcupine error: ${e.message}")
            false
        }
    }

    private fun checkWake(json: String?, key: String) {
        if (!wakeActive || busy || json == null) return
        val text = try { JSONObject(json).optString(key, "") } catch (_: Exception) { "" }
        if (key == "text" && text.isNotBlank()) Bus.log("heard: $text")
        if (isWake(text)) onWake(text)
    }

    private fun stopWake() {
        wakeActive = false
        try { porcupine?.stop() } catch (_: Exception) {}
        try { porcupine?.delete() } catch (_: Exception) {}
        porcupine = null
        try { voskService?.stop() } catch (_: Exception) {}
        try { voskService?.shutdown() } catch (_: Exception) {}
        try { voskRecognizer?.close() } catch (_: Exception) {}
        voskService = null
        voskRecognizer = null
    }

    private fun restartWakeLater(ms: Long) {
        exec.execute {
            stopWake()
            main.postDelayed({ if (instance != null && !busy) startWake() }, ms)
        }
    }

    private fun onWake(heard: String) {
        if (busy) return
        busy = true
        Bus.log("Wake word heard: \"${heard}\"")
        exec.execute {
            stopWake()
            main.postDelayed({ beep(); listenForCommand() }, 350)
        }
    }

    private fun beep() {
        try { ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_BEEP, 150) } catch (_: Exception) {}
    }

    private fun listenForCommand() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("Speech recognition is not available. Please install or enable the Google app.")
            return
        }
        cmdRecognizer?.destroy()
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        cmdRecognizer = sr
        var done = false
        val timeout = Runnable { if (!done) { done = true; sr.destroy(); Bus.log("No command heard"); resumeWake() } }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) { Bus.log("Listening for your command…") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rms: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(p: Bundle?) {}
            override fun onEvent(t: Int, p: Bundle?) {}
            override fun onError(error: Int) {
                if (done) return
                done = true
                main.removeCallbacks(timeout)
                sr.destroy()
                Bus.log("Recognizer error ${error}")
                resumeWake()
            }
            override fun onResults(r: Bundle?) {
                if (done) return
                done = true
                main.removeCallbacks(timeout)
                val text = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                sr.destroy()
                if (text.isNullOrBlank()) resumeWake() else runText(text)
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.lang)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        sr.startListening(i)
        main.postDelayed(timeout, 12000)
    }

    fun runText(text: String) {
        busy = true
        Bus.log("You: $text")
        exec.execute {
            val reply = try { processor.handle(text) } catch (e: Exception) { "Sorry, something went wrong: ${e.message}" }
            main.post { speak(reply) }
        }
    }

    private fun resumeWake() {
        busy = false
        main.postDelayed({ if (instance != null) startWake() }, 400)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) { Bus.log("Text-to-speech unavailable"); return }
        val r = tts?.setLanguage(Locale("en", "IN"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts?.setLanguage(Locale.US)
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post { resumeWake() } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { main.post { resumeWake() } }
        })
        ttsReady = true
    }

    private fun speak(text: String) {
        Bus.log("JARVIS: $text")
        if (!ttsReady) { resumeWake(); return }
        val hindi = text.any { it in '\u0900'..'\u097F' }
        if (hindi) tts?.setLanguage(Locale("hi", "IN")) else tts?.setLanguage(Locale("en", "IN"))
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }
}
