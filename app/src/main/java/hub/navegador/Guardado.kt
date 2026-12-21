package hub.navegador

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// Histórico ("continuar assistindo") e favoritos, por série. A memória do detector
// (estrutura aprendida por site) já fica no localStorage do WebView, que persiste.
object Guardado {
    private fun prefs(c: Context) = c.getSharedPreferences("hub", Context.MODE_PRIVATE)
    fun lista(c: Context, k: String): List<JSONObject> =
        runCatching { JSONArray(prefs(c).getString(k, "[]")) }.getOrDefault(JSONArray())
            .let { a -> (0 until a.length()).map(a::getJSONObject) }
    private fun salvar(c: Context, k: String, l: List<JSONObject>) = prefs(c).edit().putString(k, JSONArray(l).toString()).apply()
    private fun chave(o: JSONObject) = o.optString("titulo") + "|" + runCatching { java.net.URI(o.optString("url")).host }.getOrNull()

    // Mais recente primeiro; uma entrada por série; no máximo 50.
    fun assistiu(c: Context, item: JSONObject) {
        salvar(c, "historico", (listOf(item) + lista(c, "historico").filter { chave(it) != chave(item) }).take(50))
        Widget.atualizar(c)
    }

    // Cofre: séries guardadas aqui somem do início, favoritos, histórico e widget; só aparecem após biometria.
    private fun noCofre(c: Context) = lista(c, "cofre").map(::chave).toSet()
    fun visiveis(c: Context, k: String) = noCofre(c).let { s -> lista(c, k).filter { chave(it) !in s } }
    fun estaNoCofre(c: Context, item: JSONObject) = chave(item) in noCofre(c)
    fun cofre(c: Context): List<JSONObject> { // usa o episódio mais recente do histórico, se houver
        val h = lista(c, "historico").associateBy(::chave)
        return lista(c, "cofre").map { h[chave(it)] ?: it }
    }
    fun alternarCofre(c: Context, item: JSONObject): Boolean {
        val l = lista(c, "cofre"); val tem = chave(item) in l.map(::chave)
        salvar(c, "cofre", if (tem) l.filter { chave(it) != chave(item) } else listOf(item) + l)
        Widget.atualizar(c)
        return !tem
    }

    // Páginas salvas pelo "+": {nome, url, grupo, capa}. Uma entrada por URL, mais recente primeiro.
    fun guardarSalvo(c: Context, item: JSONObject) =
        salvar(c, "salvos", listOf(item) + lista(c, "salvos").filter { it.optString("url") != item.optString("url") })
    fun apagarSalvo(c: Context, url: String) = salvar(c, "salvos", lista(c, "salvos").filter { it.optString("url") != url })
    fun grupos(c: Context) = lista(c, "salvos").map { it.optString("grupo") }.filter { it.isNotEmpty() }.distinct()

    fun favorito(c: Context, item: JSONObject) = lista(c, "favoritos").any { chave(it) == chave(item) }
    fun alternarFavorito(c: Context, item: JSONObject): Boolean {
        val l = lista(c, "favoritos"); val tem = l.any { chave(it) == chave(item) }
        salvar(c, "favoritos", if (tem) l.filter { chave(it) != chave(item) } else listOf(item) + l)
        return !tem
    }
}
