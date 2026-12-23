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
 * Los cerebros locales, todos Q4_K_M y sacados de Hugging Face. Se escogen tres: ligero (1.5B), mediano (Qwen3 4B, el de fábrica) y completo (7B).
 * El de 3B ya no se ofrece, pero sigue jalando si ya lo tenías. El de 32B no cabe en un cel, así que ni aparece aquí.
 */
enum class Qwen(val corto: String, val apodo: String, val para: String, val archivo: String, repo: String, commit: String,
                /** Estos dos y el link se cambian en las pruebas, para usar modelos chiquitos */
                @JvmField var bytes: Long, @JvmField var sha256: String,
                val ramMaxima: Long, val hilos: Int, val contexto: Int,
                /** Lo que se le deja para contestar. Lo demás es la plática. */
                val paraContestar: Int, private val parte: String) {
    Q15("1.5B", "ligero", "El más rápido", "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf", "Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF", "f86cb2c1fa58255f8052cc32aeede1b7482d4361",
        1_117_320_768L, "cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046", 1_500_000_000L, 2, 2048, 700, "ligero15.part"),
    Q3("3B", "ligero", "El ligero de antes", "qwen2.5-coder-3b-instruct-q4_k_m.gguf", "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF", "f74adce6aa16316c625447af059dbebe4983757c",
        2_104_932_800L, "724fb256bec1ff062b2f65e4569e871ad2e95ab2a3989723d1769c54294730b7", 2_500_000_000L, 2, 2048, 700, "ligero3.part"),
    // El Qwen3 4B que contesta directo, sin ponerse a "pensar" antes: el otro tarda más y programa peor
    Q4("4B", "mediano", "El recomendado: más capaz y con buena velocidad", "Qwen3-4B-Instruct-2507-Q4_K_M.gguf", "unsloth/Qwen3-4B-Instruct-2507-GGUF", "a06e946bb6b655725eafa393f4a9745d460374c9",
        2_497_281_120L, "3605803b982cb64aead44f6c1b2ae36e3acdb41d8e46c8a94c6533bc4c67e597", 4_500_000_000L, 4, 4096, 1200, "mediano4.part"),
    Q7("7B", "completo", "Para celulares con más RAM", "qwen2.5-coder-7b-instruct-q4_k_m.gguf", "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF", "13fb94bfda8c8cf22497dc57b78f391a9acb426a",
        4_683_073_536L, "509287f78cb4d4cf6b3843734733b914b2c158e43e22a7f4bf5e963800894d3c", 6_000_000_000L, 4, 4096, 1200, "descarga.part");

    @JvmField var url = "https://huggingface.co/$repo/resolve/$commit/$archivo"
    /** De los chiquitos: leen y contestan la mitad */
    val ligero get() = this == Q15 || this == Q3
    val pesa get() = ModeloCerebro.decirPeso(bytes)

    fun archivo(ctx: Context) = File(Cerebro7B.carpeta(ctx), archivo)
    fun instalado(ctx: Context) = archivo(ctx).length() == bytes
    /** Lo que lleva bajado */
    fun temporal(ctx: Context) = File(Cerebro7B.carpeta(ctx), parte)
}

/**
 * CEREBRO LOCAL (skills cerebro-local-ultron y ultron-gama-baja): un Qwen dentro del cel con llama.cpp.
 * Sin internet, sin key y sin otra app. Este archivo no abre ninguna conexión: el modelo lo baja Descarga7B.
 */
object Cerebro7B {
    const val TEMPERATURA = 0.2f
    private const val OCIO_MS = 5 * 60_000L

    val PRIMERO get() = Nvidia.enVezDeCode() ?: Tono.di("Primero descarga ULTRON CODE", "Primero descarga ULTRON CODE, compa")
    fun noPuede(q: Qwen) = Tono.di("La RAM de este celular no es suficiente para el ${q.corto}. Descarga el ligero.", "Compa, tu cel no aguanta el ${q.corto}, se te va a trabar. Mejor baja el ligero.")

