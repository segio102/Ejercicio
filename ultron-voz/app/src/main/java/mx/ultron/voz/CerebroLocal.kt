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
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * LOS 6 CEREBROS DEL CEL (skill ultron-6-cerebros), con llama.cpp. Sin internet y sin key. Son de Qwen, en tres tamaños:
 * 3 NORMALES, para platicar, en GRATIS y PRO. 3 DE CÓDIGO, los Coder, solo en PRO.
 * Solo hay uno en uso: el que escogiste con "Usar este". Si lo borras, sigue otro que ya tengas.
 * Contesta cuando no hay internet, cuando no hay keys o cuando todas fallaron: lo decide Cerebro, no se pregunta.
 * Este archivo no abre ninguna conexión: el modelo lo baja BajaCerebro, y solo si le picas Descargar.
 */
object CerebroLocal {
    private const val CONTEXTO = 4096
    private const val HILOS = 4
    private const val OCIO_MS = 5 * 60_000L
    private const val MUY_CALIENTE = 46.0
    private const val HF = "https://huggingface.co"

    /**
     * Links fijos a una versión, con su peso y su huella tal como los da Hugging Face. [url], [bytes] y [sha256] se cambian en las pruebas, para usar uno chiquito.
     * [ocupa] = RAM que usa ya cargado, medida. [pide] = la RAM que tiene que traer el cel: Android dice menos que la caja (uno de 8 dice como 7.6).
     */
    enum class Modelo(val id: String, val nombre: String, val coder: Boolean, val gama: String, val cel: String, val ocupa: Double, val pide: Long, val archivo: String, val temporal: String,
                      @JvmField var url: String, @JvmField var bytes: Long, @JvmField var sha256: String) {
        LIGERO("ligero", "Normal Ligero", false, "Gama baja", "3 a 4 GB", 1.3, 2_400_000_000L, "qwen2.5-1.5b-instruct-q4_k_m.gguf", "bajando-ligero.part",
            "$HF/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/qwen2.5-1.5b-instruct-q4_k_m.gguf", 1_117_320_736L, "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e"),
        MEDIO("medio", "Normal Medio", false, "Gama media", "6 GB", 2.3, 4_900_000_000L, "qwen2.5-3b-instruct-q4_k_m.gguf", "bajando-medio.part",
            "$HF/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/7dabda4d13d513e3e842b20f0d435c732f172cbe/qwen2.5-3b-instruct-q4_k_m.gguf", 2_104_932_768L, "626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d"),
        NORMAL("normal", "Normal 7B", false, "Gama alta", "8 GB o más", 4.8, 6_900_000_000L, "Qwen2.5-7B-Instruct-Q4_K_M.gguf", "bajando.part",
            "$HF/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/8911e8a47f92bac19d6f5c64a2e2095bd2f7d031/Qwen2.5-7B-Instruct-Q4_K_M.gguf", 4_683_074_240L, "65b8fcd92af6b4fefa935c625d1ac27ea29dcb6ee14589c55a8f115ceaaa1423"),
        CODER_LIGERO("coder-ligero", "Coder Ligero", true, "Gama baja", "3 a 4 GB", 1.3, 2_400_000_000L, "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf", "bajando-coder-ligero.part",
            "$HF/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/f86cb2c1fa58255f8052cc32aeede1b7482d4361/qwen2.5-coder-1.5b-instruct-q4_k_m.gguf", 1_117_320_768L, "cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046"),
        CODER_MEDIO("coder-medio", "Coder Medio", true, "Gama media", "6 GB", 2.3, 4_900_000_000L, "qwen2.5-coder-3b-instruct-q4_k_m.gguf", "bajando-coder-medio.part",
            "$HF/Qwen/Qwen2.5-Coder-3B-Instruct-GGUF/resolve/f74adce6aa16316c625447af059dbebe4983757c/qwen2.5-coder-3b-instruct-q4_k_m.gguf", 2_104_932_800L, "724fb256bec1ff062b2f65e4569e871ad2e95ab2a3989723d1769c54294730b7"),
        CODER("coder", "Coder 7B", true, "Gama alta", "8 GB o más", 4.8, 6_900_000_000L, "Qwen2.5-Coder-7B-Instruct-Q4_K_M.gguf", "bajando-coder.part",
            "$HF/bartowski/Qwen2.5-Coder-7B-Instruct-GGUF/resolve/1f629da0c8bed16b9e50cee91c70693650e66c35/Qwen2.5-Coder-7B-Instruct-Q4_K_M.gguf", 4_683_074_336L, "1664fccab734674a50763490a8c6931b70e3f2f8ec10031b54806d30e5f956b6");

        /** "1,117 MB" */
        val peso get() = "%,d MB".format(java.util.Locale.US, bytes / 1_000_000)
        /** "1.1 GB" */
        val gb get() = "%.1f GB".format(java.util.Locale.US, bytes / 1e9)
    }

