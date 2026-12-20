package mx.ultron.voz

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Voz creada en ElevenLabs con tu audio */
data class VozPropia(val id: String, val nombre: String, val genero: String)

/** Todo se guarda en SharedPreferences del celular. Ninguna key va escrita en el código. */
object Ajustes {
    private lateinit var p: SharedPreferences
    lateinit var ctx: Context
        private set

    fun init(c: Context) {
        if (!::p.isInitialized) {
            ctx = c.applicationContext
            p = ctx.getSharedPreferences("ultron", Context.MODE_PRIVATE)
        }
    }

    private fun s(k: String, def: String = "") = p.getString(k, def) ?: def
    private fun put(k: String, v: String) = p.edit().putString(k, v).apply()

    var keyGroq: String
        get() = s("key_groq").trim()
        set(v) = put("key_groq", v.trim())
    var keyGemini: String
        get() = s("key_gemini").trim()
        set(v) = put("key_gemini", v.trim())
    var keyEleven: String
        get() = s("key_eleven").trim()
        set(v) = put("key_eleven", v.trim())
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
    /** Nombre de la voz de Gemini (Enceladus, Kore…). Se queda aunque uses una voz personalizada. */
    var voz: String
        get() = s("voz_gemini", Voz.voces(genero).first().nombre)
        set(v) = put("voz_gemini", v)
    /** voice_id de la voz personalizada en uso. Vacío = voz de Gemini. */
    var vozPropiaId: String
        get() = s("voz_propia")
        set(v) = put("voz_propia", v)

    /** Escucha despierta (true) o dormida (false) */
    var escuchaActiva: Boolean
        get() = p.getBoolean("escucha", true)
        set(v) = p.edit().putBoolean("escucha", v).apply()
    var permisosPedidos: Boolean
        get() = p.getBoolean("permisos_pedidos", false)
        set(v) = p.edit().putBoolean("permisos_pedidos", v).apply()

    // ===== Voces personalizadas =====
    fun vocesPropias(): List<VozPropia> {
        val out = ArrayList<VozPropia>()
        try {
            val a = JSONArray(s("voces_propias", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(VozPropia(o.getString("id"), o.getString("nombre"), o.optString("genero", "m")))
            }
        } catch (_: Exception) { }
        return out
    }

    private fun guardarVoces(l: List<VozPropia>) {
        val a = JSONArray()
        for (v in l) a.put(JSONObject().put("id", v.id).put("nombre", v.nombre).put("genero", v.genero))
        put("voces_propias", a.toString())
    }

    fun agregarVoz(v: VozPropia) = guardarVoces(vocesPropias().filter { it.id != v.id } + v)

    fun quitarVoz(id: String) {
        guardarVoces(vocesPropias().filter { it.id != id })
        if (vozPropiaId == id) vozPropiaId = ""
    }

    /** La voz personalizada elegida, si existe y es del género actual */
    fun vozPropiaActual(): VozPropia? =
        vocesPropias().firstOrNull { it.id == vozPropiaId && it.genero == genero }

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
