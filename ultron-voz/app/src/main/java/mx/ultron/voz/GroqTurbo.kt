package mx.ultron.voz

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * GROQ: el que contesta primero lo que no es código. Trabaja si guardaste TU key en Ajustes y hay internet.
 * La key vive cifrada en el cel (EncryptedSharedPreferences) y solo viaja a api.groq.com, para entrar.
 * No va en el código, no se escribe en el log y no se vuelve a mostrar.
 */
object GroqTurbo {
    private const val DIRECCION = "https://api.groq.com/openai/v1/chat/completions"
    private const val LISTA = "https://api.groq.com/openai/v1/models"
    /**
     * Los que recomienda Groq (dic 2026), mientras sigan en su lista. Si los quita, ULTRON escoge otro solo (ver Los modelos).
     * Cada uno tiene su propia cuota: si se acaba la del primero, sigue el segundo.
     */
    private val PREFERIDOS = listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b")

    private enum class Motivo(val dicho: String) {
        SIN_RED("no me pude conectar con Groq"), KEY_MALA(Fallas.mala("Groq", 401)),
        CUOTA("llegaste al límite de Groq por ahora (error 429)"), OTRO("Groq está fallando")
    }
    private class Falla(val motivo: Motivo) : Exception(motivo.dicho)

    private val hilo = Executors.newCachedThreadPool()       // una pregunta nueva no espera a la anterior
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var turno = 0                                    // sube con cada pregunta: la respuesta de antes ya no cuenta

    // ================= La key, cifrada =================
    private const val ARCHIVO = "ultron_groq"
    // Leer, guardar y borrar van con el candado de Llaves (es la misma caja). A Plan se le avisa ya sin él.
    @Volatile private var leida: String? = null              // null = todavía no se lee

    val key: String get() = if (!Firma.original(Ajustes.ctx)) "" else leida ?: synchronized(Llaves) { leida ?: leer()?.also { leida = it } } ?: ""

    /** null = ahorita no se pudo leer */
    private fun leer(): String? {
        // Nunca guardaste key: ni se abre el almacén
        if (!Llaves.existe(ARCHIVO)) return ""
        return try { Llaves.caja(ARCHIVO)?.getString("key", "") } catch (e: Exception) { Log.w("ULTRON", "No pude leer la key de Groq: ${e.javaClass.simpleName}"); null }
    }

    /** null = guardada. Si no, por qué no. Nunca la guarda sin cifrar. */
    fun guardar(texto: String): String? {
        if (!Firma.original(Ajustes.ctx)) return Llaves.MODIFICADO
        val k = texto.filter { !it.isWhitespace() && it != '\u200B' && it != '\uFEFF' }
        if (k.isEmpty()) return "Pega tu key primero."
        Llaves.deOtro(k, "Groq")?.let { return it }
        // Con esta forma, Llaves.tapar siempre la reconoce
        if (!k.matches(Regex("gsk_[A-Za-z0-9_]{20,200}"))) return "El texto no parece una key de Groq: empieza con gsk_. Cópiala completa."
        synchronized(Llaves) {
            if (!Llaves.poner(Llaves.caja(ARCHIVO, limpia = true), "key", k)) return "El celular no permitió guardarla cifrada. No se guardó."
            leida = k
        }
        olvidarFallas(); olvidarModelos(); Fallas.olvida("Groq")
        Plan.groqPuesta()      // con ella también hay PRO gratis: se revisa sola
        return null
    }

    fun borrar() {
        val bien = synchronized(Llaves) {
            // Primero se vacía y luego se quita el archivo: con que salga una, ya no regresa al volver a abrir
            val vacia = !Llaves.existe(ARCHIVO) || try { Llaves.caja(ARCHIVO)?.edit()?.remove("key")?.commit() == true } catch (_: Exception) { false }
            Ajustes.ctx.deleteSharedPreferences(ARCHIVO)
            (vacia || !Llaves.existe(ARCHIVO)).also { if (it) leida = "" }
        }
        if (!bien) { main.post { android.widget.Toast.makeText(Ajustes.ctx, "El celular no dejó borrar la key. Intenta otra vez.", android.widget.Toast.LENGTH_LONG).show() }; return }
        Cerebro.callar(); olvidarPlatica(); olvidarFallas(); olvidarModelos(); Fallas.olvida("Groq")
        Plan.groqQuitada()
    }

