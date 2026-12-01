package com.faishal.jarvis

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var keyField: EditText
    private lateinit var picoField: EditText
    private lateinit var modelField: EditText
    private lateinit var langField: EditText
    private lateinit var cmdField: EditText

    private val bg = Color.parseColor("#0B1220")
    private val fg = Color.parseColor("#E6F1FF")
    private val accent = Color.parseColor("#00D4FF")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(36), dp(16), dp(24))
        }
        val scroll = ScrollView(this).apply { setBackgroundColor(bg); addView(root) }
        setContentView(scroll)

        root.addView(text("JARVIS v3", 28f, accent).apply { gravity = Gravity.CENTER })
        root.addView(text("Say \"Hey Jarvis\" or \"Jarvis\"", 14f, fg).apply { gravity = Gravity.CENTER })
        status = text("", 14f, fg).apply { setPadding(0, dp(16), 0, dp(8)) }
        root.addView(status)

        root.addView(button("1. Grant permissions") { askPermissions() })
        root.addView(button("2. Enable Accessibility (phone control)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        root.addView(button("3. Allow display over other apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        root.addView(button("4. Disable battery optimization") {
            try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            catch (e: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        })
        root.addView(button("▶  START JARVIS") { startJarvis() }.apply { setBackgroundColor(Color.parseColor("#0A7F3F")) })
        root.addView(button("■  STOP JARVIS") {
            startService(Intent(this@MainActivity, JarvisService::class.java).setAction(JarvisService.ACTION_STOP))
            refresh()
        }.apply { setBackgroundColor(Color.parseColor("#9B2226")) })

        root.addView(text("Test a command (typed)", 14f, accent).apply { setPadding(0, dp(16), 0, 0) })
        cmdField = field("e.g. open chrome / Chrome kholo", "")
        root.addView(cmdField)
        root.addView(button("Run command") { runTyped() })

        root.addView(text("Wake word engine (recommended): free Picovoice AccessKey", 14f, accent).apply { setPadding(0, dp(16), 0, 0) })
        picoField = field("Picovoice AccessKey (console.picovoice.ai)", prefs.picoKey).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        root.addView(picoField)

        root.addView(text("Optional AI brain (Google Gemini API key)", 14f, accent).apply { setPadding(0, dp(16), 0, 0) })
        keyField = field("Gemini API key (leave empty to disable)", prefs.geminiKey).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        modelField = field("Gemini model name", prefs.geminiModel)
        langField = field("Command language (hi-IN, en-IN, en-US)", prefs.lang)
        root.addView(keyField); root.addView(modelField); root.addView(langField)
        root.addView(button("Save settings") {
            prefs.picoKey = picoField.text.toString()
            prefs.geminiKey = keyField.text.toString()
            prefs.geminiModel = modelField.text.toString().ifBlank { "gemini-2.5-flash" }
            prefs.lang = langField.text.toString().ifBlank { "hi-IN" }
            Toast.makeText(this, "Saved - now tap STOP then START", Toast.LENGTH_LONG).show()
        })

        root.addView(text("Log", 14f, accent).apply { setPadding(0, dp(16), 0, 0) })
        logView = text("", 12f, fg)
        root.addView(logView)
    }

    override fun onResume() {
        super.onResume()
        Bus.listener = { line -> logView.append(line + "\n"); refresh() }
        synchronized(Bus.history) { logView.text = Bus.history.joinToString("\n") + "\n" }
        refresh()
    }

    override fun onPause() {
        Bus.listener = null
        super.onPause()
    }

    private fun refresh() {
        val a11y = if (JarvisAccessibilityService.instance != null) "ON" else "OFF"
        val svc = if (JarvisService.instance != null) "RUNNING" else "stopped"
        val mic = if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) "granted" else "MISSING"
        val overlay = if (Settings.canDrawOverlays(this)) "granted" else "not granted"
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val batt = if (pm.isIgnoringBatteryOptimizations(packageName)) "unrestricted" else "restricted"
        status.text = "Assistant: $svc\nMicrophone: $mic\nAccessibility: $a11y\nOverlay: $overlay\nBattery: $batt\n${JarvisService.modelStatus}"
    }

    private fun askPermissions() {
        val p = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(p.toTypedArray(), 7)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun startJarvis() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askPermissions()
            Toast.makeText(this, "Allow the microphone, then tap Start again", Toast.LENGTH_LONG).show()
            return
        }
        startForegroundService(Intent(this, JarvisService::class.java))
        window.decorView.postDelayed({ refresh() }, 800)
    }

    private fun runTyped() {
        val t = cmdField.text.toString().trim()
        if (t.isEmpty()) return
        val svc = JarvisService.instance
        if (svc != null) { svc.runText(t); return }
        Bus.log("You: $t")
        Thread {
            val reply = try { CommandProcessor(applicationContext).handle(t) } catch (e: Exception) { "Error: ${e.message}" }
            Bus.log("JARVIS: $reply")
        }.start()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun text(s: String, size: Float, color: Int) = TextView(this).apply { text = s; textSize = size; setTextColor(color) }
    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.parseColor("#16314F"))
        isAllCaps = false
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        setOnClickListener { onClick() }
    }
    private fun field(hint: String, value: String) = EditText(this).apply {
        this.hint = hint
        setText(value)
        setTextColor(fg)
        setHintTextColor(Color.parseColor("#6C7A89"))
        isSingleLine = true
    }
}