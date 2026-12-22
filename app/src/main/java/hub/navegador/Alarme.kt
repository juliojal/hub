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

// Alerta semanal por série: o usuário diz o dia/hora em que sai o episódio e o Retoma avisa.
// shortcut: não confere o site (exigiria WebView em segundo plano); só lembra no horário escolhido.
// Alarme inexato (sem permissão de alarme exato): pode atrasar alguns minutos.
class Alarme : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) { todos(c).forEach { agendar(c, it) }; return }
        val rc = if (i.hasExtra("rc")) i.getIntExtra("rc", 0) else i.getStringExtra("url")?.hashCode() ?: return // alarme agendado pela v0.3
        val a = todos(c).firstOrNull { cod(it) == rc } ?: return
        // abre o episódio mais recente da série no histórico, não o do dia em que o alerta foi criado
        val url = Guardado.lista(c, "historico").firstOrNull { Guardado.chave(it) == Guardado.chave(a) }?.optString("url") ?: a.optString("url")
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("alertas", "Alertas".t(), NotificationManager.IMPORTANCE_DEFAULT))
        val abrir = PendingIntent.getActivity(c, rc, Intent(Intent.ACTION_VIEW, Uri.parse(url), c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(rc,Notification.Builder(c, "alertas").setSmallIcon(R.drawable.ic_play)
            .setContentTitle(a.optString("titulo").ifEmpty { "Retoma" }).setContentText("Novo episódio deve ter saído".t())
            .setContentIntent(abrir).setAutoCancel(true).build())
        agendar(c, a) // próxima semana
    }

    companion object {
        private fun prefs(c: Context) = c.getSharedPreferences("hub", Context.MODE_PRIVATE)
        fun todos(c: Context) = Guardado.lista(c, "alarmes")
        // Um alerta por série (título + site), igual ao histórico: assistir o próximo episódio não cria outro.
        fun de(c: Context, item: JSONObject) = todos(c).firstOrNull { Guardado.chave(it) == Guardado.chave(item) }
        private fun salvar(c: Context, l: List<JSONObject>) = prefs(c).edit().putString("alarmes", org.json.JSONArray(l).toString()).apply()
        // Código fixo por alerta (alertas da v0.3 não têm "rc": usam o hash antigo da URL).
        private fun cod(a: JSONObject) = a.optInt("rc", a.optString("url").hashCode())

        private fun pi(c: Context, a: JSONObject) = PendingIntent.getBroadcast(c, cod(a),
            Intent(c, Alarme::class.java).putExtra("rc", cod(a)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        // dia: Calendar.SUNDAY..SATURDAY
        fun definir(c: Context, item: JSONObject, dia: Int, hora: Int, min: Int) {
            val outros = todos(c).filter { Guardado.chave(it) != Guardado.chave(item) }
            val rc = de(c, item)?.let(::cod) ?: ((outros.maxOfOrNull(::cod) ?: 0) + 1)
            val a = JSONObject().put("titulo", item.optString("titulo")).put("url", item.optString("url"))
                .put("dia", dia).put("hora", hora).put("min", min).put("rc", rc)
            salvar(c, outros + a); agendar(c, a)
        }
        fun remover(c: Context, item: JSONObject) {
            val a = de(c, item) ?: return
            salvar(c, todos(c).filter { Guardado.chave(it) != Guardado.chave(item) })
            c.getSystemService(AlarmManager::class.java).cancel(pi(c, a))
        }
        fun proximo(dia: Int, hora: Int, min: Int, agora: Calendar = Calendar.getInstance()): Long {
            val t = (agora.clone() as Calendar).apply { set(Calendar.DAY_OF_WEEK, dia); set(Calendar.HOUR_OF_DAY, hora); set(Calendar.MINUTE, min); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            while (t.timeInMillis <= agora.timeInMillis) t.add(Calendar.DAY_OF_MONTH, 7)
            while (t.timeInMillis - agora.timeInMillis > 7L * 86_400_000) t.add(Calendar.DAY_OF_MONTH, -7)
            return t.timeInMillis
        }
        private fun agendar(c: Context, a: JSONObject) {
            c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                proximo(a.optInt("dia"), a.optInt("hora"), a.optInt("min")), pi(c, a))
        }
    }
}