    // ================= ¿Se puede usar ahorita? =================
    private val pausa = ConcurrentHashMap<String, Long>()    // modelo → hasta cuándo se deja descansar
    @Volatile private var ultimaFalla: Motivo? = null
    /** El último número de error que mandó Groq */
    @Volatile private var numero = 0
    /** Por qué no contestó */
    val porque get() = (ultimaFalla ?: if (keyMala) Motivo.KEY_MALA else Motivo.OTRO).let { it.dicho + if (it == Motivo.OTRO) Fallas.error(numero) else "" }
    /** Cuándo se supo que la key no sirve, o 0. Después de media hora se vuelve a probar; al cambiarla, luego luego. */
    @Volatile private var malaA = 0L
    private var keyMala: Boolean
        get() = malaA > 0 && SystemClock.elapsedRealtime() - malaA in 0 until 30 * 60_000L
        set(v) { malaA = if (v) SystemClock.elapsedRealtime().coerceAtLeast(1) else 0 }
    val conKeyMala get() = prendido && keyMala

    private fun descansa(modelo: String) = SystemClock.elapsedRealtime() < (pausa[modelo] ?: 0L)
    private fun pausar(modelo: String, segundos: Long) { pausa[modelo] = SystemClock.elapsedRealtime() + segundos * 1000 }
    fun olvidarFallas() { pausa.clear(); keyMala = false; ultimaFalla = null; numero = 0 }

    /** Hay key */
    val prendido get() = key.isNotEmpty()
    /** Listo para contestar: hay key, hay internet y no acaba de fallar */
    fun activo(ctx: Context) = prendido && !keyMala && !todosDescansan() && hayInternet(ctx)
    /** Una lección sí aguanta una pausa corta: no se la pasa a otro, ni parece que falta la key */
    fun paraLeccion(ctx: Context) = prendido && !keyMala && falta() <= ESPERO && hayInternet(ctx)
    /** Segundos para que ya pueda alguno de sus modelos */
    private fun falta(van: Set<String> = emptySet()): Long = modelos().filter { it.id !in van }.minOfOrNull { ((pausa[it.id] ?: 0L) - SystemClock.elapsedRealtime() + 999).coerceAtLeast(0) / 1000 } ?: Long.MAX_VALUE
    private fun todosDescansan() = modelos().all { descansa(it.id) }

    // ================= Los modelos =================
    private const val DIA = 24 * 3600_000L
    /** [tope] = lo más que puede contestar, en tokens. 0 = Groq no dijo. */
    internal class Modelo(val id: String, val tope: Int)
    @Volatile private var vistos: List<Modelo>? = null
    @Volatile private var pedidaA = 0L                       // cuándo contestó la lista por última vez, o cuándo falló
    private val candadoLista = Any()
    /** Nombres de modelos y la hora. Aquí no va la key. */
    private fun apuntes() = Ajustes.ctx.getSharedPreferences("groq_modelos", Context.MODE_PRIVATE)

    /** Los que se usan, en orden. Nunca espera a internet: si todavía no hay lista, los preferidos. */
    private fun modelos(): List<Modelo> = vistos ?: (apuntes().getString("van", null).orEmpty().lines()
        .mapNotNull { l -> l.split('|').takeIf { it.size == 2 && it[0].matches(NOMBRE) }?.let { Modelo(it[0], it[1].toIntOrNull() ?: 0) } }
        .ifEmpty { PREFERIDOS.map { Modelo(it, 0) } }).also { vistos = it }

