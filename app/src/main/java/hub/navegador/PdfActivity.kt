package hub.navegador

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.Toast
import java.io.File

// Leitor de PDF nativo (PdfRenderer do próprio Android): sem biblioteca. Páginas desenhadas sob demanda.
class PdfActivity : Activity() {
    private var pdf: PdfRenderer? = null
    private val cache = android.util.LruCache<Int, Bitmap>(6)

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        window.decorView.setBackgroundColor(FUNDO)
        val uri = intent.data ?: return finish()
        Thread {
            val arq = runCatching { copiar(uri) }.getOrNull()
            runOnUiThread { if (arq == null || isFinishing) falhou() else mostrar(arq) }
        }.start()
    }

    // PdfRenderer precisa de arquivo com busca aleatória: baixa (http) ou copia (content://) para o cache.
    private fun copiar(u: Uri): File {
        val f = File(cacheDir, "doc.pdf")
        val ent = if (u.scheme?.startsWith("http") == true) java.net.URL(u.toString()).openStream() else contentResolver.openInputStream(u)!!
        ent.use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    private fun falhou() { Toast.makeText(this, "Não foi possível abrir o PDF".t(), Toast.LENGTH_SHORT).show(); finish() }

    private fun mostrar(f: File) {
        val r = runCatching { PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull() ?: return falhou()
        pdf = r
        val larg = resources.displayMetrics.widthPixels
        setContentView(ListView(this).apply {
            fitsSystemWindows = true; divider = null; dividerHeight = 0; setBackgroundColor(FUNDO)
            adapter = object : BaseAdapter() {
                override fun getCount() = r.pageCount
                override fun getItem(i: Int) = i
                override fun getItemId(i: Int) = i.toLong()
                override fun getView(i: Int, v: View?, p: ViewGroup): View = ((v as? ImageView) ?: ImageView(this@PdfActivity).apply {
                    adjustViewBounds = true; setPadding(0, 0, 0, 8)
                }).apply { setImageBitmap(pagina(i, larg)); contentDescription = "Página %d".t().format(i + 1) }
            }
        })
    }

    private fun pagina(i: Int, larg: Int): Bitmap = cache.get(i) ?: synchronized(this) {
        pdf!!.openPage(i).use { p ->
            Bitmap.createBitmap(larg, larg * p.height / p.width, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); cache.put(i, it)
            }
        }
    }

    override fun onDestroy() { super.onDestroy(); runCatching { pdf?.close() } }
}
