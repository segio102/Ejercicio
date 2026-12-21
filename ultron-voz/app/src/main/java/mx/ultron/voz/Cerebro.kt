package mx.ultron.voz

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/** Modelo de Gemini: cámbialo solo aquí */
const val GEMINI_MODELO = "gemini-3.5-flash-lite"

/** Groq y Gemini. Automático: primero Groq; si falla o se acaba la cuota, Gemini. */
object Cerebro {
    const val PERSONALIDAD = "Eres ULTRON, contestas formal, preciso y directo en español. " +
        "Tus respuestas se leen en voz alta: sin markdown, sin listas ni emojis."
    private const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val GROQ_MODELO = "llama-3.3-70b-versatile"
    private const val GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODELO:generateContent"

    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private class Falla(msg: String) : Exception(msg)

    /** Agrega la pregunta al historial, manda TODO el historial y responde en el hilo principal. */
    fun preguntar(texto: String, listo: (respuesta: String, error: Boolean) -> Unit) {
        Historial.agregar("user", texto)
        val hist = Historial.paraCerebro()
        Historial.pensando = true
        hilo.execute {
            var error = false
            val resp = try { responder(hist) } catch (e: Exception) { error = true; e.message ?: "Error desconocido." }
            main.post {
                Historial.pensando = false
                if (error) Historial.quitarUltimoSiEsUsuario() else Historial.agregar("assistant", resp)
                listo(resp, error)
            }
        }
    }

    private fun responder(hist: List<Mensaje>): String {
        val kg = Ajustes.keyGroq
        val ke = Ajustes.keyGemini
        // Siempre automático: Groq primero, Gemini de respaldo
        if (kg.isEmpty() && ke.isEmpty()) throw Falla("No hay keys. Pon la de Groq o la de Gemini en Ajustes.")
        var fallaGroq: String? = null
        if (kg.isNotEmpty()) {
            try { return groq(hist, kg) } catch (e: Exception) {
                if (ke.isEmpty()) throw e
                fallaGroq = e.message
            }
        }
        try { return gemini(hist, ke) } catch (e: Exception) {
            throw Falla(listOfNotNull(fallaGroq, e.message).joinToString("\n\n"))
        }
    }

    private fun groq(hist: List<Mensaje>, key: String): String {
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", PERSONALIDAD))
        for (m in hist) msgs.put(JSONObject().put("role", m.rol).put("content", m.texto))
        val body = JSONObject().put("model", GROQ_MODELO).put("messages", msgs).put("temperature", 0.6)
        val (code, txt) = Red.post(GROQ_URL, mapOf("Authorization" to "Bearer $key"), body.toString())
        if (code !in 200..299) throw Falla("Groq error $code: $txt")
        val r = try {
            JSONObject(txt).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").trim()
        } catch (e: Exception) { throw Falla("Groq respuesta rara: $txt") }
        if (r.isEmpty()) throw Falla("Groq no devolvió texto: $txt")
        return r
    }

    private fun gemini(hist: List<Mensaje>, key: String): String {
        val contents = JSONArray()
        for (m in hist) contents.put(JSONObject()
            .put("role", if (m.rol == "assistant") "model" else "user")
            .put("parts", JSONArray().put(JSONObject().put("text", m.texto))))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", PERSONALIDAD))))
            .put("contents", contents)
        val (code, txt) = Red.post(GEMINI_URL, mapOf("x-goog-api-key" to key), body.toString())
        if (code !in 200..299) throw Falla("Gemini error $code: $txt")
        val parts = try {
            JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
        } catch (e: Exception) { throw Falla("Gemini respuesta rara: $txt") }
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        val r = sb.toString().trim()
        if (r.isEmpty()) throw Falla("Gemini no devolvió texto: $txt")
        return r
    }

    // ================= Buscar en internet =================
    /** Gemini con Google Search; si falla, Wikipedia. Responde en el hilo principal. */
    fun buscar(q: String, listo: (respuesta: String, error: Boolean) -> Unit) {
        hilo.execute {
            val fallas = ArrayList<String>()
            var r: String? = null
            if (Ajustes.keyGemini.isNotEmpty()) {
                r = try { geminiBusqueda(q, Ajustes.keyGemini) } catch (e: Exception) { fallas.add(e.message ?: "Gemini falló"); null }
            }
            if (r == null) r = try { wikipedia(q) } catch (e: Exception) { fallas.add(e.message ?: "Wikipedia falló"); null }
            val res = r
            main.post { if (res != null) listo(res, false) else listo(fallas.joinToString("\n\n"), true) }
        }
    }

    private fun geminiBusqueda(q: String, key: String): String {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text",
                PERSONALIDAD + " Busca en internet y contesta en 2 o 3 frases."))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", q)))))
            .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val (code, txt) = Red.post(GEMINI_URL, mapOf("x-goog-api-key" to key), body.toString())
        if (code !in 200..299) throw Falla("Búsqueda Gemini error $code: $txt")
        val parts = try {
            JSONObject(txt).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        } catch (e: Exception) { throw Falla("Búsqueda Gemini respuesta rara: $txt") }
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        return sb.toString().trim().ifEmpty { throw Falla("Búsqueda Gemini no devolvió texto: $txt") }
    }

    private fun wikipedia(q: String): String {
        val enc = java.net.URLEncoder.encode(q, "UTF-8")
        val (c1, t1) = Red.get("https://es.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=1&srsearch=$enc",
            mapOf("User-Agent" to "ULTRON-Voz/4.2"))
        if (c1 !in 200..299) throw Falla("Wikipedia error $c1: $t1")
        val titulo = JSONObject(t1).getJSONObject("query").getJSONArray("search").optJSONObject(0)?.getString("title")
            ?: throw Falla("No encontré nada sobre $q.")
        val (c2, t2) = Red.get("https://es.wikipedia.org/api/rest_v1/page/summary/" + java.net.URLEncoder.encode(titulo.replace(' ', '_'), "UTF-8"),
            mapOf("User-Agent" to "ULTRON-Voz/4.2"))
        if (c2 !in 200..299) throw Falla("Wikipedia error $c2: $t2")
        val ext = JSONObject(t2).optString("extract").trim()
        if (ext.isEmpty()) throw Falla("Wikipedia no tiene resumen de $titulo.")
        // Solo las primeras 3 frases para leerlas en voz alta
        return Regex("(?<=[.!?])\\s+").split(ext).take(3).joinToString(" ")
    }
}