    private val NOMBRE = Regex("[\\w./:-]{1,120}")
    private val NO_PLATICA = Regex("whisper|tts|orpheus|guard|compound|speech|audio|embed|rerank", RegexOption.IGNORE_CASE)
    /** De la lista de Groq: los preferidos que sigan vivos; si no queda ninguno, los demás de texto, el de más memoria primero. Vacío = la lista no sirvió. */
    internal fun escoger(cuerpo: String): List<Modelo> {
        val l = try { JSONObject(cuerpo).getJSONArray("data") } catch (_: Exception) { return emptyList() }
        val hay = (0 until l.length()).mapNotNull { l.optJSONObject(it) }.filter { it.optBoolean("active", true) && it.optString("id").matches(NOMBRE) }.distinctBy { it.optString("id") }
        return PREFERIDOS.mapNotNull { p -> hay.firstOrNull { it.optString("id") == p } }.ifEmpty {
            hay.filter { !NO_PLATICA.containsMatchIn(it.optString("id")) && it.optInt("context_window") >= 32_000 && it.optInt("max_completion_tokens", 8192) >= 4096 }
                .sortedByDescending { it.optInt("context_window") }.take(4)
        }.map { Modelo(it.optString("id"), it.optInt("max_completion_tokens")) }
    }

    /** Fuera del hilo principal. Vale 24 horas. [ya] = Groq dijo que un modelo no existe: se pregunta otra vez. */
    private fun ponAlDia(k: String, ya: Boolean = false) { synchronized(candadoLista) {
        val hace = SystemClock.elapsedRealtime() - pedidaA
        val edad = System.currentTimeMillis() - apuntes().getLong("hora", 0)
        if (pedidaA > 0 && hace < (if (ya) 60_000 else 600_000) || !ya && edad in 0 until DIA || k.isEmpty()) return
        val r = try { Red.getSkill(LISTA, mapOf("Authorization" to "Bearer $k")) } catch (e: Exception) { Log.w("ULTRON", "Groq modelos: ${e.javaClass.simpleName}"); null }
        pedidaA = SystemClock.elapsedRealtime()
        if (r == null || r.codigo !in 200..299 || key != k) return
        val l = escoger(r.cuerpo)
        if (l.isEmpty()) return
        vistos = l
        apuntes().edit().putString("van", l.joinToString("\n") { "${it.id}|${it.tope}" }).putLong("hora", System.currentTimeMillis()).apply()
        Log.i("ULTRON", "Groq modelos: ${l.joinToString { it.id }}")
    } }
    /** El chat no la espera: contesta con los que ya sabe */
    private fun alDiaDespues(k: String) { if (System.currentTimeMillis() - apuntes().getLong("hora", 0) !in 0 until DIA) hilo.execute { ponAlDia(k) } }
    private fun olvidarModelos() { vistos = null; pedidaA = 0; apuntes().edit().clear().apply() }

    private val YA_NO_ESTA = Regex("model_(?:not_found|decommissioned|not_active)|decommissioned|does not exist|no longer supported", RegexOption.IGNORE_CASE)
    private fun noExiste(r: Red.Respuesta) = r.codigo == 404 || r.codigo == 400 && YA_NO_ESTA.containsMatchIn(r.cuerpo)
    /** Groq quitó ese modelo: que no estorbe, y a ver cuáles hay */
    private fun quitado(m: Modelo, k: String) { pausar(m.id, 24 * 3600); ponAlDia(k, true) }

    private fun pedido(m: Modelo, msgs: JSONArray, temperatura: Any, maxTokens: Int, esfuerzo: String = "low") = JSONObject().put("model", m.id).put("messages", msgs).put("temperature", temperatura)
        .put("max_completion_tokens", if (m.tope > 0) minOf(maxTokens, m.tope) else maxTokens)
        .apply { if ("gpt-oss" in m.id) put("reasoning_effort", esfuerzo).put("include_reasoning", false) }      // los demás no lo aceptan
    /** "" = contestó vacío. Lo que el modelo pensó no se enseña. */
    private fun texto(eleccion: JSONObject?) = eleccion?.optJSONObject("message")?.optString("content").orEmpty().replace(PIENSA, "").trim().let { if (it == "null") "" else it }
    private fun eleccion(cuerpo: String) = try { JSONObject(cuerpo).getJSONArray("choices").getJSONObject(0) } catch (_: Exception) { null }
    private val PIENSA = Regex("<think>[\\s\\S]*?(?:</think>|$)")

