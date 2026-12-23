package mx.ultron.voz

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

/**
 * CEREBRO LOCAL (skill cerebro-local-ultron): Qwen2.5-Coder 7B dentro del cel con llama.cpp.
 * Sin internet, sin key y sin otra app. Este archivo no abre ninguna conexión: el modelo lo baja Descarga7B.
 * Ajustado para el Motorola G34 (Snapdragon 695, 8 GB): 4 hilos, 4096 de contexto y nunca más de 6 GB.
 */
object Cerebro7B {
    // Solo este modelo. El de 32B no cabe en el cel, así que ni aparece aquí.
    const val ARCHIVO = "qwen2.5-coder-7b-instruct-q4_k_m.gguf"
    const val URL = "https://huggingface.co/Qwen/Qwen2.5-Coder-7B-Instruct-GGUF/resolve/13fb94bfda8c8cf22497dc57b78f391a9acb426a/$ARCHIVO"
    const val BYTES = 4_683_073_536L
    const val SHA256 = "509287f78cb4d4cf6b3843734733b914b2c158e43e22a7f4bf5e963800894d3c"

    const val HILOS = 4
    const val CONTEXTO = 4096
    const val TEMPERATURA = 0.2f
    const val RAM_MAXIMA = 6_000_000_000L
    /** Lo que se le deja para contestar. Lo demás es la plática. */
    private const val PARA_CONTESTAR = 1200
    private const val OCIO_MS = 5 * 60_000L

    const val PRIMERO = "Primero descarga el cerebro, compa"
    const val MUY_PESADO = "Compa, eso mejor lo hacemos con el cerebro online, tu 7b no aguanta eso"
    const val TITULO = "CEREBRO LOCAL - Qwen 7B - Sin Internet - Ilimitado"

    // ================= El archivo =================
    /** Carpeta interna de ULTRON: ninguna otra app la ve y no sale en Descargas */
    fun carpeta(ctx: Context) = File(ctx.noBackupFilesDir, "cerebro7b").apply { mkdirs() }
    fun archivo(ctx: Context) = File(carpeta(ctx), ARCHIVO)
    fun instalado(ctx: Context) = archivo(ctx).length() == bytes
    /** Se cambia en las pruebas, para usar un modelo chiquito */
    @JvmField var bytes = BYTES

    /** null = este cel sí puede. Si no, por qué. */
    fun porQueNo(): String? = when {
        Build.SUPPORTED_64_BIT_ABIS.isEmpty() -> "Tu cel es de 32 bits y el cerebro local solo corre en los de 64."
        !procesador() -> "El procesador de tu cel es muy viejo para el cerebro local."
        else -> null
    }
    /** llama.cpp se compiló con estas dos cosas: sin ellas ULTRON se cerraría */
    private fun procesador() = "arm64-v8a" != Build.SUPPORTED_64_BIT_ABIS.firstOrNull() ||
        try { File("/proc/cpuinfo").readText().let { "asimddp" in it && "asimdhp" in it } } catch (_: Exception) { true }

    private fun memoria(ctx: Context) = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    /** RAM de verdad, sin la virtual. Un cel de "8 GB" dice como 7.5. */
    fun ram(ctx: Context) = memoria(ctx).totalMem
    fun ramCorta(ctx: Context) = ram(ctx) < 6_800_000_000L
    /** Aviso antes de prenderlo, o null */
    fun pocaMemoria(ctx: Context) = memoria(ctx).availMem.let { if (it < 2_000_000_000L) "Tu cel tiene poca memoria libre (${ModeloCerebro.decirPeso(it)}). Cierra otras apps para que no vaya tan lento." else null }

    // ================= Prender y apagar =================
    enum class Estado { DORMIDO, CARGANDO, LISTO }
    @Volatile var estado = Estado.DORMIDO
        private set
    /** Está leyendo o escribiendo */
    @Volatile var trabajando = false
        private set

    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val dormirR = Runnable { if (!enChat) dormir() }
    /** El chat local está en la pantalla */
    var enChat = false
        set(v) { field = v; contarOcio() }
    @Volatile private var h = 0L                     // solo se cambia desde "hilo"
    @Volatile private var pararlo = false
    private var avisosPuestos = false
    /** Desde qué mensaje se acuerda. Solo desde "hilo". */
    private var desde = 0

