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
    fun assistiu(c: Context, item: JSONObject) =
        salvar(c, "historico", (listOf(item) + lista(c, "historico").filter { chave(it) != chave(item) }).take(50))

    fun favorito(c: Context, item: JSONObject) = lista(c, "favoritos").any { chave(it) == chave(item) }
    fun alternarFavorito(c: Context, item: JSONObject): Boolean {
        val l = lista(c, "favoritos"); val tem = l.any { chave(it) == chave(item) }
        salvar(c, "favoritos", if (tem) l.filter { chave(it) != chave(item) } else listOf(item) + l)
        return !tem
    }
}
