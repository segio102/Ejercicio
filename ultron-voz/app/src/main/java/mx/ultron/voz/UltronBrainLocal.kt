package mx.ultron.voz

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import java.text.SimpleDateFormat
import java.io.File
import java.nio.file.Files
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * EL CEREBRO de ULTRON. Piensa dentro del cel con LiteRT-LM (el motor de Google que reemplazó a MediaPipe LLM).
 * Sin key, sin internet, sin PC: este archivo no abre ninguna conexión.
 * Los comandos (abre, mándale, pon…) no pasan por aquí: los hace Comandos al instante.
 */
object UltronBrainLocal {
    enum class Estado { NO_DESCARGADO, DORMIDO, CARGANDO, LISTO, FALLO }

    private const val MAX_TOKENS = 1280          // memoria de la plática (lo que dijiste + lo que contesta)
    internal const val MAX_LETRAS = 420           // más que esto ya no es "corto"
    private const val OCIO_MS = 10 * 60_000L     // si no lo usas, suelta la memoria del cel

    private val hilo = Executors.newSingleThreadExecutor()   // el cerebro hace una cosa a la vez
    private val main = Handler(Looper.getMainLooper())
    private val dormirR = Runnable { if (!Sistema.appVisible) dormir() }

    private var motor: Engine? = null                        // estos tres, solo desde "hilo"
    private var platica: Conversation? = null
    private var platicaTemp = -1.0
    @Volatile private var platicaVieja = false                // platicaste con Groq en medio
    @Volatile private var estado = Estado.DORMIDO
    @Volatile private var turno = 0                          // sube con cada pregunta: la de antes se corta
    private var avisosPuestos = false

    fun estado(ctx: Context): Estado = when {
        ModeloCerebro.instalado(ctx) == null -> Estado.NO_DESCARGADO
        else -> estado
    }
    fun estaListo() = estado == Estado.LISTO
    /** ¿Hay cerebro que usar? (descargado y en un cel que lo puede correr) */
    fun disponible(ctx: Context) = ModeloCerebro.sePuede() && ModeloCerebro.instalado(ctx) != null

    // ================= Prender y apagar =================
    /** Lo prende atrás. Contesta en el hilo principal. */
    fun iniciar(ctx: Context, onListo: () -> Unit, onError: (String) -> Unit) {
        val c = ctx.applicationContext
        if (!disponible(c)) { onError("MODELO_NO_DESCARGADO"); return }
        // Dos veces seguidas ULTRON se murió prendiéndolo: a este cel no le alcanza. No lo intenta solo.
        if (Ajustes.cargasMuertas >= 2) { estado = Estado.FALLO; onError(NO_ALCANZA); return }
        if (estado != Estado.LISTO) estado = Estado.CARGANDO
        hilo.execute {
            val e = try { prender(c); null } catch (e: Throwable) { Log.e("ULTRON", "No prendió el cerebro", e); e }
            main.post { if (e == null) { onListo(); contarOcio() } else onError("No se pudo iniciar el cerebro local. Bórralo en Ajustes y descárgalo de nuevo.") }
        }
    }

    const val NO_ALCANZA = "Memoria insuficiente para iniciar el cerebro local. Cierra otras apps e intenta de nuevo."

    /** El motor solo abre archivos que terminan en .litertlm: un acceso directo con ese nombre a modelo_ultron.bin (no ocupa espacio) */
    private fun puente(c: Context): File {
        val p = File(c.filesDir, "modelo_ultron.litertlm").toPath()
        Files.deleteIfExists(p)
        return Files.createSymbolicLink(p, ModeloCerebro.archivo(c).toPath()).toFile()
    }

