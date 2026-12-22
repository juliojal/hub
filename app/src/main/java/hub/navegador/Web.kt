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

// Página de erro no visual do Retoma (rede fora, site inexistente, certificado inválido).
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

// Link "do Retoma" para compartilhar: página ponte no GitHub Pages (docs/abrir.html) abre o app ou manda à Play Store.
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

// Receita: procura o bloco schema.org/Recipe (JSON-LD) que os sites publicam para o Google. Guarda em window.__hubR.
const val ACHAR_RECEITA = """(function(){function a(o){if(!o||typeof o!='object')return null;if(Array.isArray(o)){for(var i=0;i<o.length;i++){var r=a(o[i]);if(r)return r}return null}var t=o['@type'];if(t=='Recipe'||(Array.isArray(t)&&t.indexOf('Recipe')>=0))return o;return a(o['@graph'])}var s=document.querySelectorAll('script[type="application/ld+json"]');for(var i=0;i<s.length;i++){try{var r=a(JSON.parse(s[i].textContent));if(r&&r.recipeIngredient&&r.recipeIngredient.length){window.__hubR=r;return true}}catch(e){}}return false})()"""

// Tela limpa da receita: ingredientes com caixinhas, porções (½× a 3×) recalculando as quantidades, passos tocáveis.
// Montada com textContent (nada do site vira HTML). Recarregar a página desfaz.
fun modoReceita() = """(function(){var r=window.__hubR;if(!r)return false;
function tx(v){if(!v)return '';if(typeof v=='string'||typeof v=='number')return String(v);if(Array.isArray(v))return tx(v[0]);return v.url||v.text||v.name||''}
var passos=[];(function p(v){if(!v)return;if(typeof v=='string'){v.split(/\n+/).forEach(function(l){l=l.trim();if(l)passos.push(l)});return}if(Array.isArray(v)){v.forEach(p);return}if(v.itemListElement){if(v.name)passos.push({s:v.name});p(v.itemListElement);return}if(v.text)passos.push(v.text)})(r.recipeInstructions);
function tempo(d){var m=/PT(?:(\d+)H)?(?:(\d+)M)?/.exec(d||'');return m&&(m[1]||m[2])?(m[1]?m[1]+' h ':'')+(m[2]?m[2]+' min':''):''}
var U={'½':.5,'¼':.25,'¾':.75,'⅓':1/3,'⅔':2/3};
function val(m){if(U[m])return U[m];var p=m.replace(/\se\s/,' ').split(/\s+/),t=0;p.forEach(function(x){if(x.indexOf('/')>0){var q=x.split('/');t+=q[0]/q[1]}else t+=parseFloat(x.replace(',','.'))});return t}
function fr(n){var w=Math.floor(n),d=n-w,F=[[0,''],[.25,'¼'],[1/3,'⅓'],[.5,'½'],[2/3,'⅔'],[.75,'¾'],[1,'']],b=F[0];F.forEach(function(x){if(Math.abs(x[0]-d)<Math.abs(b[0]-d))b=x});if(Math.abs(b[0]-d)>.05)return String(Math.round(n*10)/10).replace('.',',');if(b[0]==1)w++;return (w?w:'')+b[1]||'0'}
var f=1;function esc(s){return f==1?s:s.replace(/^\s*(\d+\s+(?:e\s+)?\d+\/\d+|\d+\/\d+|\d+(?:[.,]\d+)?|[½¼¾⅓⅔])/,function(m){return fr(val(m.trim())*f)})}
document.documentElement.innerHTML='<head><meta name=viewport content="width=device-width,initial-scale=1"><style>body{background:#141414;color:#ddd;font:18px/1.55 sans-serif;max-width:40em;margin:auto;padding:0 18px 110px}img{width:calc(100% + 36px);margin:0 -18px;max-height:42vh;object-fit:cover}h1{font:800 26px/1.2 sans-serif;color:#fff;margin:18px 0 4px}h2{color:#fff;font-size:20px;margin:28px 0 8px}h3{color:#FFB74D;font-size:16px;margin:18px 0 4px}.info{color:#9AA3AF;margin:0}.bar button{background:#1E232B;color:#B0B8C4;border:0;border-radius:20px;padding:8px 16px;margin:12px 8px 0 0;font-size:15px}.bar .on{background:#FB8C00;color:#fff}ul{list-style:none;padding:0}li{padding:9px 0;border-bottom:1px solid #222}label{display:flex;gap:12px}input{width:22px;height:22px;accent-color:#FB8C00;flex:none}input:checked+span{color:#666;text-decoration:line-through}ol{padding-left:22px}ol li{border:0;padding:8px 0}ol li.feito{color:#666}</style></head><body></body>';
var b=document.body;function el(t,c,x,p){var e=document.createElement(t);if(c)e.className=c;if(x!=null)e.textContent=x;(p||b).appendChild(e);return e}
var im=tx(r.image);if(im)el('img').src=im;
el('h1',null,tx(r.name)||document.title);
var info=[tempo(r.totalTime||r.cookTime),tx(r.recipeYield)?'%RENDE% '+tx(r.recipeYield):''].filter(Boolean).join(' · ');if(info)el('p','info',info);
var bar=el('div','bar');[.5,1,2,3].forEach(function(x){var k=el('button',x==1?'on':'',x==.5?'½×':x+'×',bar);k.onclick=function(){f=x;bar.querySelectorAll('button').forEach(function(q){q.className=q==k?'on':''});des()}});
el('h2',null,'%ING%');var ul=el('ul'),ok=[];
function des(){ul.textContent='';r.recipeIngredient.forEach(function(s,i){var l=el('label',null,null,el('li',null,null,ul)),c=el('input',null,null,l);c.type='checkbox';c.checked=!!ok[i];c.onchange=function(){ok[i]=c.checked};el('span',null,esc(String(s)),l)})}des();
el('h2',null,'%PREP%');var ol=el('ol');passos.forEach(function(p){if(p.s){el('h3',null,p.s,ol);return}var li=el('li',null,p.replace(/<[^>]*>/g,''),ol);li.onclick=function(){li.classList.toggle('feito')}});
scrollTo(0,0);return true})()""".replace("%RENDE%", "Rende".t()).replace("%ING%", "Ingredientes".t()).replace("%PREP%", "Modo de preparo".t())
