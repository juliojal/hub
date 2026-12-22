package hub.navegador

import android.app.Activity
import android.graphics.Color
import android.media.AudioManager
import android.os.SystemClock
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView

// Camada sobre o vídeo em tela cheia: toque duplo nas laterais pula 10 s, arrastar na vertical
// muda o brilho (esquerda) ou o volume (direita). Toque simples é repassado ao player do site.
// shortcut: o pulo usa o primeiro <video> da página; vídeo dentro de iframe de outro domínio não pula, só brilho/volume.
class Gestos(private val a: Activity, private val web: WebView, private val video: View) : FrameLayout(a) {
    private val aviso = TextView(a).apply {
        setTextColor(Color.WHITE); textSize = 18f; alpha = 0f; setPadding(40, 20, 40, 20)
        background = android.graphics.drawable.GradientDrawable().apply { setColor(0x99000000.toInt()); cornerRadius = 60f }
    }
    private val audio = a.getSystemService(AudioManager::class.java)
    private var eixo = 0 // 0 = indefinido, 1 = vertical (ajuste), 2 = outro (ignora)
    private var brilho = -1f; private var volume = 0f

    init { addView(aviso, LayoutParams(-2, -2, Gravity.CENTER)) }

    private fun mostrar(t: String) {
        aviso.text = t; aviso.animate().cancel(); aviso.alpha = 1f
        aviso.animate().alpha(0f).setStartDelay(700).setDuration(250).start()
    }

    private fun repassar(e: MotionEvent) { // toque simples sintético para os controles do player
        val t = SystemClock.uptimeMillis()
        for (acao in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP))
            MotionEvent.obtain(t, t, acao, e.x, e.y, 0).also { video.dispatchTouchEvent(it); it.recycle() }
    }

    private val detector = GestureDetector(a, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            eixo = 0; volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
            brilho = a.window.attributes.screenBrightness.takeIf { it >= 0 } ?: 0.5f
            return true
        }
        override fun onSingleTapConfirmed(e: MotionEvent) = true.also { repassar(e) }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            val s = if (e.x < width / 2) -10 else 10
            web.evaluateJavascript("(function(){var v=document.querySelector('video');if(v)v.currentTime+=$s})()", null)
            mostrar(if (s > 0) "+10 s" else "−10 s")
            return true
        }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            val ini = e1 ?: return false
            if (eixo == 0) eixo = if (Math.abs(e2.y - ini.y) > Math.abs(e2.x - ini.x)) 1 else 2
            if (eixo != 1) return false
            val passo = dy / height // para cima = positivo
            if (ini.x < width / 2) {
                brilho = (brilho + passo).coerceIn(0.01f, 1f)
                a.window.attributes = a.window.attributes.apply { screenBrightness = brilho }
                mostrar("☀ " + (brilho * 100).toInt() + "%")
            } else {
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                volume = (volume + passo * max * 1.5f).coerceIn(0f, max.toFloat())
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume.toInt(), 0)
                mostrar("🔊 " + volume.toInt() + "/" + max)
            }
            return true
        }
    })

    override fun onTouchEvent(e: MotionEvent) = detector.onTouchEvent(e) || true
}