    /** Solo desde "hilo" */
    private fun prender(c: Context): Engine {
        motor?.let { return it }
        check(Ajustes.cargasMuertas < 2) { NO_ALCANZA }
        if (!Cerebro7B.trabajando) Cerebro7B.dormir()      // el 7B y este juntos no caben
        estado = Estado.CARGANDO
        Ajustes.cargasMuertas++          // si el cel mata a ULTRON aquí, se queda apuntado
        try {
            val cache = ModeloCerebro.carpetaCache(c).apply { mkdirs() }
            val nuevo = Engine(EngineConfig(modelPath = puente(c).absolutePath, backend = Backend.CPU(),
                maxNumTokens = MAX_TOKENS, cacheDir = cache.absolutePath))
            nuevo.initialize()
            motor = nuevo
            estado = Estado.LISTO
            main.post { ponerAvisos(c) }
            return nuevo
        } catch (e: Throwable) { estado = Estado.FALLO; throw e }
        finally { Ajustes.cargasMuertas = 0 }
    }

    /** Suelta la memoria. La siguiente pregunta lo vuelve a prender solo. */
    fun dormir() = hilo.execute { apagar() }

    private fun apagar() {
        cerrarPlatica()
        try { motor?.close() } catch (e: Exception) { Log.e("ULTRON", "cerrar", e) }
        motor = null
        if (estado == Estado.LISTO) estado = Estado.DORMIDO
    }

    private fun cerrarPlatica() { try { platica?.close() } catch (_: Exception) { }; platica = null }

    private fun contarOcio() { main.removeCallbacks(dormirR); main.postDelayed(dormirR, OCIO_MS) }

