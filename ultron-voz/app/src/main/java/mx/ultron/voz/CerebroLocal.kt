package mx.ultron.voz

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors

/**
 * EL CEREBRO LOCAL (skill ultron-models), dentro del cel con llama.cpp. Sin internet y sin key. Son dos:
 * NORMAL, Qwen2.5-7B-Instruct, para platicar, en GRATIS y PRO. CODER, Qwen2.5-Coder-7B, para código, solo en PRO.
 * En la memoria solo cabe uno a la vez: se cambia solo, según lo que pidas.
 * Contesta cuando no hay internet, cuando no hay keys o cuando todas fallaron: lo decide Cerebro, no se pregunta.
 * Este archivo no abre ninguna conexión: el modelo lo baja BajaCerebro.
 */
object CerebroLocal {
    const val ARCHIVO = "Qwen2.5-7B-Instruct-Q4_K_M.gguf"
    /** Estos tres se cambian en las pruebas, para usar un modelo chiquito */
    @JvmField var url = "https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/8911e8a47f92bac19d6f5c64a2e2095bd2f7d031/$ARCHIVO"
    @JvmField var bytes = 4_683_074_240L
    @JvmField var sha256 = "65b8fcd92af6b4fefa935c625d1ac27ea29dcb6ee14589c55a8f115ceaaa1423"

    private const val CONTEXTO = 4096
    private const val HILOS = 4
    private const val OCIO_MS = 5 * 60_000L
    private const val MUY_CALIENTE = 46.0

    const val ARCHIVO_CODER = "Qwen2.5-Coder-7B-Instruct-Q4_K_M.gguf"
    @JvmField var urlCoder = "https://huggingface.co/bartowski/Qwen2.5-Coder-7B-Instruct-GGUF/resolve/1f629da0c8bed16b9e50cee91c70693650e66c35/$ARCHIVO_CODER"
    @JvmField var bytesCoder = 4_683_074_336L
    @JvmField var sha256Coder = "1664fccab734674a50763490a8c6931b70e3f2f8ec10031b54806d30e5f956b6"

    enum class Modelo(val id: String, val nombre: String, val archivo: String, val dato: String) {
        NORMAL("normal", "Normal", ARCHIVO, "Qwen2.5-7B-Instruct"), CODER("coder", "Coder", ARCHIVO_CODER, "Qwen2.5-Coder-7B");
        val url get() = if (this == NORMAL) CerebroLocal.url else urlCoder
        val bytes get() = if (this == NORMAL) CerebroLocal.bytes else bytesCoder
        val sha256 get() = if (this == NORMAL) CerebroLocal.sha256 else sha256Coder
    }

    // ================= El archivo =================
    /** Carpeta interna de ULTRON: ninguna otra app la ve y no sale en Descargas */
    fun carpeta(ctx: Context) = File(ctx.noBackupFilesDir, "cerebro").apply { mkdirs() }
    @JvmOverloads fun archivo(ctx: Context, m: Modelo = Modelo.NORMAL) = File(carpeta(ctx), m.archivo)
    @JvmOverloads fun instalado(ctx: Context, m: Modelo = Modelo.NORMAL) = archivo(ctx, m).length() == m.bytes
    /** El que contesta esto: el código, el Coder si eres PRO y lo tienes. null = no hay ninguno. */
    fun para(ctx: Context, codigo: Boolean): Modelo? = when {
        Plan.pro && instalado(ctx, Modelo.CODER) && (codigo || !instalado(ctx)) -> Modelo.CODER
        instalado(ctx) -> Modelo.NORMAL
        else -> null
    }
    /** ¿Puede contestar él? */
    fun puede(ctx: Context) = para(ctx, false) != null && porQueNo(ctx) == null
    @JvmOverloads fun borrar(ctx: Context, m: Modelo = Modelo.NORMAL) { dormir(); archivo(ctx, m).delete() }

    private fun memoria(ctx: Context) = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    /** null = este cel sí puede. Android dice menos RAM que la caja: uno de 6 dice como 5.5. */
    fun porQueNo(ctx: Context) = when {
        Build.SUPPORTED_64_BIT_ABIS.isEmpty() -> "Tu celular es de 32 bits y el cerebro solo funciona en los de 64."
        memoria(ctx).totalMem.let { it in 1 until 5_000_000_000L } -> "Tu celular no tiene suficiente RAM: el cerebro necesita 6 GB."
        else -> null
    }
    /** Va a ir apretado */
    fun pocaMemoria(ctx: Context) = memoria(ctx).availMem < 2_000_000_000L