    // ================= Qué cerebro le toca a este cel =================
    private fun memoria(ctx: Context) = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    /** Los GB de la caja, sin la RAM virtual. Android siempre dice un poco menos: un cel de 8 dice como 7.5. */
    fun gb(ctx: Context): Int {
        val r = memoria(ctx).totalMem / 1073741824.0
        if (r <= 0) return 4      // no dijo: mejor no arriesgar
        return intArrayOf(1, 2, 3, 4, 6, 8, 12, 16).firstOrNull { r <= it + 0.05 } ?: 24
    }
    /** De fábrica, el mediano. Con 4 GB o menos no cabe bien: el ligero. */
    fun recomendado(ctx: Context) = if (gamaBaja(ctx)) Qwen.Q15 else Qwen.Q4
    /** Sí se puede, pero apretado */
    fun justo(ctx: Context, q: Qwen) = q == Qwen.Q7 && gb(ctx) < 8 || q == Qwen.Q4 && gamaBaja(ctx)
    fun gamaBaja(ctx: Context) = gb(ctx) <= 4
    fun consejo(ctx: Context) = "Tu celular tiene ${gb(ctx)} GB de RAM. Cerebro recomendado: ${recomendado(ctx).apodo}"
    fun puesto(ctx: Context, q: Qwen) =
        if (gamaBaja(ctx) && q.ligero) Tono.di("Tu celular tiene ${gb(ctx)} GB de RAM. Se activó el cerebro ligero para mantener el rendimiento. Funciona sin internet.", "Compa, vi que tu cel tiene ${gb(ctx)}GB, te puse el cerebro ligero para que no se trabe. Jala sin internet igual.")
        else "Cerebro ${q.apodo} instalado. Funciona sin internet."

    /** null = este cel sí puede con [q]. Si no, por qué. */
    fun porQueNo(ctx: Context, q: Qwen): String? = when {
        Build.SUPPORTED_64_BIT_ABIS.isEmpty() -> "Tu celular es de 32 bits y el cerebro local solo funciona en los de 64. ULTRON funciona con comandos."
        gb(ctx) < 2 -> "Tu celular tiene muy poca RAM para un cerebro local. ULTRON funciona con comandos."
        q == Qwen.Q7 && gamaBaja(ctx) || q == Qwen.Q4 && gb(ctx) <= 3 -> noPuede(q)
        else -> null
    }

    // ================= El archivo =================
    /** Carpeta interna de ULTRON: ninguna otra app la ve y no sale en Descargas */
    fun carpeta(ctx: Context) = File(ctx.noBackupFilesDir, "cerebro7b").apply { mkdirs() }
    /** El que se usa: el último que escogiste, o el que haya. null = ninguno. */
    fun activo(ctx: Context): Qwen? = if (SinCode.fuera) null else Qwen.values().filter { it.instalado(ctx) }.let { l -> l.firstOrNull { it.name == Ajustes.qwen } ?: l.firstOrNull { it == Qwen.Q4 } ?: l.lastOrNull() }
    fun instalado(ctx: Context) = activo(ctx) != null
    fun usar(q: Qwen) { Ajustes.qwen = q.name; if (!trabajando) dormir() }

    private fun actual(ctx: Context) = activo(ctx) ?: recomendado(ctx)
    fun titulo(ctx: Context) = "ULTRON CODE - Qwen ${actual(ctx).corto} - Sin Internet - Ilimitado"
    fun noAguanta(ctx: Context) = actual(ctx).let { Tono.di("Esa tarea supera la capacidad del cerebro ${it.corto}. Usa ULTRON con internet.", "Compa, eso mejor lo hacemos con el cerebro online, tu ${it.corto.lowercase()} no aguanta eso") }

    /** Aviso antes de prenderlo, o null */
    fun pocaMemoria(ctx: Context) = memoria(ctx).availMem.let { if (it < actual(ctx).ramMaxima / 3) "Memoria libre baja (${ModeloCerebro.decirPeso(it)}). Cierra otras apps para mejorar la velocidad." else null }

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
    private var cargado: Qwen? = null                // igual
    /** La RAM que gastaba ULTRON antes de prenderlo */
    private var antes = 0L
    @Volatile private var pararlo = false
    private var avisosPuestos = false
    /** Desde qué mensaje se acuerda. Solo desde "hilo". */
    private var desde = 0

    /** Hay dos motores: el rápido ocupa dotprod y fp16. Los procesadores de gama baja casi nunca los traen, y con ese ULTRON se cerraría. */
    internal fun motor() = if ("arm64-v8a" != Build.SUPPORTED_64_BIT_ABIS.firstOrNull() ||
        try { File("/proc/cpuinfo").readText().let { "asimddp" in it && "asimdhp" in it } } catch (_: Exception) { false }) "cerebro7b" else "cerebro7b_basico"
    private val libreria by lazy { try { System.loadLibrary(motor()); true } catch (e: Throwable) { Log.e("ULTRON", "Sin llama.cpp", e); false } }

