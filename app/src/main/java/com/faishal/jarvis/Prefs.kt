package com.faishal.jarvis

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    var geminiKey: String
        get() = sp.getString("gkey", "") ?: ""
        set(v) = sp.edit().putString("gkey", v.trim()).apply()

    var geminiModel: String
        get() = sp.getString("gmodel", "gemini-2.5-flash") ?: "gemini-2.5-flash"
        set(v) = sp.edit().putString("gmodel", v.trim()).apply()

    var picoKey: String
        get() = sp.getString("pkey", "") ?: ""
        set(v) = sp.edit().putString("pkey", v.trim()).apply()

    var lang: String
        get() = sp.getString("lang", "hi-IN") ?: "hi-IN"
        set(v) = sp.edit().putString("lang", v.trim()).apply()
}