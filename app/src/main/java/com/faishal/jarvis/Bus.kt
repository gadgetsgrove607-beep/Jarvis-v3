package com.faishal.jarvis

import android.os.Handler
import android.os.Looper

object Bus {
    var listener: ((String) -> Unit)? = null
    val history = ArrayDeque<String>()
    private val main = Handler(Looper.getMainLooper())

    fun log(msg: String) {
        synchronized(history) {
            history.addLast(msg)
            while (history.size > 80) history.removeFirst()
        }
        main.post { listener?.invoke(msg) }
    }
}
