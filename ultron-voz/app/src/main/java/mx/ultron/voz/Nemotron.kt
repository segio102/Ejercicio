package mx.ultron.voz

import android.content.Context
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * NEMOTRON COMO CEREBRO: si lo escoges en Ajustes, lo que platicas y el código los contesta Nemotron 3 Ultra de NVIDIA, y nadie más.
 * Si falla, el chat dice qué pasó y con qué número de error: no se le pasa a otro sin avisar.
 * Usa tu key de NVIDIA (Nvidia.ID), que vive cifrada en Llaves y solo viaja a NVIDIA, en el encabezado. Solo lee texto: las fotos no se le mandan.
 */
object Nemotron {
    const val MODELO = "nvidia/nemotron-3-ultra-550b-a55b"
    const val DIRECCION = "https://integrate.api.nvidia.com/v1/chat/completions"
    private const val CAMBIA = "Puedes cambiar a Gemini en Ajustes."
    private const val NO_SUPO = "Nemotron no sabe ese dato y no busca en internet. Reformula la pregunta. $CAMBIA"
    /** Lo más que se le espera, con todo y reintento */
    private const val PLATICA_MS = 75_000L
    private const val CODIGO_MS = 180_000L

    /** [dicho] = la causa, lista para enseñarse. [mala] = la key no sirve. */
    class NoPudo(val dicho: String, val mala: Boolean = false) : Exception(dicho) {
        /** Lo que sale en el chat */
        val aviso get() = "Nemotron no contestó: $dicho $CAMBIA"
    }

    private val hilo = Executors.newCachedThreadPool()
    @Volatile private var turno = 0
    @Volatile private var corte: Red.Corte? = null

    /** Deja de pensar, y ya no gasta tus datos */
    fun callar() { turno++; corte?.cortar(); corte = null }

