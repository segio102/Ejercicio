package mx.ultron.voz

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Los 2 servidores, GRATIS y PRO (código en ultron-voz/servidor/). Nunca se mezclan: cada plan solo le habla al suyo.
 * El PRO es solo para quien tiene código. Con PRO por tu key de Gemini se usa el GRATIS: no hay código, y esa key nunca se manda aquí.
 * Las keys viven allá, no en la app: con esto tus amigos entran sin key. Mientras no haya link, ULTRON sigue con las keys de Ajustes.
 */
object Servidor {
    /** El link de cada uno, sin diagonal al final. "" = todavía no está puesto. Se cambian en las pruebas. */
    @JvmField var GRATIS = ""
    @JvmField var PRO = ""

    private fun p() = Ajustes.ctx.getSharedPreferences("plan", android.content.Context.MODE_PRIVATE)
    private val base get() = if (Plan.conCodigo) PRO else GRATIS
    val hay get() = base.isNotEmpty()

    /** Un número al azar para llevar la cuenta del día. No dice quién eres. */
    private val quien: String get() = p().getString("quien", null) ?: UUID.randomUUID().toString().also { p().edit().putString("quien", it).apply() }

    /** Lo que se le dice al usuario tal cual: "Ya usaste tus preguntas de hoy…" */
    class Freno(val dicho: String) : Exception(dicho)

    private fun cabeza(): Map<String, String> = if (Plan.conCodigo) mapOf("Authorization" to "Bearer ${pase()}") else emptyMap()

    /** PRO: cambia el código por un pase. El pase se guarda cifrado. */
    @Synchronized private fun pase(otro: Boolean = false): String {
        if (!otro) Llaves.de(PASE).let { if (it.isNotEmpty()) return it }
        val (n, b) = Red.postBytes("$PRO/activar", emptyMap(), JSONObject().put("quien", quien).put("codigo", Plan.codigoParaServidor()).toString())
        val t = if (n in 200..299) JSONObject(String(b, Charsets.UTF_8)).optString("pase") else ""
        if (t.isEmpty()) throw Exception("El servidor PRO no dio el pase: $n")
        Llaves.guardar(PASE, t)
        return t
    }
    const val PASE = "plan_pase"

    private fun pedir(ruta: String, j: JSONObject, espera: Int = 60_000): ByteArray {
        val cuerpo = j.put("quien", quien).toString()
        var (n, b) = Red.postBytes("$base$ruta", cabeza(), cuerpo, espera)
        if (n == 401 && Plan.conCodigo) { pase(otro = true); val r = Red.postBytes("$base$ruta", cabeza(), cuerpo, espera); n = r.first; b = r.second }
        if (n in 200..299) return b
        val dicho = try { JSONObject(String(b, Charsets.UTF_8)).optString("dicho") } catch (_: Exception) { "" }
        // PRO por tu key: el límite del servidor GRATIS no te frena, siguen tus keys
        if (n in listOf(402, 403, 413, 429) && !(Plan.porKey && !Plan.conCodigo) && dicho.isNotEmpty()) throw Freno(dicho)
        throw Exception("Servidor $n")
    }

    /** Fuera del hilo principal */
    fun preguntar(t: String, platica: List<Pair<String, String>>, codigo: Boolean): String {
        val a = JSONArray()
        for ((yo, el) in platica) a.put(JSONObject().put("yo", yo).put("ultron", el))
        return JSONObject(String(pedir("/preguntar", JSONObject().put("texto", t).put("platica", a).put("codigo", codigo).put("vivo", Modulos.vivo), if (codigo) 180_000 else 60_000), Charsets.UTF_8)).getString("respuesta")
    }
    /** El mp3 */
    fun voz(t: String, codigo: String): ByteArray = pedir("/voz", JSONObject().put("texto", t).put("voz", codigo)).also { if (it.size < 100) throw Exception("sin audio") }
    /** Viste un anuncio: el servidor también te cuenta la pregunta extra */
    fun anuncio() { if (hay && !Plan.pro) Skills.hilo.execute { try { pedir("/anuncio", JSONObject()) } catch (_: Exception) { } } }
}
