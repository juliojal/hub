package hub.navegador

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent

// Áudio em segundo plano: serviço em primeiro plano só enquanto há mídia tocando com o app fora da tela.
// A notificação tem pausar/continuar; o som vem da própria WebView (que o app nunca pausa).
class Tocando : Service() {
    companion object {
        var controle: ((Boolean) -> Unit)? = null // true = tocar, false = pausar (definido pela MainActivity)
        fun iniciar(c: Context, titulo: String) = runCatching { c.startForegroundService(Intent(c, Tocando::class.java).putExtra("t", titulo)) }
        fun parar(c: Context) = c.stopService(Intent(c, Tocando::class.java))
    }
    private var titulo = ""; private var tocando = true

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        when (i?.action) {
            "pausar" -> { tocando = false; controle?.invoke(false) }
            "tocar" -> { tocando = true; controle?.invoke(true) }
            else -> titulo = i?.getStringExtra("t") ?: ""
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("midia", "Reprodução".t(), NotificationManager.IMPORTANCE_LOW))
        fun pi(a: String) = PendingIntent.getService(this, a.hashCode(), Intent(this, Tocando::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val acao = if (tocando) Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_pause), "Pausar".t(), pi("pausar")).build()
                   else Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_play), "Continuar".t(), pi("tocar")).build()
        val n = Notification.Builder(this, "midia").setSmallIcon(R.drawable.ic_play).setContentTitle(titulo.ifEmpty { "Retoma" })
            .setContentText((if (tocando) "Tocando em segundo plano" else "Pausado").t()).setOngoing(tocando).addAction(acao)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setStyle(Notification.MediaStyle().setShowActionsInCompactView(0)).build()
        if (android.os.Build.VERSION.SDK_INT >= 29) startForeground(1, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(1, n)
        return START_NOT_STICKY
    }
}
