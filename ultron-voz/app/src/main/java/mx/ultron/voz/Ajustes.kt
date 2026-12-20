package mx.ultron.voz

import android.content.Context
import android.content.SharedPreferences

/** Todo se guarda en SharedPreferences del celular. Ninguna key va escrita en el código. */
object Ajustes {
    private lateinit var p: SharedPreferences

    fun init(ctx: Context) {
        if (!::p.isInitialized) p = ctx.applicationContext.getSharedPreferences("ultron", Context.MODE_PRIVATE)
    }

    private fun s(k: String, def: String = "") = p.getString(k, def) ?: def
    private fun put(k: String, v: String) = p.edit().putString(k, v).apply()

    var keyGroq: String
        get() = s("key_groq").trim()
        set(v) = put("key_groq", v.trim())
    var keyGemini: String
        get() = s("key_gemini").trim()
        set(v) = put("key_gemini", v.trim())
    /** groq | gemini | auto */
    var cerebro: String
        get() = s("cerebro", "auto")
        set(v) = put("cerebro", v)
    /** "celular" o el nombre de una voz de Gemini */
    var voz: String
        get() = s("voz", "Fenrir")
        set(v) = put("voz", v)
    var modeloTts: String
        get() = s("modelo_tts", "gemini-3.8-flash-lite-tts").ifBlank { "gemini-3.8-flash-lite-tts" }
        set(v) = put("modelo_tts", v.trim())
    /** Una línea por contacto: nombre=5512345678 */
    var contactosTexto: String
        get() = s("contactos")
        set(v) = put("contactos", v)
    var historialJson: String
        get() = s("historial", "[]")
        set(v) = put("historial", v)
    /** Género de la voz: "m" o "f". Cada género guarda su propio perfil, voz, tono y velocidad. */
    var genero: String
        get() = s("genero", "m")
        set(v) = put("genero", v)
    private fun g() = genero
    /** Nombre del perfil (ULTRON, Grave… o Personalizado) */
    var perfil: String
        get() = s("perfil_" + g(), if (g() == "f") "Asistente" else "ULTRON")
        set(v) = put("perfil_" + g(), v)
    /** Nombre exacto de la voz del celular (tts.voices) */
    var vozCelular: String
        get() = s("voz_" + g(), Perfiles.porNombre(perfil, g())?.voz ?: "")
        set(v) = put("voz_" + g(), v)
    /** Tono 0.5 a 2.0 (0.6 = grave tipo Ultron) */
    var tono: Float
        get() = p.getFloat("tono_" + g(), Perfiles.porNombre(perfil, g())?.tono ?: 1.0f)
        set(v) = p.edit().putFloat("tono_" + g(), v.coerceIn(0.5f, 2.0f)).apply()
    /** Velocidad 0.5 a 2.0 */
    var velocidad: Float
        get() = p.getFloat("velocidad_" + g(), Perfiles.porNombre(perfil, g())?.velocidad ?: 1.0f)
        set(v) = p.edit().putFloat("velocidad_" + g(), v.coerceIn(0.5f, 2.0f)).apply()

    var escuchaActiva: Boolean
        get() = p.getBoolean("escucha", true)
        set(v) = p.edit().putBoolean("escucha", v).apply()

    /** Contactos: nombre (normalizado) -> número solo dígitos */
    fun contactos(): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        for (linea in contactosTexto.lines()) {
            val partes = linea.split('=', ':')
            if (partes.size < 2) continue
            val nombre = normalizar(partes[0])
            val num = partes[1].filter { it.isDigit() }
            if (nombre.isNotEmpty() && num.length >= 10) m[nombre] = num
        }
        return m
    }
}