    /** Lo prende atrás. Contesta en el hilo principal: null = listo. */
    fun iniciar(ctx: Context, listo: (String?) -> Unit) {
        val c = ctx.applicationContext
        val no = if (!instalado(c)) PRIMERO else if (Build.SUPPORTED_64_BIT_ABIS.isEmpty()) porQueNo(c, Qwen.Q15) else null
        if (no != null) { listo(no); return }
        main.removeCallbacks(dormirR)
        if (estado == Estado.DORMIDO) { estado = Estado.CARGANDO; UltronBrainLocal.dormir() }      // los dos juntos no caben
        hilo.execute {
            val bien = prender(c)
            main.post { listo(if (bien) null else "No se pudo iniciar el cerebro local. Cierra otras apps e intenta de nuevo."); contarOcio() }
        }
    }

    private fun prender(c: Context): Boolean {
        val q = activo(c) ?: return false
        if (h != 0L && cargado == q) return true
        if (h != 0L) { Llama.cerrar(h); h = 0L }      // cambiaste de cerebro: uno a la vez
        estado = Estado.CARGANDO
        antes = ocupa()
        cargado = q
        if (libreria) h = Llama.cargar(q.archivo(c).absolutePath, q.contexto, q.hilos)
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

    /** Contesta el último mensaje de [platica]. De lo de antes de [piso] ni se acuerda. Todo lo de [oye] llega en el hilo principal. */
    fun preguntar(ctx: Context, platica: List<Mensaje>, piso: Int = 0, oye: Oye) {
        val c = ctx.applicationContext
        trabajando = true; pararlo = false
        main.removeCallbacks(dormirR)
        if (estado == Estado.DORMIDO) UltronBrainLocal.dormir()
        hilo.execute {
            val sb = java.io.ByteArrayOutputStream()
            val como = try { if (prender(c)) contestar(cargado!!, platica, piso, sb, oye) else Fin.FALLO } catch (e: Throwable) { Log.e("ULTRON", "El cerebro local falló", e); Fin.FALLO }
            trabajando = false
            val t = entero(sb.toByteArray()).trim()
            if (como == Fin.SIN_RAM) dormir()
            main.post { oye.fin(como, t); contarOcio() }
        }
    }

    private fun contestar(q: Qwen, platica: List<Mensaje>, piso: Int, sb: java.io.ByteArrayOutputStream, oye: Oye): Fin {
        if (desde >= platica.size) desde = 0
        desde = maxOf(desde, piso)
        var texto = armar(platica.drop(desde), q).toByteArray()
        val cabe = q.contexto - q.paraContestar
        if (Llama.cuenta(h, texto) > cabe) {
            // Ya no cabe todo: olvida lo más viejo, y de una vez bastante, para no volver a leer todo en cada mensaje
            do {
                if (desde >= platica.size - 1) return if (Llama.cuenta(h, texto) > cabe) Fin.MUY_LARGO else break
                desde++
                while (desde < platica.size - 1 && platica[desde].rol != "user") desde++
                texto = armar(platica.drop(desde), q).toByteArray()
            } while (Llama.cuenta(h, texto) > cabe / 2)
            // Solo quedó lo que acabas de decir. "Ahora ponle colores" ocupa el código que te acaba de dar, si cabe.
            if (desde == platica.size - 1 && platica[desde - 1].rol != "user") {
                val con = armar(platica.drop(desde - 1), q).toByteArray()
                if (Llama.cuenta(h, con) <= cabe) { desde--; texto = con }
            }
        }
        var t0 = 0L; var n = 0; var avise = 0L; var pasado = false
        // El del 4B y el 7B es de todo ULTRON junto. El de los ligeros es de lo que gasta el puro cerebro: la app sola ya trae lo suyo.
        val tope = q.ramMaxima + if (q.ligero) antes else 0L
        val r = Llama.pensar(h, texto, q.contexto, TEMPERATURA, object : Llama.Oye {
            override fun leyendo(va: Int, de: Int) { if (de > 0) main.post { oye.leyendo(va * 100 / de) } }
            override fun trozo(b: ByteArray) {
                val ahora = SystemClock.elapsedRealtime()
                if (n++ == 0) t0 = ahora
                sb.write(b)
                if (pararlo) Llama.parar(h)
                if (ahora - avise < 250) return
                avise = ahora
                if (n % 8 == 1 && ocupa() > tope) { pasado = true; Llama.parar(h) }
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
    internal fun armar(l: List<Mensaje>, q: Qwen = Qwen.Q7): String {
        val marcas = Regex("<\\|[a-z_]+\\|>")
        val sb = StringBuilder("<|im_start|>system\n${reglas()}${if (!q.ligero && l.any { it.rol == "user" && SkillDiseno.esPedido(it.texto) }) DisenoKit.reglasCortas() else ""}<|im_end|>\n")
        for (m in l) sb.append("<|im_start|>${if (m.rol == "user") "user" else "assistant"}\n${DisenoKit.encoger(DisenoKit.Tipo.WEB, if (m.rol == "user") Archivos.paraElCerebro(m.texto) else m.texto).replace(marcas, "")}<|im_end|>\n")
        return sb.append("<|im_start|>assistant\n").toString()
    }

    /** Cortitas a propósito: el cel las tiene que leer cada vez que prende. Nada de "tú no guardas archivos": con eso contesta que no puede hacerlos. */
    private fun reglas() = "Eres ULTRON, el asistente de ${Ajustes.miNombre.ifEmpty { "Sergio" }}. ${Tono.di("Hablas español de México. Tono profesional: directo, claro y formal, sin bromas ni modismos. ", "Hablas español de México, relajado, directo y corto, como un compa. ")}" +
        "Los códigos van completos en un bloque ``` con su lenguaje. ${Ajustes.miNombre.ifEmpty { "Sergio" }} los guarda como archivo con un botón. Si no sabes algo, dilo; no inventes."

    // ================= Lo que no aguanta =================
    private const val COSA = "(app|aplicacion|juego|videojuego|pagina|pagina web|sitio|sitio web|tienda|sistema|programa|red social|plataforma|proyecto|software)"
    private val PESADO = Regex(
        "\\b$COSA (web )?(completo|completa|entero|entera|profesional|enorme|gigante)\\b|\\b(todo|toda) (el|la|un|una) $COSA\\b|" +
        "\\b$COSA (como|tipo|igual a|igual que) (el |la )?(whatsapp|facebook|instagram|tiktok|tik tok|youtube|uber|netflix|spotify|minecraft|roblox|free fire|fortnite|call of duty|gta|amazon|mercado libre|discord|twitter|telegram)\\b|" +
        "\\b(juego|videojuego|mundo) (en )?3d\\b|\\b(clon|clona|copia) (de )?(whatsapp|facebook|instagram|tiktok|youtube|uber|netflix|spotify|minecraft)\\b|" +
        "\\b(mil|miles de|[5-9]\\d\\d|\\d{4,}) (lineas|renglones|palabras)\\b|\\b\\d{2,} (paginas|cuartillas|hojas)\\b|\\b(novela|libro|tesis) (completo|completa|entero|entera)\\b|" +
        "\\b(escribe|escribeme|haz|hazme|crea|creame) (un|una) (libro|novela|tesis|sistema operativo)\\b")

    /** Los ligeros solo tienen la mitad de espacio para leer y contestar */
    private val PESADO_LIGERO = Regex("\\b(cien|\\d{3,}) (lineas|renglones)\\b|\\b([3-9]\\d\\d|\\d{4,}) palabras\\b|\\b([3-9]|\\d{2,}) (paginas|cuartillas|hojas)\\b|" +
        "\\b(haz|hazme|crea|creame|programa|programame|escribe|escribeme|genera|generame|quiero|disename) (toda |todo )?(una |un |mi )?(app|aplicacion|sistema|tienda|red social|plataforma|sitio|videojuego)\\b")
    /** El de 1.5B ni páginas ni juegos: se le van las cabras */
    private val PESADO_15 = Regex("\\b(haz|hazme|crea|creame|programa|programame|escribe|escribeme|genera|generame|quiero|disename) (un |una |mi )?(pagina|juego|portafolio|ensayo|cuento largo)\\b")

    /** ¿Es mucho para [q]? [texto] tal como lo escribiste. */
    fun muyPesado(texto: String, q: Qwen = Qwen.Q7): Boolean {
        val n = normalizar(texto)
        return texto.length > (if (q.ligero) 3500 else 9000) || PESADO.containsMatchIn(n) ||
            (q.ligero && PESADO_LIGERO.containsMatchIn(n)) || (q == Qwen.Q15 && PESADO_15.containsMatchIn(n))
    }
}