    // ================= El archivo =================
    /** Carpeta interna de ULTRON: ninguna otra app la ve y no sale en Descargas */
    fun carpeta(ctx: Context) = File(ctx.noBackupFilesDir, "cerebro").apply { mkdirs() }
    fun archivo(ctx: Context, m: Modelo) = File(carpeta(ctx), m.archivo)
    fun instalado(ctx: Context, m: Modelo) = archivo(ctx, m).length() == m.bytes
    /** Los otros se quedan */
    fun borrar(ctx: Context, m: Modelo) { if (cargado == m || estado == Estado.CARGANDO) dormir(); archivo(ctx, m).delete(); if (Ajustes.cerebroUso == m.id) Ajustes.cerebroUso = "" }

    private fun memoria(ctx: Context) = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    /** La RAM como la dice la caja: 3, 4, 6, 8… 0 = no se sabe */
    fun ram(ctx: Context) = memoria(ctx).totalMem.let { if (it <= 1) 0 else Math.ceil(it / 1_073_741_824.0).toInt() }
    /** null = este cel sí puede con ese. El que ya tenías, completo o a medias, sigue como antes aunque tu cel sea de 6. */
    fun porQueNo(ctx: Context, m: Modelo): String? {
        if (Build.SUPPORTED_64_BIT_ABIS.isEmpty()) return "Tu celular es de 32 bits y los cerebros solo funcionan en los de 64."
        val pide = if (instalado(ctx, m) || BajaCerebro.bajado(ctx, m) > 0) minOf(m.pide, 5_000_000_000L) else m.pide
        return if (memoria(ctx).totalMem in 2 until pide) "No te aguanta, we: ocupa un cel de ${m.cel} de RAM y el tuyo tiene ${ram(ctx)}." else null
    }
    /** El más grande que sí aguanta este cel. null = ninguno. */
    fun conviene(ctx: Context, coder: Boolean) = if (Build.SUPPORTED_64_BIT_ABIS.isEmpty()) null else memoria(ctx).totalMem.let { ram -> Modelo.values().filter { it.coder == coder && ram !in 2 until it.pide }.maxByOrNull { it.pide } }
    /** Va a ir apretado */
    fun pocaMemoria(ctx: Context, m: Modelo) = memoria(ctx).availMem < m.ocupa * 0.45e9

    // ================= Cuál está en uso =================
    private fun sirve(ctx: Context, m: Modelo) = instalado(ctx, m) && (!m.coder || Plan.pro) && porQueNo(ctx, m) == null
    /** El que contesta. El que escogiste; si no has escogido o ya no está, el Normal más grande que tengas. null = no hay ninguno. */
    fun enUso(ctx: Context): Modelo? {
        val l = Modelo.values().filter { sirve(ctx, it) }
        return l.firstOrNull { it.id == Ajustes.cerebroUso } ?: l.filter { !it.coder }.maxByOrNull { it.pide } ?: l.maxByOrNull { it.pide }
    }
    /** ¿Puede contestar él? */
    fun puede(ctx: Context) = enUso(ctx) != null
    /** "Usar este": queda ese y ningún otro */
    fun usar(ctx: Context, m: Modelo, listo: (Boolean) -> Unit) { if (sirve(ctx, m)) Ajustes.cerebroUso = m.id; cargar(ctx, m, listo) }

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
    private val dormirR = Runnable { if (!ocupado) dormir() }
    private val cerrojo = Any()
    private var h = 0L                    // solo se cambia desde "hilo"
    @Volatile private var turno = 0
    private var avisosPuestos = false
    /** Escuela: su turno y a quién le contesta. No se mezcla con el chat. */
    @Volatile private var turnoAparte = 0
    @Volatile private var aparte: ((String?) -> Unit)? = null
    /** Lecciones: están pensando ahorita mismo (se cambia con el cerrojo, para no frenar a otro), su turno, y cuántas veces pidió alguien que va antes */
    @Volatile private var enLeccion = false
    @Volatile private var turnoLeccion = 0
    @Volatile private var primero = 0
    private val ocupado get() = trabajando || aparte != null || enLeccion

