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
    private lateinit var ia: View
    private lateinit var raiz: FrameLayout
    private var telaCheia: View? = null
    private var gestos: View? = null
    private var arquivos: android.webkit.ValueCallback<Array<android.net.Uri>>? = null
    private var carregando = false
    private var detectada: String? = null
    private lateinit var titulo: android.widget.TextView
    private lateinit var inicio: android.widget.ScrollView
    private lateinit var botao: Button
    private lateinit var receita: Button
    private val detector by lazy { assets.open("detector.js").bufferedReader().readText() }
    var resultado: JSONObject? = null // último resultado do detector
        set(v) { field = v; if (::botao.isInitialized) mostrarBotao() }

    // Ponte JS -> app. Qualquer página pode chamar, então só aceita dados (nada executa).
    // shortcut: uma página que embrulhe window.Hub antes do detector ainda pode ver o token; basta contra chamadas diretas.
    private val token = java.util.UUID.randomUUID().toString()
    inner class Ponte {
        @JavascriptInterface fun resultado(t: String, json: String) = if (t != token) Unit else runOnUiThread {
            resultado = if (json.isEmpty()) null else runCatching { JSONObject(json) }.getOrNull()
            resultado?.let { r -> itemAtual(r)?.let { Guardado.assistiu(this@MainActivity, it) } }
        }
    }

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        Bloqueio.iniciar(applicationContext)
        if (estado == null) Atualizar.verificar(this)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(Ponte(), "Hub")
            // Tela cheia do vídeo: cobre tudo, some a casinha e as barras do sistema.
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onShowCustomView(v: View, cb: CustomViewCallback) {
                    telaCheia = v; raiz.addView(v, FrameLayout.LayoutParams(-1, -1)); gestos = Gestos(this@MainActivity, web, v).also { raiz.addView(it, FrameLayout.LayoutParams(-1, -1)) }; raiz.fitsSystemWindows = false; casa.visibility = View.GONE; ia.visibility = View.GONE
                    window.insetsController?.hide(android.view.WindowInsets.Type.systemBars())
                    requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    // Notificação de "tocando em segundo plano" (Android 13+ pede permissão); pergunta uma vez só.
                    val p = getSharedPreferences("hub", MODE_PRIVATE)
                    if (android.os.Build.VERSION.SDK_INT >= 33 && !p.getBoolean("pediu_notif", false)) { p.edit().putBoolean("pediu_notif", true).apply(); requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 11) }
                }
                override fun onShowFileChooser(w: WebView, cb: android.webkit.ValueCallback<Array<android.net.Uri>>, p: FileChooserParams): Boolean {
                    arquivos?.onReceiveValue(null); arquivos = cb
                    return runCatching { startActivityForResult(p.createIntent(), 7); true }.getOrElse { arquivos = null; false }
                }
                override fun onPermissionRequest(r: android.webkit.PermissionRequest) = runOnUiThread { pedirPermissao(r) }
                override fun onGeolocationPermissionsShowPrompt(origem: String, cb: android.webkit.GeolocationPermissions.Callback) =
                    perguntar(android.net.Uri.parse(origem).host, "sua localização".t(), arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) { cb.invoke(origem, it, false) }
                override fun onHideCustomView() {
                    telaCheia?.let(raiz::removeView); gestos?.let(raiz::removeView); gestos = null; telaCheia = null;
                    window.attributes = window.attributes.apply { screenBrightness = -1f } // volta ao brilho do sistema
                    raiz.fitsSystemWindows = true; ia.visibility = View.VISIBLE; atualizarCasa()
                    window.insetsController?.show(android.view.WindowInsets.Type.systemBars())
                    requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
            webViewClient = object : WebViewClient() {
                var erro = false // página principal respondeu 4xx/5xx: não procura episódios nela
                override fun onPageStarted(v: WebView, url: String, f: android.graphics.Bitmap?) { resultado = null; erro = false; carregando = true; receita.visibility = View.GONE; v.keepScreenOn = false }
                override fun onReceivedError(v: WebView, req: android.webkit.WebResourceRequest, err: android.webkit.WebResourceError) {
                    if (req.isForMainFrame) { erro = true; v.telaErro(req.url.toString(), "Não foi possível abrir a página".t(), "Verifique sua conexão ou se o endereço está certo.".t() + " (" + err.description + ")") }
                }
                // Nunca ignora certificado inválido: cancela e explica (exigência da Play Store).
                override fun onReceivedSslError(v: WebView, h: android.webkit.SslErrorHandler, e: android.net.http.SslError) {
                    h.cancel()
                    if (e.url == v.url || e.url == v.originalUrl) { erro = true; v.telaErro(e.url, "Conexão não segura".t(), "O certificado deste site é inválido. Por segurança, o Retoma não abriu a página.".t()) }
                }
                // Renderizador caiu (falta de memória etc.): reabre o app na mesma página em vez de fechar.
                override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean {
                    val u = v.url; (v.parent as? android.view.ViewGroup)?.removeView(v); v.destroy()
                    startActivity(android.content.Intent(this@MainActivity, MainActivity::class.java).setData(u?.let(android.net.Uri::parse))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
                    finish(); return true
                }
                // Sites SPA trocam de episódio com pushState, sem recarregar: roda o detector de novo.
                override fun doUpdateVisitedHistory(v: WebView, url: String, reload: Boolean) {
                    if (carregando || url == detectada) return
                    resultado = null
                    v.postDelayed({ if (v.url == url && !carregando) { v.evaluateJavascript("window.__episodios=null", null); detectar(v) } }, 900)
                }
                override fun onReceivedHttpError(v: WebView, req: android.webkit.WebResourceRequest, resp: android.webkit.WebResourceResponse) {
                    if (req.isForMainFrame && resp.statusCode >= 400) erro = true
                }
                override fun shouldInterceptRequest(v: WebView, req: android.webkit.WebResourceRequest) = respostaBloqueio(req)
                override fun shouldOverrideUrlLoading(v: WebView, req: android.webkit.WebResourceRequest): Boolean {
                    val esquema = req.url.scheme?.lowercase()
                    // Pop-ups ruins: redirecionar a página para domínio de anúncio, ou abrir app externo sem toque do usuário.
                    if (req.isForMainFrame && bloqueado(req.url.host)) return true
                    if (esquema != "http" && esquema != "https") {
                        if (esquema in setOf("about", "data", "javascript", "blob")) return false
                        if (req.hasGesture()) abrirExterno(req.url.toString())
                        return true
                    }
                    val u = req.url.toString(); val l = limparUrl(u)
                    if (l != u && req.isForMainFrame) { v.loadUrl(l); return true }
                    return false
                }
                override fun onPageCommitVisible(v: WebView, url: String) { v.evaluateJavascript(SEM_COOKIES, null) }
                override fun onPageFinished(v: WebView, url: String) {
                    v.evaluateJavascript(SEM_COOKIES, null)
                    titulo.text = v.title?.takeIf { it.isNotBlank() } ?: url
                    carregando = false
                    if (erro) return
                    detectar(v)
                    v.evaluateJavascript(ACHAR_RECEITA) { if (v.url == url) receita.visibility = if (it == "true") View.VISIBLE else View.GONE }
                }
            }
            setDownloadListener { url, ua, disp, mime, _ -> baixar(url, ua, disp, mime) }
        }
        botao = Button(this).apply {
            isAllCaps = false; setTextColor(android.graphics.Color.WHITE); elevation = 12f
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xFFE53935.toInt()); cornerRadius = 80f }
            setPadding(48, 0, 48, 0); visibility = View.GONE; setOnClickListener { abrirGaleria() } }
        // Receita na página: abre a tela limpa e mantém a tela acesa enquanto cozinha.
        receita = Button(this).apply {
            isAllCaps = false; setTextColor(android.graphics.Color.WHITE); elevation = 12f; text = "🍳 " + "Receita".t()
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xFFFB8C00.toInt()); cornerRadius = 80f }
            setPadding(48, 0, 48, 0); visibility = View.GONE
            setOnClickListener { web.evaluateJavascript(modoReceita()) { if (it == "true") { visibility = View.GONE; web.keepScreenOn = true } } } }
        val area = FrameLayout(this).apply {
            addView(web, FrameLayout.LayoutParams(-1, -1))
            addView(botao, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, 32, 48) })
            addView(receita, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(32, 0, 0, 48) })
        }
        casa = botaoCasa(this) { mostrarInicio() }
        titulo = android.widget.TextView(this).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; setTextColor(android.graphics.Color.WHITE); textSize = 15f }
        inicio = android.widget.ScrollView(this).apply { setBackgroundColor(FUNDO) }
        val topo = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(FUNDO)
            setPadding(dp(16), dp(12), dp(8), dp(12)); addView(titulo, LinearLayout.LayoutParams(0, -2, 1f))
            addView(texto("+", 26f).apply { gravity = Gravity.CENTER; contentDescription = "Salvar página".t()
                background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), null, android.graphics.drawable.ShapeDrawable(android.graphics.drawable.shapes.OvalShape()))
                setOnClickListener { salvarPagina(web.title ?: "") } }, LinearLayout.LayoutParams(dp(44), dp(44)))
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
            ia = balaoIA(this@MainActivity) { if (inicio.visibility == View.VISIBLE) null else web.url }
            addView(ia, FrameLayout.LayoutParams(dp(50), dp(50), Gravity.BOTTOM or Gravity.END).apply { bottomMargin = dp(96); marginEnd = dp(16) })
            barra = barraInferior()
            addView(barra, FrameLayout.LayoutParams(-1, dp(64), Gravity.BOTTOM))
            raiz = this
        })
        instalarRadial(casa, raiz) { escolher(it.nome) }
        if (android.os.Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { if (!voltar()) moveTaskToBack(true) }
        boasVindas()
        web.requestFocus() // sem teclado aberto ao iniciar
        when {
            estado != null -> { web.restoreState(estado); if (estado.getBoolean("inicio")) mostrarInicio() else { inicio.visibility = View.GONE; atualizarCasa() } }
            receberHub(intent) -> {}
            entrada(intent) != null -> abrir(entrada(intent)!!)
            else -> mostrarInicio()
        }
    }

    // onPageFinished pode disparar mais de uma vez: roda o detector só uma vez por página.
    private fun detectar(v: WebView) {
        detectada = v.url
        v.evaluateJavascript("if(!window.__episodios){$detector\n;window.__episodios.then(r=>Hub.resultado('$token',r?JSON.stringify(r):''),()=>Hub.resultado('$token',''))}", null)
    }

    override fun onActivityResult(req: Int, res: Int, data: android.content.Intent?) {
        if (req == 7) { arquivos?.onReceiveValue(android.webkit.WebChromeClient.FileChooserParams.parseResult(res, data)); arquivos = null }
        else if (req == 10) { if (res == RESULT_OK) mostrarCofre() }
        else super.onActivityResult(req, res, data)
    }

    override fun onRequestPermissionsResult(req: Int, perms: Array<String>, res: IntArray) {
        if (req == 8) { pendente?.invoke(res.isNotEmpty() && res.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED }); pendente = null }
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
        botao.text = "▶ %d episódios".t().format(eps) + (if (esp > 0) " + %d especiais".t().format(esp) else "")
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
    private fun texto(t: String, tam: Float, cor: Int = android.graphics.Color.WHITE) = android.widget.TextView(this).apply { text = t.t(); textSize = tam; setTextColor(cor) }

    // Tela inicial: busca, contadores reais, pílulas de categoria, continuar e catálogo (nada de sites fixos).
    private val CATALOGO = listOf( // nome, descrição, categoria
        Triple("YouTube", "Vídeos sem anúncios, áudio em segundo plano", "Vídeos"),
        Triple("Navegador", "Qualquer site, sem rastreio", "Web"),
        Triple("Favoritos", "Suas séries marcadas", "Séries"),
        Triple("Histórico", "Todos os episódios vistos", "Séries"),
        Triple("Salvos", "Páginas guardadas em grupos", "Leitura"),
        Triple("Ferramentas", "Leitura, timer, PDF e mais", "Ferramentas"))
    private var busca: android.widget.EditText? = null

    private fun mostrarInicio() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(20), dp(16), dp(96)); isFocusableInTouchMode = true }
        val hist = Guardado.visiveis(this, "historico")
        // Cabeçalho: marca + tamanho real do APK instalado.
        col.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(texto("RETOMA", 30f).apply { typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL); letterSpacing = 0.04f })
            val kb = java.io.File(applicationInfo.sourceDir).length() / 1024
            addView(pilula("Ultra leve".t() + " · " + kb + " KB", 0xFF1F2A3A.toInt(), 0xFF7FB2FF.toInt()), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(16) })
        // Busca: endereço ou termo, Enter abre.
        busca = android.widget.EditText(this).apply {
            hint = "Buscar ou digitar URL".t(); setHintTextColor(0xFF7A8494.toInt()); setTextColor(android.graphics.Color.WHITE); textSize = 15f
            setSingleLine(); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_GO
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI or android.text.InputType.TYPE_CLASS_TEXT
            setPadding(dp(20), 0, dp(20), 0)
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xFF1E232B.toInt()); cornerRadius = dp(26).toFloat() }
            setOnEditorActionListener { v, _, _ -> val q = v.text.toString().trim(); if (q.isNotEmpty()) { esconderTeclado(v); abrir(q) }; true }
        }
        col.addView(busca, LinearLayout.LayoutParams(-1, dp(52)))
        // Contadores: só números medidos no aparelho.
        val p = getSharedPreferences("hub", MODE_PRIVATE)
        val total = p.getLong("bloqueados", 0) + bloqueados.get()
        // shortcut: dados economizados = bloqueios × 25 KB (média estimada); medir bytes reais exigiria proxy.
        val mb = total * 25 / 1024
        col.addView(LinearLayout(this).apply {
            addView(contador("%,d".format(total), "Bloqueados".t(), 0xFFFF6B6B.toInt()), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
            addView(contador("≈ " + mb + " MB", "Economizados".t(), 0xFF4CD1A0.toInt()), LinearLayout.LayoutParams(0, -2, 1f))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        // Continuar de onde parou.
        if (hist.isNotEmpty()) {
            secao(col, "Continuar de onde parou", hist.take(10)) { "T" + it.opt("temporada") + " · ep " + numTxt(it.opt("n")) }
            col.addView(texto("Ver histórico →", 13f, 0xFF7FB2FF.toInt()).apply { setPadding(0, dp(10), 0, dp(4)); setOnClickListener { escolher("Histórico") } })
        }
        // Catálogo com filtro por pílulas.
        col.addView(texto("Catálogo do Retoma", 19f).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(28); bottomMargin = dp(10) })
        val grade = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pilulas = LinearLayout(this)
        val cats = listOf("Tudo") + CATALOGO.map { it.third }.distinct()
        fun filtrar(cat: String) {
            for (i in 0 until pilulas.childCount) (pilulas.getChildAt(i) as android.widget.TextView).let { v ->
                val sel = v.tag == cat
                (v.background as android.graphics.drawable.GradientDrawable).setColor(if (sel) 0xFF2E6BFF.toInt() else 0xFF1E232B.toInt())
                v.setTextColor(if (sel) android.graphics.Color.WHITE else 0xFFB0B8C4.toInt())
            }
            grade.removeAllViews()
            var ordem = 0
            for (par in CATALOGO.filter { cat == "Tudo" || it.third == cat }.chunked(2)) grade.addView(LinearLayout(this).apply {
                for (c in par) addView(bloco(c, ordem++), LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
                if (par.size == 1) addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { setMargins(dp(5), 0, dp(5), 0) })
            }, LinearLayout.LayoutParams(-1, -2))
        }
        for (c in cats) pilulas.addView(pilula(c.t(), 0, 0).apply { tag = c; setPadding(dp(16), dp(8), dp(16), dp(8)); setOnClickListener { filtrar(c) } }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        col.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(pilulas) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        col.addView(grade, LinearLayout.LayoutParams(-1, -2))
        filtrar("Tudo")
        col.addView(texto("Cofre", 13f, 0xFF888888.toInt()).apply {
            setPadding(0, dp(12), 0, 0); setOnClickListener { abrirCofre() }
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(28) })
        col.addView(texto("Sobre e privacidade", 13f, 0xFF888888.toInt()).apply {
            setPadding(0, dp(12), 0, dp(12)); setOnClickListener { inicio.visibility = View.GONE; atualizarCasa(); web.loadUrl("file:///android_asset/sobre.html") }
        }, LinearLayout.LayoutParams(-2, -2))
        exibir(col)
    }

    private fun esconderTeclado(v: View) { v.clearFocus(); getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0) }

    private fun pilula(t: String, fundo: Int, cor: Int) = android.widget.TextView(this).apply {
        text = t; textSize = 12f; setTextColor(cor); setPadding(dp(10), dp(4), dp(10), dp(4))
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        background = android.graphics.drawable.GradientDrawable().apply { setColor(fundo); cornerRadius = dp(20).toFloat() }
    }

    private fun contador(valor: String, rotulo: String, cor: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12))
        background = android.graphics.drawable.GradientDrawable().apply { setColor(0xFF1A1F27.toInt()); cornerRadius = dp(16).toFloat() }
        addView(android.widget.TextView(context).apply { text = valor; textSize = 20f; setTextColor(cor); typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL) })
        addView(android.widget.TextView(context).apply { text = rotulo; textSize = 12f; setTextColor(0xFF9AA3AF.toInt()) })
    }

    // Cartão do catálogo: fundo escuro, quadrado colorido com ícone, título, descrição e etiqueta.
    private fun bloco(c: Triple<String, String, String>, i: Int) = LinearLayout(this).apply {
        val o = OPCOES.first { it.nome == c.first }
        orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(14), dp(14), dp(14))
        isClickable = true; isFocusable = true; contentDescription = o.nome.t()
        val forma = android.graphics.drawable.GradientDrawable().apply { setColor(0xFF1A1F27.toInt()); cornerRadius = dp(20).toFloat() }
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22FFFFFF), forma, null)
        addView(View(context).apply {
            background = android.graphics.drawable.LayerDrawable(arrayOf(
                android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(clarear(o.cor), escurecer(o.cor))).apply { cornerRadius = dp(12).toFloat() },
                Icone(o.nome))).apply { setLayerInset(1, dp(8), dp(8), dp(8), dp(8)) }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        addView(texto(o.nome, 16f).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
        addView(texto(c.second, 12f, 0xFF9AA3AF.toInt()).apply { maxLines = 2 }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
        addView(pilula(c.third.t(), (o.cor and 0x00FFFFFF) or 0x33000000, clarear(clarear(o.cor))), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10) })
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(android.view.animation.OvershootInterpolator(2.5f)).start()
            }
            false
        }
        setOnClickListener { escolher(o.nome) }
        // Entrada em cascata: só alpha/translação (GPU).
        alpha = 0f; translationY = dp(20).toFloat()
        animate().alpha(1f).translationY(0f).setStartDelay(40L * i).setDuration(340).setInterpolator(android.view.animation.DecelerateInterpolator(2.2f)).start()
    }

    private fun coluna(nome: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(20), dp(16), dp(24))
        addView(texto(nome, 34f).apply { typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL); letterSpacing = -0.02f }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8); bottomMargin = dp(18) })
    }
    private fun exibir(v: View) { inicio.removeAllViews(); inicio.addView(v); inicio.scrollTo(0, 0); if (inicio.visibility != View.VISIBLE) { inicio.alpha = 0f; inicio.animate().alpha(1f).setDuration(180).start() }; inicio.visibility = View.VISIBLE; emLista = v.tag == "lista"; atualizarCasa() }
    private fun atualizarCasa() {
        casa.visibility = if (telaCheia == null && (inicio.visibility != View.VISIBLE || emLista)) View.VISIBLE else View.GONE
        barra.visibility = if (telaCheia == null && inicio.visibility == View.VISIBLE && !emLista) View.VISIBLE else View.GONE
        ia.visibility = if (telaCheia == null && barra.visibility != View.VISIBLE) View.VISIBLE else View.GONE
    }
    private lateinit var barra: LinearLayout
    // Barra inferior do início: Retoma, Buscar, Salvos, Menu.
    private fun barraInferior() = LinearLayout(this).apply {
        setBackgroundColor(0xFF101318.toInt()); elevation = dp(8).toFloat()
        for ((rot, ic, acao) in listOf<Triple<String, String, () -> Unit>>(
            Triple("Retoma", "Início", { mostrarInicio() }),
            Triple("Buscar", "Navegador", { busca?.let { it.requestFocus(); getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(it, 0) } }),
            Triple("Salvos", "Salvos", { mostrarSalvos() }),
            Triple("Menu", "Ferramentas", { ferramentas() })))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; contentDescription = rot.t()
                background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22FFFFFF), null, null)
                addView(View(context).apply { background = Icone(ic) }, LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(texto(rot, 11f, 0xFFB0B8C4.toInt()), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) })
                setOnClickListener { acao() }
            }, LinearLayout.LayoutParams(0, -1, 1f))
    }
    private var emLista = false

    // Favoritos/Histórico em tela cheia: grade de capas.
    private fun mostrarLista(nome: String, itens: List<JSONObject>) {
        val col = coluna(nome); col.tag = "lista"
        if (itens.isEmpty()) col.addView(texto("Nada aqui ainda.", 14f, 0xFFAAAAAA.toInt()))
        for (fila in itens.chunked(3)) col.addView(LinearLayout(this).apply {
            for (it in fila) addView(cartao(it, if (nome != "Favoritos") "T" + it.opt("temporada") + " · ep " + numTxt(it.opt("n")) else ""), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
            repeat(3 - fila.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
        })
        exibir(col)
    }

    fun escolher(nome: String) = when (nome) {
        "YouTube" -> abrir("https://m.youtube.com")
        "Navegador" -> pedirEndereco()
        "Favoritos" -> mostrarLista("Favoritos", Guardado.visiveis(this, "favoritos"))
        "Histórico" -> mostrarLista("Histórico", Guardado.visiveis(this, "historico"))
        "Ferramentas" -> ferramentas()
        "Salvos" -> mostrarSalvos()
        else -> mostrarInicio()
    }

    // Primeira abertura: três dicas e pronto (fica salvo que já viu).
    private fun boasVindas() {
        val p = getSharedPreferences("hub", MODE_PRIVATE)
        if (p.getBoolean("viu_boasvindas", false)) return
        android.app.AlertDialog.Builder(this).setTitle("Bem-vindo ao Retoma".t())
            .setMessage("• Toque na casinha para voltar ao início; segure e arraste para o menu rápido.\n• Abra um site de episódios pelo Navegador: o Retoma monta a lista de temporadas para você.\n• Anúncios, rastreadores e pop-ups são bloqueados automaticamente.".t())
            .setPositiveButton("Começar".t(), null).setOnDismissListener { p.edit().putBoolean("viu_boasvindas", true).apply() }.show()
    }

    private fun pedirEndereco() {
        val campo = EditText(this).apply { setSingleLine(); hint = "Buscar ou digitar endereço".t(); imeOptions = EditorInfo.IME_ACTION_GO }
        val d = android.app.AlertDialog.Builder(this).setTitle("Navegador".t()).setView(campo)
            .setPositiveButton("Ir".t()) { _, _ -> if (campo.text.isNotBlank()) abrir(campo.text.toString()) }.create()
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
        addView(img, LinearLayout.LayoutParams(-1, dp(160)).apply { bottomMargin = dp(6) })
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22FFFFFF), null, android.graphics.drawable.ColorDrawable(-1))
        addView(texto(it.optString("titulo"), 13f).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
        if (sub.isNotEmpty()) addView(texto(sub, 12f, 0xFFAAAAAA.toInt()))
        setOnClickListener { _ -> abrir(it.optString("url")) }
        // Segurar: mover para o cofre / tirar dele.
        setOnLongClickListener { _ ->
            val dentro = Guardado.estaNoCofre(context, it)
            val al = Alarme.de(context, it)
            val alerta = if (al == null) "Avisar novo episódio".t() else "Remover alerta".t() + " (" + DIAS[al.optInt("dia") - 1].t() + " " + "%02d:%02d".format(al.optInt("hora"), al.optInt("min")) + ")"
            android.app.AlertDialog.Builder(context).setTitle(it.optString("titulo"))
                .setItems(arrayOf((if (dentro) "Tirar do cofre" else "Mover para o cofre").t(), alerta)) { _, q ->
                    if (q == 0) { Guardado.alternarCofre(context, it); if (dentro) mostrarCofre() else mostrarInicio() }
                    else if (al != null) { Alarme.remover(context, it); android.widget.Toast.makeText(context, "Alerta removido".t(), 0).show() }
                    else pedirAlerta(it)
                }.show(); true
        }
    }

    // Alerta semanal: escolhe o dia e a hora em que o episódio costuma sair.
    private val DIAS = listOf("Domingo", "Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado")
    private fun pedirAlerta(it: JSONObject) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 9)
        android.app.AlertDialog.Builder(this).setTitle("Em que dia sai o episódio?".t()).setItems(DIAS.map { d -> d.t() }.toTypedArray()) { _, d ->
            android.app.TimePickerDialog(this, { _, h, m ->
                Alarme.definir(this, it, d + 1, h, m)
                android.widget.Toast.makeText(this, "Alerta: %s às %02d:%02d".t().format(DIAS[d].t(), h, m), 1).show()
            }, 20, 0, true).show()
        }.show()
    }

    // Cofre: pede digital/rosto ou o bloqueio de tela do aparelho; sem bloqueio configurado, não abre.
    private fun abrirCofre() {
        val km = getSystemService(android.app.KeyguardManager::class.java)
        if (!km.isDeviceSecure) { android.widget.Toast.makeText(this, "Configure um bloqueio de tela para usar o cofre".t(), android.widget.Toast.LENGTH_LONG).show(); return }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle("Cofre".t()).setSubtitle("Desbloqueie para abrir o cofre".t())
                .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build().authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) = mostrarCofre()
                })
        } else @Suppress("DEPRECATION") km.createConfirmDeviceCredentialIntent("Cofre".t(), "Desbloqueie para abrir o cofre".t())?.let { startActivityForResult(it, 10) }
    }
    // Ferramentas da página: modo leitura e temporizador de sono (pausa vídeo/áudio no fim).
    private val dormir = Runnable { web.evaluateJavascript(PAUSAR, null); if (telaCheia != null) web.webChromeClient?.onHideCustomView(); sono = 0L }
    private var sono = 0L
    private fun ferramentas() {
        val falta = if (sono > 0) " (%d min)".t().format(maxOf(1, (sono - System.currentTimeMillis()) / 60000)) else ""
        android.app.AlertDialog.Builder(this).setTitle("Ferramentas".t())
            .setItems(arrayOf("Modo leitura".t(), "Temporizador de sono".t() + falta)) { _, i ->
                if (i == 0) { if (inicio.visibility == View.VISIBLE) return@setItems
                    web.evaluateJavascript(MODO_LEITURA) { r -> if (r != "true") android.widget.Toast.makeText(this, "Esta página não tem texto para ler".t(), android.widget.Toast.LENGTH_SHORT).show() } }
                else { val mins = intArrayOf(15, 30, 45, 60, 90)
                    android.app.AlertDialog.Builder(this).setTitle("Pausar o vídeo em…".t())
                        .setItems(mins.map { "%d min".t().format(it) }.toTypedArray() + "Desligar".t()) { _, k ->
                            web.removeCallbacks(dormir); sono = 0L
                            if (k < mins.size) { sono = System.currentTimeMillis() + mins[k] * 60000L; web.postDelayed(dormir, mins[k] * 60000L) }
                        }.show() }
            }.show()
    }
    // Link compartilhado do Retoma (hub://abrir?u=...&n=...): abre a página e oferece salvar com o nome recebido.
    private fun receberHub(i: android.content.Intent?): Boolean {
        val d = i?.data ?: return false
        if (d.scheme != "hub") return false
        val u = d.getQueryParameter("u")?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return false
        abrir(u); salvarPagina(d.getQueryParameter("n") ?: "", u)
        return true
    }

    // "+": salvar a página com nome e grupo (escolhe um existente ou cria).
    private fun salvarPagina(sugestao: String, urlFixa: String? = null, antigo: JSONObject? = null) {
        val url = urlFixa ?: antigo?.optString("url") ?: web.url ?: return
        if (!url.startsWith("http")) return
        var grupo = antigo?.optString("grupo") ?: Guardado.grupos(this).firstOrNull() ?: "Geral".t()
        val nome = EditText(this).apply { setSingleLine(); setText(antigo?.optString("nome") ?: sugestao); hint = "Nome".t(); selectAll() }
        val bGrupo = texto("", 16f, 0xFF64B5F6.toInt()).apply { setPadding(0, dp(16), 0, dp(8)) }
        fun mostrarGrupo() { bGrupo.text = "Grupo: %s ▾".t().format(grupo) }
        mostrarGrupo()
        bGrupo.setOnClickListener {
            val gs = (Guardado.grupos(this) + grupo).distinct()
            android.app.AlertDialog.Builder(this).setTitle("Grupo".t()).setItems((gs + "+ Novo grupo".t()).toTypedArray()) { _, k ->
                if (k < gs.size) { grupo = gs[k]; mostrarGrupo() } else {
                    val campo = EditText(this).apply { setSingleLine(); hint = "Ex.: Receitas".t() }
                    android.app.AlertDialog.Builder(this).setTitle("Novo grupo".t()).setView(campo)
                        .setPositiveButton("Criar".t()) { _, _ -> campo.text.toString().trim().takeIf { it.isNotEmpty() }?.let { grupo = it; mostrarGrupo() } }.show()
                }
            }.show()
        }
        val caixa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(nome); addView(bGrupo) }
        android.app.AlertDialog.Builder(this).setTitle((if (antigo == null) "Salvar página" else "Editar").t()).setView(caixa)
            .setNegativeButton("Cancelar".t(), null)
            .setPositiveButton("Salvar".t()) { _, _ ->
                val item = JSONObject().put("nome", nome.text.toString().trim().ifEmpty { sugestao.ifEmpty { url } }).put("url", url).put("grupo", grupo).put("capa", antigo?.optString("capa") ?: "")
                Guardado.guardarSalvo(this, item)
                if (antigo != null) mostrarSalvos()
                else if (android.net.Uri.parse(web.url ?: "").host == android.net.Uri.parse(url).host) web.evaluateJavascript(PEGAR_CAPA) { r -> // capa da página (og:image), se tiver
                    runCatching { org.json.JSONTokener(r).nextValue() as String }.getOrNull()?.takeIf { it.startsWith("http") }?.let { Guardado.guardarSalvo(this, item.put("capa", it)) }
                }
                android.widget.Toast.makeText(this, "Salvo em %s".t().format(grupo), android.widget.Toast.LENGTH_SHORT).show()
            }.show()
    }

    // Salvos: cards por grupo; ⋮ abre compartilhar / editar / apagar.
    private fun mostrarSalvos() {
        val col = coluna("Salvos"); col.tag = "lista"
        val itens = Guardado.lista(this, "salvos")
        if (itens.isEmpty()) col.addView(texto("Toque no + no topo de qualquer página para salvá-la aqui.", 14f, 0xFFAAAAAA.toInt()))
        for ((g, lista) in itens.groupBy { it.optString("grupo") }) {
            col.addView(texto(g, 19f).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(20); bottomMargin = dp(8) })
            for (fila in lista.chunked(2)) col.addView(LinearLayout(this).apply {
                for (it in fila) addView(cartaoSalvo(it), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
                if (fila.size == 1) addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            })
        }
        exibir(col)
    }

    private fun cartaoSalvo(it: JSONObject) = FrameLayout(this).apply {
        val c = cartao(it, android.net.Uri.parse(it.optString("url")).host?.removePrefix("www.") ?: "")
        ((c.getChildAt(1)) as android.widget.TextView).text = it.optString("nome") // cartao() usa "titulo"
        addView(c)
        addView(texto("⋮", 22f).apply {
            gravity = Gravity.CENTER; contentDescription = "Opções".t()
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(0x99000000.toInt()) }
            setOnClickListener { _ -> opcoesSalvo(it) }
        }, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6), dp(6), 0) })
    }

    private fun opcoesSalvo(it: JSONObject) {
        android.app.AlertDialog.Builder(this).setTitle(it.optString("nome"))
            .setItems(arrayOf("Compartilhar".t(), "Editar".t(), "Apagar".t())) { _, k ->
                when (k) {
                    0 -> startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(android.content.Intent.EXTRA_TEXT, it.optString("nome") + "\n" + linkHub(it.optString("nome"), it.optString("url"))), "Compartilhar".t()))
                    1 -> salvarPagina("", antigo = it)
                    else -> { Guardado.apagarSalvo(this, it.optString("url")); mostrarSalvos() }
                }
            }.show()
    }

    private fun mostrarCofre() = mostrarLista("Cofre", Guardado.cofre(this))

    private fun secao(col: LinearLayout, nome: String, itens: List<JSONObject>, sub: (JSONObject) -> String) {
        if (itens.isEmpty()) return
        col.addView(texto(nome, 19f).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(32); bottomMargin = dp(12) })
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
        if (i.action == INICIO) escolher(i.getStringExtra("opcao") ?: "Início") else if (!receberHub(i)) entrada(i)?.let(::abrir)
    }

    private fun abrir(t: String) {
        val s = t.trim()
        inicio.visibility = View.GONE; atualizarCasa()
        web.loadUrl(when {
            s.startsWith("http://") || s.startsWith("https://") -> limparUrl(s)
            s.contains('.') && !s.contains(' ') -> "https://$s"
            else -> "https://duckduckgo.com/?q=" + android.net.Uri.encode(s)
        })
    }

    // Saiu do app com vídeo em tela cheia: continua num miniplayer (PiP).
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (telaCheia != null && android.os.Build.VERSION.SDK_INT >= 26)
            runCatching { enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()) }
    }

    // Saiu do app com mídia tocando: mantém vivo com notificação (pausar/continuar). Voltou: some.
    // shortcut: só vê <video>/<audio> da página principal, não de iframes de outro site; se faltar, injetar em todos os frames.
    override fun onStop() {
        super.onStop()
        getSharedPreferences("hub", MODE_PRIVATE).let { p -> p.edit().putLong("bloqueados", p.getLong("bloqueados", 0) + bloqueados.getAndSet(0)).apply() }
        Tocando.controle = { tocar -> web.evaluateJavascript(if (tocar) "document.querySelectorAll('video,audio').forEach(function(m){if(m.currentTime>0&&!m.ended)m.play()})" else PAUSAR, null) }
        web.evaluateJavascript("[].some.call(document.querySelectorAll('video,audio'),function(m){return !m.paused&&!m.ended})") {
            if (it == "true" && !isChangingConfigurations) Tocando.iniciar(applicationContext, web.title ?: "")
        }
    }
    override fun onStart() { super.onStart(); Tocando.parar(this) }

    override fun onSaveInstanceState(s: Bundle) { super.onSaveInstanceState(s); web.saveState(s); s.putBoolean("inicio", inicio.visibility == View.VISIBLE) }

    // Voltar: tela cheia -> lista -> histórico do site -> início. false = deixa o sistema sair do app.
    private fun voltar(): Boolean {
        if (telaCheia != null) { web.webChromeClient?.onHideCustomView(); return true }
        if (inicio.visibility == View.VISIBLE && emLista) { mostrarInicio(); return true }
        if (inicio.visibility != View.VISIBLE) { if (web.canGoBack()) web.goBack() else mostrarInicio(); return true }
        return false
    }

    // Android 13+ (obrigatório no alvo 36): KEYCODE_BACK não chega mais; usa OnBackInvokedCallback.
    override fun onKeyDown(code: Int, e: KeyEvent): Boolean =
        if (code == KeyEvent.KEYCODE_BACK && android.os.Build.VERSION.SDK_INT < 33 && voltar()) true else super.onKeyDown(code, e)
}

