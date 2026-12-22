package hub.navegador

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews

// Widget "Continuar assistindo": último episódio visto (fora do cofre). Atualiza só quando o histórico muda.
class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = atualizar(c)

    companion object {
        fun atualizar(c: Context) {
            val m = AppWidgetManager.getInstance(c)
            val ids = m.getAppWidgetIds(ComponentName(c, Widget::class.java))
            if (ids.isEmpty()) return
            val ult = Guardado.visiveis(c, "historico").firstOrNull()
            val v = RemoteViews(c.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_rotulo, "Continuar assistindo".t())
            v.setTextViewText(R.id.w_titulo, ult?.optString("titulo")?.ifEmpty { null } ?: "Retoma")
            v.setTextViewText(R.id.w_ep, if (ult == null) "Nada aqui ainda.".t() else ("T" + ult.opt("temporada") + " · ep " + numTxt(ult.opt("n"))).t())
            val i = if (ult == null) Intent(c, MainActivity::class.java)
                    else Intent(Intent.ACTION_VIEW, Uri.parse(ult.optString("url")), c, MainActivity::class.java)
            v.setOnClickPendingIntent(R.id.w_raiz, PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            m.updateAppWidget(ids, v)
        }
    }
}