    /** Hay dos motores: el rápido ocupa dotprod y fp16. A un procesador que no los trae, le cerraría ULTRON. */
    internal fun motor() = if ("arm64-v8a" != Build.SUPPORTED_64_BIT_ABIS.firstOrNull() ||
        try { File("/proc/cpuinfo").readText().let { "asimddp" in it && "asimdhp" in it } } catch (_: Exception) { false }) "cerebro7b" else "cerebro7b_basico"
    private val libreria by lazy { try { System.loadLibrary(motor()); true } catch (e: Throwable) { Log.e("ULTRON", "Sin llama.cpp", e); false } }

    /** Lo sube a la memoria y ya lee sus reglas, para que la primera pregunta salga más rápido. true = listo. */
    fun cargar(ctx: Context, m: Modelo, listo: (Boolean) -> Unit) {
        val c = ctx.applicationContext
        if (!sirve(c, m)) { listo(false); return }
        main.removeCallbacks(dormirR)
        if (estado == Estado.DORMIDO) estado = Estado.CARGANDO
        hilo.execute {
            val bien = try {
                prender(c, m).also { if (it && !ocupado) { estado = Estado.CARGANDO; Llama.pensar(h, reglas(m.coder).toByteArray(), 0, 0.2f, MUDO); estado = Estado.LISTO } }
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
            override fun onTrimMemory(n: Int) { if (!ocupado && n >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) dormir() }
            override fun onConfigurationChanged(x: Configuration) {}
            @Deprecated("Deprecated in Java") override fun onLowMemory() { if (!ocupado) dormir() }
        })
    }

    // ================= Pensar =================
    /** Preguntaste otra cosa, o dijiste "silencio" */
    fun callar() { turno++; callarAparte(); if (!trabajando) return; trabajando = false; Ajustes.localPregunta = ""; frenar(); escribir(""); contarOcio() }

    private fun escribir(t: String) { if (parcial != t) { parcial = t; alEscribir?.invoke() } }

    /** [manda] = lo que lee, si trae un archivo tuyo pegado. Contesta en el hilo principal: null = no pudo. */
    fun preguntar(ctx: Context, t: String, manda: String, codigo: Boolean, listo: (String?) -> Unit) {
        val c = ctx.applicationContext
        callar()
        val mio = turno
        trabajando = true
        primero++; frenarLeccion()
        main.removeCallbacks(dormirR)
        Ajustes.localPregunta = t       // si Android cierra ULTRON a media respuesta, no se pierde
        val platica = GroqTurbo.loUltimo().takeLast(2)
        hilo.execute {
            val r = despierto(c) { if (mio == turno) pensar(c, platica, manda, codigo, { mio == turno }) else null }
            main.post {
                if (mio != turno) return@post
                trabajando = false; Ajustes.localPregunta = ""
                escribir(""); contarOcio()
                listo(r)
            }
        }
    }

    /** Sin que el cel se duerma a media respuesta. null = falló. */
    private fun despierto(c: Context, hacer: () -> String?): String? {
        val luz = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultron:local").apply { setReferenceCounted(false); acquire(20 * 60_000L) }
        return try { hacer() } catch (e: Throwable) { Log.e("ULTRON", "El cerebro local falló", e); null } finally { try { luz.release() } catch (_: Exception) { } }
    }