    // ================= Pensar =================
    /** Lo último que platicaste. Solo en RAM. */
    private val platica = ArrayDeque<Pair<String, String>>()
    fun olvidarPlatica() = platica.clear()

    /** Deja de esperar lo que esté pensando */
    fun callar() { turno++; corte?.cortar(); corte = null }
    @Volatile private var corte: Red.Corte? = null

    /** Contesta en el hilo principal. null = no pudo, que siga Gemini. Si ya preguntaste otra cosa, no llama a nadie.
     *  [codigo] = lo que lee si le toca hacer código, porque NVIDIA no está o falló. [hasta] = cuándo se acaba el tiempo de toda la cadena. */
    fun preguntar(texto: String, codigo: String? = null, hasta: Long = 0, listo: (String?) -> Unit) {
        val msgs = JSONArray().put(mensaje("system", if (codigo != null) Nvidia.CODIGO else Persona.reglas()))
        val platica = loUltimo()
        for ((i, x) in platica.withIndex()) msgs.put(mensaje("user", x.first)).put(mensaje("assistant", x.second.take(if (codigo != null && i == platica.size - 1) 8000 else 1500)))
        msgs.put(mensaje("user", codigo?.take(16_000) ?: texto.take(1200)))
        pedir(msgs, if (codigo != null) 6000 else AhorroDatos.tope(1200, 900), (if (codigo != null) 70_000L else 20_000L).let { if (hasta > 0) minOf(it, hasta - SystemClock.elapsedRealtime()).coerceAtLeast(1000) else it }) { r ->
            // No supo: así como lo dijo, para que Rescate se la pase a otro
            if (r == null || codigo != null || "```" in r || Rescate.juzgar(texto, r) != Rescate.Que.BIEN) listo(r)
            else listo(Persona.recortar(r, Persona.MAX_LETRAS).ifEmpty { null })
        }
    }

    /** Lo que se contestó, haya sido quien haya sido. Un código se recuerda completo, para poder cambiarlo. */
    fun recordar(pregunta: String, dicho: String) { platica.addLast(pregunta.take(1200) to dicho.take(if ("```" in dicho) 24_000 else 1500)); while (platica.size > 3) platica.removeFirst() }
    /** GRATIS no se acuerda de lo anterior, ni PRO sin el módulo de memoria */
    fun loUltimo() = if (Modulos.vivo) platica.toList() else emptyList()

    /** Una tarea, fuera del hilo principal y sin esperar turno. null = no pudo. */
    @JvmOverloads fun unaVez(sistema: String, texto: String, sigue: () -> Boolean = { true }, corte: Red.Corte? = null): String? {
        if (!prendido || keyMala || todosDescansan()) return null
        val hasta = SystemClock.elapsedRealtime() + 20_000
        return try { mandar(JSONArray().put(mensaje("system", sistema)).put(mensaje("user", texto)), key, 1500, sigue, corte, hasta) } catch (e: Falla) { null }
    }

    /** Tarea suelta (el cuestionario): sin personalidad ni plática */
    fun simple(sistema: String, texto: String, listo: (String?) -> Unit) =
        pedir(JSONArray().put(mensaje("system", sistema)).put(mensaje("user", texto)), 2500, 40_000, listo)

    private fun mensaje(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)

