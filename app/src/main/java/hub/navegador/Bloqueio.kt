package hub.navegador

import android.content.Context
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

// Listas grandes de bloqueio (hagezi Pro + Pop-Up Ads; StevenBlack de reserva), baixadas em tempo de execução
// e guardadas como hashes de 64 bits ordenados: ~300 mil domínios em ~2,5 MB, busca binária por consulta.
object Bloqueio {
    @Volatile private var hashes = LongArray(0)
    private const val SEMANA = 7L * 24 * 3600 * 1000
    private val FONTES = listOf(
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt",
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/popupads-onlydomains.txt")
    private const val RESERVA = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"

    fun hash(s: String): Long { var h = -0x340d631b7bdddcdbL; for (c in s) { h = h xor c.code.toLong(); h *= 0x100000001b3L }; return h }

    fun contem(host: String): Boolean { val a = hashes; return a.isNotEmpty() && java.util.Arrays.binarySearch(a, hash(host)) >= 0 }

    fun iniciar(ctx: Context) = thread(priority = Thread.MIN_PRIORITY) {
        val arq = File(ctx.filesDir, "bloqueio.bin")
        runCatching { if (arq.exists()) hashes = ler(arq) }
        if (arq.exists() && System.currentTimeMillis() - arq.lastModified() < SEMANA && hashes.isNotEmpty()) return@thread
        val dom = HashSet<Long>(400_000)
        var ok = 0
        for (u in FONTES) if (baixar(u, dom)) ok++
        if (ok == 0) baixar(RESERVA, dom)
        if (dom.size < 1000) return@thread // download falhou: mantém a lista antiga
        val novo = dom.toLongArray().also { it.sort() }
        val tmp = File(arq.path + ".tmp")
        runCatching {
            java.io.DataOutputStream(tmp.outputStream().buffered()).use { o -> o.writeInt(novo.size); for (h in novo) o.writeLong(h) }
            tmp.renameTo(arq); hashes = novo
        }
    }

    private fun ler(f: File) = java.io.DataInputStream(f.inputStream().buffered()).use { i -> LongArray(i.readInt()) { i.readLong() } }

    // Aceita "dominio.com" (hagezi) e "0.0.0.0 dominio.com" (hosts).
    private fun baixar(u: String, dom: HashSet<Long>) = runCatching {
        (URL(u).openConnection().apply { connectTimeout = 10000; readTimeout = 30000 }).getInputStream().bufferedReader().useLines { ls ->
            for (l in ls) {
                if (l.isEmpty() || l[0] == '#') continue
                val p = l.trim().split(' ', '\t').filter { it.isNotEmpty() }
                val d = (if (p.size >= 2 && (p[0] == "0.0.0.0" || p[0] == "127.0.0.1")) p[1] else p.getOrNull(0))?.lowercase() ?: continue
                if ('.' in d && d != "0.0.0.0" && d != "localhost") dom += hash(d)
            }
        }
        true
    }.getOrDefault(false)
}
