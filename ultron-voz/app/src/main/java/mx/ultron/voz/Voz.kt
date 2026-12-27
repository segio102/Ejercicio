package mx.ultron.voz

import android.app.Activity
import android.app.Application
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors

/** La frase de Ultron cuando lo llamas y en PROBAR VOZ */
const val A_SUS_ORDENES = "A sus órdenes."

/**
 * La voz de Ultron: solo Fish Audio. A Fish se le manda SOLO el texto que va a sonar, limpio.
 * Si Fish falla o no hay key: aviso al chat (la causa, en Ajustes > KEYS) y respaldo con la voz del sistema (no se queda callado).
 * Cada respuesta es un mp3 NUEVO con nombre único (ultron_<hora>.mp3) y un MediaPlayer nuevo;
 * el mp3 se borra al terminar. Solo "A sus órdenes" y "No te escuché bien, repítemelo" van en caché (una por código de voz).
 */
object Voz {
    /** Lo único que va en caché */
    private fun esFija(t: String) = t == A_SUS_ORDENES || t == Platica.NO_TE_OI

    private val hilo = Executors.newCachedThreadPool()   // una respuesta nueva no espera a la anterior
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gen = 0
    private var mp: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsListo = false
    /** "No tengo internet… aquí está escrito" sale una sola vez hasta que regrese el internet */
    private var avisoSinRed = false
    /** "Tu cel no tiene voz instalada" sale una sola vez hasta que cierres y abras ULTRON (con la escucha prendida, el proceso no se muere) */
    private var avisoSinVoz = false
    private fun alReabrir() {
        val app = Ajustes.ctx.applicationContext as? Application ?: return
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, b: Bundle?) { if (a is MainActivity && b == null) { avisoSinVoz = false; app.unregisterActivityLifecycleCallbacks(this) } }
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }
    private val fin = HashMap<String, () -> Unit>()
    private val oyentes = mutableListOf<(Boolean) -> Unit>()
    var hablando = false
        private set
    /** Cuántas letras tiene lo que está diciendo */
    var letras = 0
        private set
    /** ¿De verdad está saliendo sonido? [hablando] también es mientras llega el audio. */
    val suena get() = try { mp?.isPlaying == true || tts?.isSpeaking == true } catch (_: Exception) { false }

    /** Escucha cuándo empieza y termina de hablar (el servicio pausa el micrófono). */
    fun oyente(f: (Boolean) -> Unit) { oyentes.add(f) }
    fun quitarOyente(f: (Boolean) -> Unit) { oyentes.remove(f) }
    private fun estado(b: Boolean) {
        if (hablando == b) return
        hablando = b
        for (f in oyentes.toList()) f(b)
    }

    /** Sin markdown, sin *, sin emojis, sin corchetes: solo lo que va a sonar */
    fun limpiar(t: String): String =
        limpiarMarkdown(Enlaces.hablado(t))
            .replace(Regex("\\[[^\\]]*\\]|\\{[^}]*\\}"), " ")
            .replace(Regex("[\\[\\]{}()<>*_#`~|\\\\]"), " ")
            .replace(Regex("[\\p{So}\\p{Cn}\\x{1F000}-\\x{1FFFF}\\x{2600}-\\x{27BF}\\x{FE0F}\\x{200D}]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * Llamar desde el hilo principal.
     * alTerminar: se llama cuando termina de hablar (o si no pudo), no si la interrumpen.
     */
    fun decir(texto: String, alTerminar: (() -> Unit)? = null) = decir(texto, false, alTerminar)
    /** Lo que sale de tu pantalla, tus mensajes o tu calendario: siempre con la voz del cel, para que no salga a internet. En el chat va con agregarEfimero. */
    fun decirAqui(texto: String, alTerminar: (() -> Unit)? = null) = decir(texto, true, alTerminar)
    private fun decir(texto: String, aqui: Boolean, alTerminar: (() -> Unit)?) {
        parar()
        val g = ++gen
        val t = limpiar(if (Platica.activa) Hablado.simbolos(texto) else texto)
        letras = t.length
        if (t.isBlank()) { alTerminar?.invoke(); return }
        val key = Ajustes.keyFish
        val servidor = key.isEmpty() && Servidor.hay
        // No instalaste la voz de Ultron, no hay key, o en GRATIS ya sonaron los 5 audios de hoy: la voz del celular, sin avisar
        if (aqui || !Modulos.voz || (key.isEmpty() && !servidor) || (servidor && AhorroDatos.on) || (!esFija(t) && !Plan.hayAudio)) {
            sistema(t, g, alTerminar); return
        }
        // Sin internet ni se intenta Fish: directo la voz del celular (no se queda callado ni espera)
        if (!hayInternet()) {
            if (!avisoSinRed) { avisoSinRed = true; if (t != limpiar(SIN_INTERNET)) error(SIN_INTERNET_VOZ) }
            sistema(t, g, alTerminar); return
        }
        val codigo = Ajustes.codigoFish
        val fija = esFija(t)
        Log.d("ULTRON", "Hablando: ${t.length} letras")
        borrarAudiosViejos()
        estado(true)   // silencio mientras llega el audio nuevo: nunca se toca el anterior
        hilo.execute {
            var intento = 0
            while (true) {
                try {
                    val mp3 = audioFish(t, codigo, key, fija)
                    avisoSinRed = false
                    if (!fija) Plan.audio()
                    main.post {
                        if (g == gen) tocarMp3(mp3, g, t, fija, alTerminar)
                        else if (!fija) mp3.delete()      // llegó tarde: ya pediste otra cosa
                    }
                    return@execute
                } catch (e: Exception) {
                    val red = sinInternet(e)
                    // Sin internet: reintenta Fish una sola vez
                    if (red && intento == 0 && g == gen) { intento++; Log.w("ULTRON", "Fish sin internet, reintento: ${e.javaClass.simpleName}"); Thread.sleep(1200); continue }
                    // Sin lo demás que diga el error: podría traer la key
                    val falla = e.message?.takeIf { it.startsWith("Voz Fish") }?.removePrefix("Voz Fish: ")?.removeSuffix(Fish.CEL)
                    Log.e("ULTRON", "Fish falló: ${falla?.take(60) ?: e.javaClass.simpleName}")
                    main.post {
                        if (g != gen) return@post
                        // El texto ya está en el chat; nunca se queda callado: voz del celular
                        if (red) { if (!avisoSinRed && t != limpiar(SIN_INTERNET)) error(SIN_INTERNET_VOZ); avisoSinRed = true }
                        else if (!servidor) { Fallas.causa(NOMBRE, falla ?: "no llegó el audio"); error(Fallas.conKey(NO_VOZ, falla.orEmpty()) + Fish.CEL) }
                        sistema(t, g, alTerminar)
                    }
                    return@execute
                }
            }
        }
    }

    fun parar() {
        gen++
        soltarPlayer()
        try { tts?.stop() } catch (_: Exception) {}
        fin.clear()
        estado(false)
    }

    /** stop, reset y release del MediaPlayer anterior */
    private fun soltarPlayer() {
        val p = mp ?: return
        mp = null
        try { p.stop() } catch (_: Exception) {}
        try { p.reset() } catch (_: Exception) {}
        p.release()
    }

    /** Borra los mp3 de respuestas anteriores que quedaron (interrumpidas) */
    private fun borrarAudiosViejos() {
        Ajustes.ctx.cacheDir.listFiles()?.filter { it.name.startsWith("ultron_") || it.name.startsWith("ultima_voz") }?.forEach { it.delete() }
    }

    private const val NOMBRE = "Fish Audio"      // como se llama en Ajustes > KEYS: ahí queda la causa
    private const val NO_VOZ = "No pude usar mi voz ahorita."
    /** Una vez basta: no se repite el mismo aviso */
    private fun error(msg: String) { if (Historial.todos().lastOrNull()?.texto != msg) Historial.agregar("assistant", msg, local = true) }

    // ================= Caché =================
    private fun sha(t: String): String =
        MessageDigest.getInstance("SHA-1").digest(t.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun carpeta(vozKey: String) = File(Ajustes.ctx.filesDir, "voz_cache/" + sha(vozKey)).apply { mkdirs() }

    /** Al cambiar el código de voz de Fish: borra la caché del código anterior (la nueva se genera sola) */
    fun borrarCacheFish(codigo: String) { carpeta("f:$codigo").deleteRecursively(); carpeta("f64:$codigo").deleteRecursively() }

    // ================= Fish =================
    private fun audioFish(texto: String, codigo: String, key: String, fija: Boolean): File {
        if (fija) {
            val normal = File(carpeta("f:$codigo"), sha(texto) + ".mp3")
            if (normal.length() > 100) return normal      // ya está en el cel: no gasta datos
            // La ligera se guarda aparte: al apagar el ahorro vuelve a sonar la normal
            val f = if (AhorroDatos.on) File(carpeta("f64:$codigo"), sha(texto) + ".mp3") else normal
            if (f.length() > 100) return f
            val tmp = File(f.path + ".tmp")
            tmp.writeBytes(audio(key, codigo, texto))
            tmp.renameTo(f)
            return f
        }
        // Respuesta normal: siempre audio nuevo con nombre único, sin caché
        val f = File(Ajustes.ctx.cacheDir, "ultron_${System.currentTimeMillis()}.mp3")
        f.writeBytes(audio(key, codigo, texto))
        return f
    }
    /** Con tu key de Fish, o por el servidor de tu plan */
    private fun audio(key: String, codigo: String, texto: String) = if (key.isEmpty()) Servidor.voz(texto, codigo) else Fish.hablar(key, codigo, texto, AhorroDatos.on).also { Fallas.bien(NOMBRE) }

    /** Hilo principal */
    private fun tocarMp3(f: File, g: Int, texto: String, fija: Boolean, alTerminar: (() -> Unit)?) {
        soltarPlayer()
        val p = MediaPlayer()   // uno nuevo cada vez
        mp = p
        fun acabar() {
            if (mp === p) soltarPlayer()
            if (!fija) f.delete()   // ya sonó: se borra
            if (g == gen) { estado(false); alTerminar?.invoke() }
        }
        try {
            p.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            p.setDataSource(f.path)
            p.setOnCompletionListener { acabar() }
            p.setOnErrorListener { _, _, _ -> acabar(); true }
            p.prepare()
            p.start()
        } catch (e: Exception) {
            if (mp === p) soltarPlayer()
            if (!fija) f.delete()
            error("Tu cel no pudo tocar mi audio.${Fish.CEL}")
            sistema(texto, g, alTerminar)
        }
    }

    // ================= Respaldo: voz del sistema =================
    private fun sistema(texto: String, g: Int, alTerminar: (() -> Unit)?) {
        estado(true)
        val motor = tts
        if (motor != null && ttsListo) { hablarSistema(motor, texto, g, alTerminar); return }
        if (motor == null) {
            tts = TextToSpeech(Ajustes.ctx) { st ->
                main.post {
                    ttsListo = st == TextToSpeech.SUCCESS
                    val m = tts
                    if (!ttsListo || m == null) {
                        tts = null; try { m?.shutdown() } catch (_: Exception) { }      // no arrancó: la próxima vez se intenta de cero, sin quedarse esperándola
                        val primera = !avisoSinVoz
                        if (primera) { avisoSinVoz = true; alReabrir(); error("Tu cel no tiene voz instalada. Instala el motor de voz de Google y le seguimos: mientras, te escribo.") }
                        if (primera && Sistema.appVisible) android.widget.Toast.makeText(Ajustes.ctx, "Tu cel no tiene voz instalada.", android.widget.Toast.LENGTH_LONG).show()
                        if (g == gen) { estado(false); alTerminar?.invoke() }
                        if (!Sistema.appVisible) Sistema.notificar(Ajustes.ctx, "ULTRON", texto)
                        return@post
                    }
                    m.language = Locale("es", "MX")
                    m.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) { main.post { terminar(id) } }
                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) { main.post { terminar(id) } }
                    })
                    if (g == gen) hablarSistema(m, texto, g, alTerminar)
                }
            }
        } else {
            // Todavía arrancando: lo intenta en un momento
            main.postDelayed({ if (g == gen) sistema(texto, g, alTerminar) }, 400)
        }
    }

    private fun hablarSistema(m: TextToSpeech, texto: String, g: Int, alTerminar: (() -> Unit)?) {
        val id = "u$g"
        fin[id] = { if (g == gen) { estado(false); alTerminar?.invoke() } }
        // Más de 4000 letras de un jalón y Android no dice nada: van en fila, y termina con la última
        val l = trozos(texto)
        for ((i, x) in l.withIndex())
            if (m.speak(x, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, if (i == l.lastIndex) id else "$id-$i") != TextToSpeech.SUCCESS) { terminar(id); return }
    }

    /** Cortado donde acaba una frase, o al menos una palabra */
    private fun trozos(texto: String): List<String> {
        val max = minOf(TextToSpeech.getMaxSpeechInputLength(), 4000) - 100
        val l = ArrayList<String>(); var t = texto
        while (t.length > max) {
            val k = t.take(max)
            val c = (k.lastIndexOf(". ") + 1).takeIf { it > max / 2 } ?: k.lastIndexOf(' ').takeIf { it > 0 } ?: max
            l.add(t.take(c)); t = t.drop(c).trim()
        }
        l.add(t)
        return l
    }

    private fun terminar(id: String?) { fin.remove(id ?: return)?.invoke() }
}
