package com.faishal.jarvis

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    var geminiKey: String
        get() = sp.getString("gkey", "") ?: ""
        set(v) = sp.edit().putString("gkey", v.trim()).apply()

    var geminiModel: String
        get() {
            val saved = sp.getString("gmodel", "")?.trim().orEmpty()
            return if (saved.isBlank() || saved == "gemini-2.5-flash") "gemini-3.5-flash-lite" else saved
        }
        set(v) = sp.edit().putString("gmodel", v.trim()).apply()
    var lang: String
        get() = sp.getString("lang", "hi-IN") ?: "hi-IN"
        set(v) = sp.edit().putString("lang", v.trim()).apply()

    var extraWake: String
        get() = sp.getString("extra_wake", "") ?: ""
        set(v) = sp.edit().putString("extra_wake", v.trim()).apply()
}