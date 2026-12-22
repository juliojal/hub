package hub.navegador

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.text.Html
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast

// Pergunta ao usuário a cada pedido (nada fica salvo: revogar = só negar da próxima vez).
// Depois pede a permissão do Android, se faltar; a resposta chega em MainActivity.onRequestPermissionsResult.
var pendente: ((Boolean) -> Unit)? = null

fun Activity.perguntar(host: String?, oque: String, perms: Array<String>, fim: (Boolean) -> Unit) {
    var respondeu = false
    AlertDialog.Builder(this).setTitle(host ?: "Este site".t()).setMessage("Permitir que este site use %s?".t().format(oque))
        .setPositiveButton("Permitir".t()) { _, _ ->
            respondeu = true
            val faltam = perms.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (faltam.isEmpty()) fim(true) else { pendente = fim; requestPermissions(faltam.toTypedArray(), 8) }
        }
        .setNegativeButton("Bloquear".t()) { _, _ -> respondeu = true; fim(false) }
        .setOnDismissListener { if (!respondeu) fim(false) }.show()
}

fun Activity.pedirPermissao(r: PermissionRequest) {
    val mapa = mapOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE to (Manifest.permission.CAMERA to "a câmera".t()),
        PermissionRequest.RESOURCE_AUDIO_CAPTURE to (Manifest.permission.RECORD_AUDIO to "o microfone".t()))
    val pedidos = r.resources.filter { it in mapa }
    val drm = r.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID } // vídeo protegido: sem risco à privacidade
    if (pedidos.isEmpty()) { if (drm.isNotEmpty()) r.grant(drm.toTypedArray()) else r.deny(); return }
    perguntar(r.origin.host, pedidos.joinToString(" e ".t()) { mapa[it]!!.second }, pedidos.map { mapa[it]!!.first }.toTypedArray()) { ok ->
        if (ok) r.grant((pedidos + drm).toTypedArray()) else r.deny()
    }
}

fun Activity.baixar(url: String, ua: String?, disp: String?, mime: String?) {
    if (!url.startsWith("http")) { Toast.makeText(this, "Este download não é suportado".t(), Toast.LENGTH_SHORT).show(); return }
    if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 9)
        Toast.makeText(this, "Permita o acesso e toque no download de novo".t(), Toast.LENGTH_LONG).show(); return
    }
    val nome = URLUtil.guessFileName(url, disp, mime)
    val d = AlertDialog.Builder(this).setTitle("Baixar arquivo?".t()).setMessage(nome).setNegativeButton("Cancelar".t(), null)
    // shortcut: o leitor baixa sem os cookies do site; PDF atrás de login falha (aí usar "Baixar").
    val leitor = when { mime == "application/pdf" || nome.endsWith(".pdf", true) -> PdfActivity::class.java
        mime == "application/epub+zip" || nome.endsWith(".epub", true) -> EpubActivity::class.java; else -> null }
    if (leitor != null) d.setNeutralButton("Ler".t()) { _, _ -> startActivity(Intent(this, leitor).setData(Uri.parse(url))) }
    d
        .setPositiveButton("Baixar".t()) { _, _ ->
            runCatching {
                val req = DownloadManager.Request(Uri.parse(url)).setMimeType(mime).setTitle(nome)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nome)
                ua?.let { req.addRequestHeader("User-Agent", it) }
                CookieManager.getInstance().getCookie(url)?.let { req.addRequestHeader("Cookie", it) }
                (getSystemService(android.content.Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                Toast.makeText(this, "Baixando em Downloads".t(), Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(this, "Não foi possível baixar".t(), Toast.LENGTH_SHORT).show() }
        }.show()
}

// Página de erro no visual do Hub (rede fora, site inexistente, certificado inválido).
fun WebView.telaErro(url: String, titulo: String, detalhe: String) {
    val e = { s: String -> Html.escapeHtml(s) }
    val html = """<!doctype html><meta name=viewport content="width=device-width,initial-scale=1"><title>${e(titulo)}</title>
<body style="margin:0;min-height:100vh;display:flex;flex-direction:column;justify-content:center;padding:32px;box-sizing:border-box;background:#141414;color:#fff;font-family:sans-serif">
<div style="font-size:44px">⚠</div><h2 style="margin:12px 0 8px">${e(titulo)}</h2>
<p style="color:#aaa;line-height:1.5;margin:0 0 6px">${e(detalhe)}</p><p style="color:#666;font-size:13px;word-break:break-all">${e(url)}</p>
<a href="${e(url)}" style="margin-top:20px;align-self:flex-start;background:#1E88E5;color:#fff;text-decoration:none;padding:12px 22px;border-radius:24px">${"Tentar de novo".t()}</a></body>"""
    loadDataWithBaseURL(null, html, "text/html", "utf-8", url)
}

// Link compartilhado por outro app: URL direta ou a primeira URL dentro do texto (senão vira busca).
fun entrada(i: Intent?): String? = i?.dataString ?: if (i?.action == Intent.ACTION_SEND)
    i.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> Regex("https?://\\S+").find(t)?.value ?: t.takeIf { it.isNotBlank() } } else null

