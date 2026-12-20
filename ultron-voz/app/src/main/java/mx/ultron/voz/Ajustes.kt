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
    /** Una línea por contacto: nombre=5512345678 */
    var contactosTexto: String
        get() = s("contactos")
        set(v) = put("contactos", v)
    var historialJson: String
        get() = s("historial", "[]")
        set(v) = put("historial", v)
    /** Género de la voz de Gemini: "m" o "f" */
    var genero: String
        get() = s("genero", "m")
        set(v) = put("genero", v)
    /** Nombre de la voz de Gemini (Enceladus, Kore…) */
    var voz: String
        get() = s("voz_gemini", Voz.voces(genero).first().nombre)
        set(v) = put("voz_gemini", v)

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