    /**
     * Para Escuela: con su propio [sistema], sin la plática y sin escribir nada en el chat. En el hilo principal, y ahí contesta siempre, una sola vez: null = no pudo o se canceló.
     * [corto]: el texto no cupo y se le quitó algo de en medio.
     * Si el chat está pensando, espera a que acabe. Si el chat pregunta, el chat va primero y esta se cancela.
     */
    fun preguntarAparte(ctx: Context, sistema: String, pregunta: String, maximo: Int = 700, corto: () -> Unit = {}, listo: (String?) -> Unit) {
        val c = ctx.applicationContext
        callarAparte()
        val mio = turnoAparte
        aparte = listo
        primero++; frenarLeccion()
        main.removeCallbacks(dormirR)
        hilo.execute {
            val r = despierto(c) { if (mio == turnoAparte) pensar(c, emptyList(), pregunta, false, { mio == turnoAparte }, sistema, maximo, corto) else null }
            main.post {
                if (mio != turnoAparte) return@post      // ya se le contestó al cancelar
                aparte = null
                if (!trabajando) contarOcio()
                listo(r)
            }
        }
    }

    /** Cancela solo lo de Escuela. Al chat no lo toca. */
    fun callarAparte() {
        val f = aparte ?: return
        turnoAparte++; aparte = null
        if (!trabajando) { frenar(); contarOcio() }
        main.post { f(null) }
    }

    /**
     * Para las lecciones, y es la última de la fila: si preguntas en el chat o pides un resumen, los deja pasar y luego vuelve a empezar.
     * Bloquea: fuera del hilo principal. null = no pudo, no cupo, se canceló o se acabó [tope] (ms, ya con lo que esperó).
     */
    fun preguntarLeccion(ctx: Context, sistema: String, pregunta: String, maximo: Int, tope: Long, sigue: () -> Boolean): String? {
        val c = ctx.applicationContext
        val mio = turnoLeccion
        val fin = SystemClock.elapsedRealtime() + tope
        val vivo = { mio == turnoLeccion && SystemClock.elapsedRealtime() < fin && sigue() }
        while (vivo()) {
            val va = primero      // antes de ver si hay alguien: el que llegue después lo cambia
            if (trabajando || aparte != null) { Thread.sleep(300); continue }
            main.removeCallbacks(dormirR)
            val f = hilo.submit(Callable {
                var cupo = true
                val vale = { cupo && va == primero && vivo() }
                synchronized(cerrojo) { enLeccion = true }
                try { despierto(c) { if (vale()) pensar(c, emptyList(), pregunta, false, vale, sistema, maximo) { cupo = false } else null }.takeIf { cupo } }
                finally { synchronized(cerrojo) { enLeccion = false }; main.post { if (!ocupado) contarOcio() } }
            })
            while (!f.isDone && vivo()) try { f.get(300, TimeUnit.MILLISECONDS) } catch (_: TimeoutException) { }
            if (!f.isDone) { frenarLeccion(); return null }
            val r = f.get()
            if (r != null || va == primero) return r
        }
        return null
    }

    /** Cancela solo la lección */
    fun callarLeccion() { synchronized(cerrojo) { turnoLeccion++ }; frenarLeccion() }
    private fun frenarLeccion() = synchronized(cerrojo) { if (enLeccion && h != 0L) Llama.parar(h) }

