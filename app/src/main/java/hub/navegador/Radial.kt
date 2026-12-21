package hub.navegador

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class Opcao(val icone: String, val nome: String, val cor: Int)

val OPCOES = listOf(
    Opcao("▶", "YouTube", 0xFFE53935.toInt()),
    Opcao("🌐", "Navegador", 0xFF1E88E5.toInt()),
    Opcao("⌂", "Início", 0xFF555555.toInt()),
    Opcao("★", "Favoritos", 0xFFF9A825.toInt()),
    Opcao("🕘", "Histórico", 0xFF43A047.toInt()))

// Leque em semicírculo acima da casinha; o item na direção do dedo cresce.
class MenuRadial(c: Context, private val cx: Float, private val cy: Float) : View(c) {
    private val d = resources.displayMetrics.density
    private val raio = 150 * d
    var sel = -1; private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER }
    private fun ang(i: Int) = Math.toRadians(160.0 - 140.0 * i / (OPCOES.size - 1)) // 160° (esq.) até 20° (dir.)

    fun mover(x: Float, y: Float) {
        val dx = x - cx; val dy = cy - y
        val novo = if (hypot(dx, dy) < 40 * d) -1 else {
            val a = atan2(dy.toDouble(), dx.toDouble()).coerceIn(0.0, Math.PI)
            OPCOES.indices.minBy { Math.abs(ang(it) - a) }
        }
        if (novo != sel) { sel = novo; if (novo >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate() }
    }

    override fun onDraw(cv: Canvas) {
        cv.drawColor(0xAA000000.toInt())
        for (i in OPCOES.indices) {
            val o = OPCOES[i]; val grande = i == sel
            val r = (if (grande) 40 else 28) * d
            val x = cx + (raio * cos(ang(i))).toFloat(); val y = cy - (raio * sin(ang(i))).toFloat()
            p.color = o.cor; cv.drawCircle(x, y, r, p)
            txt.textSize = (if (grande) 28 else 20) * d; cv.drawText(o.icone, x, y + txt.textSize / 3, txt)
            if (grande) { txt.textSize = 16 * d; cv.drawText(o.nome, cx, cy - raio - 60 * d, txt) }
        }
    }
}

// Toque curto: clique normal. Segurar: abre o leque; arrastar escolhe; soltar executa.
@SuppressLint("ClickableViewAccessibility")
fun instalarRadial(casa: View, raiz: FrameLayout, escolher: (Opcao) -> Unit) {
    var menu: MenuRadial? = null
    val abrir = Runnable {
        val l = IntArray(2).also(casa::getLocationInWindow); val r = IntArray(2).also(raiz::getLocationInWindow)
        menu = MenuRadial(casa.context, l[0] - r[0] + casa.width / 2f, l[1] - r[1] + casa.height / 2f)
        raiz.addView(menu, FrameLayout.LayoutParams(-1, -1)); casa.bringToFront()
        casa.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
    casa.setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { v.isPressed = true; v.postDelayed(abrir, 350) }
            MotionEvent.ACTION_MOVE -> menu?.mover(e.rawX - IntArray(2).also(raiz::getLocationOnScreen)[0], e.rawY - IntArray(2).also(raiz::getLocationOnScreen)[1])
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.isPressed = false; v.removeCallbacks(abrir)
                val m = menu
                if (m == null) { if (e.actionMasked == MotionEvent.ACTION_UP) v.performClick() }
                else { raiz.removeView(m); menu = null; if (m.sel >= 0 && e.actionMasked == MotionEvent.ACTION_UP) escolher(OPCOES[m.sel]) }
            }
        }
        true
    }
}
