package hub.navegador

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

// Ícones desenhados em traço único (grade 24×24), sem emoji nem biblioteca. Caminho fixo: desenho barato.
class Icone(private val nome: String, cor: Int = 0xFFFFFFFF.toInt()) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cor; style = Paint.Style.STROKE; strokeWidth = 2f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val path = Path().apply {
        when (nome) {
            "YouTube" -> { moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close() }
            "Navegador" -> {
                addCircle(12f, 12f, 9f, Path.Direction.CW)
                addOval(RectF(8f, 3f, 16f, 21f), Path.Direction.CW)
                moveTo(3.5f, 9f); lineTo(20.5f, 9f); moveTo(3.5f, 15f); lineTo(20.5f, 15f)
            }
            "Favoritos" -> {
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) 9.5f else 4f; val a = Math.toRadians(-90.0 + 36 * i)
                    val x = 12f + r * Math.cos(a).toFloat(); val y = 12.5f + r * Math.sin(a).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            "IA" -> { // brilho de 4 pontas
                moveTo(12f, 3f); quadTo(13f, 11f, 21f, 12f); quadTo(13f, 13f, 12f, 21f); quadTo(11f, 13f, 3f, 12f); quadTo(11f, 11f, 12f, 3f); close()
            }
            "Salvos" -> { moveTo(7f, 3.5f); lineTo(17f, 3.5f); lineTo(17f, 20.5f); lineTo(12f, 16.5f); lineTo(7f, 20.5f); close() } // marcador
            "Ferramentas" -> { // três controles deslizantes
                for ((y, x) in listOf(6f to 15f, 12f to 9f, 18f to 13f)) { moveTo(4f, y); lineTo(20f, y); addCircle(x, y, 2f, Path.Direction.CW) }
            }
            "Histórico" -> { addCircle(12f, 12f, 9f, Path.Direction.CW); moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f) }
            else -> { moveTo(4f, 11f); lineTo(12f, 4f); lineTo(20f, 11f); moveTo(6f, 9.5f); lineTo(6f, 20f); lineTo(18f, 20f); lineTo(18f, 9.5f); moveTo(10f, 20f); lineTo(10f, 14f); lineTo(14f, 14f); lineTo(14f, 20f) }
        }
    }
    override fun draw(c: Canvas) {
        val b = bounds; val s = minOf(b.width(), b.height()) / 24f
        c.save(); c.translate(b.exactCenterX() - 12 * s, b.exactCenterY() - 12 * s); c.scale(s, s); c.drawPath(path, p); c.restore()
    }
    override fun setAlpha(a: Int) { p.alpha = a }
    override fun setColorFilter(f: ColorFilter?) { p.colorFilter = f }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