    /** El chat. En el hilo principal; ya hay key e internet. [manda] = lo que lee, si trae un archivo tuyo pegado. */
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
        fun fallo(f: NoPudo) { if (!hayInternet(c)) Nvidia.nadiePudo(c, t, manda, q) else avisar(f.aviso) }      // se fue el internet a media respuesta: el cerebro del cel, o se queda en pausa
        // Aunque la conexión no se deje cortar, no se queda en "Pensando…"
        val yaFue = Runnable { if (mio == turno) { callar(); fallo(NoPudo(TARDO)) } }
        Skills.main.postDelayed(yaFue, (if (codigo) CODIGO_MS else PLATICA_MS) + 3000)
        hilo.execute {
            var r: String? = null
            var falla: NoPudo? = null
            try { r = pensar(if (codigo) Nvidia.CODIGO else Persona.reglas(completa = true), platica, manda.take(if (codigo) Nvidia.LARGO else 4000), codigo, { mio == turno }, mia) }
            catch (e: NoPudo) {
                falla = e
                for (i in 1..4) if (e.dicho == SIN_CONEXION && hayInternet(c)) Thread.sleep(400)      // Android tarda tantito en darse cuenta de que se fue
            }
            catch (e: Throwable) { Log.w("ULTRON", "Nemotron: ${e.javaClass.simpleName}"); falla = NoPudo(RARO) }
            Skills.main.post {
                Skills.main.removeCallbacks(yaFue)
                if (mio != turno) return@post
                corte = null
                val f = falla
                if (f == null) contesto(c, t, r!!, codigo, platica) else fallo(f)
            }
        }
    }

    private fun contesto(c: Context, t: String, r: String, codigo: Boolean, platica: List<Pair<String, String>>) {
        if (Rescate.juzgar(t, r) != Rescate.Que.NO_SABE || codigo && "```" in r) { Cerebro.entregar(c, t, r); return }
        // Es algo de hoy: buscar en internet es aparte, y sigue como siempre
        if (Modulos.vivo && Tavily.hay) Rescate.buscar(c, t, platica) { avisar(NO_SUPO) }
        else if (Rescate.esMarca(r)) avisar(NO_SUPO)
        else Cerebro.entregar(c, t, r)
    }

    private fun avisar(t: String) {
        Historial.pensando = false
        Historial.agregar("assistant", t, local = true)
        Rescate.decir(t)
    }

    // ================= La llamada =================
    private const val SIN_CONEXION = "no me pude conectar con NVIDIA. Revisa tu internet."
    private const val TARDO = "tardó demasiado. Intenta otra vez."
    private const val VACIO = "la respuesta llegó vacía. Intenta otra vez."
    private const val RARO = "la respuesta llegó mal. Intenta otra vez."

    /** NVIDIA contesta 401 sin key y 403 "Authorization failed" con una mala. Otro 403 es de tu cuenta: la key sirve. */
    internal fun esMala(codigo: Int, cuerpo: String) = codigo == 401 || codigo == 403 && "Authorization failed" in cuerpo

    private fun por(codigo: Int, cuerpo: String) = if (esMala(codigo, cuerpo)) NoPudo("NVIDIA no aceptó tu key (error $codigo). Revísala en Ajustes, en KEYS.", mala = true) else when (codigo) {
        403 -> NoPudo("tu cuenta no puede usar ese modelo (error 403).")
        402 -> NoPudo("tu cuenta de NVIDIA no tiene saldo (error 402).")
        404, 410 -> NoPudo("NVIDIA ya no tiene ese modelo o tu cuenta no lo puede usar (error $codigo).")
        429 -> NoPudo("llegaste al límite de NVIDIA por ahora (error 429). Espera un minuto e intenta otra vez.")
        in 500..599 -> NoPudo("NVIDIA está fallando (error $codigo). Intenta en un rato.")
        else -> NoPudo("NVIDIA no aceptó la pregunta (error $codigo).")
    }

    private fun mensaje(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)

    /** Lo que pensó no se enseña. A veces llega solo el cierre, porque el modelo ya empieza pensando. */
    private fun limpio(t: String) = t.replace(Regex("(?s)<think>.*?(</think>|$)"), "").let { if ("```" in it.substringBefore("</think>")) it else it.substringAfter("</think>") }.trim()

    /** Fuera del hilo principal. Contesta o lanza [NoPudo]: nunca otra cosa, nunca vacío. */
    fun pensar(sistema: String, platica: List<Pair<String, String>>, pregunta: String, codigo: Boolean, sigue: () -> Boolean, corte: Red.Corte = Red.Corte()): String {
        val fin = SystemClock.elapsedRealtime() + if (codigo) CODIGO_MS else PLATICA_MS
        // Si llega a gotas, la espera de la conexión nunca se vence: aquí se corta de todos modos
        val tarde = Runnable { corte.cortar() }
        Skills.main.postDelayed(tarde, fin - SystemClock.elapsedRealtime())
        try {
            var va = pedir(sistema, platica, pregunta, codigo, sigue, corte, fin)
            var t = va.first
            // Se cortó a medio código: que lo acabe, para entregarlo completo
            for (vuelta in 1..2) {
                if (!codigo || !va.second) break
                va = try { pedir(sistema, platica + listOf(pregunta to t), SIGUE, true, sigue, corte, fin) } catch (e: NoPudo) { if (!sigue()) throw e; break }
                t += "\n" + va.first.replace(Regex("^```[\\w+#.-]*[ \\t]*\\n"), "")
            }
            if (codigo && va.second) t += (if (Regex("```").findAll(t).count() % 2 == 1) "\n```" else "") + "\n\nSe cortó por largo. Pídelo en partes."
            Nvidia.revisada(mala = false)
            return t
        } catch (e: NoPudo) { if (e.mala) Nvidia.revisada(mala = true); throw e }
        finally { Skills.main.removeCallbacks(tarde) }
    }
    private const val SIGUE = "Sigue exactamente donde te quedaste, desde el siguiente carácter. Solo lo que falta del código, sin repetir nada y sin explicar."

    /** (la respuesta, si se cortó por larga) */
    private fun pedir(sistema: String, platica: List<Pair<String, String>>, pregunta: String, codigo: Boolean, sigue: () -> Boolean, corte: Red.Corte, fin: Long): Pair<String, Boolean> {
        val k = Llaves.de(Nvidia.ID)
        if (k.isEmpty()) throw NoPudo(Cerebro.falta("NVIDIA"))
        val msgs = JSONArray().put(mensaje("system", sistema))
        for ((yo, el) in platica) msgs.put(mensaje("user", yo)).put(mensaje("assistant", el))
        msgs.put(mensaje("user", pregunta))
        // Que no se ponga a pensar aparte y conteste rápido. Si ya no acepta esa opción (400 o 422), va otra vez sin ella.
        for (directo in listOf(true, false)) {
            if (!sigue()) throw NoPudo("lo cancelaste.")
            val queda = fin - SystemClock.elapsedRealtime()
            if (queda < 1000) throw NoPudo(TARDO)
            val j = JSONObject().put("model", MODELO).put("messages", msgs).put("temperature", if (codigo) 0.3 else Ajustes.temperatura).put("max_tokens", if (codigo) 16_000 else 4000).put("stream", false)
            if (directo) j.put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            val r = try { Red.postRapido(DIRECCION, mapOf("Authorization" to "Bearer $k", "Accept" to "application/json"), j.toString(), queda.toInt(), corte) }
                catch (e: Exception) {      // sin el mensaje: podría traer la key
                    Log.w("ULTRON", "Nemotron sin conexión: ${e.javaClass.simpleName}")
                    throw NoPudo(if (!sigue()) "lo cancelaste." else if (e is java.net.SocketTimeoutException || corte.cortado) TARDO else SIN_CONEXION)
                }
            if (r.codigo in 200..299) {
                val o = try { JSONObject(r.cuerpo).getJSONArray("choices").getJSONObject(0) } catch (_: Exception) { throw NoPudo(RARO) }
                // Lo que pensó viene aparte, en reasoning_content: eso no es la respuesta
                val t = limpio(o.optJSONObject("message")?.opt("content") as? String ?: "")
                if (t.isEmpty()) throw NoPudo(VACIO)
                return t to (o.optString("finish_reason") == "length")
            }
            Log.w("ULTRON", "Nemotron error ${r.codigo}")
            if (directo && (r.codigo == 400 || r.codigo == 422)) continue
            throw por(r.codigo, r.cuerpo)
        }
        throw NoPudo(RARO)
    }
}
