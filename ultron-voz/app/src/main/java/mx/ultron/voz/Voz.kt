package mx.ultron.voz

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors

/** Modelo de voz de Gemini: cámbialo solo aquí */
const val MODELO_VOZ = "gemini-3.8-flash-lite-tts"

/** La frase de Ultron cuando lo llamas y en PROBAR VOZ */
const val A_SUS_ORDENES = "A sus órdenes."

data class VozGemini(val nombre: String, val estilo: String, val genero: String)

/**
 * La voz de Ultron: Gemini TTS o una voz personalizada de ElevenLabs.
 * Las frases fijas se guardan en caché (una carpeta por voz) para no pedirlas cada vez.
 */
object Voz {
    val VOCES = listOf(
        // MASCULINAS
        VozGemini("Enceladus", "suave, la de ULTRON", "m"),
        VozGemini("Charon", "serio", "m"),
        VozGemini("Fenrir", "enérgico", "m"),
        VozGemini("Orus", "firme", "m"),
        VozGemini("Iapetus", "claro", "m"),
        VozGemini("Algenib", "rasposo", "m"),
        VozGemini("Alnilam", "firme", "m"),
        VozGemini("Rasalgethi", "informativo", "m"),
        VozGemini("Schedar", "parejo", "m"),
        VozGemini("Sadaltager", "experto", "m"),
        VozGemini("Puck", "animado", "m"),
        VozGemini("Umbriel", "relajado", "m"),
        VozGemini("Algieba", "terso", "m"),
        VozGemini("Achird", "amigable", "m"),
        VozGemini("Zubenelgenubi", "casual", "m"),
        // FEMENINAS
        VozGemini("Kore", "firme", "f"),
        VozGemini("Aoede", "ligera", "f"),
        VozGemini("Zephyr", "brillante", "f"),
        VozGemini("Leda", "juvenil", "f"),
        VozGemini("Callirrhoe", "tranquila", "f"),
        VozGemini("Autonoe", "brillante", "f"),
        VozGemini("Despina", "tersa", "f"),
        VozGemini("Erinome", "clara", "f"),
        VozGemini("Laomedeia", "animada", "f"),
        VozGemini("Achernar", "suave", "f"),
        VozGemini("Gacrux", "madura", "f"),
        VozGemini("Pulcherrima", "directa", "f"),
        VozGemini("Vindemiatrix", "amable", "f"),
        VozGemini("Sadachbia", "viva", "f"),
        VozGemini("Sulafat", "cálida", "f")
    )

    fun voces(genero: String) = VOCES.filter { it.genero == genero }

    /** Frases que siempre son iguales: van a la caché */
    private val FIJAS = setOf(
        A_SUS_ORDENES, "Listo.", "Atrás.", "Inicio.", "Cancelado.", "No lo mandé.", "Mensaje enviado.",
        "Escucha activada.", "Me duermo. Di Ultron, despierta.", "Ultron en línea.", "No tienes esa app.",
        "Revísalo y pica enviar.", "Pausado.", "Reproduciendo.", "Siguiente canción.", "Canción anterior.",
        "No hay notificaciones nuevas.", "Llamando."
    )
    private fun esFija(t: String) = t in FIJAS || Regex("^Abriendo [^.]{1,30}\\.$").matches(t)

    private fun instruccion(genero: String) =
        if (genero == "f") "Di esto en español mexicano, voz firme y calmada, sin leer esta instrucción:"
        else "Di esto en español mexicano, voz grave y calmada, sin leer esta instrucción:"

    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gen = 0
    @Volatile private var track: AudioTrack? = null
    private var mp: MediaPlayer? = null
    private var avisoSinKeyEleven = false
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

    /**
     * Llamar desde el hilo principal.
     * alTerminar: se llama cuando termina de hablar (o si falló la voz), no si la interrumpen.
     * vozProbar: para el botón PROBAR de una voz personalizada de la lista.
     */
    fun decir(texto: String, vozProbar: VozPropia? = null, alTerminar: (() -> Unit)? = null) {
        parar()
        val g = ++gen
        if (texto.isBlank()) { alTerminar?.invoke(); return }
        var propia = vozProbar ?: Ajustes.vozPropiaActual()
        val keyE = Ajustes.keyEleven
        if (propia != null && keyE.isEmpty()) {
            if (vozProbar != null || !avisoSinKeyEleven) {
                avisoSinKeyEleven = true
                error("No hay key de ElevenLabs. Uso la voz de Gemini (${Ajustes.voz}). Ponla en Ajustes > KEYS.")
            }
            propia = null
        }
        val keyG = Ajustes.keyGemini
        if (propia == null && keyG.isEmpty()) {
            error("Voz: no hay key de Gemini. Ponla en Ajustes > KEYS."); alTerminar?.invoke(); return
        }
        val vozG = Ajustes.voz
        val genero = Ajustes.genero
        val fija = esFija(texto.trim())
        estado(true)
        hilo.execute {
            try {
                if (propia != null) {
                    try {
                        val mp3 = audioEleven(texto.trim(), propia, keyE, fija)
                        if (g == gen) main.post { if (g == gen) tocarMp3(mp3, g, alTerminar) }
                        return@execute
                    } catch (e: Exception) {
                        if (keyG.isEmpty()) throw e
                        main.post { error((e.message ?: "Voz ElevenLabs falló.") + "\nUso la voz de Gemini.") }
                    }
                }
                val (pcm, rate) = audioGemini(texto.trim(), vozG, genero, keyG, fija)
                if (g == gen) reproducir(pcm, rate, g, alTerminar)
            } catch (e: Exception) {
                main.post {
                    if (g == gen) { estado(false); error(e.message ?: "Voz: error desconocido."); alTerminar?.invoke() }
                }
            }
        }
    }

