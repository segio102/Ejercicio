package mx.ultron.voz

import android.content.Context
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * NEMOTRON COMO CEREBRO: si lo escoges en Ajustes, lo que platicas y el código los contesta Nemotron, de NVIDIA. Qué modelo es se cambia en Ajustes > KEYS (Nvidia.modelos).
 * Si falla, siguen los otros modelos de NVIDIA, y luego tus otras keys (Cerebro.seguir). Todo en silencio: la causa solo se ve en Ajustes > KEYS.
 * Usa tu key de NVIDIA (Nvidia.ID), que vive cifrada en Llaves y solo viaja a NVIDIA, en el encabezado. Las fotos que pides revisar también se le mandan, achicadas, a su modelo de fotos.
 */
object Nemotron {
    const val ULTRA = "nvidia/nemotron-3-ultra-550b-a55b"
    /** Lo más que se espera al primero, a cada uno de los que siguen, y a todos los de NVIDIA juntos */
    private class Topes(val primero: Long, val otro: Long, val todos: Long)
    private val PLATICA = Topes(25_000, 15_000, 40_000)
    private val CODIGO = Topes(100_000, 40_000, 130_000)
    /** Con datos lentos, la foto tarda en subir */
    private val CON_FOTO = Topes(40_000, 25_000, 60_000)

    /** [dicho] = la causa, solo para Ajustes. [mala] = la key no sirve. [codigo] = el error de NVIDIA, si contestó uno. */
    class NoPudo(val dicho: String, val mala: Boolean = false, val codigo: Int = 0) : Exception(dicho)

    private val hilo = Executors.newCachedThreadPool()
    @Volatile private var turno = 0
    @Volatile private var corte: Red.Corte? = null

    /** Deja de pensar, y ya no gasta tus datos */
    fun callar() { turno++; corte?.cortar(); corte = null }

    /** El chat. En el hilo principal; ya hay key e internet. [manda] = lo que lee, si trae un archivo tuyo pegado. Si no pudo o no supo, sigue Cerebro con la misma pregunta. */
    fun preguntar(ctx: Context, t: String, manda: String, q: Cerebro.Pide) {
        val c = ctx.applicationContext
        callar()
        val mio = turno
        val mia = Red.Corte()
        corte = mia
        val codigo = q == Cerebro.Pide.CODIGO
        val platica = GroqTurbo.loUltimo()
        Historial.agregar("user", t)
        Historial.pensando = true
        Cerebro.va("NVIDIA")
        hilo.execute {
            val r = try { pensar(if (codigo) Nvidia.CODIGO else Persona.reglas(completa = true), platica, manda.take(if (codigo) Nvidia.LARGO else 4000), codigo, { mio == turno }, mia, Cerebro.fin, van = Cerebro.van) }
                catch (_: NoPudo) { null }
                catch (e: Throwable) { Log.w("ULTRON", "Nemotron: ${e.javaClass.simpleName}"); null }
            Skills.main.post {
                if (mio != turno) return@post
                corte = null
                if (r != null) contesto(c, t, manda, q, r, platica)
                else if (!hayInternet(c)) Nvidia.nadiePudo(c, t, manda, q)      // se fue el internet a media respuesta: el cerebro del cel, o se queda en pausa
                else Cerebro.seguir(c, t, manda, q, null, conNvidia = false)
            }
        }
    }

    private fun contesto(c: Context, t: String, manda: String, q: Cerebro.Pide, r: String, platica: List<Pair<String, String>>) {
        if (Rescate.juzgar(t, r) != Rescate.Que.NO_SABE || q == Cerebro.Pide.CODIGO && "```" in r) Cerebro.entregar(c, t, r)
        // Es algo de hoy: primero se busca en internet, y luego los demás
        else if (Modulos.vivo && Tavily.hay) Rescate.buscar(c, t, platica) { Cerebro.seguir(c, t, manda, q, r, busco = true, conNvidia = false) }
        else if (GroqTurbo.prendido || Gemini.hay || Rescate.esMarca(r)) Cerebro.seguir(c, t, manda, q, r, conNvidia = false)
        else Cerebro.entregar(c, t, r)
    }

    // ================= La llamada =================
    private const val SIN_CONEXION = "no me pude conectar con NVIDIA"
    private const val TARDO = "tardó demasiado"
    private const val VACIO = "la respuesta llegó vacía"
    private const val RARO = "la respuesta llegó mal"
    private const val CANCELADO = "lo cancelaste"
    private const val SIN_KEY = "sin key"

    /** NVIDIA contesta 401 sin key y 403 "Authorization failed" con una mala. Otro 403 es de tu cuenta: la key sirve. */
    internal fun esMala(codigo: Int, cuerpo: String) = codigo == 401 || codigo == 403 && "Authorization failed" in cuerpo

    private fun por(codigo: Int, cuerpo: String) = esMala(codigo, cuerpo).let { mala -> NoPudo(if (mala) "tu key de NVIDIA no sirve (error $codigo). Ponla otra vez" else Nvidia.porque(codigo), mala, codigo) }

    private fun mensaje(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)

    /** Como la pide NVIDIA: el texto, y la foto en base64 */
    internal fun conFoto(t: String, jpeg: ByteArray) = JSONArray().put(JSONObject().put("type", "text").put("text", t))
        .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64," + android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP))))

    /** Lo que pensó no se enseña. A veces llega solo el cierre, porque el modelo ya empieza pensando. */
    private fun limpio(t: String) = t.replace(Regex("(?s)<think>.*?(</think>|$)"), "").let { if ("```" in it.substringBefore("</think>")) it else it.substringAfter("</think>") }.trim()

