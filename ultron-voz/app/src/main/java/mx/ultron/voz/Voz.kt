package mx.ultron.voz

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors

/** Voz de Ultron: voces de Gemini (TTS) con respaldo de TextToSpeech del celular. */
object Voz {
    const val CELULAR = "celular"
    val VOCES_GEMINI = listOf(
        "Fenrir", "Charon", "Orus", "Iapetus", "Algenib", "Alnilam", "Rasalgethi", "Schedar",
        "Sadaltager", "Enceladus", "Umbriel", "Algieba", "Achird", "Zubenelgenubi", "Puck",
        "Kore", "Zephyr", "Leda", "Aoede", "Callirrhoe", "Autonoe", "Despina", "Erinome",
        "Laomedeia", "Achernar", "Gacrux", "Pulcherrima", "Vindemiatrix", "Sadachbia", "Sulafat"
    )
    private const val INSTRUCCION = "Di esto en español mexicano, voz masculina grave, fría, calmada e intimidante como Ultron, sin leer esta instrucción:"

    private var tts: TextToSpeech? = null
    private var ttsListo = false
    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gen = 0
    @Volatile private var track: AudioTrack? = null
    private val oyentes = mutableListOf<(Boolean) -> Unit>()
    var hablando = false
        private set

    fun init(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { st ->
            if (st == TextToSpeech.SUCCESS) {
                configurarCelular()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { termino(id) }
                    @Deprecated("") override fun onError(id: String?) { termino(id) }
                })
                ttsListo = true
                for (f in alListo.toList()) f()
                alListo.clear()
            }
        }
    }

    private val alListo = mutableListOf<() -> Unit>()

    /** Corre f cuando el TextToSpeech del celular ya está listo */
    fun cuandoListo(f: () -> Unit) {
        if (ttsListo) f() else alListo.add(f)
    }

    /** Voces reales del celular en español */
    fun vocesEspanol(): List<Voice> =
        try { tts?.voices?.filter { it.locale.language == "es" }?.sortedBy { it.name } ?: emptyList() }
        catch (_: Exception) { emptyList() }

    /** Aplica la voz guardada (por nombre exacto), el tono y la velocidad */
    /** Nombre de la voz que de verdad quedó puesta (puede ser el respaldo) */
    var vozAplicada: String = ""
        private set

    fun configurarCelular() {
        val tt = tts ?: return
        val nombre = Ajustes.vozCelular
        val espanol = vocesEspanol()
        // 1) la voz pedida  2) si no existe, la primera en español (instaladas primero)  3) idioma es-MX
        val candidatas = listOfNotNull(espanol.firstOrNull { it.name == nombre }) +
            espanol.sortedBy { if (it.features?.contains("notInstalled") == true) 1 else 0 }
        vozAplicada = ""
        for (v in candidatas) {
            if (try { tt.setVoice(v) } catch (_: Exception) { TextToSpeech.ERROR } == TextToSpeech.SUCCESS) { vozAplicada = v.name; break }
        }
        if (vozAplicada.isEmpty()) { tt.language = Locale("es", "MX"); vozAplicada = tt.voice?.name ?: "es-MX" }
        // tono y velocidad siempre se aplican, aunque sea la voz de respaldo
        tt.setPitch(Ajustes.tono)
        tt.setSpeechRate(Ajustes.velocidad)
    }

    /** Prueba directa con la voz del celular (sin Gemini) */
    fun probarCelular(texto: String) {
        parar()
        val g = ++gen
        estado(true)
        celular(texto, g)
    }

    private fun termino(id: String?) {
        main.post { if (id == "u$gen") estado(false) }
    }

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
        estado(true)
        val voz = Ajustes.voz
        val key = Ajustes.keyGemini
        if (voz == CELULAR || key.isEmpty()) { celular(texto, g); return }
        val modelo = Ajustes.modeloTts
        hilo.execute {
            try {
                val (pcm, rate) = pedirAudioGemini(texto, voz, key, modelo)
                if (g == gen) reproducir(pcm, rate, g)
            } catch (e: Exception) {
                main.post { if (g == gen) celular(texto, g) }   // respaldo
            }
        }
    }

    fun parar() {
        gen++
        track?.let { try { it.pause(); it.flush() } catch (_: Exception) {} }
        tts?.stop()
        estado(false)
    }

    private fun celular(t: String, g: Int) {
        val tt = tts
        if (tt == null || !ttsListo) { estado(false); return }
        configurarCelular()
        tt.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u$g")
    }

    private fun pedirAudioGemini(texto: String, voz: String, key: String, modelo: String): Pair<ByteArray, Int> {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", "$INSTRUCCION $texto")))))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                    .put("prebuiltVoiceConfig", JSONObject().put("voiceName", voz)))))
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelo:generateContent"
        val (code, txt) = Red.post(url, mapOf("x-goog-api-key" to key), body.toString())
        if (code !in 200..299) throw Exception("TTS $code")
        val inline = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getJSONObject("inlineData")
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