    private val libreria by lazy { try { System.loadLibrary("cerebro7b"); true } catch (e: Throwable) { Log.e("ULTRON", "Sin llama.cpp", e); false } }

    /** Lo prende atrás. Contesta en el hilo principal: null = listo. */
    fun iniciar(ctx: Context, listo: (String?) -> Unit) {
        val c = ctx.applicationContext
        val no = if (!instalado(c)) PRIMERO else porQueNo()
        if (no != null) { listo(no); return }
        main.removeCallbacks(dormirR)
        if (estado == Estado.DORMIDO) { estado = Estado.CARGANDO; UltronBrainLocal.dormir() }      // los dos juntos no caben
        hilo.execute {
            val bien = prender(c)
            main.post { listo(if (bien) null else "No pude prender el cerebro local. Cierra otras apps e intenta otra vez."); contarOcio() }
        }
    }

    private fun prender(c: Context): Boolean {
        if (h != 0L) return true
        estado = Estado.CARGANDO
        if (libreria) h = Llama.cargar(archivo(c).absolutePath, CONTEXTO, HILOS)
        estado = if (h != 0L) Estado.LISTO else Estado.DORMIDO
        desde = 0
        if (h != 0L) main.post { ponerAvisos(c) }
        return h != 0L
    }

    /** Suelta la memoria. La siguiente pregunta lo vuelve a prender solo. */
    fun dormir() { parar(); hilo.execute { if (h != 0L) Llama.cerrar(h); h = 0L; estado = Estado.DORMIDO } }

    private fun contarOcio() { main.removeCallbacks(dormirR); if (!enChat) main.postDelayed(dormirR, OCIO_MS) }