const val FUNDO = 0xFF141414.toInt()
fun clarear(c: Int) = android.graphics.Color.rgb(minOf(255, android.graphics.Color.red(c) + 40), minOf(255, android.graphics.Color.green(c) + 40), minOf(255, android.graphics.Color.blue(c) + 40))
fun escurecer(c: Int) = android.graphics.Color.rgb(android.graphics.Color.red(c) * 7 / 10, android.graphics.Color.green(c) * 7 / 10, android.graphics.Color.blue(c) * 7 / 10)
const val INICIO = "hub.navegador.INICIO"

// Casinha redonda no centro inferior: volta ao menu inicial (em todas as telas, menos tela cheia).
fun botaoCasa(c: android.content.Context, acao: () -> Unit) = Button(c).apply {
    elevation = 16f; setPadding(0, 0, 0, 0); stateListAnimator = null
    val d = c.resources.displayMetrics.density
    background = android.graphics.drawable.LayerDrawable(arrayOf(
        android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF3A3A44.toInt(), 0xFF22222A.toInt())).apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setStroke((1 * d).toInt(), 0x33FFFFFF) },
        Icone("Início"))).apply { setLayerInset(1, (16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt()) }
    contentDescription = "Início".t(); setOnClickListener { acao() }
}

fun numTxt(n: Any?) = (n as? Number)?.let { if (it.toDouble() % 1 == 0.0) it.toLong().toString() else it.toString() } ?: (n?.toString() ?: "")
