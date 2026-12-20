package mx.ultron.voz

import org.json.JSONObject
import java.io.File

/** ElevenLabs: crear voz con tu audio, borrarla y hablar con ella. Llamar desde un hilo de fondo. */
object Eleven {
    private const val BASE = "https://api.elevenlabs.io/v1"
    const val MODELO = "eleven_flash_v2_5"

    private fun h(key: String) = mapOf("xi-api-key" to key)

    /** Sube el audio y devuelve el voice_id */
    fun crear(key: String, nombre: String, audio: File, nombreArchivo: String, mime: String): String {
        val limpio = nombreArchivo.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "voz.m4a" }
        val (code, txt) = Red.multipart("$BASE/voices/add", h(key),
            mapOf("name" to nombre),
            listOf(Triple("files", audio, limpio to mime)))
        if (code !in 200..299) throw Exception("ElevenLabs error $code: $txt")
        val id = try { JSONObject(txt).getString("voice_id") } catch (e: Exception) {
            throw Exception("ElevenLabs no devolvió voice_id: $txt")
        }
        return id
    }

    /** La borra en ElevenLabs. Si ya no existía allá (404) también cuenta como borrada. */
    fun borrar(key: String, id: String) {
        val (code, txt) = Red.delete("$BASE/voices/$id", h(key))
        if (code !in 200..299 && code != 404) throw Exception("ElevenLabs error $code: $txt")
    }

    /** Devuelve el mp3 */
    fun hablar(key: String, id: String, texto: String): ByteArray {
        val body = JSONObject()
            .put("text", texto)
            .put("model_id", MODELO)
            .put("language_code", "es")
            .put("voice_settings", JSONObject().put("stability", 0.5).put("similarity_boost", 0.8))
        val (code, b) = Red.postBytes("$BASE/text-to-speech/$id", h(key) + ("Accept" to "audio/mpeg"), body.toString())
        if (code !in 200..299) throw Exception("Voz ElevenLabs error $code: ${String(b, Charsets.UTF_8)}")
        if (b.size < 100) throw Exception("Voz ElevenLabs no devolvió audio: ${String(b, Charsets.UTF_8)}")
        return b
    }
}
