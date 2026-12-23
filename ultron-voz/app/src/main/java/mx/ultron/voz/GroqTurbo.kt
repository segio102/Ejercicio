package mx.ultron.voz

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * CEREBRO TURBO (opcional): Groq. Solo trabaja si guardaste TU key en Ajustes, prendiste el interruptor y hay internet.
 * La key vive cifrada en el cel (EncryptedSharedPreferences) y solo viaja a api.groq.com, para entrar.
 * No va en el código, no se escribe en el log y no se vuelve a mostrar.
 */
object GroqTurbo {
    private const val DIRECCION = "https://api.groq.com/openai/v1/chat/completions"
    /**
     * Groq apagó llama-3.3-70b-versatile y llama-3.1-8b-instant el 16 de agosto de 2026. Estos son los que puso en su lugar.
     * Cada uno tiene su propia cuota: si se acaba la del primero, sigue el segundo.
     */
    private val MODELOS = listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b")

    private enum class Motivo(val dicho: String) {
        SIN_RED("no hubo conexión con Groq"), KEY_MALA("la key de Groq no es válida"),
        CUOTA("la cuota de Groq se agotó por ahora"), OTRO("Groq no respondió correctamente")
    }
    private class Falla(val motivo: Motivo) : Exception(motivo.dicho)

    private val hilo = Executors.newCachedThreadPool()       // una pregunta nueva no espera a la anterior
    private val main = Handler(Looper.getMainLooper())
    private var turno = 0                                    // sube con cada pregunta: la respuesta de antes ya no cuenta

    // ================= La key, cifrada =================
    private const val ARCHIVO = "ultron_groq"
    private var leida: String? = null                        // null = todavía no se lee

    val key: String get() = leida ?: leer().also { leida = it }

    private fun leer(): String {
        // Nunca guardaste key: ni se abre el almacén
        if (!File(Ajustes.ctx.dataDir, "shared_prefs/$ARCHIVO.xml").exists()) return ""
        return try { caja()?.getString("key", "") ?: "" } catch (e: Exception) { Log.w("ULTRON", "No pude leer la key de Groq: ${e.javaClass.simpleName}"); "" }
    }

