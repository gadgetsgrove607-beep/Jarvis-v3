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
        return "You are the reasoning brain of JARVIS, an Android voice assistant.\n" +
            "The user speaks English, Hindi, or Hinglish. Be natural, concise, and human.\n" +
            "Use previous turns for context. Return ONLY valid JSON.\n" +
            "Allowed kind: action, clarify, reply.\n" +
            "Actions: OPEN_APP(app), SEARCH_GOOGLE(query), SEARCH_YOUTUBE(query), VOLUME(mode up/down/max/min/mute), TORCH(mode on/off), TIMER(seconds), CALL(target), BACK, HOME, RECENTS, NOTIFICATIONS, SCREENSHOT, SCROLL(direction up/down), WIFI, BLUETOOTH.\n" +
            "For clarification return {\\"kind\\":\\"clarify\\",\\"reply\\":\\"short question\\"}. For conversation return {\\"kind\\":\\"reply\\",\\"reply\\":\\"short answer\\"}.\n" +
            "If important information is missing or ambiguous, clarify instead of guessing. Never claim an action succeeded. Keep replies to 1-2 short spoken sentences and match the user language/style.\n\n" +
            "Conversation:\n" + h + "\n\nCurrent user:\n" + userText
    }

    private fun request(prompt: String, key: String): String? {
        val model = prefs.geminiModel.ifBlank { "gemini-2.5-flash" }
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val body = JSONObject().put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt))))
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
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
                Bus.log("Brain error ${c.responseCode}: ${(c.errorStream?.bufferedReader()?.readText().orEmpty()).take(180)}")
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