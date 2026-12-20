package mx.ultron.voz

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/** Groq y Gemini. Automático: primero Groq; si falla o se acaba la cuota, Gemini. */
object Cerebro {
    const val PERSONALIDAD = "Eres ULTRON, contestas formal, preciso y directo en español. " +
        "Tus respuestas se leen en voz alta: sin markdown, sin listas ni emojis."
    private const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val GROQ_MODELO = "llama-3.3-70b-versatile"
    private const val GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent"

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
        return when (Ajustes.cerebro) {
            "groq" -> if (kg.isEmpty()) throw Falla("No hay key de Groq. Ponla en Ajustes.") else groq(hist, kg)
            "gemini" -> if (ke.isEmpty()) throw Falla("No hay key de Gemini. Ponla en Ajustes.") else gemini(hist, ke)
            else -> {
                if (kg.isEmpty() && ke.isEmpty()) throw Falla("No hay keys. Pon la de Groq o la de Gemini en Ajustes.")
                if (kg.isNotEmpty()) {
                    try { return groq(hist, kg) } catch (e: Exception) {
                        if (ke.isEmpty()) throw e
                    }
                }
                gemini(hist, ke)
            }
        }
    }

    private fun groq(hist: List<Mensaje>, key: String): String {
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", PERSONALIDAD))
        for (m in hist) msgs.put(JSONObject().put("role", m.rol).put("content", m.texto))
        val body = JSONObject().put("model", GROQ_MODELO).put("messages", msgs).put("temperature", 0.6)
        val (code, txt) = Red.post(GROQ_URL, mapOf("Authorization" to "Bearer $key"), body.toString())
        when {
            code == 429 -> throw Falla("Groq: se acabó la cuota por ahora (error 429).")
            code == 401 -> throw Falla("La key de Groq no es válida.")
            code !in 200..299 -> throw Falla("Groq respondió error $code.")
        }
        val r = JSONObject(txt).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").trim()
        if (r.isEmpty()) throw Falla("Groq no devolvió respuesta.")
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
        when {
            code == 429 -> throw Falla("Gemini: se acabó la cuota por ahora (error 429).")
            code == 400 || code == 401 || code == 403 -> throw Falla("Gemini rechazó la petición (error $code). Revisa la key.")
            code !in 200..299 -> throw Falla("Gemini respondió error $code.")
        }
        val parts = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        val r = sb.toString().trim()
        if (r.isEmpty()) throw Falla("Gemini no devolvió respuesta.")
        return r
    }
}