    /**
     * Fuera del hilo principal. Contesta o lanza [NoPudo]: nunca otra cosa, nunca vacío. Prueba tu modelo y, si falla, los otros de NVIDIA que no acaben de fallar. Con [foto] (jpeg) van los de fotos.
     * [hasta] = la hora (elapsedRealtime) en que se acaba el tiempo de toda la cadena. 0 = nada más el suyo. [van] = las veces que esta pregunta ya esperó a NVIDIA.
     */
    fun pensar(sistema: String, platica: List<Pair<String, String>>, pregunta: String, codigo: Boolean, sigue: () -> Boolean, corte: Red.Corte = Red.Corte(), hasta: Long = 0, foto: ByteArray? = null, van: IntArray = IntArray(1)): String {
        if (!Nvidia.hay) throw NoPudo(SIN_KEY)
        val tope = if (foto != null) CON_FOTO else if (codigo) CODIGO else PLATICA
        val fin = (SystemClock.elapsedRealtime() + tope.todos).let { if (hasta > 0) minOf(it, hasta) else it }
        var ultima = NoPudo("NVIDIA está descansando")
        for ((i, m) in Nvidia.turnan(foto != null).withIndex()) {
            val ya = SystemClock.elapsedRealtime()
            if (i > 0 && fin - ya < 3000) break
            try {
                val t = con(m, sistema, platica, pregunta, codigo, sigue, corte, minOf(fin, ya + if (i == 0) tope.primero else tope.otro), fin, foto, van)
                Nvidia.sirvio(m)
                return t
            } catch (e: NoPudo) {
                if (!sigue() || corte.cortado) throw NoPudo(CANCELADO)
                Nvidia.fallo(m, e.dicho, e.codigo, e.mala, e.dicho == TARDO)
                if (e.mala || e.codigo == 402 || e.dicho == SIN_CONEXION) throw e      // con los otros pasaría lo mismo
                ultima = e
            }
        }
        throw ultima
    }

    private fun con(m: String, sistema: String, platica: List<Pair<String, String>>, pregunta: String, codigo: Boolean, sigue: () -> Boolean, corte: Red.Corte, hasta: Long, fin: Long, foto: ByteArray?, van: IntArray): String {
        var va = pedir(m, sistema, platica, pregunta, codigo, sigue, corte, hasta, foto, van)
        var t = va.first
        // Se cortó a medio código: que lo acabe, para entregarlo completo
        for (vuelta in 1..2) {
            if (!codigo || !va.second) break
            va = try { pedir(m, sistema, platica + listOf(pregunta to t), SIGUE, true, sigue, corte, fin, null, van) } catch (e: NoPudo) { if (!sigue()) throw e; break }
            t += "\n" + va.first.replace(Regex("^```[\\w+#.-]*[ \\t]*\\n"), "")
        }
        if (codigo && va.second) t += (if (Regex("```").findAll(t).count() % 2 == 1) "\n```" else "") + "\n\nSe cortó por largo. Pídelo en partes."
        return t
    }
    private const val SIGUE = "Sigue exactamente donde te quedaste, desde el siguiente carácter. Solo lo que falta del código, sin repetir nada y sin explicar."

    /** (la respuesta, si se cortó por larga) */
    private fun pedir(m: String, sistema: String, platica: List<Pair<String, String>>, pregunta: String, codigo: Boolean, sigue: () -> Boolean, corte: Red.Corte, fin: Long, foto: ByteArray?, van: IntArray): Pair<String, Boolean> {
        if (!Nvidia.hay) throw NoPudo(SIN_KEY)      // la borraste mientras pensaba
        val msgs = JSONArray().put(mensaje("system", sistema))
        for ((yo, el) in platica) msgs.put(mensaje("user", yo)).put(mensaje("assistant", el))
        msgs.put(if (foto == null) mensaje("user", pregunta) else JSONObject().put("role", "user").put("content", conFoto(pregunta, foto)))
        // Que no se ponga a pensar aparte y conteste rápido. Si ya no acepta esa opción (400 o 422), va otra vez sin ella.
        for (directo in listOf(true, false)) {
            if (!sigue()) throw NoPudo(CANCELADO)
            val queda = fin - SystemClock.elapsedRealtime()
            if (queda < 1000) throw NoPudo(TARDO)
            val j = JSONObject().put("model", m).put("messages", msgs).put("temperature", if (codigo) 0.3 else Ajustes.temperatura).put("max_tokens", if (codigo) 16_000 else if (directo) AhorroDatos.tope(4000, 1200) else 4000).put("stream", false)
            if (directo) j.put("chat_template_kwargs", JSONObject().put("enable_thinking", false).apply { if (m != ULTRA) put("thinking", false) })
            val r = try { Nvidia.manda(j, fin, sigue, corte, van) }
                catch (e: Exception) {      // sin el mensaje: podría traer la key
                    Log.w("ULTRON", "Nemotron sin conexión: ${e.javaClass.simpleName}")
                    throw NoPudo(if (!sigue()) CANCELADO else if (e is java.net.SocketTimeoutException) TARDO else SIN_CONEXION)
                }
            if (r.codigo in 200..299) {
                val o = try { JSONObject(r.cuerpo).getJSONArray("choices").getJSONObject(0) } catch (_: Exception) { throw NoPudo(RARO) }
                // Lo que pensó viene aparte, en reasoning_content: eso no es la respuesta
                val t = limpio(o.optJSONObject("message")?.opt("content") as? String ?: "")
                if (t.isEmpty()) throw NoPudo(VACIO)
                return t to (o.optString("finish_reason") == "length")
            }
            Log.w("ULTRON", "NVIDIA $m error ${r.codigo}")
            if (directo && (r.codigo == 400 || r.codigo == 422)) continue
            throw por(r.codigo, r.cuerpo)
        }
        throw NoPudo(RARO)
    }
}