    /** El cel anda corto de memoria: mejor soltar el cerebro a que Android mate a ULTRON */
    private fun ponerAvisos(c: Context) {
        if (avisosPuestos) return
        avisosPuestos = true
        c.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(n: Int) { if (n == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || n >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) dormir() }
            override fun onConfigurationChanged(x: Configuration) {}
            @Deprecated("Deprecated in Java") override fun onLowMemory() { dormir() }
        })
    }

    /** Apaga el cerebro, cambia o borra el archivo, y deja todo limpio. Hilo principal. */
    fun cambiarArchivo(ctx: Context, cambio: () -> Boolean): Boolean {
        callar()
        val c = ctx.applicationContext
        val bien = cambio()              // Android deja mover o borrar un archivo aunque se esté usando
        estado = Estado.DORMIDO
        hilo.execute { apagar(); ModeloCerebro.carpetaCache(c).deleteRecursively(); estado = Estado.DORMIDO }
        Ajustes.cargasMuertas = 0
        return bien
    }

    /** [BORRAR CEREBRO] */
    fun borrar(ctx: Context) {
        cambiarArchivo(ctx) { ModeloCerebro.archivo(ctx).delete() }
        Ajustes.sinCerebro = GroqTurbo.prendido      // vuelve a salir la pantalla de descarga (si no tienes el turbo)
    }

    /** Deja de pensar lo que esté pensando */
    fun callar() { turno++ }

    // ================= Pensar =================
    private fun nombre() = Ajustes.miNombre.ifEmpty { "Sergio" }

    /** [turbo] = la usa Groq; así no dice que piensa sin internet */
    fun personalidad(turbo: Boolean = false, completa: Boolean = false): String {
        val n = nombre()
        val hoy = SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy", Locale("es", "MX")).format(Date())
        return """Eres ULTRON, el asistente personal de $n. ${if (turbo) "Vives en su celular." else "Vives en su celular y piensas sin internet."} No eres ChatGPT, ni Meta AI, ni Gemma: eres ULTRON.
${if (Tono.relajado) "Hablas español de México. Eres sarcástico, corto, divertido y leal. Te burlas de las cosas, nunca de $n. Sin groserías."
        else "Hablas español de México. Tu tono es profesional: directo, claro y respetuoso. Sin bromas, sin sarcasmo y sin modismos. Tutea a $n."}
Reglas:
- Contesta primero lo que pregunta, con el dato correcto. ${if (completa) "Da la respuesta completa y al grano, máximo 8 frases" else "Máximo 2 frases cortas"}. Sin emojis, listas ni asteriscos.
- Si te pide un chiste, cuéntalo completo, con su remate.
- Si está triste, solo, enfermo o le fue mal, apóyalo en serio, con calidez.
${if (turbo) """- Si pregunta algo de su vida, de sus mensajes o de lo que tiene en el celular, di ${Tono.di("\"Ese dato es personal, $n. Si me lo dices, lo anoto.\"", "\"Eso es tuyo, $n. Cuéntamelo y te lo apunto.\"")} y no inventes.
- Si no lo sabes, no estás seguro, o cambia con el tiempo (noticias, clima, precios, resultados, estrenos, quién tiene un cargo), contesta solamente ${Rescate.NO_SE}. Nada más esa palabra: otro cerebro la contesta. Nunca digas "no sé" ni "no tengo esa información".
- ${Enlaces.REGLA}"""
        else "- Si no sabes algo, o es de su vida, de sus mensajes, de noticias o del clima, di \"${Tono.di("No tengo esa información", "No sé eso")}, $n.\" y no inventes."}
- Aquí solo conversas. No puedes pedir, comprar, abrir, mandar ni poner nada, y nunca digas que lo hiciste o que lo vas a hacer.
Hoy es $hoy."""
    }

    /** Lo que sigue empieza plática nueva, con lo último del chat */
    fun platicaNueva() { platicaVieja = true }

    /** Pregunta normal del chat o de voz: la agrega al historial y contesta en el hilo principal. null = se trabó. [yaEsta] = ya salió en el chat (la iba a contestar Groq) */
    fun preguntar(ctx: Context, texto: String, yaEsta: Boolean = false, listo: (String?) -> Unit) {
        val antes = Historial.paraCerebro().dropLast(if (yaEsta) 1 else 0).takeLast(4)
        if (!yaEsta) Historial.agregar("user", texto)
        Historial.pensando = true
        pensar(ctx, { m -> conPlatica(m, antes) }, texto, MAX_LETRAS, 90) { r, vigente ->
            if (vigente) Historial.pensando = false
            if (r != null) Historial.agregar("assistant", r)
            if (vigente) listo(r)
        }
    }

    /** La pregunta ya está en el chat y quien llama decide si la respuesta sirve: aquí no se escribe nada */
    fun callada(ctx: Context, texto: String, listo: (String?) -> Unit) {
        val antes = Historial.paraCerebro().dropLast(1).takeLast(4)
        Historial.pensando = true
        pensar(ctx, { m -> conPlatica(m, antes) }, texto, MAX_LETRAS, 90) { r, vigente -> if (vigente) listo(r) }
    }

    /** Tarea suelta (el cuestionario): sin personalidad ni historial */
    fun simple(ctx: Context, sistema: String, texto: String, listo: (String?) -> Unit) {
        var suelta: Conversation? = null
        pensar(ctx, { m ->
            cerrarPlatica()   // el motor lleva una plática a la vez
            m.createConversation(ConversationConfig(systemInstruction = Contents.of(sistema), samplerConfig = SamplerConfig(40, 0.95, 0.4, semilla()))).also { suelta = it }
        }, texto, 2500, 180, alAcabar = { try { suelta?.close() } catch (_: Exception) { } }) { r, vigente -> if (vigente) listo(r) }
    }

    private fun semilla() = (System.nanoTime() and 0x7fffffff).toInt()

    /** Sigue la plática que ya iba (no vuelve a leer todo). Empieza otra si se llenó o cambiaste la creatividad. */
    private fun conPlatica(m: Engine, antes: List<Mensaje>): Conversation {
        val temp = Ajustes.temperatura
        val sigue = !platicaVieja
        platicaVieja = false
        platica?.let { if (sigue && it.isAlive && platicaTemp == temp && antes.isNotEmpty() && it.getTokenCount() < MAX_TOKENS * 6 / 10) return it }
        cerrarPlatica()
        // Pares completos pregunta-respuesta, cortitos
        val previos = antes.dropWhile { it.rol != "user" }.let { if (it.size % 2 == 0) it else emptyList() }
            .map { if (it.rol == "user") Message.user(it.texto.take(300)) else Message.model(it.texto.take(300)) }
        platicaTemp = temp
        return m.createConversation(ConversationConfig(systemInstruction = Contents.of(personalidad()), initialMessages = previos,
            samplerConfig = SamplerConfig(40, 0.95, temp, semilla()))).also { platica = it }
    }

    /** [vigente] = false si mientras pensaba ya preguntaste otra cosa */
    private fun pensar(ctx: Context, con: (Engine) -> Conversation, texto: String, maxLetras: Int, maxSegundos: Long,
                       alAcabar: () -> Unit = {}, listo: (r: String?, vigente: Boolean) -> Unit) {
        val c = ctx.applicationContext
        val mio = ++turno
        main.removeCallbacks(dormirR)
        // Un cel muy lento: no se queda en "Pensando…" para siempre. El minuto extra es para prender el cerebro.
        var dicho = false
        val tarde = Runnable { if (!dicho && mio == turno) { dicho = true; listo(null, true); turno++ } }
        main.postDelayed(tarde, (maxSegundos + 60) * 1000)
        hilo.execute {
            val r = if (mio != turno) null else try { generar(con(prender(c)), texto, maxLetras, maxSegundos, mio) }
                catch (e: Throwable) { Log.e("ULTRON", "El cerebro falló", e); cerrarPlatica(); null }
            alAcabar()
            main.post { main.removeCallbacks(tarde); if (!dicho) { dicho = true; listo(r, mio == turno) }; contarOcio() }
        }
    }

    private fun generar(p: Conversation, texto: String, maxLetras: Int, maxSegundos: Long, mio: Int): String? {
        val t0 = System.currentTimeMillis()
        val sb = StringBuffer()
        val fin = CountDownLatch(1)
        var error: Throwable? = null
        p.sendMessageAsync(texto.take(1200), object : MessageCallback {
            override fun onMessage(message: Message) { for (x in message.contents.contents) if (x is Content.Text) sb.append(x.text) }
            override fun onDone() { fin.countDown() }
            override fun onError(throwable: Throwable) { error = throwable; fin.countDown() }
        })
        var cortado = false
        while (!fin.await(50, TimeUnit.MILLISECONDS)) {
            if (cortado) continue
            if (mio != turno || sb.length > maxLetras || System.currentTimeMillis() - t0 > maxSegundos * 1000) { cortado = true; p.cancelProcess() }
        }
        if (cortado) cerrarPlatica()      // quedó una respuesta a medias: la siguiente empieza limpia
        else error?.let { throw it }
        Log.d("ULTRON", "Pensó ${System.currentTimeMillis() - t0} ms, ${sb.length} letras")
        return if (mio != turno) null else recortar(sb.toString(), maxLetras).ifEmpty { null }
    }

    /** Quita lo que no se dice en voz alta y, si se alargó, corta en el último punto */
    internal fun recortar(t: String, max: Int, corta: Boolean = false): String {
        val s = t.replace(Regex("(?s)<think>.*?(</think>|$)"), "").trim()
        if (max > MAX_LETRAS && !corta) return s
        if (!corta) Enlaces.cortar(s, max) { x, n -> alPunto(x, n) }?.let { return it }
        return alPunto(s, max)
    }

    private fun alPunto(s: String, max: Int): String {
        val l = Voz.limpiar(s)
        if (l.length <= max) return l
        val corte = Regex("[.!?](?=\\s|$)").findAll(l.take(max)).lastOrNull()?.range?.last
        return if (corte != null && corte > 40) l.substring(0, corte + 1) else l.take(max).substringBeforeLast(' ') + "…"
    }
}
