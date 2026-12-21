package hub.navegador

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast
import java.io.File
import java.util.zip.ZipFile

// Leitor de EPUB sem biblioteca: o EPUB é um zip de páginas HTML. Lê a ordem (spine) do .opf
// e serve os arquivos do zip para a WebView num endereço falso (https://epub.hub/...).
class EpubActivity : Activity() {
    private var zip: ZipFile? = null
    private var capitulos = listOf<String>()
    private var atual = 0
    private lateinit var web: WebView
    private val prefs by lazy { getSharedPreferences("hub", MODE_PRIVATE) }
    private val base = "https://epub.hub/"
    private val estilo = """(function(){var s=document.createElement('style');s.textContent='html,body{background:#141414!important;color:#ddd!important;font-family:serif;font-size:19px;line-height:1.6;padding:8px 14px 90px;max-width:40em;margin:auto}a{color:#64B5F6}img{max-width:100%;height:auto}';document.head.appendChild(s)})()"""

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        val uri = intent.data ?: return finish()
        web = WebView(this).apply {
            setBackgroundColor(FUNDO); settings.javaScriptEnabled = true // só o nosso estilo; páginas do livro não acessam rede
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                    val u = r.url.toString()
                    if (!u.startsWith(base)) return VAZIO_EPUB // livro não carrega nada de fora (privacidade)
                    val e = zip?.getEntry(Uri.decode(u.removePrefix(base).substringBefore('#').substringBefore('?'))) ?: return VAZIO_EPUB
                    return WebResourceResponse(android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(e.name.substringAfterLast('.').lowercase()) ?: "application/xhtml+xml", "utf-8", zip!!.getInputStream(e))
                }
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    val u = r.url.toString()
                    if (!u.startsWith(base)) return true
                    capitulos.indexOf(u.removePrefix(base).substringBefore('#')).takeIf { it >= 0 }?.let { atual = it; salvar() }
                    return false
                }
                override fun onPageFinished(v: WebView, url: String) { v.evaluateJavascript(estilo, null) }
            }
        }
        val raiz = FrameLayout(this).apply { fitsSystemWindows = true; setBackgroundColor(FUNDO); addView(web) }
        fun seta(t: String, g: Int, d: Int) = Button(this).apply {
            text = t; textSize = 22f; setTextColor(-1); stateListAnimator = null
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(0xCC2A2A33.toInt()) }
            setOnClickListener { ir(atual + d) }
            val s = (56 * resources.displayMetrics.density).toInt(); val m = s / 3
            raiz.addView(this, FrameLayout.LayoutParams(s, s, Gravity.BOTTOM or g).apply { setMargins(m, m, m, m) })
        }
        seta("‹", Gravity.START, -1); seta("›", Gravity.END, 1)
        setContentView(raiz)
        Thread {
            val ok = runCatching { abrirLivro(uri) }.isSuccess
            runOnUiThread { if (!ok || capitulos.isEmpty()) { Toast.makeText(this, "Não foi possível abrir o livro".t(), Toast.LENGTH_SHORT).show(); finish() } else ir(prefs.getInt(chave(), 0)) }
        }.start()
    }

    private fun chave() = "epub_" + intent.dataString.hashCode()
    private fun salvar() = prefs.edit().putInt(chave(), atual).apply()

    private fun abrirLivro(u: Uri) {
        val f = File(cacheDir, "livro.epub")
        (if (u.scheme?.startsWith("http") == true) java.net.URL(u.toString()).openStream() else contentResolver.openInputStream(u)!!).use { i -> f.outputStream().use { i.copyTo(it) } }
        val z = ZipFile(f); zip = z
        fun ler(n: String) = z.getInputStream(z.getEntry(n)).bufferedReader().readText()
        val opf = Regex("full-path=\"([^\"]+)\"").find(ler("META-INF/container.xml"))!!.groupValues[1]
        val pasta = opf.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val xml = ler(opf)
        val itens = Regex("<(?:\\w+:)?item\\b[^>]*>").findAll(xml).associate { t ->
            fun a(n: String) = Regex("\\b$n=\"([^\"]*)\"").find(t.value)?.groupValues?.get(1) ?: ""
            a("id") to a("href")
        }
        capitulos = Regex("<(?:\\w+:)?itemref\\b[^>]*idref=\"([^\"]+)\"").findAll(xml)
            .mapNotNull { itens[it.groupValues[1]] }.map { java.net.URI(null, null, pasta + Uri.decode(it), null).normalize().rawPath }.toList()
    }

    private fun ir(i: Int) {
        if (i !in capitulos.indices) return
        atual = i; salvar(); web.loadUrl(base + capitulos[i])
    }

    override fun onDestroy() { super.onDestroy(); web.destroy(); runCatching { zip?.close() } }
}

private val VAZIO_EPUB get() = WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
