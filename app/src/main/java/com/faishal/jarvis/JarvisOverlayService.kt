package com.faishal.jarvis

import android.app.Service
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.graphics.Color
import kotlin.math.sin

class JarvisOverlayService : Service() {
    private var wm: WindowManager? = null
    private var view: JarvisPillView? = null

    override fun onCreate() {
        super.onCreate()
        if (!android.provider.Settings.canDrawOverlays(this)) return

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        view = JarvisPillView().also { v ->
            val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                dp(58),
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                android.graphics.PixelFormat.TRANSLUCENT
            )
            p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            p.y = dp(8)
            try { wm?.addView(v, p) } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        try { view?.stop() } catch (_: Exception) {}
        try { view?.let { wm?.removeView(it) } } catch (_: Exception) {}
        view = null
        wm = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    inner class JarvisPillView : View(this@JarvisOverlayService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pill = RectF()
        private val handler = Handler(Looper.getMainLooper())
        private var phase = 0f
        private var running = true

        private val tick = object : Runnable {
            override fun run() {
                phase += 0.18f
                invalidate()
                if (running) handler.postDelayed(this, 32)
            }
        }

        init {
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            handler.post(tick)
        }

        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            val d = resources.displayMetrics.density
            val w = width.toFloat()
            val h = height.toFloat()

            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(7, 8, 12)
            pill.set(0f, 0f, w, h)
            c.drawRoundRect(pill, h / 2f, h / 2f, paint)

            paint.color = Color.rgb(0, 212, 255)
            val bars = 7
            val bw = 3.5f * d
            val gap = 4f * d
            val total = bars * bw + (bars - 1) * gap
            var x = (w - total) / 2f

            for (i in 0 until bars) {
                val wave = ((sin(phase + i * 0.8f) + 1f) / 2f)
                val bh = (8f + wave * 22f) * d
                val top = (h - bh) / 2f
                paint.color = Color.rgb(
                    70 + (wave * 30).toInt(),
                    210 + (wave * 35).toInt().coerceAtMost(45),
                    255
                )
                c.drawRoundRect(x, top, x + bw, top + bh, bw, bw, paint)
                x += bw + gap
            }
        }

        fun stop() {
            running = false
            handler.removeCallbacksAndMessages(null)
        }
    }
}
