package mx.ultron.voz

import org.json.JSONObject

/** Fish Audio TTS. Llamar desde un hilo de fondo. */
object Fish {
    private const val URL_TTS = "https://api.fish.audio/v1/tts"
    private const val LIBRE = "s3-pro-free"
    private const val DE_PAGO = "s3-pro"
    const val CEL = " Mientras, uso la voz del celular."
    /** Tu cuenta de Fish no tiene saldo: por un rato ni se intenta el de pago */
    @Volatile private var sinSaldo = 0L

    /** Devuelve los bytes del mp3. GRATIS: solo s3-pro-free, que cuesta $0. PRO: s3-pro, el rápido, y si no se puede, s3-pro-free sin avisar. */
    @JvmOverloads fun hablar(key: String, codigo: String, texto: String, ligera: Boolean = false): ByteArray {
        var ligero = ligera      // la mitad de peso, y se sigue oyendo bien
        fun cuerpo(voz: String) = JSONObject()
            .put("text", texto)
            .put("reference_id", voz)
            .put("format", "mp3")
            .put("language", "es-MX")
            .apply { if (ligero) put("mp3_bitrate", 64) }
            .toString()
        /** Si Fish no acepta la ligera, va otra vez normal: la voz nunca se pierde por ahorrar */
        fun va(modelo: String, voz: String): Pair<Int, ByteArray> {
            val r = pedir(key, modelo, cuerpo(voz))
            if (!ligero || r.first !in listOf(400, 422)) return r
            ligero = false
            return pedir(key, modelo, cuerpo(voz))
        }
        val ya = System.currentTimeMillis()
        var (code, b) = if (Modulos.vozPro && ya > sinSaldo) va(DE_PAGO, codigo) else va(LIBRE, codigo)
        if (Modulos.vozPro && ya > sinSaldo && code !in 200..299 && code != 401) {
            if (code == 402) sinSaldo = ya + 30 * 60_000L
            val r = va(LIBRE, codigo); code = r.first; b = r.second
        }
        // Quitaron la voz de Ultron de Fish: sigue la de Gojo, para no quedarse callado
        if (code in listOf(400, 404, 422) && codigo == FISH_ULTRON) { val r = va(LIBRE, FISH_GOJO); code = r.first; b = r.second }
        if (code !in 200..299) throw Exception("Voz Fish: " + when (code) {      // sin lo que contestó Fish: no le dice nada a nadie
            401 -> "tu key no sirve (error 401). Ponla otra vez en Ajustes > KEYS."
            402 -> "tu cuenta de Fish no tiene saldo (error 402)."
            429 -> "llegaste al límite por ahora (error 429)."
            else -> "no hizo el audio (error $code)."
        } + CEL)
        if (b.size < 100) throw Exception("Voz Fish: el audio llegó vacío.$CEL")
        return b
    }

    private fun pedir(key: String, modelo: String, body: String) =
        Red.postBytes(URL_TTS, mapOf("Authorization" to "Bearer $key", "model" to modelo), body)
}