    private fun pedir(msgs: JSONArray, maxTokens: Int, maxMs: Long, listo: (String?) -> Unit) {
        val mio = ++turno
        val k = key
        val mia = Red.Corte(); corte = mia
        val hasta = SystemClock.elapsedRealtime() + maxMs
        val dicho = java.util.concurrent.atomic.AtomicBoolean()
        fun decir(r: String?) { if (dicho.getAndSet(true)) return; if (mio == turno) listo(r) }
        // Internet a medias: no se queda en "Pensando…", sigue el otro
        val tarde = Runnable { if (!dicho.get()) { fallo(Motivo.SIN_RED); modelos().forEach { pausar(it.id, 60) }; decir(null); mia.cortar() } }
        main.postDelayed(tarde, maxMs + 500)
        hilo.execute {
            val r = try { mandar(msgs, k, maxTokens, { mio == turno && !dicho.get() }, mia, hasta) } catch (e: Falla) { null }
            main.post { main.removeCallbacks(tarde); decir(r) }
        }
    }

    /** [Probar Groq]: manda "Hola". Contesta lo que se enseña en Ajustes. */
    fun probar(listo: (String) -> Unit) {
        val k = key
        if (k.isEmpty()) { listo("Primero guarda tu key."); return }
        if (!hayInternet()) { listo(Fallas.SIN_INTERNET); return }
        olvidarFallas()
        hilo.execute {
            val r = try { mandar(JSONArray().put(mensaje("user", "Hola")), k, 300); "Groq conectado ✅" }
                catch (e: Falla) {
                    when (e.motivo) {
                        Motivo.CUOTA -> "La key es válida, pero llegaste al límite de Groq por ahora (error 429). Prueba otra vez en un rato."
                        Motivo.KEY_MALA -> "La key de Groq no es válida (error 401). Cópiala completa y pégala otra vez."
                        Motivo.SIN_RED -> "No me pude conectar con Groq. Revisa tu internet y prueba otra vez."
                        Motivo.OTRO -> "Groq está fallando${Fallas.error(numero)}. Tu key sigue guardada: prueba otra vez en un rato."
                    }
                }
            main.post { listo(r) }
        }
    }

    // ================= Trabajos largos (modo diseñador) =================
    class NoPudo(val dicho: String) : Exception(dicho)
    class Largo(val texto: String, val cortado: Boolean)
    private const val AGUANTO = 45L

    /** Fuera del hilo principal. [espera] = si Groq pide esperar un poco, se espera: el modelo grande diseña mejor que el chico. */
    fun pensarLargo(msgs: JSONArray, maxTokens: Int, espera: Boolean, sigue: () -> Boolean, avisa: (String) -> Unit): Largo {
        val k = key
        var motivo = Motivo.OTRO
        alDiaDespues(k)
        val van = HashSet<String>()
        while (true) {
            val m = modelos().firstOrNull { it.id !in van } ?: break
            van += m.id
            for (vez in 0..1) {
                if (!sigue()) throw NoPudo("lo cancelaste")
                val json = pedido(m, msgs, 0.6, maxTokens)
                val r = try { Red.postRapido(DIRECCION, mapOf("Authorization" to "Bearer $k"), json.toString(), 90_000) }
                    catch (e: Exception) { Log.w("ULTRON", "Groq sin conexión: ${e.javaClass.simpleName}"); throw NoPudo(if (hayInternet()) Motivo.SIN_RED.dicho else "se fue el internet") }
                if (r.codigo in 200..299) {
                    val o = eleccion(r.cuerpo)
                    val t = texto(o)
                    if (t.isNotEmpty()) { ultimaFalla = null; return Largo(t, o?.optString("finish_reason") == "length") }
                    break
                }
                Log.w("ULTRON", "Groq ${m.id} error ${r.codigo}")
                numero = r.codigo
                if (r.codigo == 401) { keyMala = true; throw NoPudo(fallo(Motivo.KEY_MALA).motivo.dicho) }
                if (noExiste(r)) { quitado(m, k); break }
                if (r.codigo != 429) { motivo = if (r.codigo == 413) Motivo.CUOTA else Motivo.OTRO; break }
                motivo = Motivo.CUOTA
                val seg = (r.espera ?: 60L).coerceAtLeast(1)
                pausar(m.id, seg.coerceAtMost(6 * 3600))      // el chat usa el otro modelo mientras
                if (!espera || vez == 1 || seg > AGUANTO) break
                for (i in seg downTo 1) { if (!sigue()) throw NoPudo("lo cancelaste"); avisa("Listo en unos segundos... $i"); Thread.sleep(1000) }
                avisa("")
            }
        }
        throw NoPudo(motivo.dicho + if (motivo == Motivo.OTRO) Fallas.error(numero) else "")
    }