// Bloqueador leve: domínios de anúncio/rastreio conhecidos. Checa o host e seus domínios-pai (a.b.doubleclick.net).
// shortcut: lista fixa pequena, trocar por lista EasyList baixada se o usuário pedir bloqueio mais forte.
private val BLOQUEADOS = hashSetOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com", "googletagmanager.com",
    "googletagservices.com", "adservice.google.com", "amazon-adsystem.com", "adnxs.com", "criteo.com", "criteo.net",
    "taboola.com", "outbrain.com", "scorecardresearch.com", "quantserve.com", "moatads.com", "rubiconproject.com",
    "pubmatic.com", "openx.net", "advertising.com", "adsrvr.org", "casalemedia.com", "smartadserver.com",
    "popads.net", "popcash.net", "propellerads.com", "exoclick.com", "juicyads.com", "adsterra.com", "hotjar.com",
    "mc.yandex.ru", "connect.facebook.net", "ads.yahoo.com", "zedo.com", "33across.com", "onclickads.net", "adcash.com")

fun bloqueado(host: String?): Boolean {
    var h = host ?: return false
    while (true) { if (h in BLOQUEADOS || Bloqueio.contem(h)) return true; val i = h.indexOf('.'); if (i < 0) return false; h = h.substring(i + 1) }
}

private val VAZIO get() = android.webkit.WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
// Contador real de pedidos bloqueados (chamado na thread de rede do WebView, por isso atômico).
val bloqueados = java.util.concurrent.atomic.AtomicLong()
fun respostaBloqueio(req: android.webkit.WebResourceRequest) = if (bloqueado(req.url.host)) { bloqueados.incrementAndGet(); VAZIO } else null

// Remove parâmetros de rastreio (utm_*, fbclid, gclid...) sem mexer no resto do endereço.
private val RASTREIO = Regex("^(utm_.*|fbclid|gclid|dclid|msclkid|mc_eid|igshid|yclid|_hsenc|_hsmi|si)$")
fun limparUrl(u: String): String {
    val uri = android.net.Uri.parse(u)
    if (uri.isOpaque || uri.query == null) return u
    val nomes = uri.queryParameterNames
    if (nomes.none(RASTREIO::matches)) return u
    val b = uri.buildUpon().clearQuery()
    for (n in nomes) if (!RASTREIO.matches(n)) for (v in uri.getQueryParameters(n)) b.appendQueryParameter(n, v)
    return b.build().toString()
}

// Esconde banners de cookies/consentimento comuns só com CSS (não clica em nada: nenhuma escolha é feita pelo usuário).
const val SEM_COOKIES = """(function(){if(document.getElementById('__hubck'))return;var s=document.createElement('style');s.id='__hubck';s.textContent='#onetrust-consent-sdk,#onetrust-banner-sdk,#CybotCookiebotDialog,#cookie-law-info-bar,.cc-window,.cookie-notice,#cookie-notice,.cookie-banner,#cookie-banner,.cookieconsent,#cookieConsent,.qc-cmp2-container,#qc-cmp2-container,.fc-consent-root,#didomi-host,.truste_box_overlay,#truste-consent-track,.cmpboxBG,#cmpbox,#usercentrics-root,.osano-cm-window,#sp_message_container,[id^=sp_message_container]{display:none!important}html,body{overflow:auto!important}';(document.head||document.documentElement).appendChild(s)})()"""

// Modo leitura: acha o bloco com mais texto em parágrafos e mostra só ele, em tema escuro. Recarregar desfaz.
const val MODO_LEITURA = """(function(){var m=null,b=0;document.querySelectorAll('article,main,section,div').forEach(function(e){var t=0;e.querySelectorAll(':scope>p').forEach(function(p){t+=p.innerText.length});if(t>b){b=t;m=e}});if(!m||b<300)return false;var t=document.title,c=m.cloneNode(true);c.querySelectorAll('script,style,iframe,aside,nav,form,button').forEach(function(e){e.remove()});document.documentElement.innerHTML='<head><meta name=viewport content="width=device-width,initial-scale=1"><style>body{background:#141414;color:#ddd;font:19px/1.65 serif;max-width:40em;margin:auto;padding:16px 18px 100px}h1{font:600 26px/1.25 sans-serif;color:#fff}a{color:#64B5F6}img{max-width:100%;height:auto}</style></head><body><h1></h1></body>';document.querySelector('h1').textContent=t;document.body.appendChild(c);scrollTo(0,0);return true})()"""
const val PAUSAR = "document.querySelectorAll('video,audio').forEach(function(m){m.pause()})"

// Link "do Hub" para compartilhar: página ponte no GitHub Pages (docs/abrir.html) abre o app ou manda à Play Store.
// Os dados vão depois do # (não chegam a servidor nenhum).
// shortcut: endereço fixo; trocar juliojal pelo usuário do GitHub onde a pasta docs/ for publicada.
const val LINK_HUB = "https://juliojal.github.io/hub/abrir.html"
fun linkHub(nome: String, url: String) = LINK_HUB + "#n=" + Uri.encode(nome) + "&u=" + Uri.encode(url)
const val PEGAR_CAPA = """(function(){var m=document.querySelector('meta[property="og:image"],meta[name="twitter:image"]');return m?m.content:''})()"""

// Link para app externo (intent:, market:, tel: ...): só abre com toque do usuário e nunca mira componente interno.
fun Activity.abrirExterno(u: String) {
    runCatching {
        val i = if (u.startsWith("intent:")) Intent.parseUri(u, Intent.URI_INTENT_SCHEME).apply { component = null; selector = null; addCategory(Intent.CATEGORY_BROWSABLE) }
                else Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)).addCategory(Intent.CATEGORY_BROWSABLE)
        startActivity(i)
    }
}
