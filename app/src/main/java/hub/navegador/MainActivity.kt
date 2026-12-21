package hub.navegador

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.view.Gravity
import android.view.View

// Passo 1: navegador mínimo (barra de endereço + WebView), sem AndroidX para ficar leve.
class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var barra: EditText
    private lateinit var botao: Button
    private val detector by lazy { assets.open("detector.js").bufferedReader().readText() }
    var resultado: JSONObject? = null // último resultado do detector
        set(v) { field = v; if (::botao.isInitialized) mostrarBotao() }

    // Ponte JS -> app. Qualquer página pode chamar, então só aceita dados (nada executa).
    inner class Ponte {
        @JavascriptInterface fun resultado(json: String) = runOnUiThread {
            resultado = if (json.isEmpty()) null else runCatching { JSONObject(json) }.getOrNull()
            resultado?.let { r -> itemAtual(r)?.let { Guardado.assistiu(this@MainActivity, it) } }
        }
    }

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        barra = EditText(this).apply {
            setSingleLine(); setSelectAllOnFocus(true); hint = "Endereço ou busca"
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ -> abrir(text.toString()); true }
        }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(Ponte(), "Hub")
            webViewClient = object : WebViewClient() {
                var erro = false // página principal respondeu 4xx/5xx: não procura episódios nela
                override fun onPageStarted(v: WebView, url: String, f: android.graphics.Bitmap?) { resultado = null; erro = false }
                override fun onReceivedHttpError(v: WebView, req: android.webkit.WebResourceRequest, resp: android.webkit.WebResourceResponse) {
                    if (req.isForMainFrame && resp.statusCode >= 400) erro = true
                }
                override fun onPageFinished(v: WebView, url: String) {
                    barra.setText(url)
                    if (erro) return
                    // onPageFinished pode disparar mais de uma vez: roda o detector só uma vez por página.
                    v.evaluateJavascript("if(!window.__episodios){$detector\n;window.__episodios.then(r=>Hub.resultado(r?JSON.stringify(r):''),()=>Hub.resultado(''))}", null)
                }
            }
        }
        botao = Button(this).apply {
            isAllCaps = false; setTextColor(android.graphics.Color.WHITE); elevation = 12f
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xFFE53935.toInt()); cornerRadius = 80f }
            setPadding(48, 0, 48, 0); visibility = View.GONE; setOnClickListener { abrirGaleria() } }
        val area = FrameLayout(this).apply {
            addView(web, FrameLayout.LayoutParams(-1, -1))
            addView(botao, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, 32, 48) })
        }
        val menu = Button(this).apply { text = "☰"; textSize = 20f; background = null; setOnClickListener { abrirMenu() } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true // Android 15 desenha atrás das barras do sistema
            addView(LinearLayout(this@MainActivity).apply {
                addView(barra, LinearLayout.LayoutParams(0, -2, 1f)); addView(menu, LinearLayout.LayoutParams(-2, -2))
            }, LinearLayout.LayoutParams(-1, -2))
            addView(area, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        web.requestFocus() // sem teclado aberto ao iniciar
        if (estado != null) web.restoreState(estado) else abrir(intent?.dataString ?: "https://duckduckgo.com")
    }

    private fun mostrarBotao() {
        val r = resultado
        val temps = r?.optJSONArray("temporadas")
        val n = temps?.length() ?: 0
        val eps = (0 until n).sumOf { temps!!.getJSONObject(it).getJSONArray("eps").length() }
        // Página de erro costuma achar 1-2 links soltos: exige a página na lista ou 3+ eps.
        val dentro = (0 until n).any { temps!!.getJSONObject(it).optBoolean("atual") }
        botao.visibility = if (dentro || eps >= 3) View.VISIBLE else View.GONE
        if (r == null) return
        val esp = r.optJSONArray("especiais")?.length() ?: 0
        botao.text = "▶ $eps episódios" + (if (esp > 0) " + $esp especiais" else "")
    }

    // Entrada de histórico/favorito: série + episódio desta página (se ela está na lista).
    private fun itemAtual(r: JSONObject): JSONObject? {
        val url = web.url ?: return null
        val temps = r.optJSONArray("temporadas") ?: return null
        for (i in 0 until temps.length()) {
            val eps = temps.getJSONObject(i).getJSONArray("eps")
            for (k in 0 until eps.length()) if (eps.getJSONObject(k).optString("url") == url) {
                val info = r.optJSONObject("info")
                return JSONObject().put("titulo", info?.optString("titulo") ?: "").put("capa", info?.optString("capa") ?: "")
                    .put("url", url).put("n", eps.getJSONObject(k).opt("n")).put("temporada", temps.getJSONObject(i).opt("temporada"))
            }
        }
        return null
    }

    // Menu: continuar assistindo + favoritos.
    private fun abrirMenu() {
        val fav = Guardado.lista(this, "favoritos"); val hist = Guardado.lista(this, "historico")
        val itens = fav.map { "★ " + it.optString("titulo") } + hist.map { "▶ " + it.optString("titulo") + " — T" + it.opt("temporada") + " ep " + numTxt(it.opt("n")) }
        val urls = fav.map { it.optString("url") } + hist.map { it.optString("url") }
        android.app.AlertDialog.Builder(this).setTitle(if (itens.isEmpty()) "Nada salvo ainda" else "Favoritos e histórico")
            .setItems(itens.toTypedArray()) { _, i -> abrir(urls[i]) }.show()
    }

    private fun abrirGaleria() {
        GaleriaActivity.dados = resultado ?: return
        GaleriaActivity.atual = web.url
        startActivity(android.content.Intent(this, GaleriaActivity::class.java))
    }

    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); i.dataString?.let(::abrir) }

    private fun abrir(t: String) {
        val s = t.trim()
        web.loadUrl(when {
            s.startsWith("http://") || s.startsWith("https://") -> s
            s.contains('.') && !s.contains(' ') -> "https://$s"
            else -> "https://duckduckgo.com/?q=" + android.net.Uri.encode(s)
        })
    }

    override fun onSaveInstanceState(s: Bundle) { super.onSaveInstanceState(s); web.saveState(s) }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (code == KeyEvent.KEYCODE_BACK && web.canGoBack()) { web.goBack(); return true }
        return super.onKeyDown(code, e)
    }
}

fun numTxt(n: Any?) = (n as? Number)?.let { if (it.toDouble() % 1 == 0.0) it.toLong().toString() else it.toString() } ?: (n?.toString() ?: "")
