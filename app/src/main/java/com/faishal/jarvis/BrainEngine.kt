package com.faishal.jarvis

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class BrainEngine(context: Context) {
    private val ctx = context.applicationContext
    private val prefs = Prefs(ctx)
    private val history = ArrayDeque<String>()
    private val maxTurns = 8

    data class Result(val kind: String, val reply: String = "", val action: String = "", val args: Map<String, String> = emptyMap())

    fun rememberUser(text: String) = add("USER: $text")
    fun rememberJarvis(text: String) = add("JARVIS: $text")

    fun decide(userText: String): Result? {
        val key = prefs.geminiKey
        if (key.isBlank()) return null
        val raw = request(buildPrompt(userText), key) ?: return null
        return parse(raw)
    }

    private fun add(line: String) {
        synchronized(history) {
            history.addLast(line)
            while (history.size > maxTurns) history.removeFirst()
        }
    }

    private fun buildPrompt(userText: String): String {
        val h = synchronized(history) { history.joinToString("\\n") }
        return """
You are the reasoning brain of JARVIS, an Android voice assistant.
The user speaks English, Hindi, or Hinglish. Be natural, concise, and human.
Use previous turns for context. Return ONLY valid JSON.
Allowed kind: action, clarify, reply.
Actions: OPEN_APP(app), SEARCH_GOOGLE(query), SEARCH_YOUTUBE(query), VOLUME(mode up/down/max/min/mute), TORCH(mode on/off), TIMER(seconds), CALL(target), BACK, HOME, RECENTS, NOTIFICATIONS, SCREENSHOT, SCROLL(direction up/down), CLICK(target), TYPE(text), WIFI(mode on/off/settings), BLUETOOTH(mode on/off/settings), BRIGHTNESS(mode up/down/max/min/settings), QUICK_SETTINGS.
For clarification return {"kind":"clarify","reply":"short question"}. For conversation return {"kind":"reply","reply":"short answer"}.
If important information is missing or ambiguous, clarify instead of guessing. Never claim an action succeeded. Keep replies to 1-2 short spoken sentences and match the user language/style.

Conversation:
$h

Current user:
$userText
""".trimIndent()
    }
    private fun request(prompt: String, key: String): String? {
        val model = prefs.geminiModel.ifBlank { "gemini-3.5-flash-lite" }
        val primary = requestModel(prompt, key, model)
        if (primary != null) return primary
        if (model != "gemini-3.5-flash-lite") {
            Bus.log("Brain fallback: trying gemini-3.5-flash-lite")
            return requestModel(prompt, key, "gemini-3.5-flash-lite")
        }
        return null
    }

    private fun requestModel(prompt: String, key: String, model: String): String? {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt))))
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val c = url.openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"
            c.connectTimeout = 10000
            c.readTimeout = 20000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-goog-api-key", key)
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (c.responseCode != 200) {
                Bus.log("Brain error ${c.responseCode} on $model: ${(c.errorStream?.bufferedReader()?.readText().orEmpty()).take(220)}")
                null
            } else {
                JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")?.trim()
            }
        } catch (e: Exception) {
            Bus.log("Brain unavailable: ${e.message}")
            null
        } finally { c.disconnect() }
    }

    private fun parse(raw: String): Result? {
        return try {
            val clean = raw.trim()
            val json = if (clean.startsWith("{")) clean else clean.substringAfter("{").substringBeforeLast("}").let { "{$it}" }
            val o = JSONObject(json)
            val args = mutableMapOf<String, String>()
            val ao = o.optJSONObject("args")
            if (ao != null) {
                val keys = ao.keys()
                while (keys.hasNext()) { val k = keys.next(); args[k] = ao.optString(k, "") }
            }
            Result(o.optString("kind", "reply"), o.optString("reply", "").trim(), o.optString("action", "").trim(), args)
        } catch (_: Exception) {
            Bus.log("Brain returned invalid JSON")
            null
        }
    }
}