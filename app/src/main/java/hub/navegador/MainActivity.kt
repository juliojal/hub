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

// Tela inicial (hub) + página web com botão home; sem AndroidX para ficar leve.
class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var casa: View
    private lateinit var raiz: FrameLayout
    private var telaCheia: View? = null
    private lateinit var titulo: android.widget.TextView
    private lateinit var inicio: android.widget.ScrollView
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
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(Ponte(), "Hub")
            // Tela cheia do vídeo: cobre tudo, some a casinha e as barras do sistema.
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onShowCustomView(v: View, cb: CustomViewCallback) {
                    telaCheia = v; raiz.addView(v, FrameLayout.LayoutParams(-1, -1)); raiz.fitsSystemWindows = false; casa.visibility = View.GONE
                    window.insetsController?.hide(android.view.WindowInsets.Type.systemBars())
                    requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
                override fun onHideCustomView() {
                    telaCheia?.let(raiz::removeView); telaCheia = null; raiz.fitsSystemWindows = true; atualizarCasa()
                    window.insetsController?.show(android.view.WindowInsets.Type.systemBars())
                    requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
            webViewClient = object : WebViewClient() {
                var erro = false // página principal respondeu 4xx/5xx: não procura episódios nela
                override fun onPageStarted(v: WebView, url: String, f: android.graphics.Bitmap?) { resultado = null; erro = false }
                override fun onReceivedHttpError(v: WebView, req: android.webkit.WebResourceRequest, resp: android.webkit.WebResourceResponse) {
                    if (req.isForMainFrame && resp.statusCode >= 400) erro = true
                }
                override fun onPageFinished(v: WebView, url: String) {
                    titulo.text = v.title?.takeIf { it.isNotBlank() } ?: url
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
        casa = botaoCasa(this) { mostrarInicio() }
        titulo = android.widget.TextView(this).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; setTextColor(android.graphics.Color.WHITE); textSize = 15f }
        inicio = android.widget.ScrollView(this).apply { setBackgroundColor(FUNDO) }
        val topo = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(FUNDO)
            setPadding(dp(16), dp(12), dp(16), dp(12)); addView(titulo, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val pagina = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(topo, LinearLayout.LayoutParams(-1, -2)); addView(area, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(FrameLayout(this).apply {
            fitsSystemWindows = true // Android 15 desenha atrás das barras do sistema
            setBackgroundColor(FUNDO)
            addView(pagina, FrameLayout.LayoutParams(-1, -1)); addView(inicio, FrameLayout.LayoutParams(-1, -1))
            addView(casa, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(16) })
            raiz = this
        })
        instalarRadial(casa, raiz) { escolher(it.nome) }
        web.requestFocus() // sem teclado aberto ao iniciar
        when {
            estado != null -> { web.restoreState(estado); if (estado.getBoolean("inicio")) mostrarInicio() else { inicio.visibility = View.GONE; atualizarCasa() } }
            intent?.dataString != null -> abrir(intent.dataString!!)
            else -> mostrarInicio()
        }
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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun texto(t: String, tam: Float, cor: Int = android.graphics.Color.WHITE) = android.widget.TextView(this).apply { text = t; textSize = tam; setTextColor(cor) }

    // Tela inicial estilo IPTV: blocos de atalho + continuar assistindo (nada de sites de anime fixos).
    private fun mostrarInicio() {
        val col = coluna("Hub")
        val hist = Guardado.lista(this, "historico"); val fav = Guardado.lista(this, "favoritos")
        val blocos = listOf(
            Triple("▶", "YouTube", 0xFFE53935.toInt()) to { abrir("https://m.youtube.com") },
            Triple("🌐", "Navegador", 0xFF1E88E5.toInt()) to { pedirEndereco() },
            Triple("★", "Favoritos", 0xFFF9A825.toInt()) to { mostrarLista("Favoritos", fav) },
            Triple("🕘", "Histórico", 0xFF43A047.toInt()) to { mostrarLista("Histórico", hist) })
        for (par in blocos.chunked(2)) col.addView(LinearLayout(this).apply {
            for ((t, acao) in par) addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; isFocusable = true
                background = android.graphics.drawable.GradientDrawable().apply { setColor(t.third); cornerRadius = dp(16).toFloat() }
                addView(texto(t.first, 34f).apply { gravity = Gravity.CENTER })
                addView(texto(t.second, 16f).apply { gravity = Gravity.CENTER; setTypeface(typeface, android.graphics.Typeface.BOLD) })
                setOnClickListener { acao() }
            }, LinearLayout.LayoutParams(0, dp(120), 1f).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        secao(col, "Continuar assistindo", hist) { "T" + it.opt("temporada") + " · ep " + numTxt(it.opt("n")) }
        if (hist.isEmpty()) col.addView(texto("Abra um episódio pelo Navegador: o Hub monta a lista de episódios e guarda aqui onde você parou.", 14f, 0xFFAAAAAA.toInt()), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })
        exibir(col)
    }

    private fun coluna(nome: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(20), dp(16), dp(24))
        addView(texto(nome, 30f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) }, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(12) })
    }
    private fun exibir(v: View) { inicio.removeAllViews(); inicio.addView(v); inicio.scrollTo(0, 0); inicio.visibility = View.VISIBLE; emLista = v.tag == "lista"; atualizarCasa() }
    private fun atualizarCasa() { casa.visibility = if (telaCheia == null && (inicio.visibility != View.VISIBLE || emLista)) View.VISIBLE else View.GONE }
    private var emLista = false

    // Favoritos/Histórico em tela cheia: grade de capas.
    private fun mostrarLista(nome: String, itens: List<JSONObject>) {
        val col = coluna(nome); col.tag = "lista"
        if (itens.isEmpty()) col.addView(texto("Nada aqui ainda.", 14f, 0xFFAAAAAA.toInt()))
        for (fila in itens.chunked(3)) col.addView(LinearLayout(this).apply {
            for (it in fila) addView(cartao(it, if (nome == "Histórico") "T" + it.opt("temporada") + " · ep " + numTxt(it.opt("n")) else ""), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
            repeat(3 - fila.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
        })
        exibir(col)
    }

    fun escolher(nome: String) = when (nome) {
        "YouTube" -> abrir("https://m.youtube.com")
        "Navegador" -> pedirEndereco()
        "Favoritos" -> mostrarLista("Favoritos", Guardado.lista(this, "favoritos"))
        "Histórico" -> mostrarLista("Histórico", Guardado.lista(this, "historico"))
        else -> mostrarInicio()
    }

    private fun pedirEndereco() {
        val campo = EditText(this).apply { setSingleLine(); hint = "Buscar ou digitar endereço"; imeOptions = EditorInfo.IME_ACTION_GO }
        val d = android.app.AlertDialog.Builder(this).setTitle("Navegador").setView(campo)
            .setPositiveButton("Ir") { _, _ -> if (campo.text.isNotBlank()) abrir(campo.text.toString()) }.create()
        campo.setOnEditorActionListener { _, _, _ -> d.dismiss(); if (campo.text.isNotBlank()) abrir(campo.text.toString()); true }
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); d.show(); campo.requestFocus()
    }

    private fun cartao(it: JSONObject, sub: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val img = android.widget.ImageView(context).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP; clipToOutline = true
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xFF2A2A2A.toInt()); cornerRadius = dp(10).toFloat() }
        }
        carregarCapa(it.optString("capa"), it.optString("url"), img)
        addView(img, LinearLayout.LayoutParams(-1, dp(160)))
        addView(texto(it.optString("titulo"), 13f).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
        if (sub.isNotEmpty()) addView(texto(sub, 12f, 0xFFAAAAAA.toInt()))
        setOnClickListener { _ -> abrir(it.optString("url")) }
    }

    private fun secao(col: LinearLayout, nome: String, itens: List<JSONObject>, sub: (JSONObject) -> String) {
        if (itens.isEmpty()) return
        col.addView(texto(nome, 18f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(28); bottomMargin = dp(10) })
        val fila = LinearLayout(this)
        for (it in itens) fila.addView(cartao(it, sub(it)), LinearLayout.LayoutParams(dp(112), -2).apply { marginEnd = dp(12) })
        col.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(fila) })
    }

    private fun abrirGaleria() {
        GaleriaActivity.dados = resultado ?: return
        GaleriaActivity.atual = web.url
        startActivity(android.content.Intent(this, GaleriaActivity::class.java))
    }

    override fun onNewIntent(i: android.content.Intent) {
        super.onNewIntent(i)
        if (i.action == INICIO) escolher(i.getStringExtra("opcao") ?: "Início") else i.dataString?.let(::abrir)
    }

    private fun abrir(t: String) {
        val s = t.trim()
        inicio.visibility = View.GONE; atualizarCasa()
        web.loadUrl(when {
            s.startsWith("http://") || s.startsWith("https://") -> s
            s.contains('.') && !s.contains(' ') -> "https://$s"
            else -> "https://duckduckgo.com/?q=" + android.net.Uri.encode(s)
        })
    }

    override fun onSaveInstanceState(s: Bundle) { super.onSaveInstanceState(s); web.saveState(s); s.putBoolean("inicio", inicio.visibility == View.VISIBLE) }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (code == KeyEvent.KEYCODE_BACK && telaCheia != null) { web.webChromeClient?.onHideCustomView(); return true }
        if (code == KeyEvent.KEYCODE_BACK && inicio.visibility == View.VISIBLE && emLista) { mostrarInicio(); return true }
        if (code == KeyEvent.KEYCODE_BACK && inicio.visibility != View.VISIBLE) {
            if (web.canGoBack()) web.goBack() else mostrarInicio()
            return true
        }
        return super.onKeyDown(code, e)
    }
}

const val FUNDO = 0xFF141414.toInt()
const val INICIO = "hub.navegador.INICIO"

// Casinha redonda no centro inferior: volta ao menu inicial (em todas as telas, menos tela cheia).
fun botaoCasa(c: android.content.Context, acao: () -> Unit) = Button(c).apply {
    text = "⌂"; textSize = 24f; setTextColor(android.graphics.Color.WHITE); elevation = 16f; setPadding(0, 0, 0, 0)
    background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(0xEE333333.toInt()) }
    contentDescription = "Início"; setOnClickListener { acao() }
}

fun numTxt(n: Any?) = (n as? Number)?.let { if (it.toDouble() % 1 == 0.0) it.toLong().toString() else it.toString() } ?: (n?.toString() ?: "")
