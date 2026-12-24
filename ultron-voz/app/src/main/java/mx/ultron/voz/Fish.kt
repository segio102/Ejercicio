package mx.ultron.voz

import org.json.JSONObject

/** Fish Audio TTS. Llamar desde un hilo de fondo. */
object Fish {
    private const val URL_TTS = "https://api.fish.audio/v1/tts"
    private const val LIBRE = "s3-pro-free"
    private const val DE_PAGO = "s3-pro"
    /** Tu cuenta de Fish no tiene saldo: por un rato ni se intenta el de pago */
    @Volatile private var sinSaldo = 0L

    /** Devuelve los bytes del mp3. GRATIS: solo s3-pro-free, que cuesta $0. PRO: s3-pro, el rápido, y si no se puede, s3-pro-free sin avisar. */
    fun hablar(key: String, codigo: String, texto: String): ByteArray {
        fun cuerpo(voz: String) = JSONObject()
            .put("text", texto)
            .put("reference_id", voz)
            .put("format", "mp3")
            .put("language", "es-MX")
            .toString()
        val ya = System.currentTimeMillis()
        var (code, b) = if (Modulos.vozPro && ya > sinSaldo) pedir(key, DE_PAGO, cuerpo(codigo)) else pedir(key, LIBRE, cuerpo(codigo))
        if (Modulos.vozPro && ya > sinSaldo && code !in 200..299 && code != 401) {
            if (code == 402) sinSaldo = ya + 30 * 60_000L
            val r = pedir(key, LIBRE, cuerpo(codigo)); code = r.first; b = r.second
        }
        // Quitaron la voz de Ultron de Fish: sigue la de Gojo, para no quedarse callado
        if (code in listOf(400, 404, 422) && codigo == FISH_ULTRON) { val r = pedir(key, LIBRE, cuerpo(FISH_GOJO)); code = r.first; b = r.second }
        if (code !in 200..299) throw Exception("Voz Fish error $code: ${String(b, Charsets.UTF_8)}")
        if (b.size < 100) throw Exception("Voz Fish no devolvió audio: ${String(b, Charsets.UTF_8)}")
        return b
    }

    private fun pedir(key: String, modelo: String, body: String) =
        Red.postBytes(URL_TTS, mapOf("Authorization" to "Bearer $key", "model" to modelo), body)
}
