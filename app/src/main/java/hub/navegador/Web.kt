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
    AlertDialog.Builder(this).setTitle(host ?: "Este site").setMessage("Permitir que este site use $oque?")
        .setPositiveButton("Permitir") { _, _ ->
            respondeu = true
            val faltam = perms.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (faltam.isEmpty()) fim(true) else { pendente = fim; requestPermissions(faltam.toTypedArray(), 8) }
        }
        .setNegativeButton("Bloquear") { _, _ -> respondeu = true; fim(false) }
        .setOnDismissListener { if (!respondeu) fim(false) }.show()
}

fun Activity.pedirPermissao(r: PermissionRequest) {
    val mapa = mapOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE to (Manifest.permission.CAMERA to "a câmera"),
        PermissionRequest.RESOURCE_AUDIO_CAPTURE to (Manifest.permission.RECORD_AUDIO to "o microfone"))
    val pedidos = r.resources.filter { it in mapa }
    val drm = r.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID } // vídeo protegido: sem risco à privacidade
    if (pedidos.isEmpty()) { if (drm.isNotEmpty()) r.grant(drm.toTypedArray()) else r.deny(); return }
    perguntar(r.origin.host, pedidos.joinToString(" e ") { mapa[it]!!.second }, pedidos.map { mapa[it]!!.first }.toTypedArray()) { ok ->
        if (ok) r.grant((pedidos + drm).toTypedArray()) else r.deny()
    }
}

fun Activity.baixar(url: String, ua: String?, disp: String?, mime: String?) {
    if (!url.startsWith("http")) { Toast.makeText(this, "Este download não é suportado", Toast.LENGTH_SHORT).show(); return }
    if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 9)
        Toast.makeText(this, "Permita o acesso e toque no download de novo", Toast.LENGTH_LONG).show(); return
    }
    val nome = URLUtil.guessFileName(url, disp, mime)
    AlertDialog.Builder(this).setTitle("Baixar arquivo?").setMessage(nome).setNegativeButton("Cancelar", null)
        .setPositiveButton("Baixar") { _, _ ->
            runCatching {
                val req = DownloadManager.Request(Uri.parse(url)).setMimeType(mime).setTitle(nome)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nome)
                ua?.let { req.addRequestHeader("User-Agent", it) }
                CookieManager.getInstance().getCookie(url)?.let { req.addRequestHeader("Cookie", it) }
                (getSystemService(android.content.Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                Toast.makeText(this, "Baixando em Downloads", Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(this, "Não foi possível baixar", Toast.LENGTH_SHORT).show() }
        }.show()
}

// Página de erro no visual do Hub (rede fora, site inexistente, certificado inválido).
fun WebView.telaErro(url: String, titulo: String, detalhe: String) {
    val e = { s: String -> Html.escapeHtml(s) }
    val html = """<!doctype html><meta name=viewport content="width=device-width,initial-scale=1"><title>${e(titulo)}</title>
<body style="margin:0;min-height:100vh;display:flex;flex-direction:column;justify-content:center;padding:32px;box-sizing:border-box;background:#141414;color:#fff;font-family:sans-serif">
<div style="font-size:44px">⚠</div><h2 style="margin:12px 0 8px">${e(titulo)}</h2>
<p style="color:#aaa;line-height:1.5;margin:0 0 6px">${e(detalhe)}</p><p style="color:#666;font-size:13px;word-break:break-all">${e(url)}</p>
<a href="${e(url)}" style="margin-top:20px;align-self:flex-start;background:#1E88E5;color:#fff;text-decoration:none;padding:12px 22px;border-radius:24px">Tentar de novo</a></body>"""
    loadDataWithBaseURL(null, html, "text/html", "utf-8", url)
}

// Link compartilhado por outro app: URL direta ou a primeira URL dentro do texto (senão vira busca).
fun entrada(i: Intent?): String? = i?.dataString ?: if (i?.action == Intent.ACTION_SEND)
    i.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> Regex("https?://\\S+").find(t)?.value ?: t.takeIf { it.isNotBlank() } } else null
