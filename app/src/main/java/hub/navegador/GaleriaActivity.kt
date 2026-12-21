package hub.navegador

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import kotlin.concurrent.thread

// Galeria nativa: capa + título, abas por temporada (+ Especiais) e grade de episódios.
class GaleriaActivity : Activity() {
    companion object {
        var dados: JSONObject? = null // resultado do detector (grande demais para Intent extra)
        var atual: String? = null     // URL da página aberta, para destacar o episódio
    }

    private val cor = 0xFFE53935.toInt()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun fundo(c: Int, raio: Int = 10) = GradientDrawable().apply { setColor(c); cornerRadius = dp(raio).toFloat() }

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        val r = dados ?: return finish()
        val info = r.optJSONObject("info")

        val capa = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(0xFF222222.toInt()) }
        carregarCapa(info?.optString("capa"), atual, capa)
        val serie = JSONObject().put("titulo", info?.optString("titulo") ?: "").put("capa", info?.optString("capa") ?: "").put("url", atual ?: "")
        val estrela = TextView(this).apply {
            textSize = 26f; setTextColor(cor); setPadding(dp(16), dp(8), dp(16), 0)
            fun pinta() { text = if (Guardado.favorito(context, serie)) "★" else "☆" }
            pinta(); setOnClickListener { Guardado.alternarFavorito(context, serie); pinta() }
            contentDescription = "Favoritar".t()
        }
        val titulo = TextView(this).apply {
            text = info?.optString("titulo")?.ifBlank { null } ?: "Episódios"
            textSize = 22f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            setPadding(dp(16), dp(12), dp(16), dp(4))
        }

        // Abas: uma por temporada, mais Especiais se houver.
        val abas = mutableListOf<Pair<String, JSONArray>>()
        val temps = r.optJSONArray("temporadas") ?: JSONArray()
        var inicial = 0
        for (i in 0 until temps.length()) {
            val t = temps.getJSONObject(i)
            if (t.optBoolean("atual")) inicial = abas.size
            abas += "Temporada ${t.opt("temporada")}" to t.getJSONArray("eps")
        }
        r.optJSONArray("especiais")?.takeIf { it.length() > 0 }?.let { esp ->
            // Nomes repetidos ("Filme", "Filme") viram "Filme", "Filme 2".
            val vistos = mutableMapOf<String, Int>()
            for (i in 0 until esp.length()) { val e = esp.getJSONObject(i); val t = e.optString("titulo")
                val k = vistos.merge(t, 1, Int::plus)!!; if (k > 1) e.put("titulo", "$t $k") }
            abas += "Especiais" to esp
        }

        val grade = GridView(this).apply {
            numColumns = GridView.AUTO_FIT; columnWidth = dp(76)
            horizontalSpacing = dp(8); verticalSpacing = dp(8); stretchMode = GridView.STRETCH_COLUMN_WIDTH
            setPadding(dp(12), dp(8), dp(12), dp(12)); clipToPadding = false
        }
        val barraAbas = LinearLayout(this).apply { setPadding(dp(12), dp(8), dp(12), 0) }
        val botoes = abas.mapIndexed { i, (nome, _) ->
            TextView(this).apply {
                text = nome.t(); textSize = 14f; setTextColor(Color.WHITE); setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener { mostrar(i, abas, grade, barraAbas) }
                barraAbas.addView(this, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
            }
        }
        if (botoes.isEmpty()) return finish()
        mostrar(inicial, abas, grade, barraAbas)

        fun ir(o: String) { startActivity(android.content.Intent(INICIO, null, this, MainActivity::class.java).putExtra("opcao", o)); finish() }
        val casa = botaoCasa(this) { ir("Início") }
        grade.clipToPadding = false; grade.setPadding(0, 0, 0, dp(80)) // espaço para a casinha
        setContentView(android.widget.FrameLayout(this).apply { fitsSystemWindows = true; post { instalarRadial(casa, this) { ir(it.nome) } }; addView(LinearLayout(this@GaleriaActivity).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF121212.toInt())
            addView(capa, LinearLayout.LayoutParams(-1, dp(180)))
            addView(LinearLayout(this@GaleriaActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(titulo, LinearLayout.LayoutParams(0, -2, 1f)); addView(estrela)
            })
            addView(HorizontalScrollView(this@GaleriaActivity).apply { isHorizontalScrollBarEnabled = false; addView(barraAbas) })
            addView(grade, LinearLayout.LayoutParams(-1, 0, 1f))
        }); addView(casa, android.widget.FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(16) }) })
    }

    private fun mostrar(i: Int, abas: List<Pair<String, JSONArray>>, grade: GridView, barra: LinearLayout) {
        for (k in 0 until barra.childCount) barra.getChildAt(k).background = fundo(if (k == i) cor else 0xFF2A2A2A.toInt(), 18)
        val eps = abas[i].second
        val especial = abas[i].first == "Especiais"
        grade.numColumns = if (especial) 1 else GridView.AUTO_FIT
        grade.adapter = object : BaseAdapter() {
            override fun getCount() = eps.length()
            override fun getItem(p: Int): JSONObject = eps.getJSONObject(p)
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, pai: android.view.ViewGroup?): View {
                val e = getItem(p)
                val n = e.opt("n")
                return ((v as? TextView) ?: TextView(this@GaleriaActivity)).apply {
                    // Número inteiro sem ".0"; especiais mostram o título.
                    text = if (especial || n == null) e.optString("titulo") else numTxt(n)
                    gravity = Gravity.CENTER; textSize = if (especial) 15f else 17f; setTextColor(Color.WHITE)
                    minHeight = dp(52); setPadding(dp(8), dp(6), dp(8), dp(6))
                    background = fundo(if (e.optString("url") == atual) cor else 0xFF2A2A2A.toInt())
                }
            }
        }
        (0 until eps.length()).firstOrNull { eps.getJSONObject(it).optString("url") == atual }?.let { grade.setSelection(it) }
        grade.setOnItemClickListener { _, _, p, _ ->
            startActivity(Intent(this, MainActivity::class.java).setData(Uri.parse(eps.getJSONObject(p).getString("url"))))
            finish()
        }
    }
}

