package com.faishal.jarvis

import android.accessibilityservice.AccessibilityService
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CommandProcessor(context: Context) {
    private val ctx = context.applicationContext
    private val prefs = Prefs(ctx)
    private val brain = BrainEngine(ctx)
    private val openPhrases = listOf("chalu karo", "chaalu karo", "start karo", "open karo", "चालू करो", "शुरू करो", "open", "launch", "start", "kholo", "kholiye", "khol do", "khol", "chalao", "chalana", "खोलो", "खोलिए", "खोल दो", "खोल", "चलाओ", "चलाइए")
    private val fillers = setOf("karo", "kar", "do", "de", "dena", "app", "application", "ko", "please", "plz", "the", "a", "zara", "jara", "mera", "meri", "my", "me", "mein", "में", "करो", "कर", "दो", "को", "ऐप", "एप", "एप्लीकेशन", "जरा", "ज़रा", "मेरा", "प्लीज", "ji", "जी", "bhai", "भाई")
    private val packageAliases = mapOf(
        "youtube" to "com.google.android.youtube",
        "swiggy" to "in.swiggy.android",
        "instagram" to "com.instagram.android",
        "whatsapp" to "com.whatsapp",
        "facebook" to "com.facebook.katana",
        "telegram" to "org.telegram.messenger",
        "spotify" to "com.spotify.music",
        "gmail" to "com.google.android.gm"
    )
    private val aliases = mapOf("क्रोम" to "chrome", "यूट्यूब" to "youtube", "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "वाट्सएप" to "whatsapp", "कैमरा" to "camera", "सेटिंग्स" to "settings", "सेटिंग" to "settings", "गूगल" to "google", "फोन" to "phone", "मैप्स" to "maps", "मैप" to "maps", "जीमेल" to "gmail", "इंस्टाग्राम" to "instagram", "फेसबुक" to "facebook", "टेलीग्राम" to "telegram", "स्पॉटिफाई" to "spotify", "गैलरी" to "gallery", "कैलकुलेटर" to "calculator", "घड़ी" to "clock", "क्लॉक" to "clock", "संदेश" to "messages", "मैसेज" to "messages", "प्ले स्टोर" to "play store", "प्लेस्टोर" to "play store", "फोटो" to "photos", "ब्राउज़र" to "browser")
    private var torchOn = false

    fun handle(raw: String): String {
        brain.rememberUser(raw)
        var t = norm(raw)
        t = t.replace(Regex("^(hey |hi |hii |hello |ok |okay |ae |arre |अरे |हे )?(jarvis|jervis|जार्विस)\\s*"), "").trim()
        if (t.isEmpty()) return "Yes, I'm listening."
        val tk = t.split(" ").filter { it.isNotEmpty() }
        fun any(vararg w: String) = w.any { t.contains(it) }
        fun tok(vararg w: String) = w.any { tk.contains(it) }
        val short = tk.size <= 5
        val acc = JarvisAccessibilityService.instance
        val hasOpen = openPhrases.any { t.contains(it) }

        if (any("kitne baje", "what time", "time kya", "samay", "कितने बजे", "समय", "टाइम क्या")) return "It's " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        if (tok("date") || any("what day", "tarikh", "tareekh", "aaj kya din", "तारीख", "आज कौन सा दिन")) return "Today is " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
        if (any("battery", "बैटरी")) {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            return "Battery is at ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} percent"
        }
        if (tok("torch", "flashlight", "टॉर्च", "टार्च", "फ्लैशलाइट") || any("flash light")) {
            // Handle normal and speech-recognition variants of "turn off".
            val off = any(
                "turn off", "torn off", "torch off", "flashlight off",
                "band karo", "bujhao", "बंद करो", "बन्द करो", "बुझाओ"
            ) || tok("off", "band", "bujhao", "बंद", "बन्द", "बुझाओ")
            val on = any(
                "turn on", "torn on", "torch on", "flashlight on",
                "chalu karo", "चालू करो", "जलाओ"
            ) || tok("on", "chalu", "चालू", "जलाओ")
            return setTorch(if (off) false else if (on) true else !torchOn)
        }
        if (any("volume", "awaz", "awaaz", "आवाज़", "आवाज")) {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val up = any("volume up", "volume increase", "volume raise", "awaaz badhao", "awaz badhao", "awaaz badao", "awaz badao", "volume high", "volume zyada", "आवाज़ बढ़ाओ", "आवाज बढ़ाओ", "वॉल्यूम बढ़ाओ") ||
                    tok("up", "increase", "raise", "badhao", "badao", "zyada", "jyada", "high", "बढ़ाओ", "बढ़ा", "ज्यादा", "ज़्यादा")
            val down = any("volume down", "volume decrease", "volume lower", "awaaz kam", "awaz kam", "awaaz ghatao", "awaz ghatao", "volume low", "आवाज़ कम", "आवाज कम", "वॉल्यूम कम") ||
                    tok("down", "decrease", "lower", "kam", "ghatao", "low", "कम", "घटाओ", "घटा")
            val max = any("volume full", "full volume", "volume maximum", "volume max", "आवाज़ फुल", "वॉल्यूम फुल")
            val min = any("volume minimum", "volume min", "volume zero", "आवाज़ बंद", "वॉल्यूम बंद")
            return try {
                when {
                    tok("mute", "silent", "म्यूट") -> {
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                        "Muted"
                    }
                    max -> {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI)
                        "Volume maximum"
                    }
                    min -> {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                        "Volume minimum"
                    }
                    up -> {
                        repeat(4) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI) }
                        "Volume up"
                    }
                    down -> {
                        repeat(4) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
                        "Volume down"
                    }
                    else -> "Say volume up or volume down"
                }
            } catch (_: Exception) {
                "I couldn't control the volume"
            }
        }
        if (any("timer", "टाइमर")) {
            val n = Regex("\\d+").find(t)?.value?.toIntOrNull() ?: return "For how long?"
            val secs = when {
                any("second", "sec", "सेकंड", "सेकेंड") -> n
                any("hour", "ghanta", "ghante", "घंटा", "घंटे") -> n * 3600
                else -> n * 60
            }
            val i = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, secs).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            return try { launch(i); "Timer set" } catch (e: Exception) { "I couldn't set the timer" }
        }
        if (short && tok("back", "piche", "peeche", "wapas", "पीछे", "वापस")) return a11y(acc) { it.global(AccessibilityService.GLOBAL_ACTION_BACK); "Going back" }
        if (short && tok("home", "ghar", "होम")) return a11y(acc) { it.global(AccessibilityService.GLOBAL_ACTION_HOME); "Home" }
        if (any("recent", "रीसेंट")) return a11y(acc) { it.global(AccessibilityService.GLOBAL_ACTION_RECENTS); "Recent apps" }
        if (any("notification", "नोटिफिकेशन")) return a11y(acc) { it.global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); "Notifications" }
        if (any("screenshot", "screen shot", "स्क्रीनशॉट")) return a11y(acc) { it.global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT); "Screenshot taken" }
        if (any("lock screen", "lock phone", "screen lock", "लॉक")) return a11y(acc) { it.global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN); "Locking" }
        if (any("scroll", "swipe", "स्क्रॉल") || (short && tok("neeche", "niche", "नीचे", "upar", "ऊपर"))) {
            val up = tok("up", "upar", "ऊपर")
            return a11y(acc) { it.scroll(!up); if (up) "Scrolling up" else "Scrolling down" }
        }
        val clickVerb = tok("click", "tap", "press", "dabao", "दबाओ", "क्लिक", "टैप")
        if (clickVerb) {
            val target = strip(t, setOf("click", "tap", "press", "dabao", "on", "par", "pe", "button", "दबाओ", "क्लिक", "टैप", "पर", "पे", "बटन"))
            if (target.isEmpty()) return "What should I click?"
            return a11y(acc) { if (it.clickText(target)) "Clicked ${target}" else "I couldn't find ${target} on the screen" }
        }
        if (tk.firstOrNull() in setOf("type", "likho", "write", "लिखो", "टाइप")) {
            val text = tk.drop(1).joinToString(" ")
            return a11y(acc) { if (it.typeText(text)) "Typed" else "Tap a text box first" }
        }
        if (!hasOpen && tok("call", "dial", "कॉल", "फोन", "phone", "फ़ोन")) {
            val name = strip(t, setOf("call", "dial", "karo", "kar", "do", "lagao", "laga", "ko", "phone", "to", "milao", "me", "कॉल", "करो", "कर", "दो", "लगाओ", "लगा", "को", "फोन", "फ़ोन", "मिलाओ", "please"))
            return call(name)
        }
        if (any("brightness", "screen brightness", "roshni", "ब्राइटनेस", "रोशनी")) {
            val up = any("up", "increase", "badhao", "बढ़ाओ", "zyada", "ज्यादा")
            val down = any("down", "decrease", "kam", "घटाओ", "कम")
            val max = any("max", "maximum", "full", "फुल")
            val min = any("min", "minimum", "zero", "बंद")
            return changeBrightness(if (max) "max" else if (min) "min" else if (down) "down" else if (up) "up" else "settings")
        }
        if (any("wifi", "wi fi", "वाईफाई", "वाई फाई")) return controlWifi(if (any("off", "band", "बंद")) "off" else if (any("on", "chalu", "चालू")) "on" else "settings")
        if (any("bluetooth", "ब्लूटूथ")) return controlBluetooth(if (any("off", "band", "बंद")) "off" else if (any("on", "chalu", "चालू")) "on" else "settings")
        if (any("youtube", "यूट्यूब", "यू ट्यूब")) {
            val q = strip(t, setOf(
                "youtube", "यूट्यूब", "यू", "ट्यूब", "par", "pe", "on", "play",
                "search", "chalao", "bajao", "dhundo", "karo", "kar", "do",
                "पर", "पे", "चलाओ", "बजाओ", "ढूंढो", "सर्च", "करो", "open",
                "kholo", "खोलो", "और", "aur", "gana", "song", "video", "वीडियो", "गाना"
            ))
            val youtubePackage = "com.google.android.youtube"
            val youtubeInstalled = try {
                ctx.packageManager.getLaunchIntentForPackage(youtubePackage) != null
            } catch (_: Exception) { false }

            // "Open YouTube" must launch the real YouTube app directly.
            if (q.isEmpty()) {
                if (youtubeInstalled) {
                    val appIntent = ctx.packageManager.getLaunchIntentForPackage(youtubePackage)
                    if (appIntent != null) {
                        launch(appIntent)
                        return "Opening YouTube"
                    }
                }
                return try {
                    launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/")))
                    "Opening YouTube"
                } catch (_: Exception) {
                    "I couldn't open YouTube"
                }
            }

            val url = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8")
            return try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                if (youtubeInstalled) i.setPackage(youtubePackage)
                launch(i)
                "Searching YouTube for $q"
            } catch (_: Exception) {
                try {
                    launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    "Searching YouTube for $q"
                } catch (_: Exception) {
                    "I couldn't open YouTube"
                }
            }
        }

        if (!hasOpen && tok("search", "google", "dhundo", "dhoondo", "khojo", "सर्च", "खोजो", "ढूंढो", "गूगल")) {
            val q = strip(t, setOf("google", "par", "pe", "search", "karo", "kar", "do", "dhundo", "dhoondo", "khojo", "on", "for", "the", "गूगल", "पर", "पे", "सर्च", "करो", "खोजो", "ढूंढो", "kholo", "open", "और", "aur", "me", "mein", "में"))
            if (q.isNotEmpty()) {
                val i = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)
                return try { launch(i); "Searching for ${q}" } catch (e: Exception) {
                    launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + URLEncoder.encode(q, "UTF-8")))); "Searching for ${q}"
                }
            }
        }
        // Explicit open/launch commands must be handled before any generic web fallback.
        if (hasOpen) {
            var name = t
            openPhrases.forEach { name = name.replace(it, " ") }
            name = strip(name, fillers)
            if (name.isNotEmpty()) return openApp(name)
        }

        // Also open an installed app when the user simply says its name.
        val directApp = findInstalledApp(t)
        if (directApp != null) {
            val launchIntent = ctx.packageManager.getLaunchIntentForPackage(directApp.pkg)
            if (launchIntent != null) {
                launch(launchIntent)
                return "Opening ${directApp.label}"
            }
        }

        val brainResult = try { brain.decide(raw) } catch (e: Exception) {
            Bus.log("Brain exception: ${e.message}")
            null
        }
        if (brainResult != null) {
            val response = when (brainResult.kind.lowercase(Locale.getDefault())) {
                "clarify" -> brainResult.reply.ifBlank { "Could you clarify that?" }
                "action" -> executeBrainAction(brainResult.action, brainResult.args)
                else -> brainResult.reply.ifBlank { "I am listening." }
            }
            brain.rememberJarvis(response)
            return response
        }

        val ai = try { askAi(raw) } catch (e: Exception) { "AI error: ${e.message}" }
        if (ai != null) {
            brain.rememberJarvis(ai)
            return ai
        }
        val i = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, raw)
        return try { launch(i); "Let me search that for you" } catch (e: Exception) { "Sorry, I didn't get that" }
    }

    private fun executeBrainAction(action: String, args: Map<String, String>): String {
        return when (action.uppercase(Locale.getDefault())) {
            "OPEN_APP" -> openApp(args["app"].orEmpty())
            "SEARCH_GOOGLE" -> {
                val q = args["query"].orEmpty().trim()
                if (q.isEmpty()) "What should I search for?" else try {
                    launch(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q))
                    "Searching for $q"
                } catch (_: Exception) {
                    launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + URLEncoder.encode(q, "UTF-8"))))
                    "Searching for $q"
                }
            }
            "SEARCH_YOUTUBE" -> {
                val q = args["query"].orEmpty().trim()
                if (q.isEmpty()) openApp("youtube") else try {
                    val url = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8")
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage("com.google.android.youtube")
                    launch(i)
                    "Searching YouTube for $q"
                } catch (_: Exception) { "I couldn't open YouTube" }
            }
            "VOLUME" -> when (args["mode"]?.lowercase(Locale.getDefault())) {
                "up" -> adjustVolume(true)
                "down" -> adjustVolume(false)
                "max" -> setVolumeAbsolute(true)
                "min" -> setVolumeAbsolute(false)
                "mute" -> muteVolume()
                else -> "Should I increase or decrease the volume?"
            }
            "TORCH" -> setTorch(args["mode"]?.lowercase(Locale.getDefault()) != "off")
            "TIMER" -> {
                val seconds = args["seconds"]?.toIntOrNull() ?: return "How long should the timer be?"
                try {
                    launch(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                    "Timer set for $seconds seconds"
                } catch (_: Exception) { "I couldn't set the timer" }
            }
            "CALL" -> call(args["target"].orEmpty())
            "BACK" -> a11y(JarvisAccessibilityService.instance) { it.global(AccessibilityService.GLOBAL_ACTION_BACK); "Going back" }
            "HOME" -> a11y(JarvisAccessibilityService.instance) { it.global(AccessibilityService.GLOBAL_ACTION_HOME); "Home" }
            "RECENTS" -> a11y(JarvisAccessibilityService.instance) { it.global(AccessibilityService.GLOBAL_ACTION_RECENTS); "Recent apps" }
            "NOTIFICATIONS" -> a11y(JarvisAccessibilityService.instance) { it.global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); "Notifications" }
            "SCREENSHOT" -> a11y(JarvisAccessibilityService.instance) { it.global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT); "Screenshot taken" }
            "SCROLL" -> {
                val up = args["direction"]?.equals("up", true) == true
                a11y(JarvisAccessibilityService.instance) { it.scroll(!up); if (up) "Scrolling up" else "Scrolling down" }
            }
            "CLICK" -> {
                val target = args["target"].orEmpty().trim()
                if (target.isEmpty()) "What should I click?" else a11y(JarvisAccessibilityService.instance) {
                    if (it.clickText(target)) "Clicked $target" else "I couldn't find $target on the screen"
                }
            }
            "TYPE" -> {
                val value = args["text"].orEmpty()
                if (value.isEmpty()) "What should I type?" else a11y(JarvisAccessibilityService.instance) {
                    if (it.typeText(value)) "Typed" else "I couldn't find a text field"
                }
            }
            "WIFI" -> controlWifi(args["mode"]?.lowercase(Locale.getDefault()) ?: "settings")
            "BLUETOOTH" -> controlBluetooth(args["mode"]?.lowercase(Locale.getDefault()) ?: "settings")
            "BRIGHTNESS" -> changeBrightness(args["mode"]?.lowercase(Locale.getDefault()) ?: "settings")
            "QUICK_SETTINGS" -> a11y(JarvisAccessibilityService.instance) {
                it.global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                "Opening Quick Settings"
            }
            else -> "I understood the request, but I don't have that action yet."
        }
    }

    private fun controlWifi(mode: String): String {
        if (mode == "settings") { launch(Intent(Settings.ACTION_WIFI_SETTINGS)); return "Opening Wi-Fi settings" }
        val acc = JarvisAccessibilityService.instance ?: return "Please enable my Accessibility Service first"
        acc.global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!acc.clickAnyText(listOf("Wi-Fi", "WiFi", "Internet", "वाई-फ़ाई", "वाईफाई"))) Bus.log("Wi-Fi tile not found")
        }, 450)
        return "Trying to turn Wi-Fi " + if (mode == "on") "on" else "off"
    }

    private fun controlBluetooth(mode: String): String {
        if (mode == "settings") { launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return "Opening Bluetooth settings" }
        val acc = JarvisAccessibilityService.instance ?: return "Please enable my Accessibility Service first"
        acc.global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!acc.clickAnyText(listOf("Bluetooth", "BT", "ब्लूटूथ"))) Bus.log("Bluetooth tile not found")
        }, 450)
        return "Trying to turn Bluetooth " + if (mode == "on") "on" else "off"
    }

    private fun changeBrightness(mode: String): String {
        if (!Settings.System.canWrite(ctx)) {
            launch(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName)))
            return "Please allow JARVIS to modify system settings"
        }
        val current = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        val value = when (mode) {
            "max" -> 255
            "min" -> 1
            "up" -> (current + 32).coerceAtMost(255)
            "down" -> (current - 32).coerceAtLeast(1)
            else -> current
        }
        Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
        return if (mode == "settings") "Brightness settings ready" else "Brightness " + (value * 100 / 255) + " percent"
    }

    private fun adjustVolume(up: Boolean): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        repeat(4) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
        return if (up) "Volume up" else "Volume down"
    }

    private fun setVolumeAbsolute(max: Boolean): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.setStreamVolume(AudioManager.STREAM_MUSIC, if (max) am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) else 0, AudioManager.FLAG_SHOW_UI)
        return if (max) "Volume maximum" else "Volume minimum"
    }

    private fun muteVolume(): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
        return "Muted"
    }

    private fun norm(s: String): String = s.lowercase().replace(Regex("[^\\p{L}\\p{N}\\p{M}\\s]"), " ").replace(Regex("\\s+"), " ").trim()
    private fun strip(s: String, words: Set<String>): String = s.split(" ").filter { it.isNotEmpty() && it !in words }.joinToString(" ")
    private inline fun a11y(acc: JarvisAccessibilityService?, block: (JarvisAccessibilityService) -> String): String =
        if (acc == null) "Please enable my Accessibility Service first" else block(acc)

    private fun launch(i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val c: Context = JarvisAccessibilityService.instance ?: ctx
        c.startActivity(i)
    }

    private fun launchPackage(pkg: String, label: String): String {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val activity = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL).firstOrNull()?.activityInfo
        if (activity != null) {
            launch(Intent(intent).setClassName(activity.packageName, activity.name))
            return "Opening $label"
        }
        val fallback = pm.getLaunchIntentForPackage(pkg)
        if (fallback != null) {
            launch(fallback)
            return "Opening $label"
        }
        return "I couldn't open $label"
    }

    private fun setTorch(on: Boolean): String {
        return try {
            val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return "This phone has no flashlight"
            cm.setTorchMode(id, on)
            torchOn = on
            if (on) "Torch on" else "Torch off"
        } catch (e: Exception) { "I couldn't control the torch" }
    }

    private data class App(val label: String, val pkg: String)
    private fun installedApps(): List<App> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0).map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
    }

    private fun findInstalledApp(spoken: String): App? {
        var name = spoken
        aliases.forEach { (k, v) -> if (name.contains(k)) name = name.replace(k, v) }
        val n = name.replace(Regex("[^\\p{L}\\p{N}]"), "").lowercase()
        if (n.isEmpty()) return null

        val apps = installedApps().map { it to it.label.replace(Regex("[^\\p{L}\\p{N}]"), "").lowercase() }
        return apps.firstOrNull { it.second == n }?.first
            ?: apps.firstOrNull { it.second.startsWith(n) }?.first
            ?: apps.firstOrNull { it.second.contains(n) }?.first
            ?: apps.firstOrNull { it.second.length >= 3 && n.contains(it.second) }?.first
    }

    private fun openApp(spoken: String): String {
        var name = spoken
        aliases.forEach { (k, v) -> if (name.contains(k)) name = name.replace(k, v) }
        val normalized = name.replace(Regex("[^\\p{L}\\p{N}]"), "").lowercase()

        val knownPkg = packageAliases.entries.firstOrNull { normalized.contains(it.key) }?.value
        if (knownPkg != null) {
            val result = launchPackage(knownPkg, name)
            if (result.startsWith("Opening")) return result
        }

        val hit = findInstalledApp(name) ?: return "I couldn't find an app called ${spoken}"
        val i = ctx.packageManager.getLaunchIntentForPackage(hit.pkg)
        if (i != null) {
            launch(i)
            return "Opening ${hit.label}"
        }
        return launchPackage(hit.pkg, hit.label)
    }

    private fun call(name: String): String {
        if (name.isEmpty()) { launch(Intent(Intent.ACTION_DIAL)); return "Opening the dialer" }
        val digits = name.replace(" ", "")
        val number = if (digits.matches(Regex("\\+?\\d{5,}"))) digits else lookupContact(name) ?: return "I couldn't find ${name} in your contacts"
        val canCall = ctx.checkSelfPermission(android.Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
        launch(Intent(action, Uri.parse("tel:" + Uri.encode(number))))
        return "Calling ${name}"
    }

    private fun lookupContact(name: String): String? {
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val c = ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?", arrayOf("%${name}%"), null) ?: return null
        c.use { return if (it.moveToFirst()) it.getString(0) else null }
    }

    private fun askAi(question: String): String? {
        val key = prefs.geminiKey
        if (key.isEmpty()) return null
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/${prefs.geminiModel}:generateContent")
        val body = JSONObject().put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "You are JARVIS, a friendly voice assistant on an Android phone. Answer in at most two short sentences, no markdown, in the same language style the user used (English, Hindi or Hinglish).")))).put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", question)))))
        val c = url.openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 10000
            c.readTimeout = 20000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-goog-api-key", key)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) {
                val err = c.errorStream?.bufferedReader()?.readText().orEmpty()
                Bus.log("AI error ${c.responseCode}: ${err.take(200)}")
                return "The AI service returned error ${c.responseCode}. Check your API key and model name."
            }
            val resp = c.inputStream.bufferedReader().readText()
            return JSONObject(resp).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
        } finally { c.disconnect() }
    }
}