    // ================= Prender y apagar =================
    enum class Estado { DORMIDO, CARGANDO, LISTO }
    @Volatile var estado = Estado.DORMIDO
        private set
    /** El que está en la memoria */
    @Volatile var cargado: Modelo? = null
        private set
    @Volatile var trabajando = false
        private set
    /** Lo que lleva escrito, para el chat */
    var parcial = ""
        private set
    /** El chat, para ir pintando [parcial] */
    var alEscribir: (() -> Unit)? = null

    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val dormirR = Runnable { if (!trabajando) dormir() }
    private val cerrojo = Any()
    private var h = 0L                    // solo se cambia desde "hilo"
    @Volatile private var turno = 0
    private var avisosPuestos = false

    /** Hay dos motores: el rápido ocupa dotprod y fp16. A un procesador que no los trae, le cerraría ULTRON. */
    internal fun motor() = if ("arm64-v8a" != Build.SUPPORTED_64_BIT_ABIS.firstOrNull() ||
        try { File("/proc/cpuinfo").readText().let { "asimddp" in it && "asimdhp" in it } } catch (_: Exception) { false }) "cerebro7b" else "cerebro7b_basico"
    private val libreria by lazy { try { System.loadLibrary(motor()); true } catch (e: Throwable) { Log.e("ULTRON", "Sin llama.cpp", e); false } }

    /** El botón Cargar: lo sube a la memoria y ya lee sus reglas, para que la primera pregunta salga más rápido. true = listo. */
    fun cargar(ctx: Context, m: Modelo = Modelo.NORMAL, listo: (Boolean) -> Unit) {
        val c = ctx.applicationContext
        if (!instalado(c, m) || porQueNo(c) != null || (m == Modelo.CODER && !Plan.pro)) { listo(false); return }
        main.removeCallbacks(dormirR)
        if (estado == Estado.DORMIDO) estado = Estado.CARGANDO
        hilo.execute {
            val bien = try {
                prender(c, m).also { if (it && !trabajando) { estado = Estado.CARGANDO; Llama.pensar(h, reglas(m == Modelo.CODER).toByteArray(), 0, 0.2f, MUDO); estado = Estado.LISTO } }
            } catch (e: Throwable) { Log.e("ULTRON", "cerebro local", e); false }
            main.post { contarOcio(); listo(bien) }
        }
    }

    private fun prender(c: Context, m: Modelo): Boolean {
        if (h != 0L && cargado == m) return true
        if (h != 0L) { val y = h; synchronized(cerrojo) { h = 0L }; Llama.cerrar(y); cargado = null }      // los dos juntos no caben
        estado = Estado.CARGANDO
        val x = if (libreria) Llama.cargar(archivo(c, m).absolutePath, CONTEXTO, HILOS) else 0L
        synchronized(cerrojo) { h = x }
        cargado = if (x != 0L) m else null
        estado = if (x != 0L) Estado.LISTO else Estado.DORMIDO
        if (x != 0L) main.post { ponerAvisos(c) }
        return x != 0L
    }

    /** Suelta la memoria. La siguiente pregunta lo vuelve a prender solo. */
    fun dormir() { frenar(); hilo.execute { val x = h; synchronized(cerrojo) { h = 0L }; if (x != 0L) Llama.cerrar(x); cargado = null; estado = Estado.DORMIDO } }
    private fun contarOcio() { main.removeCallbacks(dormirR); main.postDelayed(dormirR, OCIO_MS) }
    private fun frenar() = synchronized(cerrojo) { if (h != 0L) Llama.parar(h) }