    private fun caja(): SharedPreferences? {
        val c = Ajustes.ctx
        fun abrir() = EncryptedSharedPreferences.create(c, ARCHIVO, MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
        repeat(2) { try { return abrir() } catch (e: Exception) { Log.w("ULTRON", "Almacén cifrado: ${e.javaClass.simpleName}") } }
        // Android perdió la llave con que se cifró: lo de adentro ya no se puede leer. Se empieza limpio y pides la key otra vez.
        return try {
            c.deleteSharedPreferences(ARCHIVO)
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            abrir()
        } catch (e: Exception) { Log.w("ULTRON", "Sin almacén cifrado: ${e.javaClass.simpleName}"); null }
    }

    /** null = guardada. Si no, por qué no. Nunca la guarda sin cifrar. */
    fun guardar(texto: String): String? {
        val k = texto.filter { !it.isWhitespace() && it != '\u200B' && it != '\uFEFF' }
        if (k.isEmpty()) return "Pega tu key primero."
        Llaves.deOtro(k, "Groq")?.let { return it }
        if (!k.matches(Regex("[A-Za-z0-9_-]{20,200}"))) return "El texto no parece una key de Groq. Cópiala completa."
        val bien = try { caja()?.edit()?.putString("key", k)?.commit() == true } catch (e: Exception) { Log.w("ULTRON", "No guardé la key: ${e.javaClass.simpleName}"); false }
        if (!bien) return "El celular no permitió guardarla cifrada. No se guardó."
        leida = k
        olvidarFallas()
        return null
    }

    fun borrar() {
        Ajustes.groqActivo = false
        Ajustes.ctx.deleteSharedPreferences(ARCHIVO)
        leida = ""
        Cerebro.callar(); olvidarPlatica(); olvidarFallas()
    }

    // ================= ¿Se puede usar ahorita? =================
    private val pausa = ConcurrentHashMap<String, Long>()    // modelo → hasta cuándo se deja descansar
    @Volatile private var ultimaFalla: Motivo? = null
    @Volatile private var keyMala = false
    val conKeyMala get() = prendido && keyMala

    private fun descansa(modelo: String) = SystemClock.elapsedRealtime() < (pausa[modelo] ?: 0L)
    private fun pausar(modelo: String, segundos: Long) { pausa[modelo] = SystemClock.elapsedRealtime() + segundos * 1000 }
    fun olvidarFallas() { pausa.clear(); keyMala = false; ultimaFalla = null }

    /** Lo prendiste y hay key */
    val prendido get() = Ajustes.groqActivo && key.isNotEmpty()
    /** Prendido y listo para contestar: hay internet y Groq no acaba de fallar */
    fun activo(ctx: Context) = prendido && !keyMala && !MODELOS.all { descansa(it) } && hayInternet(ctx)
    /** Por qué no está activo, para decirlo */
    fun porQueNo(ctx: Context) = if (!hayInternet(ctx)) "no hay internet" else (ultimaFalla ?: Motivo.OTRO).dicho

    // ================= Pensar =================
    /** Lo último que platicó con Groq. Solo en RAM: lo que le dijiste al cerebro local nunca se le manda. */
    private val platica = ArrayDeque<Pair<String, String>>()
    fun olvidarPlatica() = platica.clear()

    /** Deja de esperar lo que esté pensando */
    fun callar() { turno++ }

    /** Contesta en el hilo principal. null = no pudo, que siga el cerebro local. Si ya preguntaste otra cosa, no llama a nadie. */
    fun preguntar(texto: String, listo: (String?) -> Unit) {
        val msgs = JSONArray().put(mensaje("system", UltronBrainLocal.personalidad(turbo = true)))
        for ((yo, el) in platica) msgs.put(mensaje("user", yo)).put(mensaje("assistant", el))
        val pregunta = texto.take(1200)
        msgs.put(mensaje("user", pregunta))
        pedir(msgs, 900, 20) { r ->
            // No supo: así como lo dijo, para que Rescate se la pase a otro
            if (r != null && Rescate.juzgar(texto, r) != Rescate.Que.BIEN) { listo(r); return@pedir }
            val dicho = r?.let { UltronBrainLocal.recortar(it, UltronBrainLocal.MAX_LETRAS) }?.ifEmpty { null }
            if (dicho != null) recordar(pregunta, dicho)
            listo(dicho)
        }
    }

    /** También lo que contestó otro cerebro por él */
    fun recordar(pregunta: String, dicho: String) { platica.addLast(pregunta.take(1200) to dicho.take(1500)); while (platica.size > 3) platica.removeFirst() }
    fun loUltimo() = platica.toList()

    /** Una tarea, fuera del hilo principal y sin esperar turno. null = no pudo. */
    fun unaVez(sistema: String, texto: String): String? {
        if (!prendido || keyMala || MODELOS.all { descansa(it) }) return null
        return try { mandar(JSONArray().put(mensaje("system", sistema)).put(mensaje("user", texto)), key, 1500) } catch (e: Falla) { null }
    }

    /** Tarea suelta (el cuestionario): sin personalidad ni plática */
    fun simple(sistema: String, texto: String, listo: (String?) -> Unit) =
        pedir(JSONArray().put(mensaje("system", sistema)).put(mensaje("user", texto)), 2500, 40, listo)

    private fun mensaje(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)

    private fun pedir(msgs: JSONArray, maxTokens: Int, maxSegundos: Long, listo: (String?) -> Unit) {
        val mio = ++turno
        val k = key
        var dicho = false
        fun decir(r: String?) { if (dicho) return; dicho = true; if (mio == turno) listo(r) }
        // Internet a medias: no se queda en "Pensando…", sigue el cerebro local
        val tarde = Runnable { if (!dicho) { fallo(Motivo.SIN_RED); MODELOS.forEach { pausar(it, 60) }; decir(null) } }
        main.postDelayed(tarde, maxSegundos * 1000)
        hilo.execute {
            val r = try { mandar(msgs, k, maxTokens) } catch (e: Falla) { null }
            main.post { main.removeCallbacks(tarde); decir(r) }
        }
    }

    /** [Probar Groq]: manda "Hola". Contesta lo que se enseña en Ajustes. */
    fun probar(listo: (String) -> Unit) {
        val k = key
        if (k.isEmpty()) { listo("Primero guarda tu key."); return }
        if (!hayInternet()) { listo("No hay internet para probar."); return }
        olvidarFallas()
        hilo.execute {
            val r = try { mandar(JSONArray().put(mensaje("user", "Hola")), k, 300); "Groq conectado ✅" }
                catch (e: Falla) {
                    when (e.motivo) {
                        Motivo.CUOTA -> "La key es válida, pero la cuota se agotó por ahora. Intenta más tarde."
                        Motivo.KEY_MALA -> "La key no es válida. Cópiala de nuevo."
                        Motivo.SIN_RED -> "No hubo conexión con Groq. Revisa tu internet."
                        Motivo.OTRO -> "Groq no respondió correctamente. Intenta más tarde."
                    }
                }
            main.post { listo(r) }
        }
    }

    // ================= Trabajos largos (modo diseñador) =================
    class NoPudo(val dicho: String) : Exception(dicho)
    class Largo(val texto: String, val cortado: Boolean)
    /** El único de Groq que ve fotos. reasoning_effort none = contesta directo. */
    private const val CON_OJOS = "qwen/qwen3.8-27b"
    private const val AGUANTO = 45L

    /** Fuera del hilo principal. Si Groq pide esperar un poco, espera: el modelo grande diseña mejor que el chico. */
    fun pensarLargo(msgs: JSONArray, maxTokens: Int, foto: Boolean, sigue: () -> Boolean, avisa: (String) -> Unit): Largo {
        val k = key
        var motivo = Motivo.OTRO
        val modelos = if (foto) listOf(CON_OJOS) else MODELOS
        for (m in modelos) {
            for (vez in 0..1) {
                if (!sigue()) throw NoPudo("lo cancelaste")
                val json = JSONObject().put("model", m).put("messages", msgs).put("temperature", 0.6).put("max_completion_tokens", maxTokens)
                if (foto) json.put("reasoning_effort", "none") else json.put("reasoning_effort", "low").put("include_reasoning", false)
                val r = try { Red.postRapido(DIRECCION, mapOf("Authorization" to "Bearer $k"), json.toString(), 90_000) }
                    catch (e: Exception) { Log.w("ULTRON", "Groq sin conexión: ${e.javaClass.simpleName}"); throw NoPudo(if (hayInternet()) Motivo.SIN_RED.dicho else "se fue el internet") }
                if (r.codigo in 200..299) {
                    val o = try { JSONObject(r.cuerpo).getJSONArray("choices").getJSONObject(0) } catch (_: Exception) { null }
                    val t = o?.optJSONObject("message")?.optString("content").orEmpty().replace(Regex("<think>[\\s\\S]*?</think>"), "").trim()
                    if (t.isNotEmpty() && t != "null") { ultimaFalla = null; return Largo(t, o?.optString("finish_reason") == "length") }
                    break
                }
                Log.w("ULTRON", "Groq $m error ${r.codigo}")
                if (r.codigo == 401) { keyMala = true; throw NoPudo(fallo(Motivo.KEY_MALA).motivo.dicho) }
                if (r.codigo != 429) { motivo = if (r.codigo == 413) Motivo.CUOTA else Motivo.OTRO; break }
                motivo = Motivo.CUOTA
                val seg = (r.espera ?: 60L).coerceAtLeast(1)
                pausar(m, seg.coerceAtMost(6 * 3600))      // el chat usa el otro modelo mientras
                if (vez == 1 || seg > AGUANTO) break
                for (i in seg downTo 1) { if (!sigue()) throw NoPudo("lo cancelaste"); avisa("Groq pidió esperar $i segundos..."); Thread.sleep(1000) }
                avisa("")
            }
        }
        throw NoPudo(if (foto && motivo == Motivo.OTRO) "Groq no puede ver imágenes en este momento" else motivo.dicho)
    }

    private fun fallo(m: Motivo): Falla { ultimaFalla = m; return Falla(m) }

    /** Fuera del hilo principal. Prueba cada modelo que no esté descansando. */
    private fun mandar(msgs: JSONArray, k: String, maxTokens: Int): String {
        var motivo = ultimaFalla ?: Motivo.OTRO
        for (m in MODELOS) {
            if (descansa(m)) continue
            val json = JSONObject().put("model", m).put("messages", msgs).put("temperature", Ajustes.temperatura)
                .put("max_completion_tokens", maxTokens).put("reasoning_effort", "low").put("include_reasoning", false).toString()
            val r = try { Red.postRapido(DIRECCION, mapOf("Authorization" to "Bearer $k"), json) }
                catch (e: Exception) {
                    Log.w("ULTRON", "Groq sin conexión: ${e.javaClass.simpleName}")   // sin el mensaje: podría traer la key
                    MODELOS.forEach { pausar(it, 60) }
                    throw fallo(Motivo.SIN_RED)
                }
            if (r.codigo in 200..299) {
                val t = try { JSONObject(r.cuerpo).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").trim() } catch (_: Exception) { "" }
                if (t.isNotEmpty() && t != "null") { ultimaFalla = null; return t }
                Log.w("ULTRON", "Groq $m contestó vacío")
                motivo = Motivo.OTRO; pausar(m, 60)
                continue
            }
            Log.w("ULTRON", "Groq $m error ${r.codigo}")
            when (r.codigo) {
                401 -> { keyMala = true; throw fallo(Motivo.KEY_MALA) }
                429, 413 -> { motivo = Motivo.CUOTA; pausar(m, (r.espera ?: 60).coerceIn(20, 6 * 3600)) }
                404 -> { motivo = Motivo.OTRO; pausar(m, 24 * 3600) }      // Groq quitó ese modelo
                400, 403 -> { motivo = Motivo.OTRO; pausar(m, 600) }
                else -> { motivo = Motivo.OTRO; pausar(m, 60) }
            }
        }
        throw fallo(motivo)
    }
}
