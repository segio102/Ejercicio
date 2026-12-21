package mx.ultron.voz

import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/** Cerebro: Groq. Búsquedas: Groq con internet (compound) y, si falla, Wikipedia. */
object Cerebro {
    const val PERSONALIDAD = "Eres ULTRON, contestas formal, preciso y directo en español. " +
        "Tus respuestas se leen en voz alta: sin markdown, sin listas ni emojis."
    private const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
    /** Modelo de Groq: se usa en todas las llamadas. Si falla, se reintenta una vez con GROQ_MODEL_RESPALDO. */
    const val GROQ_MODEL = "openai/gpt-oss-20b"
    const val GROQ_MODEL_RESPALDO = "openai/gpt-oss-120b"
    /** Lo único que ve el usuario cuando Groq falla (el error completo va al Log) */
    const val SE_ME_FUE = "Se me fue el cerebro un momento, dime de nuevo."
    private const val GROQ_BUSQUEDA = "groq/compound"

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
            val resp = try { responder(hist) } catch (e: Falla) { error = true; e.message ?: SE_ME_FUE }
                catch (e: Exception) { Log.e("ULTRON", "Groq falló", e); error = true; if (sinInternet(e)) SIN_INTERNET else SE_ME_FUE }
            main.post {
                Historial.pensando = false
                if (error) Historial.quitarUltimoSiEsUsuario() else Historial.agregar("assistant", resp)
                listo(resp, error)
            }
        }
    }

    private fun responder(hist: List<Mensaje>): String {
        val kg = Ajustes.keyGroq
        if (kg.isEmpty()) throw Falla("No hay key de Groq. Ponla en Ajustes > KEYS.")
        return groq(hist, kg)
    }

    /** GROQ_MODEL y, si falla, una vez GROQ_MODEL_RESPALDO. Al usuario nunca le llega el JSON: solo SE_ME_FUE. */
    private fun groq(hist: List<Mensaje>, key: String): String {
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", PERSONALIDAD))
        for (m in hist) msgs.put(JSONObject().put("role", m.rol).put("content", m.texto))
        return conRespaldo(msgs, key)
    }

    /** "¿Qué estoy viendo?": resume el texto de la pantalla. No se guarda en el historial. */
    fun resumirPantalla(app: String, texto: String, listo: (respuesta: String, error: Boolean) -> Unit) {
        hilo.execute {
            var error = false
            val r = try {
                val kg = Ajustes.keyGroq
                if (kg.isEmpty()) throw Falla("No hay key de Groq. Ponla en Ajustes > KEYS.")
                val msgs = JSONArray()
                    .put(JSONObject().put("role", "system").put("content", PERSONALIDAD +
                        " Te paso el texto que el usuario tiene en pantalla. Dile en 2 o 3 frases qué está viendo. No inventes nada que no esté en el texto."))
                    .put(JSONObject().put("role", "user").put("content", "App: $app\n\n${texto.take(5000)}"))
                conRespaldo(msgs, kg)
            } catch (e: Falla) { error = true; e.message ?: SE_ME_FUE }
              catch (e: Exception) { Log.e("ULTRON", "resumirPantalla", e); error = true; if (sinInternet(e)) SIN_INTERNET else SE_ME_FUE }
            main.post { listo(r, error) }
        }
    }

    private fun conRespaldo(msgs: JSONArray, key: String): String {
        return try { groqModelo(GROQ_MODEL, msgs, key) }
        catch (e: Exception) {
            Log.e("ULTRON", "Groq $GROQ_MODEL falló: ${e.message}. Reintento con $GROQ_MODEL_RESPALDO")
            try { groqModelo(GROQ_MODEL_RESPALDO, msgs, key) }
            catch (e2: Exception) {
                Log.e("ULTRON", "Groq $GROQ_MODEL_RESPALDO falló: ${e2.message}")
                // Sin internet: lo dice tal cual. Nunca inventa respuesta.
                throw Falla(if (sinInternet(e) || sinInternet(e2)) SIN_INTERNET else SE_ME_FUE)
            }
        }
    }

    private fun groqModelo(modelo: String, msgs: JSONArray, key: String): String {
        val body = JSONObject().put("model", modelo).put("messages", msgs).put("temperature", 0.6)
            .put("reasoning_effort", "low")   // gpt-oss piensa poco: contesta más rápido
        val (code, txt) = Red.post(GROQ_URL, mapOf("Authorization" to "Bearer $key"), body.toString())
        if (code !in 200..299) throw Exception("Groq $modelo error $code: $txt")
        val r = try {
            JSONObject(txt).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").trim()
        } catch (e: Exception) { throw Exception("Groq $modelo respuesta rara: $txt") }
        if (r.isEmpty()) throw Exception("Groq $modelo no devolvió texto: $txt")
        return r
    }

    // ================= Buscar en internet =================
    /** Groq con internet; si falla, Wikipedia. Responde en el hilo principal. */
    fun buscar(q: String, listo: (respuesta: String, error: Boolean) -> Unit) {
        hilo.execute {
            val fallas = ArrayList<String>()
            var red = false
            var r: String? = null
            if (Ajustes.keyGroq.isNotEmpty()) {
                r = try { groqBusqueda(q, Ajustes.keyGroq) } catch (e: Exception) { red = red || sinInternet(e); fallas.add(e.message ?: "Búsqueda Groq falló"); null }
            }
            if (r == null) r = try { wikipedia(q) } catch (e: Exception) { red = red || sinInternet(e); fallas.add(e.message ?: "Wikipedia falló"); null }
            val res = r
            if (res == null) Log.e("ULTRON", "Búsqueda falló: " + fallas.joinToString(" | "))
            main.post { if (res != null) listo(res, false) else listo(if (red) SIN_INTERNET else SE_ME_FUE, true) }
        }
    }

    private fun groqBusqueda(q: String, key: String): String {
        val msgs = JSONArray()
            .put(JSONObject().put("role", "system").put("content", PERSONALIDAD + " Busca en internet y contesta en 2 o 3 frases."))
            .put(JSONObject().put("role", "user").put("content", q))
        val body = JSONObject().put("model", GROQ_BUSQUEDA).put("messages", msgs)
        val (code, txt) = Red.post(GROQ_URL, mapOf("Authorization" to "Bearer $key"), body.toString())
        if (code !in 200..299) throw Falla("Búsqueda Groq error $code: $txt")
        val r = try {
            JSONObject(txt).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").trim()
        } catch (e: Exception) { throw Falla("Búsqueda Groq respuesta rara: $txt") }
        return r.ifEmpty { throw Falla("Búsqueda Groq no devolvió texto: $txt") }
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
