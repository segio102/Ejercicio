package mx.ultron.voz

import android.util.Log
import org.json.JSONObject
import java.net.URL

/**
 * TAVILY: busca en internet lo de hoy. Solo con TU key, guardada cifrada en Llaves. Nada más le llega la pregunta.
 * Formato y errores, según su SDK oficial (tavily-python 0.8.5).
 */
object Tavily {
    const val ID = "tavily"
    private const val DIRECCION = "https://api.tavily.com/search"

    val hay get() = Llaves.de(ID).isNotEmpty()

    class NoPudo(val dicho: String) : Exception(dicho)
    class Pagina(val titulo: String, val sitio: String, val texto: String, val url: String)
    /** [resumen] = lo que Tavily entendió. Puede venir en inglés. */
    class Hallado(val resumen: String, val paginas: List<Pagina>)

    /** Fuera del hilo principal */
    fun buscar(pregunta: String): Hallado {
        val k = Llaves.de(ID)
        val json = JSONObject().put("query", pregunta.take(380)).put("search_depth", "basic").put("max_results", 5).put("include_answer", true)
        val conKey = JSONObject(json.toString()).put("api_key", k)
        val r = try {
            // La key va en el JSON. Si así no la acepta, va en el encabezado, como la manda su SDK.
            val a = Red.postRapido(DIRECCION, emptyMap(), conKey.toString(), 20_000)
            if (a.codigo in listOf(400, 401, 403, 422)) Red.postRapido(DIRECCION, mapOf("Authorization" to "Bearer $k"), json.toString(), 20_000) else a
        }
            catch (e: Exception) { Log.w("ULTRON", "Tavily sin conexión: ${e.javaClass.simpleName}"); throw NoPudo("no me pude conectar con Tavily") }
        if (r.codigo !in 200..299) {
            Log.w("ULTRON", "Tavily error ${r.codigo}")
            throw NoPudo(when (r.codigo) { 401 -> Fallas.mala("Tavily", 401); 429, 432, 433 -> "las búsquedas de Tavily se agotaron por ahora (error ${r.codigo})"; else -> "Tavily está fallando (error ${r.codigo})" })
        }
        val o = try { JSONObject(r.cuerpo) } catch (_: Exception) { throw NoPudo("lo que mandó Tavily llegó mal") }
        val l = o.optJSONArray("results")
        val paginas = (0 until (l?.length() ?: 0)).mapNotNull { l!!.optJSONObject(it) }.map {
            val sitio = try { URL(it.optString("url")).host.removePrefix("www.") } catch (_: Exception) { "" }
            val fecha = if (it.isNull("published_date")) "" else it.optString("published_date").take(40)
            Pagina(it.optString("title").take(150) + if (fecha.isEmpty()) "" else " [$fecha]", sitio, it.optString("content").take(1500), it.optString("url"))
        }.filter { it.texto.isNotBlank() }
        val resumen = if (o.isNull("answer")) "" else o.optString("answer").trim()
        if (paginas.isEmpty() && resumen.isEmpty()) throw NoPudo("en internet no hubo resultados")
        return Hallado(resumen, paginas)
    }

    /** [Probar] de Ajustes: gasta una búsqueda. Fuera del hilo principal. */
    fun probar() = try { buscar("hora en México"); "Tavily conectado ✅" } catch (e: NoPudo) { "${e.dicho.replaceFirstChar { it.uppercase() }}." }
}
