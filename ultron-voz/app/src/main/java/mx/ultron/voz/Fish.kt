package mx.ultron.voz

import org.json.JSONObject

/** Fish Audio TTS. Llamar desde un hilo de fondo. */
object Fish {
    private const val URL_TTS = "https://api.fish.audio/v1/tts"
    private const val MODELO = "s3-pro-free"
    private const val MODELO_RESPALDO = "s3-pro"

    /** Devuelve los bytes del mp3. Si s3-pro-free responde 402 o 429, reintenta una vez con s3-pro. */
    fun hablar(key: String, codigo: String, texto: String): ByteArray {
        val body = JSONObject()
            .put("text", texto)
            .put("reference_id", codigo)
            .put("format", "mp3")
            .put("language", "es-MX")
            .toString()
        var (code, b) = pedir(key, MODELO, body)
        if (code == 402 || code == 429) {
            val primero = "Voz Fish ($MODELO) error $code: ${String(b, Charsets.UTF_8)}"
            val r = pedir(key, MODELO_RESPALDO, body)
            code = r.first; b = r.second
            if (code !in 200..299) throw Exception("$primero\nVoz Fish ($MODELO_RESPALDO) error $code: ${String(b, Charsets.UTF_8)}")
        }
        if (code !in 200..299) throw Exception("Voz Fish error $code: ${String(b, Charsets.UTF_8)}")
        if (b.size < 100) throw Exception("Voz Fish no devolvió audio: ${String(b, Charsets.UTF_8)}")
        return b
    }

    private fun pedir(key: String, modelo: String, body: String) =
        Red.postBytes(URL_TTS, mapOf("Authorization" to "Bearer $key", "model" to modelo), body)
}