    /** El cel anda corto de memoria y no se está usando: mejor soltarlo a que Android cierre ULTRON */
    private fun ponerAvisos(c: Context) {
        if (avisosPuestos) return
        avisosPuestos = true
        c.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(n: Int) { if (!trabajando && n >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) dormir() }
            override fun onConfigurationChanged(x: Configuration) {}
            @Deprecated("Deprecated in Java") override fun onLowMemory() { if (!trabajando) dormir() }
        })
    }

    // ================= Pensar =================
    /** Preguntaste otra cosa, o dijiste "silencio" */
    fun callar() { turno++; if (!trabajando) return; trabajando = false; Ajustes.localPregunta = ""; frenar(); escribir(""); contarOcio() }

    private fun escribir(t: String) { if (parcial != t) { parcial = t; alEscribir?.invoke() } }

    /** [manda] = lo que lee, si trae un archivo tuyo pegado. Contesta en el hilo principal: null = no pudo. */
    fun preguntar(ctx: Context, t: String, manda: String, codigo: Boolean, listo: (String?) -> Unit) {
        val c = ctx.applicationContext
        callar()
        val mio = turno
        trabajando = true
        main.removeCallbacks(dormirR)
        Ajustes.localPregunta = t       // si Android cierra ULTRON a media respuesta, no se pierde
        val platica = GroqTurbo.loUltimo().takeLast(2)
        hilo.execute {
            val luz = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultron:local").apply { setReferenceCounted(false); acquire(20 * 60_000L) }
            val r = try { if (mio == turno) pensar(c, platica, manda, codigo, mio) else null } catch (e: Throwable) { Log.e("ULTRON", "El cerebro local falló", e); null }
            try { luz.release() } catch (_: Exception) { }
            main.post {
                if (mio != turno) return@post
                trabajando = false; Ajustes.localPregunta = ""
                escribir(""); contarOcio()
                listo(r)
            }
        }
    }

    private fun pensar(c: Context, platica: List<Pair<String, String>>, manda: String, codigo: Boolean, mio: Int): String? {
        if (caliente(c) || !prender(c, para(c, codigo) ?: return null)) return null
        val maximo = if (codigo) 1400 else 450
        val cabe = CONTEXTO - maximo - 16
        var texto = armar(platica, manda, codigo).toByteArray()
        if (Llama.cuenta(h, texto) > cabe) texto = armar(emptyList(), manda, codigo).toByteArray()
        if (Llama.cuenta(h, texto) > cabe) return null      // no le cabe
        val sb = ByteArrayOutputStream()
        var avise = 0L; var reviso = SystemClock.elapsedRealtime(); var quema = false
        val r = Llama.pensar(h, texto, maximo, if (codigo) 0.2f else 0.3f, object : Llama.Oye {
            private fun sigue() {
                val ya = SystemClock.elapsedRealtime()
                if (ya - reviso > 5000) { reviso = ya; if (caliente(c)) quema = true }
                if (mio != turno || quema) frenar()
            }
            override fun leyendo(va: Int, de: Int) { sigue(); if (de > 200) main.post { if (mio == turno) escribir("Pensando… ${va * 100 / de}%") } }
            override fun trozo(b: ByteArray) {
                sb.write(b); sigue()
                val ya = SystemClock.elapsedRealtime()
                if (ya - avise < 300) return
                avise = ya
                val t = entero(sb.toByteArray()).trim()
                if (t.length > 8 && !t.startsWith("NO_S", ignoreCase = true)) main.post { if (mio == turno) escribir(t) }
            }
        })
        val t = entero(sb.toByteArray()).trim()
        if (r != Llama.ACABO) Log.w("ULTRON", "cerebro local: acabó en $r con ${t.length} letras")
        return when {
            r == Llama.ACABO && t.isNotEmpty() -> t
            r != Llama.SE_LLENO || t.isEmpty() -> null
            !codigo -> Regex("(?s)^.*[.!?](?=\\s|$)").find(t)?.value ?: "$t…"
            else -> t + (if (Regex("```").findAll(t).count() % 2 == 1) "\n```" else "") + "\n\nSe cortó por largo. Con internet sale completo."
        }
    }

    private val MUDO = object : Llama.Oye { override fun leyendo(va: Int, de: Int) {}; override fun trozo(b: ByteArray) {} }
    /** Sin la letra que todavía viene a medias */
    private fun entero(b: ByteArray) = String(b, Charsets.UTF_8).trimEnd('\uFFFD')

    /** Con la batería a 46° deja de pensar */
    private fun caliente(c: Context): Boolean {
        val g = try { (c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0 } catch (_: Exception) { 0.0 }
        if (g < MUY_CALIENTE) return false
        main.post { Toast.makeText(c, "El celular está muy caliente (${g.toInt()}°). Déjalo enfriar unos minutos.", Toast.LENGTH_LONG).show() }
        return true
    }

    // ================= Lo que lee =================
    private val MARCAS = Regex("<\\|[a-z_]+\\|>")

    /** El formato de Qwen (ChatML). Las marcas se quitan de lo que escribes, para que no lo confundan. */
    internal fun armar(platica: List<Pair<String, String>>, manda: String, codigo: Boolean): String {
        val sb = StringBuilder(reglas(codigo))
        fun pon(rol: String, t: String) = sb.append("<|im_start|>").append(rol).append('\n').append(t.replace(MARCAS, "")).append("<|im_end|>\n")
        for ((yo, el) in platica) { pon("user", yo.take(500)); pon("assistant", if (codigo) el else el.take(500)) }
        pon("user", manda)
        return sb.append("<|im_start|>assistant\n").toString()
    }

    /** Cortitas y siempre iguales a propósito: el cel las lee una sola vez */
    private fun reglas(codigo: Boolean): String {
        val yo = Ajustes.miNombre.ifEmpty { "Sergio" }.replace(MARCAS, "")
        return "<|im_start|>system\n" + (if (codigo) "Eres ULTRON, un programador experto. Entrega el código completo y que funcione, sin recortarlo, en un solo bloque con ``` y su lenguaje. Al final di en una sola frase corta qué hace. Todo en español de México."
            else "Eres ULTRON, el asistente personal de $yo, y vives en su celular. Hablas español de México, ${Tono.di("con tono profesional, directo y claro", "relajado, directo y corto, como un compa")}. Contesta primero lo que pregunta, en máximo 3 frases cortas, sin emojis, listas ni asteriscos.\n" +
                "Historia, ciencia, tareas, cuentas, consejos e ideas las contestas tú con lo que sabes, resumido.\n" +
                "Ahora no tienes internet. Solo si pide algo de hoy o que cambia con el tiempo (clima, noticias, precios, horarios, partidos, quién tiene un cargo) contesta únicamente ${Rescate.NO_SE}, nada más esa palabra. No inventes datos.\n" +
                "Si pregunta algo de su vida que no te ha contado (su familia, sus fechas, sus cosas), contesta: No lo tengo anotado. Dímelo y lo guardo.\n" +
                "Aquí solo conversas: nunca digas que abriste, mandaste o pusiste algo.") + "<|im_end|>\n"
    }

    // ================= Por voz =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?"
    private const val EL = "(?:(?:(?:el|al|a|tu|mi|un|con|usar) )*(?:(?:cerebro|modelo)(?: (?:local|normal|sin internet|del cel|del celular|de ultron|instruct))*|qwen(?: normal| instruct)?)|(?:el|al) (?:local|normal))(?: (?:no|y no) el de codigo)?(?: por favor)?$"
    private val BAJA = Regex("$YO(?:descarga|descargar|descargame|baja|bajar|bajame|instala|instalar|instalame) $EL")
    private val USA = Regex("$YO(?:usa|usar|carga|cargar|prende|activa|pon|ponme|cambia|cambiate|pasa|pasate|quiero) $EL")
    private val ABRE = Regex("$YO(?:abre|abreme|muestra|muestrame|ve|como va|donde esta) (?:(?:a|al|el|la|en|panel|pantalla|descarga|de|del) )*(?:cerebro|cerebro local|modelo local)$")
    private val BORRA = Regex("$YO(?:borra|borrar|elimina|desinstala|quita) (?:el |tu |mi )?(?:cerebro(?: local| normal)?|modelo (?:local|normal))$")
    private val BORRA_CODER = Regex("$YO(?:borra|borrar|elimina|desinstala|quita) (?:el |tu |mi )?(?:(?:cerebro|modelo) (?:de codigo|coder)|coder)$")
    private val DE_CODIGO = Regex("$YO(?:descarga|baja|bajame|instala|usa|carga|pon|activa|cambia) (?:(?:el|al|a|tu|un|qwen) )*(?:(?:modelo|cerebro) (?:de codigo|coder)|(?:qwen )?coder|el de codigo)$")

    /** null = no era de esto */
    fun comando(ctx: Context, c: String): String? = when {
        c.matches(DE_CODIGO) -> {
            if (!Plan.pro) Plan.ES_PRO
            else if (instalado(ctx, Modelo.CODER)) { cargar(ctx, Modelo.CODER) { }; "Listo. El Coder hace tu código sin internet." }
            else { Sistema.abrir(ctx, Intent(ctx, CerebroActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Cerebro", avisar = false); porQueNo(ctx) ?: "Aquí está el Coder. Descárgalo con WiFi." }
        }
        c.matches(BORRA_CODER) -> if (!instalado(ctx, Modelo.CODER) && BajaCerebro.bajado(ctx, Modelo.CODER) == 0L) "No tienes el Coder descargado."
            else { Skills.main.post { Comandos.preguntar("Se borra el Coder y se liberan 4.7 GB. ¿Lo borro?", "Sin cambios.") { BajaCerebro.cancelar(ctx, Modelo.CODER); borrar(ctx, Modelo.CODER); Comandos.responder("Listo. Borré el Coder.") } }; "" }
        c.matches(BORRA) -> if (!instalado(ctx) && BajaCerebro.bajado(ctx, Modelo.NORMAL) == 0L) "No hay cerebro descargado."
            else { Skills.main.post { Comandos.preguntar("Se borra el cerebro y se liberan 4.7 GB. ¿Lo borro?", "Sin cambios.") { BajaCerebro.cancelar(ctx, Modelo.NORMAL); borrar(ctx); Comandos.responder("Listo. Borré el cerebro.") } }; "" }
        c.matches(BAJA) || c.matches(USA) || c.matches(ABRE) -> {
            val hay = puede(ctx)
            if (hay && c.matches(USA)) { cargar(ctx) { }; "Listo. Sin internet contesto con el cerebro del celular." }
            else {
                if (!hay && !c.matches(ABRE)) Ajustes.cerebroNo = false
                Sistema.abrir(ctx, Intent(ctx, CerebroActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Cerebro", avisar = false)
                if (hay) "El cerebro ya está descargado." else porQueNo(ctx) ?: "Aquí está el cerebro. Se descarga solo con WiFi."
            }
        }
        else -> null
    }
}
