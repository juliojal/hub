package hub.navegador

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.util.Calendar

// Alerta semanal por série: o usuário diz o dia/hora em que sai o episódio e o Hub avisa.
// shortcut: não confere o site (exigiria WebView em segundo plano); só lembra no horário escolhido.
// Alarme inexato (sem permissão de alarme exato): pode atrasar alguns minutos.
class Alarme : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) { todos(c).forEach { agendar(c, it) }; return }
        val url = i.getStringExtra("url") ?: return
        val a = todos(c).firstOrNull { it.optString("url") == url } ?: return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("alertas", "Alertas".t(), NotificationManager.IMPORTANCE_DEFAULT))
        val abrir = PendingIntent.getActivity(c, url.hashCode(), Intent(Intent.ACTION_VIEW, Uri.parse(url), c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(url.hashCode(), Notification.Builder(c, "alertas").setSmallIcon(R.drawable.ic_play)
            .setContentTitle(a.optString("titulo").ifEmpty { "Hub" }).setContentText("Novo episódio deve ter saído".t())
            .setContentIntent(abrir).setAutoCancel(true).build())
        agendar(c, a) // próxima semana
    }

    companion object {
        private fun prefs(c: Context) = c.getSharedPreferences("hub", Context.MODE_PRIVATE)
        fun todos(c: Context): List<JSONObject> = org.json.JSONArray(prefs(c).getString("alarmes", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        fun de(c: Context, url: String) = todos(c).firstOrNull { it.optString("url") == url }
        private fun salvar(c: Context, l: List<JSONObject>) = prefs(c).edit().putString("alarmes", org.json.JSONArray(l).toString()).apply()

        private fun pi(c: Context, url: String) = PendingIntent.getBroadcast(c, url.hashCode(),
            Intent(c, Alarme::class.java).putExtra("url", url), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        // dia: Calendar.SUNDAY..SATURDAY
        fun definir(c: Context, titulo: String, url: String, dia: Int, hora: Int, min: Int) {
            val a = JSONObject().put("titulo", titulo).put("url", url).put("dia", dia).put("hora", hora).put("min", min)
            salvar(c, todos(c).filter { it.optString("url") != url } + a); agendar(c, a)
        }
        fun remover(c: Context, url: String) {
            salvar(c, todos(c).filter { it.optString("url") != url })
            c.getSystemService(AlarmManager::class.java).cancel(pi(c, url))
        }
        fun proximo(dia: Int, hora: Int, min: Int, agora: Calendar = Calendar.getInstance()): Long {
            val t = (agora.clone() as Calendar).apply { set(Calendar.DAY_OF_WEEK, dia); set(Calendar.HOUR_OF_DAY, hora); set(Calendar.MINUTE, min); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            while (t.timeInMillis <= agora.timeInMillis) t.add(Calendar.DAY_OF_MONTH, 7)
            while (t.timeInMillis - agora.timeInMillis > 7L * 86_400_000) t.add(Calendar.DAY_OF_MONTH, -7)
            return t.timeInMillis
        }
        private fun agendar(c: Context, a: JSONObject) {
            val url = a.optString("url")
            c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                proximo(a.optInt("dia"), a.optInt("hora"), a.optInt("min")), pi(c, url))
        }
    }
}
