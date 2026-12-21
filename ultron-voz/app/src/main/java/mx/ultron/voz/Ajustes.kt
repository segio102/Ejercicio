package mx.ultron.voz

import android.content.Context
import android.content.SharedPreferences

/** Voz de Gojo en Fish Audio (reference_id por defecto) */
const val FISH_CODIGO_DEFAULT = "4659ee01c0be46dfa77e4148a7c3607d"

/** Todo se guarda en SharedPreferences del celular. Ninguna key va escrita en el código. */
object Ajustes {
    private lateinit var p: SharedPreferences
    lateinit var ctx: Context
        private set

    fun init(c: Context) {
        if (!::p.isInitialized) {
            ctx = c.applicationContext
            p = ctx.getSharedPreferences("ultron", Context.MODE_PRIVATE)
            quitarElevenLabs()
        }
    }

    /** Una sola vez: borra todo lo de ElevenLabs. Si usabas una voz personalizada, pasa a Gojo (Fish). */
    private fun quitarElevenLabs() {
        if (!p.contains("key_eleven") && !p.contains("voces_propias") && !p.contains("voz_propia")) return
        p.edit().remove("key_eleven").remove("voces_propias").remove("voz_propia").putBoolean("usar_fish", true).apply()
        java.io.File(ctx.filesDir, "voz_cache").deleteRecursively()
    }

    private fun s(k: String, def: String = "") = p.getString(k, def) ?: def
    private fun put(k: String, v: String) = p.edit().putString(k, v).apply()

    var keyGroq: String
        get() = s("key_groq").trim()
        set(v) = put("key_groq", v.trim())
    var keyGemini: String
        get() = s("key_gemini").trim()
        set(v) = put("key_gemini", v.trim())
    var keyFish: String
        get() = s("key_fish").trim()
        set(v) = put("key_fish", v.trim())
    /** Una línea por contacto: nombre=5512345678 */
    var contactosTexto: String
        get() = s("contactos")
        set(v) = put("contactos", v)
    var historialJson: String
        get() = s("historial", "[]")
        set(v) = put("historial", v)
    /** Género de la voz: "m" o "f" */
    var genero: String
        get() = s("genero", "m")
        set(v) = put("genero", v)
    /** Nombre de la voz de Gemini (Enceladus, Kore…). Se queda aunque uses Gojo (Fish). */
    var voz: String
        get() = s("voz_gemini", Voz.voces(genero).first().nombre)
        set(v) = put("voz_gemini", v)
    /** true = Gojo (Fish), por defecto. false = la voz de Gemini elegida. */
    var usarFish: Boolean
        get() = p.getBoolean("usar_fish", true)
        set(v) = p.edit().putBoolean("usar_fish", v).apply()
    /** reference_id de Fish. Vacío = Gojo. */
    var codigoFish: String
        get() = s("codigo_fish").trim().ifEmpty { FISH_CODIGO_DEFAULT }
        set(v) = put("codigo_fish", v.trim())

    /** Escucha despierta (true) o dormida (false) */
    var escuchaActiva: Boolean
        get() = p.getBoolean("escucha", true)
        set(v) = p.edit().putBoolean("escucha", v).apply()
    /** Modo segundo plano: servicio "ULTRON activo" prendido (se apaga desde 👂, Ajustes o la notificación) */
    var segundoPlano: Boolean
        get() = p.getBoolean("segundo_plano", true)
        set(v) = p.edit().putBoolean("segundo_plano", v).apply()
    var inicioAlPrender: Boolean
        get() = p.getBoolean("inicio_al_prender", true)
        set(v) = p.edit().putBoolean("inicio_al_prender", v).apply()
    var permisosPedidos: Boolean
        get() = p.getBoolean("permisos_pedidos", false)
        set(v) = p.edit().putBoolean("permisos_pedidos", v).apply()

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

    /** Busca un contacto por lo que dijiste ("mamá", "a mi mamá") */
    fun buscarContacto(dicho: String): Pair<String, String>? {
        val c = contactos()
        val n = normalizar(dicho).replace(Regex("^(a |mi |a mi )+"), "")
        c[n]?.let { return n to it }
        return c.entries.firstOrNull { n.contains(it.key) || it.key.contains(n) }?.let { it.key to it.value }
    }
}
