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
    Opcao("🕘", "Histórico", 0xFF43A047.toInt()),
    Opcao("+", "Salvos", 0xFF00897B.toInt()),
    Opcao("☰", "Ferramentas", 0xFF8E24AA.toInt()))

// Leque em semicírculo acima da casinha; o item na direção do dedo cresce.
class MenuRadial(c: Context, private val cx: Float, private val cy: Float) : View(c) {
    private val d = resources.displayMetrics.density
    private val raio = 150 * d
    var sel = -1; private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER }
    private val icones = OPCOES.map { Icone(it.nome) }
    private var prog = 0f // abertura 0..1, só muda raio/alpha no desenho
    private var cresce = FloatArray(OPCOES.size)
    init {
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220; interpolator = android.view.animation.DecelerateInterpolator(2f)
            addUpdateListener { prog = it.animatedValue as Float; invalidate() }; start()
        }
    }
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
        cv.drawColor(((0xAA * prog).toInt() shl 24))
        var anima = false
        for (i in OPCOES.indices) {
            val o = OPCOES[i]; val alvo = if (i == sel) 1f else 0f
            cresce[i] += (alvo - cresce[i]) * 0.35f; if (Math.abs(alvo - cresce[i]) > 0.01f) anima = true else cresce[i] = alvo
            val r = (28 + 12 * cresce[i]) * d * prog
            val x = cx + (raio * prog * cos(ang(i))).toFloat(); val y = cy - (raio * prog * sin(ang(i))).toFloat()
            p.color = o.cor; p.alpha = (255 * prog).toInt(); cv.drawCircle(x, y, r, p)
            val ic = (r * 0.55f).toInt(); icones[i].setBounds((x - ic).toInt(), (y - ic).toInt(), (x + ic).toInt(), (y + ic).toInt()); icones[i].draw(cv)
            if (i == sel) { txt.textSize = 16 * d; cv.drawText(o.nome.t(), cx, cy - raio - 60 * d, txt) }
        }
        if (anima) postInvalidateOnAnimation()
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
