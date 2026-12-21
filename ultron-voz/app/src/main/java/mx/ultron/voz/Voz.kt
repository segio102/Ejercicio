package mx.ultron.voz

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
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
 * Si Fish falla o no hay key: error real al chat y respaldo con la voz del sistema (no se queda callado).
 * Las frases fijas se guardan en caché por código de voz.
 */
object Voz {
    /** Frases que siempre son iguales: van a la caché */
    private val FIJAS = setOf(
        A_SUS_ORDENES, "Listo.", "Cancelado.", "No lo mandé.", "Mensaje enviado.",
        "Escucha activada.", "Me duermo. Di Ultron, despierta.", "Ultron en línea.", "No tienes esa app.",
        "Pausado.", "Reproduciendo.", "Siguiente canción.", "Canción anterior.",
        "No hay notificaciones nuevas.", "Llamando.", "Linterna prendida.", "Linterna apagada.", "Es hora."
    )
    private fun esFija(t: String) = t in FIJAS || Regex("^Abriendo [^.]{1,30}\\.$").matches(t)

    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gen = 0
    private var mp: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsListo = false
    private var avisoSinKey = false
    private val fin = HashMap<String, () -> Unit>()
    private val oyentes = mutableListOf<(Boolean) -> Unit>()
    var hablando = false
        private set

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
        limpiarMarkdown(t)
            .replace(Regex("\\[[^\\]]*\\]|\\{[^}]*\\}"), " ")
            .replace(Regex("[\\[\\]{}()<>*_#`~|\\\\]"), " ")
            .replace(Regex("[\\p{So}\\p{Cn}\\x{1F000}-\\x{1FFFF}\\x{2600}-\\x{27BF}\\x{FE0F}\\x{200D}]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * Llamar desde el hilo principal.
     * alTerminar: se llama cuando termina de hablar (o si no pudo), no si la interrumpen.
     */
    fun decir(texto: String, alTerminar: (() -> Unit)? = null) {
        parar()
        val g = ++gen
        val t = limpiar(texto)
        if (t.isBlank()) { alTerminar?.invoke(); return }
        val key = Ajustes.keyFish
        if (key.isEmpty()) {
            if (!avisoSinKey) { avisoSinKey = true; error("Voz Fish: no hay key de Fish Audio. Uso la voz del celular. Ponla en Ajustes > KEYS.") }
            sistema(t, g, alTerminar); return
        }
        val codigo = Ajustes.codigoFish
        val fija = esFija(t)
        estado(true)
        hilo.execute {
            try {
                val mp3 = audioFish(t, codigo, key, fija)
                main.post { if (g == gen) tocarMp3(mp3, g, t, alTerminar) }
            } catch (e: Exception) {
                main.post {
                    if (g != gen) return@post
                    error(e.message ?: "Voz Fish: error desconocido.")
                    sistema(t, g, alTerminar)
                }
            }
        }
    }

    fun parar() {
        gen++
        mp?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        mp = null
        try { tts?.stop() } catch (_: Exception) {}
        fin.clear()
        estado(false)
    }

    private fun error(msg: String) = Historial.agregar("assistant", msg, local = true)

    // ================= Caché =================
    private fun sha(t: String): String =
        MessageDigest.getInstance("SHA-1").digest(t.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun carpeta(vozKey: String) = File(Ajustes.ctx.filesDir, "voz_cache/" + sha(vozKey)).apply { mkdirs() }

    /** Al cambiar el código de voz de Fish: borra la caché del código anterior (la nueva se genera sola) */
    fun borrarCacheFish(codigo: String) { carpeta("f:$codigo").deleteRecursively() }

    // ================= Fish =================
    private fun audioFish(texto: String, codigo: String, key: String, fija: Boolean): File {
        val f = if (fija) File(carpeta("f:$codigo"), sha(texto) + ".mp3")
                else File(Ajustes.ctx.cacheDir, "ultima_voz.mp3")
        if (fija && f.length() > 100) return f
        val mp3 = Fish.hablar(key, codigo, texto)
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(mp3)
        tmp.renameTo(f)
        return f
    }

    /** Hilo principal */
    private fun tocarMp3(f: File, g: Int, texto: String, alTerminar: (() -> Unit)?) {
        val p = MediaPlayer()
        mp = p
        fun acabar() {
            if (mp === p) { mp = null; p.release() }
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
            if (mp === p) { mp = null; p.release() }
            error("Voz Fish: no pude reproducir el audio (${e.message}).")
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
                        error("Voz del celular no disponible.")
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
        if (m.speak(texto, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) terminar(id)
    }

    private fun terminar(id: String?) { fin.remove(id ?: return)?.invoke() }
}
