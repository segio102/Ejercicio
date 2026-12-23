package mx.ultron.voz

import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * GEMINI: para cuando Groq no sabe o falla (Rescate), y el que ve tus capturas en el modo diseñador. Solo con TU key, guardada cifrada en Llaves.
 * La key va en un encabezado, nunca en la dirección ni en el log.
 * Ojo: en la versión gratis, Google dice que usa lo que preguntas para mejorar sus productos. 
 */
object Gemini {
    const val ID = "gemini"
    private const val DIRECCION = "https://generativelanguage.googleapis.com/v1beta/models/"
    /** Los tres tienen versión gratis (Carbon y Neon no). Cada uno con su cuota: si se acaba la de uno, sigue el otro. */
    private val MODELOS = listOf("gemini-helium", "gemini-4-hydrogen", "gemini-3.5-flash-lite")

    val hay get() = Llaves.de(ID).isNotEmpty()

    class NoPudo(val dicho: String) : Exception(dicho)
    /** [negado] = no quiso por sus reglas */
    class Dicho(val texto: String, val negado: Boolean, val cortado: Boolean = false)

    private fun parte(rol: String, t: String) = JSONObject().put("role", rol).put("parts", JSONArray().put(JSONObject().put("text", t)))

    /** Fuera del hilo principal. [platica] = lo último: lo que dijiste y lo que se te contestó. */
    fun pensar(sistema: String, platica: List<Pair<String, String>>, pregunta: String, sigue: () -> Boolean = { true }, maximo: Int = 6000, foto: ByteArray? = null): Dicho {
        val k = Llaves.de(ID)
        val l = JSONArray()
        for ((yo, el) in platica) l.put(parte("user", yo)).put(parte("model", el))
        l.put(parte("user", pregunta).apply {
            if (foto != null) getJSONArray("parts").put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(foto, Base64.NO_WRAP))))
        })
        val json = JSONObject().put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sistema)))).put("contents", l)
            // Lo que piensa también cuenta en el máximo
            .put("generationConfig", JSONObject().put("maxOutputTokens", maximo).put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))).toString()
        var dicho = "Gemini no respondió correctamente"
        for (m in MODELOS) {
            if (!sigue()) throw NoPudo("lo cancelaste")
            val r = try { Red.postRapido("$DIRECCION$m:generateContent", mapOf("x-goog-api-key" to k), json, if (maximo > 6000) 90_000 else 40_000) }
                catch (e: Exception) { Log.w("ULTRON", "Gemini sin conexión: ${e.javaClass.simpleName}"); throw NoPudo("no pude llegar a Gemini") }      // sin el mensaje: podría traer la key
            if (r.codigo in 200..299) {
                val o = try { JSONObject(r.cuerpo) } catch (_: Exception) { JSONObject() }
                val c = o.optJSONArray("candidates")?.optJSONObject(0)
                val p = c?.optJSONObject("content")?.optJSONArray("parts")
                val t = (0 until (p?.length() ?: 0)).mapNotNull { p!!.optJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }.trim()
                if (t.isNotEmpty()) return Dicho(t, false, c?.optString("finishReason") == "MAX_TOKENS")
                if (o.optJSONObject("promptFeedback")?.has("blockReason") == true || c?.optString("finishReason") in listOf("SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII")) return Dicho("", true)
                Log.w("ULTRON", "Gemini $m contestó vacío")
                continue
            }
            Log.w("ULTRON", "Gemini $m error ${r.codigo}")
            if (r.codigo in listOf(400, 401, 403) && ("API_KEY" in r.cuerpo || "API key" in r.cuerpo || r.codigo != 400)) throw NoPudo("la key de Gemini no es válida")
            dicho = if (r.codigo == 429) "la cuota de Gemini se agotó por ahora" else "Gemini no respondió correctamente"
        }
        throw NoPudo(dicho)
    }

    /** [Probar] de Ajustes. Fuera del hilo principal. */
    fun probar() = try { pensar("Contesta corto.", emptyList(), "Hola"); "Gemini conectado ✅" } catch (e: NoPudo) { "${e.dicho.replaceFirstChar { it.uppercase() }}." }
}
