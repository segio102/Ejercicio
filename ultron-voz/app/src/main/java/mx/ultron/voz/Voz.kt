package mx.ultron.voz

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors

/** Modelo de voz de Gemini: cámbialo solo aquí */
const val MODELO_VOZ = "gemini-3.8-flash-lite-tts"

data class VozGemini(val nombre: String, val estilo: String, val genero: String)

/** La voz de Ultron: solo Gemini TTS. Si falla, el error completo va al chat (sin voz del celular). */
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

    private fun instruccion(genero: String) =
        if (genero == "f") "Di esto en español mexicano, voz firme y calmada, sin leer esta instrucción:"
        else "Di esto en español mexicano, voz grave y calmada, sin leer esta instrucción:"

    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gen = 0
    @Volatile private var track: AudioTrack? = null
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

    /** Llamar desde el hilo principal. */
    fun decir(texto: String) {
        parar()
        val g = ++gen
        if (texto.isBlank()) return
        val key = Ajustes.keyGemini
        if (key.isEmpty()) { error("Voz: no hay key de Gemini. Ponla en Ajustes > KEYS."); return }
        val voz = Ajustes.voz
        val instr = instruccion(Ajustes.genero)
        estado(true)
        hilo.execute {
            try {
                val (pcm, rate) = pedirAudio("$instr $texto", voz, key)
                if (g == gen) reproducir(pcm, rate, g)
            } catch (e: Exception) {
                main.post { if (g == gen) { estado(false); error(e.message ?: "Voz: error desconocido.") } }
            }
        }
    }

    fun parar() {
        gen++
        track?.let { try { it.pause(); it.flush() } catch (_: Exception) {} }
        estado(false)
    }

    private fun error(msg: String) = Historial.agregar("assistant", msg, local = true)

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
    private fun reproducir(pcm: ByteArray, rate: Int, g: Int) {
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
            main.post { if (g == gen) estado(false) }
        }
    }
}
