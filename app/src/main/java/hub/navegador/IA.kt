package hub.navegador

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast

// Abre o Gemini do próprio usuário: app oficial se instalado; senão aba do Chrome (Custom Tab),
// que já usa a conta Google logada no Chrome. WebView não serve: o Google bloqueia login nela.
fun abrirGemini(a: Activity, pagina: String?) {
    if (!pagina.isNullOrBlank()) {
        (a.getSystemService(Activity.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .setPrimaryClip(android.content.ClipData.newPlainText("link", pagina))
        Toast.makeText(a, "Link da página copiado: cole no Gemini".t(), Toast.LENGTH_SHORT).show()
    }
    a.packageManager.getLaunchIntentForPackage("com.google.android.apps.bard")?.let { return a.startActivity(it) }
    val url = Uri.parse("https://gemini.google.com/app")
    val aba = Intent(Intent.ACTION_VIEW, url).putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
    runCatching { a.startActivity(Intent(aba).setPackage("com.android.chrome")) }
        .onFailure { runCatching { a.startActivity(aba) } }
}

// Balão flutuante arrastável; toque abre o Gemini. Gruda na borda mais próxima ao soltar.
@SuppressLint("ClickableViewAccessibility")
fun balaoIA(a: Activity, pagina: () -> String?): View = View(a).apply {
    val d = resources.displayMetrics.density
    contentDescription = "Gemini"; elevation = 12 * d
    background = android.graphics.drawable.LayerDrawable(arrayOf(
        android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF4285F4.toInt(), 0xFF9B72CB.toInt(), 0xFFD96570.toInt())).apply { shape = android.graphics.drawable.GradientDrawable.OVAL },
        Icone("IA"))).apply { val m = (13 * d).toInt(); setLayerInset(1, m, m, m, m) }
    var x0 = 0f; var y0 = 0f; var moveu = false
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.rawX - v.translationX; y0 = e.rawY - v.translationY; moveu = false; v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).start() }
            MotionEvent.ACTION_MOVE -> { val nx = e.rawX - x0; val ny = e.rawY - y0
                if (moveu || Math.abs(nx - v.translationX) + Math.abs(ny - v.translationY) > 12 * d) { moveu = true; v.translationX = nx; v.translationY = ny } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                val pai = v.parent as View
                if (moveu) { // encosta na borda esquerda ou direita
                    val esq = v.left + v.translationX + v.width / 2 < pai.width / 2
                    v.animate().translationX(if (esq) -(v.left - 12 * d) else 0f).setDuration(200).start()
                } else if (e.actionMasked == MotionEvent.ACTION_UP) abrirGemini(a, pagina())
            }
        }
        true
    }
}