    // ================= Lecciones de Escuela =================
    /** El plan gratis se acaba por minuto, y una lección gasta más que eso: con esperar tantito, la acaba Groq */
    private const val ESPERO = 65L

    /**
     * Fuera del hilo principal, sin tocar la plática ni el turno del chat. null = no pudo (cuota, caído, sin red, key mala o lo cancelaste): que siga Gemini.
     * Si Groq dice que en un minuto o menos ya puede, se espera (máximo dos veces). Si es más, o no dice cuánto, sigue el otro. Sin key de Gemini, antes de rendirse prueba su otro modelo.
     */
    fun leccion(sistema: String, texto: String, maxTokens: Int, sigue: () -> Boolean, corte: Red.Corte? = null, esfuerzo: String = "low", avisa: (Long) -> Unit = {}): String? {
        val k = key
        if (k.isEmpty() || keyMala) return null
        ponAlDia(k)
        val msgs = JSONArray().put(mensaje("system", sistema)).put(mensaje("user", texto))
        var esperas = 0
        val van = HashSet<String>()
        while (true) {
            val m = modelos().firstOrNull { it.id !in van && !descansa(it.id) } ?: run {
                val seg = falta(van)
                if (esperas >= 2 || seg > ESPERO) return null
                esperas++; avisa(seg)
                if (!esperar(seg, sigue)) return null
                null
            } ?: continue
            van += m.id
            var conJson = true
            while (true) {
                if (!sigue() || key != k) return null
                val json = pedido(m, msgs, 0.4, maxTokens, esfuerzo).apply { if (conJson) put("response_format", JSONObject().put("type", "json_object")) }.toString()
                val r = try { Red.postRapido(DIRECCION, mapOf("Authorization" to "Bearer $k"), json, 90_000, corte) }
                    catch (e: Exception) { Log.w("ULTRON", "Lección sin Groq: ${e.javaClass.simpleName}"); return null }
                if (r.codigo in 200..299) { val t = texto(eleccion(r.cuerpo)); if (t.isNotEmpty()) { ultimaFalla = null; return t } }
                else Log.w("ULTRON", "Lección, Groq ${m.id} error ${r.codigo}")
                when {
                    r.codigo == 401 -> { if (key == k) { keyMala = true; ultimaFalla = Motivo.KEY_MALA }; return null }
                    noExiste(r) -> { quitado(m, k); break }
                    // Ese modelo no acepta pedir JSON, o no le salió: igual se lo dice el texto
                    r.codigo == 400 && conJson -> { conJson = false; continue }
                    r.codigo == 429 -> {
                        val seg = (r.espera ?: 60L).coerceAtLeast(1)
                        pausar(m.id, seg.coerceAtMost(6 * 3600))
                        if (esperas < 2 && r.espera != null && seg <= ESPERO) {
                            esperas++; avisa(seg)
                            if (!esperar(seg, sigue)) return null
                            continue
                        }
                    }
                }
                if (Gemini.hay) return null
                break
            }
        }
    }

    /** false = lo cancelaste */
    private fun esperar(seg: Long, sigue: () -> Boolean): Boolean {
        val fin = SystemClock.elapsedRealtime() + seg * 1000
        while (SystemClock.elapsedRealtime() < fin) { if (!sigue()) return false; Thread.sleep(200) }
        return sigue()
    }

