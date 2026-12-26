package mx.ultron.voz

import android.os.SystemClock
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

    /** Google acepta 20 MB por pedido, ya con las fotos en base64. Se deja espacio para el texto. */
    private const val FOTOS_MAX = 18_000_000L

    val hay get() = Llaves.de(ID).isNotEmpty()

    class NoPudo(val dicho: String) : Exception(dicho)
    /** [negado] = no quiso por sus reglas */
    class Dicho(val texto: String, val negado: Boolean, val cortado: Boolean = false)

    private fun parte(rol: String, t: String) = JSONObject().put("role", rol).put("parts", JSONArray().put(JSONObject().put("text", t)))

    private fun imagen(b: ByteArray, tipo: String) = JSONObject().put("inline_data", JSONObject().put("mime_type", tipo).put("data", Base64.encodeToString(b, Base64.NO_WRAP)))

    // Lo que acaba de fallar, para no perder tiempo en cada pregunta. La key se compara por su huella: si la cambias, se prueba luego luego.
    private val descanso = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile private var mala = 0 to 0L
    private fun turnan() = SystemClock.elapsedRealtime().let { ya -> MODELOS.filter { ya >= (descanso[it] ?: 0L) }.ifEmpty { MODELOS } }

    /** Fuera del hilo principal. [platica] = lo último: lo que dijiste y lo que se te contestó. [fotos] = varias páginas en jpeg, en orden. [json] = que conteste en JSON. [fin] = la hora (elapsedRealtime) en que se acaba el tiempo de toda la cadena: con ella cada modelo tiene su tope, y si tarda sigue el otro. */
    fun pensar(sistema: String, platica: List<Pair<String, String>>, pregunta: String, sigue: () -> Boolean = { true }, maximo: Int = 6000, foto: ByteArray? = null, tipoFoto: String = "image/jpeg", fotos: List<ByteArray> = emptyList(), corte: Red.Corte? = null, json: Boolean = fotos.isNotEmpty(), fin: Long = 0): Dicho {
        val k = Llaves.de(ID)
        if (fin > 0 && mala.first == k.hashCode() && SystemClock.elapsedRealtime() < mala.second && (GroqTurbo.prendido || Nvidia.hay)) throw NoPudo("la key de Gemini no sirve")
        try { return pide(k, sistema, platica, pregunta, sigue, maximo, foto, tipoFoto, fotos, corte, json, fin).also { mala = 0 to 0L; Fallas.bien(NOMBRE) } }
        catch (e: NoPudo) { if (sigue() && corte?.cortado != true && fotos.isEmpty()) Fallas.causa(NOMBRE, e.dicho); throw e }
    }
    private const val NOMBRE = "Gemini"

    private fun pide(k: String, sistema: String, platica: List<Pair<String, String>>, pregunta: String, sigue: () -> Boolean, maximo: Int, foto: ByteArray?, tipoFoto: String, fotos: List<ByteArray>, corte: Red.Corte?, json: Boolean, fin: Long): Dicho {
        val pesan = fotos.sumOf { (it.size + 2L) / 3 * 4 }
        if (pesan > FOTOS_MAX) throw NoPudo("las fotos pesan demasiado")
        val l = JSONArray()
        for ((yo, el) in platica) l.put(parte("user", yo)).put(parte("model", el))
        l.put(parte("user", pregunta).apply {
            val partes = getJSONArray("parts")
            if (foto != null) partes.put(imagen(foto, tipoFoto))
            fotos.forEachIndexed { i, b -> partes.put(JSONObject().put("text", "Página ${i + 1}:")).put(imagen(b, "image/jpeg")) }
        })
        val cuerpo = JSONObject().put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sistema)))).put("contents", l)
            // Lo que piensa también cuenta en el máximo
            .put("generationConfig", JSONObject().put("maxOutputTokens", maximo).put("thinkingConfig", JSONObject().put("thinkingLevel", "low")).apply { if (json) put("responseMimeType", "application/json") }).toString()
        // Con datos lentos, las fotos tardan en subir: un segundo más por cada 50 KB
        val normal = if (maximo > 6000) 90_000 else 40_000
        val espera = if (fotos.isEmpty()) normal else minOf(normal + pesan / 50, 120_000L).toInt()
        var dicho = "la respuesta de Gemini llegó vacía"
        val largo = maximo > 6000
        val hasta = if (fin > 0) minOf(fin, SystemClock.elapsedRealtime() + if (largo) 100_000 else 35_000) else 0
        for (m in turnan()) {
            if (!sigue()) throw NoPudo("lo cancelaste")
            val queda = if (hasta > 0) minOf(hasta - SystemClock.elapsedRealtime(), if (largo) 90_000L else 20_000L) else espera.toLong()
            if (queda < 1500) throw NoPudo("Gemini tardó demasiado")
            val pide = { x: Red.Corte? -> Red.postRapido("$DIRECCION$m:generateContent", mapOf("x-goog-api-key" to k), cuerpo, queda.toInt(), x) }
            val r = try { if (hasta > 0) Cerebro.conTope(queda, sigue, corte, pide) else pide(corte) }
                catch (e: Exception) {
                    if (hasta > 0 && e is java.net.SocketTimeoutException && sigue()) { Log.w("ULTRON", "Gemini $m tardó"); dicho = "Gemini tardó demasiado"; descanso[m] = SystemClock.elapsedRealtime() + 5 * 60_000; continue }
                    Log.w("ULTRON", "Gemini sin conexión: ${e.javaClass.simpleName}"); throw NoPudo("no me pude conectar con Gemini") }      // sin el mensaje: podría traer la key
            if (r.codigo in 200..299) {
                val o = try { JSONObject(r.cuerpo) } catch (_: Exception) { JSONObject() }
                val c = o.optJSONArray("candidates")?.optJSONObject(0)
                val p = c?.optJSONObject("content")?.optJSONArray("parts")
                val t = (0 until (p?.length() ?: 0)).mapNotNull { p!!.optJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }.trim()
                if (t.isNotEmpty()) return Dicho(t, false, c?.optString("finishReason") == "MAX_TOKENS")
                if (o.optJSONObject("promptFeedback")?.has("blockReason") == true || c?.optString("finishReason") in listOf("SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII")) return Dicho("", true)
                dicho = "la respuesta de Gemini llegó vacía"; Log.w("ULTRON", "Gemini $m contestó vacío")
                continue
            }
            Log.w("ULTRON", "Gemini $m error ${r.codigo}")
            if (r.codigo in listOf(400, 401, 403) && ("API_KEY" in r.cuerpo || "API key" in r.cuerpo || r.codigo != 400)) { mala = k.hashCode() to SystemClock.elapsedRealtime() + 30 * 60_000; throw NoPudo(Fallas.mala("Gemini", r.codigo)) }
            if (r.codigo == 404) descanso[m] = SystemClock.elapsedRealtime() + 3600_000 else if (r.codigo == 429) descanso[m] = SystemClock.elapsedRealtime() + 60_000
            dicho = if (r.codigo == 429) "se acabó la cuota de Gemini por ahora (error 429)" else "Gemini está fallando (error ${r.codigo})"
        }
        throw NoPudo(dicho)
    }

    /** Lo que dice Google cuando el problema sí es la key: mal copiada, vencida, bloqueada o sin permiso */
    private val MALA = Regex("API[_ ]KEY|UNAUTHENTICATED|PERMISSION_DENIED|CONSUMER_SUSPENDED", RegexOption.IGNORE_CASE)
    /** Fuera del hilo principal. true = sirve, false = la key no es válida, null = no se pudo saber. Solo pide la lista de modelos: no gasta tu cuota. */
    fun valida(): Boolean? {
        val k = Llaves.de(ID)
        if (k.isEmpty()) return null
        var f: java.io.File? = null
        return try {
            f = java.io.File.createTempFile("modelos", null, Ajustes.ctx.cacheDir)
            val r = Red.bajar("${DIRECCION.trimEnd('/')}?pageSize=1", mapOf("x-goog-api-key" to k), f, 2_000_000, 15_000)
            Log.i("ULTRON", "Gemini valida ${r.codigo}")
            when {
                r.codigo in 200..299 || r.codigo == 429 -> true
                r.codigo in listOf(400, 401, 403) && MALA.containsMatchIn(r.cuerpo) -> false
                else -> null
            }
        } catch (e: Exception) { Log.w("ULTRON", "Gemini valida: ${e.javaClass.simpleName}"); null } finally { f?.delete() }
    }

    /** [Probar] de Ajustes y por voz. Fuera del hilo principal. Si sirve, da PRO. */
    fun probar() = when (Plan.revisaKey()) {
        true -> { mala = 0 to 0L; Fallas.bien(NOMBRE); "PRO activado: tu key de Gemini sirve ✅" + if (Modulos.faltaEscoger) ". Escoge qué instalar en Módulos" else "" }
        false -> "Esa key no sirve" + if (Plan.pro) "" else ". Estás en GRATIS"
        null -> Plan.SE_REVISA
    }
}