    /** El cel anda corto de memoria y no lo estás usando: mejor soltarlo a que Android cierre ULTRON */
    private fun ponerAvisos(c: Context) {
        if (avisosPuestos) return
        avisosPuestos = true
        c.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(n: Int) { if (!enChat && !trabajando && n >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) dormir() }
            override fun onConfigurationChanged(x: Configuration) {}
            @Deprecated("Deprecated in Java") override fun onLowMemory() { if (!enChat && !trabajando) dormir() }
        })
    }

    // ================= Pensar =================
    enum class Fin { ACABO, SE_LLENO, PARADO, MUY_LARGO, SIN_RAM, FALLO }

    interface Oye {
        /** 0 a 100: va leyendo tu mensaje */
        fun leyendo(pct: Int)
        /** Todo lo que lleva escrito, y qué tan rápido va (tokens por segundo) */
        fun escribiendo(texto: String, rapidez: Double)
        fun fin(como: Fin, texto: String)
    }

    fun parar() { pararlo = true; val x = h; if (x != 0L && trabajando) Llama.parar(x) }

    /** Contesta el último mensaje de [platica]. Todo lo de [oye] llega en el hilo principal. */
    fun preguntar(ctx: Context, platica: List<Mensaje>, oye: Oye) {
        val c = ctx.applicationContext
        trabajando = true; pararlo = false
        main.removeCallbacks(dormirR)
        if (estado == Estado.DORMIDO) UltronBrainLocal.dormir()
        hilo.execute {
            val sb = java.io.ByteArrayOutputStream()
            val como = try { if (prender(c)) contestar(platica, sb, oye) else Fin.FALLO } catch (e: Throwable) { Log.e("ULTRON", "El 7B se trabó", e); Fin.FALLO }
            trabajando = false
            val t = entero(sb.toByteArray()).trim()
            if (como == Fin.SIN_RAM) dormir()
            main.post { oye.fin(como, t); contarOcio() }
        }
    }

    private fun contestar(platica: List<Mensaje>, sb: java.io.ByteArrayOutputStream, oye: Oye): Fin {
        if (desde >= platica.size) desde = 0
        var texto = armar(platica.drop(desde)).toByteArray()
        val cabe = CONTEXTO - PARA_CONTESTAR
        if (Llama.cuenta(h, texto) > cabe) {
            // Ya no cabe todo: olvida lo más viejo, y de una vez bastante, para no volver a leer todo en cada mensaje
            do {
                if (desde >= platica.size - 1) return if (Llama.cuenta(h, texto) > cabe) Fin.MUY_LARGO else break
                desde++
                while (desde < platica.size - 1 && platica[desde].rol != "user") desde++
                texto = armar(platica.drop(desde)).toByteArray()
            } while (Llama.cuenta(h, texto) > cabe / 2)
        }
        var t0 = 0L; var n = 0; var avise = 0L; var pasado = false
        val r = Llama.pensar(h, texto, CONTEXTO, TEMPERATURA, object : Llama.Oye {
            override fun leyendo(va: Int, de: Int) { if (de > 0) main.post { oye.leyendo(va * 100 / de) } }
            override fun trozo(b: ByteArray) {
                val ahora = SystemClock.elapsedRealtime()
                if (n++ == 0) t0 = ahora
                sb.write(b)
                if (pararlo) Llama.parar(h)
                if (ahora - avise < 250) return
                avise = ahora
                if (n % 8 == 1 && ocupa() > RAM_MAXIMA) { pasado = true; Llama.parar(h) }
                val t = entero(sb.toByteArray()); val v = if (ahora > t0) (n - 1) * 1000.0 / (ahora - t0) else 0.0
                main.post { oye.escribiendo(t, v) }
            }
        })
        return when (r) { Llama.ACABO -> Fin.ACABO; Llama.SE_LLENO -> Fin.SE_LLENO; Llama.PARADO -> if (pasado) Fin.SIN_RAM else Fin.PARADO; Llama.NO_CABE -> Fin.MUY_LARGO; else -> Fin.FALLO }
    }

    /** La RAM que está usando ULTRON completo */
    internal fun ocupa(): Long = try {
        File("/proc/self/status").useLines { l -> l.first { it.startsWith("VmRSS") }.filter { it.isDigit() }.toLong() * 1024 }
    } catch (_: Exception) { 0L }

    /** Sin la letra que todavía viene a medias */
    private fun entero(b: ByteArray) = String(b, Charsets.UTF_8).trimEnd('\uFFFD')

    /** El formato de Qwen (ChatML). Las marcas se quitan de lo que escribes, para que no confundan al modelo. */
    internal fun armar(l: List<Mensaje>): String {
        val marcas = Regex("<\\|[a-z_]+\\|>")
        val sb = StringBuilder("<|im_start|>system\n${reglas()}<|im_end|>\n")
        for (m in l) sb.append("<|im_start|>${if (m.rol == "user") "user" else "assistant"}\n${m.texto.replace(marcas, "")}<|im_end|>\n")
        return sb.append("<|im_start|>assistant\n").toString()
    }

    /** Cortitas a propósito: el cel las tiene que leer cada vez que prende */
    private fun reglas() = "Eres ULTRON, el asistente de ${Ajustes.miNombre.ifEmpty { "Sergio" }}. Hablas español de México, directo y corto. " +
        "Los códigos van completos en un bloque ``` con su lenguaje. Si no sabes algo, dilo; no inventes."

    // ================= Lo que no aguanta =================
    private const val COSA = "(app|aplicacion|juego|videojuego|pagina|pagina web|sitio|sitio web|tienda|sistema|programa|red social|plataforma|proyecto|software)"
    private val PESADO = Regex(
        "\\b$COSA (web )?(completo|completa|entero|entera|profesional|enorme|gigante)\\b|\\b(todo|toda) (el|la|un|una) $COSA\\b|" +
        "\\b$COSA (como|tipo|igual a|igual que) (el |la )?(whatsapp|facebook|instagram|tiktok|tik tok|youtube|uber|netflix|spotify|minecraft|roblox|free fire|fortnite|call of duty|gta|amazon|mercado libre|discord|twitter|telegram)\\b|" +
        "\\b(juego|videojuego|mundo) (en )?3d\\b|\\b(clon|clona|copia) (de )?(whatsapp|facebook|instagram|tiktok|youtube|uber|netflix|spotify|minecraft)\\b|" +
        "\\b(mil|miles de|[5-9]\\d\\d|\\d{4,}) (lineas|renglones|palabras)\\b|\\b\\d{2,} (paginas|cuartillas|hojas)\\b|\\b(novela|libro|tesis) (completo|completa|entero|entera)\\b|" +
        "\\b(escribe|escribeme|haz|hazme|crea|creame) (un|una) (libro|novela|tesis|sistema operativo)\\b")

    /** ¿Es mucho para el 7B? [texto] tal como lo escribiste. */
    fun muyPesado(texto: String) = texto.length > 9000 || PESADO.containsMatchIn(normalizar(texto))
}