    /**
     * Fuera del hilo principal. true = la key sirve, aunque se haya acabado la cuota; false = Groq la rechazó; null = no se pudo saber.
     * Pide una respuesta de verdad, chiquita: la lista de modelos no prueba que la key pueda contestar.
     */
    fun valida(): Boolean? {
        val k = key
        if (k.isEmpty()) return null
        ponAlDia(k)
        val msgs = JSONArray().put(mensaje("user", "Hola"))
        val van = HashSet<String>()
        while (true) {
            val m = modelos().firstOrNull { it.id !in van } ?: return null
            van += m.id
            val r = try { Red.postRapido(DIRECCION, mapOf("Authorization" to "Bearer $k"), pedido(m, msgs, 0, 20).toString(), 20_000) }
                catch (e: Exception) { Log.w("ULTRON", "Groq valida: ${e.javaClass.simpleName}"); return null }
            Log.i("ULTRON", "Groq valida ${r.codigo}")
            when {
                r.codigo in 200..299 || r.codigo == 429 -> { if (key == k) keyMala = false; if (r.codigo != 429) Fallas.bien("Groq"); return true }
                r.codigo == 401 -> { if (key == k) { keyMala = true; ultimaFalla = Motivo.KEY_MALA }; return false }
                noExiste(r) -> quitado(m, k)
                else -> return null
            }
        }
    }

    private fun fallo(m: Motivo): Falla { ultimaFalla = m; Fallas.causa("Groq", porque); return Falla(m) }

    /** Fuera del hilo principal. Prueba cada modelo que no esté descansando. */
    private fun mandar(msgs: JSONArray, k: String, maxTokens: Int, sigue: () -> Boolean = { true }, corte: Red.Corte? = null, hasta: Long = 0): String {
        var motivo = ultimaFalla ?: Motivo.OTRO
        alDiaDespues(k)
        val van = HashSet<String>()
        while (true) {
            val m = modelos().firstOrNull { it.id !in van && !descansa(it.id) } ?: break
            if (!sigue()) throw Falla(motivo)      // lo callaste: no es falla de Groq
            van += m.id
            val json = pedido(m, msgs, Ajustes.temperatura, maxTokens).toString()
            val espera = (if (maxTokens > 2500) 60_000L else 15_000L).let { if (hasta > 0) minOf(it, hasta - SystemClock.elapsedRealtime()) else it }
            if (espera < 1000) throw fallo(motivo)
            val r = try { Cerebro.conTope(espera, sigue, corte) { Red.postRapido(DIRECCION, mapOf("Authorization" to "Bearer $k"), json, espera.toInt(), it) } }
                catch (e: Exception) {
                    if (!sigue()) throw Falla(motivo)
                    Log.w("ULTRON", "Groq sin conexión: ${e.javaClass.simpleName}")   // sin el mensaje: podría traer la key
                    modelos().forEach { pausar(it.id, 60) }
                    throw fallo(Motivo.SIN_RED)
                }
            if (r.codigo in 200..299) {
                val t = texto(eleccion(r.cuerpo))
                if (t.isNotEmpty()) { ultimaFalla = null; Fallas.bien("Groq"); return t }
                Log.w("ULTRON", "Groq ${m.id} contestó vacío")
                motivo = Motivo.OTRO; numero = 0; pausar(m.id, 60)
                continue
            }
            Log.w("ULTRON", "Groq ${m.id} error ${r.codigo}")
            numero = r.codigo
            if (noExiste(r)) { motivo = Motivo.OTRO; quitado(m, k); continue }
            when (r.codigo) {
                401 -> { keyMala = true; throw fallo(Motivo.KEY_MALA) }
                429, 413 -> { motivo = Motivo.CUOTA; pausar(m.id, (r.espera ?: 60).coerceIn(20, 6 * 3600)) }
                400, 403 -> { motivo = Motivo.OTRO; pausar(m.id, 600) }
                else -> { motivo = Motivo.OTRO; pausar(m.id, 60) }
            }
        }
        throw fallo(motivo)
    }
}