    fun parar() {
        gen++
        track?.let { try { it.pause(); it.flush() } catch (_: Exception) {} }
        mp?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        mp = null
        estado(false)
    }

    private fun error(msg: String) = Historial.agregar("assistant", msg, local = true)

    // ================= Caché =================
    private fun sha(t: String): String =
        MessageDigest.getInstance("SHA-1").digest(t.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun carpeta(vozKey: String) = File(Ajustes.ctx.filesDir, "voz_cache/" + sha(vozKey)).apply { mkdirs() }

    /** Borra la caché de una voz personalizada (al borrarla) */
    fun borrarCache(id: String) { carpeta("e:$id").deleteRecursively() }

    // ================= ElevenLabs =================
    private fun audioEleven(texto: String, v: VozPropia, key: String, fija: Boolean): File {
        val f = if (fija) File(carpeta("e:${v.id}"), sha(texto) + ".mp3")
                else File(Ajustes.ctx.cacheDir, "ultima_voz.mp3")
        if (fija && f.length() > 100) return f
        val mp3 = Eleven.hablar(key, v.id, texto)
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(mp3)
        tmp.renameTo(f)
        return f
    }

    /** Hilo principal */
    private fun tocarMp3(f: File, g: Int, alTerminar: (() -> Unit)?) {
        val p = MediaPlayer()
        mp = p
        fun fin() {
            if (mp === p) { mp = null; p.release() }
            if (g == gen) { estado(false); alTerminar?.invoke() }
        }
        try {
            p.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            p.setDataSource(f.path)
            p.setOnCompletionListener { fin() }
            p.setOnErrorListener { _, _, _ -> fin(); true }
            p.prepare()
            p.start()
        } catch (e: Exception) {
            error("Voz ElevenLabs: no pude reproducir el audio (${e.message}).")
            fin()
        }
    }

    // ================= Gemini =================
    private fun audioGemini(texto: String, voz: String, genero: String, key: String, fija: Boolean): Pair<ByteArray, Int> {
        val dir = if (fija) carpeta("g:$voz") else null
        if (dir != null) {
            dir.listFiles()?.firstOrNull { it.name.startsWith(sha(texto) + "_") && it.length() > 100 }?.let { f ->
                val rate = f.name.substringAfter('_').substringBefore('.').toIntOrNull() ?: 24000
                return Pair(f.readBytes(), rate)
            }
        }
        val r = pedirAudio("${instruccion(genero)} $texto", voz, key)
        if (dir != null) {
            val f = File(dir, sha(texto) + "_" + r.second + ".pcm")
            val tmp = File(f.path + ".tmp")
            tmp.writeBytes(r.first)
            tmp.renameTo(f)
        }
        return r
    }

    private fun pedirAudio(texto: String, voz: String, key: String): Pair<ByteArray, Int> {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", texto)))))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                    .put("prebuiltVoiceConfig", JSONObject().put("voiceName", voz)))))
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$MODELO_VOZ:generateContent"
        val (code, txt) = Red.post(url, mapOf("x-goog-api-key" to key), body.toString())
        if (code !in 200..299) throw Exception("Voz Gemini error $code: $txt")
        val inline = try {
            JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getJSONObject("inlineData")
        } catch (e: Exception) { throw Exception("Voz Gemini no devolvió audio: $txt") }
        val datos = Base64.decode(inline.getString("data"), Base64.DEFAULT)
        val mime = inline.optString("mimeType").lowercase(Locale.ROOT)
        val rate = Regex("rate=(\\d+)").find(mime)?.groupValues?.get(1)?.toInt() ?: 24000
        return Pair(datos, rate)   // PCM 16 bits mono
    }

    /** Corre en el hilo de fondo */
    @Suppress("DEPRECATION")
    private fun reproducir(pcm: ByteArray, rate: Int, g: Int, alTerminar: (() -> Unit)?) {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val at = AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192), AudioTrack.MODE_STREAM)
        track = at
        try {
            at.play()
            var off = 0
            while (off < pcm.size && g == gen) {
                val n = at.write(pcm, off, minOf(8192, pcm.size - off))
                if (n <= 0) break
                off += n
            }
            val frames = pcm.size / 2
            val limite = System.currentTimeMillis() + frames * 1000L / rate + 1500
            while (g == gen && at.playbackHeadPosition < frames && System.currentTimeMillis() < limite) Thread.sleep(40)
        } catch (_: Exception) {
        } finally {
            try { at.stop() } catch (_: Exception) {}
            at.release()
            if (track === at) track = null
            main.post { if (g == gen) { estado(false); alTerminar?.invoke() } }
        }
    }
}