    /** [vale] = todavía la quieres. Con [sistema] es de Escuela: no pinta en el chat y sale tal cual, aunque se corte. */
    private fun pensar(c: Context, platica: List<Pair<String, String>>, manda: String, codigo: Boolean, vale: () -> Boolean, sistema: String? = null, maximo: Int = if (codigo) 1400 else 450, corto: () -> Unit = {}): String? {
        if (caliente(c) || !prender(c, enUso(c) ?: return null)) return null
        val cabe = CONTEXTO - maximo - 16
        var texto = armar(platica, manda, codigo, sistema).toByteArray()
        if (sistema != null) {      // si no cabe, se quita de en medio: al principio va el tema y al final el formato
            var m = manda
            while (Llama.cuenta(h, texto) > cabe && m.length > 1000) { corto(); m = sinMedio(m, m.length * 3 / 4); texto = armar(platica, m, codigo, sistema).toByteArray() }
        } else if (Llama.cuenta(h, texto) > cabe) texto = armar(emptyList(), manda, codigo).toByteArray()
        if (Llama.cuenta(h, texto) > cabe) return null      // no le cabe
        val sb = ByteArrayOutputStream()
        var avise = 0L; var reviso = SystemClock.elapsedRealtime(); var quema = false
        val r = Llama.pensar(h, texto, maximo, if (codigo) 0.2f else 0.3f, object : Llama.Oye {
            private fun sigue() {
                val ya = SystemClock.elapsedRealtime()
                if (ya - reviso > 5000) { reviso = ya; if (caliente(c)) quema = true }
                if (!vale() || quema) frenar()
            }
            override fun leyendo(va: Int, de: Int) { sigue(); if (sistema == null && de > 200) main.post { if (vale()) escribir("Pensando… ${va * 100 / de}%") } }
            override fun trozo(b: ByteArray) {
                sb.write(b); sigue()
                if (sistema != null) return
                val ya = SystemClock.elapsedRealtime()
                if (ya - avise < 300) return
                avise = ya
                val t = entero(sb.toByteArray()).trim()
                if (t.length > 8 && !t.startsWith("NO_S", ignoreCase = true)) main.post { if (vale()) escribir(t) }
            }
        })
        val t = entero(sb.toByteArray()).trim()
        if (r != Llama.ACABO) Log.w("ULTRON", "cerebro local: acabó en $r con ${t.length} letras")
        return when {
            r == Llama.ACABO && t.isNotEmpty() -> t
            r != Llama.SE_LLENO || t.isEmpty() -> null
            sistema != null -> t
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
    internal fun armar(platica: List<Pair<String, String>>, manda: String, codigo: Boolean, sistema: String? = null): String {
        val sb = StringBuilder(if (sistema == null) reglas(codigo) else "<|im_start|>system\n${sistema.replace(MARCAS, "")}<|im_end|>\n")
        fun pon(rol: String, t: String) = sb.append("<|im_start|>").append(rol).append('\n').append(t.replace(MARCAS, "")).append("<|im_end|>\n")
        for ((yo, el) in platica) { pon("user", yo.take(500)); pon("assistant", if (codigo) el else el.take(500)) }
        pon("user", manda)
        return sb.append("<|im_start|>assistant\n").toString()
    }

    /** Deja el principio y el final, en [n] letras */
    internal fun sinMedio(t: String, n: Int) = if (t.length <= n) t else t.take(n / 2) + "\n…\n" + t.takeLast(n / 2)

    /** Cortitas y siempre iguales a propósito: el cel las lee una sola vez */
    private fun reglas(codigo: Boolean): String {
        val yo = Ajustes.yo.replace(MARCAS, "")
        return "<|im_start|>system\n" + (if (codigo) "Eres ULTRON, un programador experto. Entrega el código completo y que funcione, sin recortarlo, en un solo bloque con ``` y su lenguaje. Al final di en una sola frase corta qué hace. Todo en español de México."
            else "Eres ULTRON, el asistente personal de $yo, y vives en su celular. Hablas español de México, ${Tono.di("con tono profesional, directo y claro", "relajado, directo y corto, como un compa")}. Contesta primero lo que pregunta, en máximo 3 frases cortas, sin emojis, listas ni asteriscos.\n" +
                "Historia, ciencia, tareas, cuentas, consejos e ideas las contestas tú con lo que sabes, resumido.\n" +
                "Ahora no tienes internet. Solo si pide algo de hoy o que cambia con el tiempo (clima, noticias, precios, horarios, partidos, quién tiene un cargo) contesta únicamente ${Rescate.NO_SE}, nada más esa palabra. No inventes datos.\n" +
                "Si pregunta algo de su vida que no te ha contado (su familia, sus fechas, sus cosas), contesta: No lo tengo anotado. Dímelo y lo guardo.\n" +
                "Aquí solo conversas: nunca digas que abriste, mandaste o pusiste algo.") + "<|im_end|>\n"
    }

    // ================= Por voz =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?"
    private const val TAM = "(?:ligero|chico|chiquito|lento|medio|mediano|grande|7b|normal)"
    private const val EL = "(?:(?:(?:el|al|a|tu|mi|un|con|usar) )*(?:(?:cerebro|modelo)(?: (?:local|sin internet|del cel|del celular|de ultron|de codigo|para codigo|coder|$TAM))*|coder(?: $TAM)?|el de codigo|qwen(?: $TAM)?|normal (?:ligero|medio|7b))|(?:el|al) (?:local|normal|ligero|medio|7b))(?: por favor)?$"
    private val BAJA = Regex("$YO(?:descarga|descargar|descargame|baja|bajar|bajame|instala|instalar|instalame) $EL")
    private val USA = Regex("$YO(?:usa|usar|carga|cargar|prende|activa|pon|ponme|cambia|cambiate|pasa|pasate|quiero) $EL")
    private val ABRE = Regex("$YO(?:abre|abreme|muestra|muestrame|ve|ver|como va|donde esta|donde estan) (?:(?:a|al|el|la|los|mis|en|panel|pantalla|descarga|de|del|6|seis) )*(?:cerebros?|cerebro local|modelos? local(?:es)?)$")
    private val BORRA = Regex("$YO(?:borra|borrar|elimina|desinstala|quita) $EL")

    /** El que dijiste: "el coder ligero", "el medio", "el cerebro grande". Sin tamaño = null. */
    private fun dicho(c: String): Modelo? {
        val coder = Regex("\\b(?:coder|codigo)\\b").containsMatchIn(c)
        return when {
            Regex("\\b(?:ligero|chico|chiquito|lento)\\b").containsMatchIn(c) -> if (coder) Modelo.CODER_LIGERO else Modelo.LIGERO
            Regex("\\b(?:medio|mediano)\\b").containsMatchIn(c) -> if (coder) Modelo.CODER_MEDIO else Modelo.MEDIO
            Regex("\\b(?:7b|grande)\\b").containsMatchIn(c) -> if (coder) Modelo.CODER else Modelo.NORMAL
            else -> null
        }
    }
    private fun ver(ctx: Context) = Sistema.abrir(ctx, Intent(ctx, CerebroActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Cerebro", avisar = false)

    /** null = no era de esto */
    fun comando(ctx: Context, c: String): String? {
        val pideCoder = Regex("\\b(?:coder|codigo)\\b").containsMatchIn(c)
        val familia = Modelo.values().filter { it.coder == pideCoder }
        return when {
            c.matches(BORRA) -> {
                val tiene = familia.filter { instalado(ctx, it) || BajaCerebro.bajado(ctx, it) > 0 }
                val m = dicho(c)?.let { d -> tiene.firstOrNull { it == d } } ?: if (dicho(c) == null) enUso(ctx)?.takeIf { it in tiene } ?: tiene.lastOrNull() else null
                if (m == null) "No tienes ese cerebro descargado."
                else { Skills.main.post { Comandos.preguntar("Se borra el ${m.nombre} y se liberan ${m.gb}. Los demás se quedan. ¿Lo borro?", "Sin cambios.") { BajaCerebro.cancelar(ctx, m); borrar(ctx, m); Comandos.responder("Listo. Borré el ${m.nombre}.") } }; "" }
            }
            c.matches(ABRE) -> { ver(ctx); "Aquí están los cerebros." }
            c.matches(BAJA) || c.matches(USA) -> {
                if (pideCoder && !Plan.pro) return Plan.ES_PRO
                val m = dicho(c) ?: enUso(ctx)?.takeIf { it.coder == pideCoder } ?: familia.lastOrNull { instalado(ctx, it) } ?: conviene(ctx, pideCoder) ?: familia.first()
                when {
                    !instalado(ctx, m) -> { ver(ctx); porQueNo(ctx, m) ?: "Te falta el ${m.nombre}: pesa ${m.gb}. Pícale Descargar." }
                    c.matches(USA) -> { usar(ctx, m) { }; "Listo. Sin internet contesto con el ${m.nombre}." }
                    else -> "El ${m.nombre} ya está descargado."
                }
            }
            else -> null
        }
    }
}
