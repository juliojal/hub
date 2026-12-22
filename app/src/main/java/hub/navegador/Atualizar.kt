package hub.navegador

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

// Aviso de nova versão pelos releases do GitHub, uma vez por dia.
// Só para quem instalou o APK do GitHub: pela Play Store quem atualiza é a loja (a política proíbe o app se atualizar).
// Não instala nada sozinho (sem permissão REQUEST_INSTALL_PACKAGES): abre o APK e o Android pergunta se instala.
object Atualizar {
    private const val API = "https://api.github.com/repos/juliojal/hub/releases/latest"

    fun verificar(a: Activity) {
        val p = a.getSharedPreferences("hub", Activity.MODE_PRIVATE)
        val agora = System.currentTimeMillis()
        if (agora - p.getLong("atualiz_em", 0) < 86_400_000) return
        val pm = a.packageManager
        val loja = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(a.packageName).installingPackageName
            else @Suppress("DEPRECATION") pm.getInstallerPackageName(a.packageName)
        }.getOrNull()
        if (loja == "com.android.vending") return
        val atual = pm.getPackageInfo(a.packageName, 0).versionName ?: return
        p.edit().putLong("atualiz_em", agora).apply()
        thread {
            runCatching {
                val c = URL(API).openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val tag = j.getString("tag_name").removePrefix("v")
                if (!maisNova(tag, atual) || p.getString("atualiz_pulada", "") == tag) return@thread
                val ativos = j.getJSONArray("assets")
                val apk = (0 until ativos.length()).map(ativos::getJSONObject)
                    .firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url") ?: return@thread
                a.runOnUiThread {
                    if (a.isFinishing) return@runOnUiThread
                    AlertDialog.Builder(a).setTitle("Nova versão %s".t().format(tag))
                        .setMessage(j.optString("body").replace("**", "").replace(Regex("(?m)^#+ "), "").take(600))
                        .setPositiveButton("Atualizar".t()) { _, _ -> a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apk))) }
                        .setNegativeButton("Agora não".t(), null)
                        .setNeutralButton("Pular esta versão".t()) { _, _ -> p.edit().putString("atualiz_pulada", tag).apply() }
                        .show()
                }
            }
        }
    }

    // "0.10" > "0.9": compara número por número.
    fun maisNova(nova: String, atual: String): Boolean {
        val n = nova.split('.').map { it.toIntOrNull() ?: 0 }; val a = atual.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(n.size, a.size)) { val d = n.getOrElse(i) { 0 } - a.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }
}