// Capas: memória (LRU) -> disco (cacheDir) -> rede. Reduzidas ao baixar: menos RAM e desenho mais rápido.
private val memoriaTam = object : android.util.LruCache<String, android.graphics.Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(k: String, b: android.graphics.Bitmap) = b.byteCount
}

// Capa pode vir relativa ("/img/x.jpg"): resolve contra a página. Sites com proteção
// recusam download sem cabeçalhos de navegador.
fun carregarCapa(capa: String?, pagina: String?, img: ImageView) {
    val u = capa?.takeIf { it.isNotBlank() }?.let { c -> runCatching { URL(URL(pagina), c) }.getOrNull() } ?: return
    val chave = u.toString(); img.tag = chave
    memoriaTam.get(chave)?.let { img.setImageBitmap(it); return }
    val ctx = img.context.applicationContext
    val arq = java.io.File(ctx.cacheDir, "capas/" + Integer.toHexString(chave.hashCode()) + "_" + chave.length)
    val ua = android.webkit.WebSettings.getDefaultUserAgent(ctx)
    thread {
        val b = runCatching {
            if (!arq.exists()) {
                arq.parentFile?.mkdirs()
                val bytes = u.openConnection().apply { connectTimeout = 8000; readTimeout = 10000; setRequestProperty("User-Agent", ua); setRequestProperty("Referer", pagina); android.webkit.CookieManager.getInstance().getCookie(chave)?.let { setRequestProperty("Cookie", it) } }.getInputStream().use { it.readBytes() }
                val tmp = java.io.File(arq.path + ".tmp"); tmp.writeBytes(bytes); tmp.renameTo(arq)
            }
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(arq.path, o)
            var amostra = 1; while (o.outWidth / (amostra * 2) >= 480) amostra *= 2 // ~480px de largura basta para capa
            BitmapFactory.decodeFile(arq.path, BitmapFactory.Options().apply { inSampleSize = amostra })
        }.getOrNull() ?: return@thread
        memoriaTam.put(chave, b)
        img.post { if (img.tag == chave) { img.alpha = 0f; img.setImageBitmap(b); img.animate().alpha(1f).setDuration(220).start() } }
    }
}
