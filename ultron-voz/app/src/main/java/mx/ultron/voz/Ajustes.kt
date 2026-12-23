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

    /** Borra lo que ya no se usa: ElevenLabs y la voz de Gemini. La voz es solo Fish. */
    private fun quitarElevenLabs() {
        KeyVieja.rescatar()
        // La key de Gemini de antes estaba sin cifrar: se borra. La de ahora va cifrada (Llaves).
        p.edit().remove("key_gemini").remove("voz_gemini").remove("genero").remove("usar_fish").apply()
        // La key de Groq de antes estaba sin cifrar: KeyVieja ya la pasó cifrada (GroqTurbo), aquí se borra la vieja.
        p.edit().remove("key_groq").apply()
        // Spotify ya no usa tu cuenta: borra el token y lo demás que se guardaba
        p.edit().remove("spotify_client_id").remove("spotify_token").remove("spotify_refresh").remove("spotify_expira")
            .remove("spotify_verifier").remove("spotify_estado").apply()
        if (!p.contains("key_eleven") && !p.contains("voces_propias") && !p.contains("voz_propia")) return
        p.edit().remove("key_eleven").remove("voces_propias").remove("voz_propia").apply()
        java.io.File(ctx.filesDir, "voz_cache").deleteRecursively()
    }

    private fun s(k: String, def: String = "") = p.getString(k, def) ?: def
    private fun put(k: String, v: String) = p.edit().putString(k, v).apply()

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
    /** reference_id de Fish. Vacío = Gojo. */
    var codigoFish: String
        get() = s("codigo_fish").trim().ifEmpty { FISH_CODIGO_DEFAULT }
        set(v) = put("codigo_fish", v.trim())

    // ===== Cerebro en el cel =====
    /** Creatividad: 0 = mínima, 1 = normal, 2 = máxima. Al máximo, ULTRON habla relajado (Tono) */
    var creatividad: Int
        get() = p.getInt("creatividad", 1)
        set(v) = p.edit().putInt("creatividad", v.coerceIn(0, 2)).apply()
    /** Interruptor "Usar Groq cuando haya internet". Apagado de fábrica. La key no va aquí: va cifrada en GroqTurbo. */
    var groqActivo: Boolean
        get() = p.getBoolean("groq_activo", false)
        set(v) = p.edit().putBoolean("groq_activo", v).apply()
    /** Modo Negocio (JSON): el plan y lo de cada día. commit: que quede aunque cierres la app en ese momento. */
    var negocio: String
        get() = s("negocio", "{}")
        set(v) { p.edit().putString("negocio", v).commit() }
    /** La TV emparejada (JSON: nombre, dirección, MAC y huella). La llave va cifrada en Llaves. */
    var tv: String
        get() = p.getString("tv", "") ?: ""
        set(v) { p.edit().putString("tv", v).commit() }
    val temperatura get() = doubleArrayOf(0.2, 0.7, 1.0)[creatividad]
    // ===== Cerebro local (Qwen) =====
    /** Con cuál Qwen piensa el chat local: Q15, Q3, Q4 o Q7 */
    var qwen: String
        get() = p.getString("qwen", "") ?: ""
        set(v) = p.edit().putString("qwen", v).apply()
    /** Cuál se está bajando */
    var bajaQwen: String
        get() = p.getString("baja_qwen", "") ?: ""
        set(v) = p.edit().putString("baja_qwen", v).apply()
    /** Se está bajando: si se corta o se apaga el cel, le sigue */
    var bajando7B: Boolean
        get() = p.getBoolean("bajando_7b", false)
        set(v) = p.edit().putBoolean("bajando_7b", v).apply()
    /** Dijiste que sí gastara tus datos en la descarga */
    var datos7B: Boolean
        get() = p.getBoolean("datos_7b", false)
        set(v) = p.edit().putBoolean("datos_7b", v).apply()
    /** Prendido mientras piensa: si al abrir sigue así, Android cerró ULTRON */
    var pensando7B: Boolean
        get() = p.getBoolean("pensando_7b", false)
        set(v) = p.edit().putBoolean("pensando_7b", v).apply()
    /** Ajustes > Skills. Prendidas de fábrica: solo trabajan cuando les pides algo. */
    var skillImagen: Boolean
        get() = p.getBoolean("skill_imagen", true)
        set(v) = p.edit().putBoolean("skill_imagen", v).apply()
    var skillVideo: Boolean
        get() = p.getBoolean("skill_video", true)
        set(v) = p.edit().putBoolean("skill_video", v).apply()
    var skillDiseno: Boolean
        get() = p.getBoolean("skill_diseno", true)
        set(v) = p.edit().putBoolean("skill_diseno", v).apply()
    /** El video que ya se pidió y sigue en camino (JSON, sin key). "" = ninguno */
    var videoPendiente: String
        get() = s("video_pendiente", "")
        set(v) = put("video_pendiente", v)
    /** Picaste "USAR MODO SIN CEREBRO": ya no sale la pantalla de descarga */
    var sinCerebro: Boolean
        get() = p.getBoolean("sin_cerebro", false)
        set(v) = p.edit().putBoolean("sin_cerebro", v).apply()
    /** Recién descargado: falta presumirlo */
    var cerebroNuevo: Boolean
        get() = p.getBoolean("cerebro_nuevo", false)
        set(v) = p.edit().putBoolean("cerebro_nuevo", v).apply()
    var descargaId: Long
        get() = p.getLong("descarga_id", -1)
        set(v) = p.edit().putLong("descarga_id", v).apply()
    var descargaModelo: String
        get() = s("descarga_modelo")
        set(v) = put("descarga_modelo", v)
    /** Veces seguidas que Android mató a ULTRON mientras prendía el cerebro. commit: tiene que quedar aunque se muera. */
    var cargasMuertas: Int
        get() = p.getInt("cargas_muertas", 0)
        set(v) = p.edit().putInt("cargas_muertas", v).commit().let { }

    // ===== Avisos =====
    /** "ULTRON puede mandarme notificaciones" */
    var notificaciones: Boolean
        get() = p.getBoolean("notificaciones", true)
        set(v) = p.edit().putBoolean("notificaciones", v).apply()
    /** Avisos que ya sonaron y falta decirte cuando abras ULTRON (JSON) */
    var avisosPendientes: String
        get() = s("avisos_pendientes", "[]")
        set(v) = put("avisos_pendientes", v)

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
    /** Auto-enviar WhatsApp con Accesibilidad (solo cuando dices "mándale") */
    var autoEnviar: Boolean
        get() = p.getBoolean("auto_enviar", true)
        set(v) = p.edit().putBoolean("auto_enviar", v).apply()
    /** Mis redes: "pedro garcia: ig=pedro.garcia tt=pedrog", una por línea */
    var redesTexto: String
        get() = s("redes")
        set(v) = put("redes", v)

    /** Qué apps puede abrir ULTRON (JSON, ver UltronAppPermissions) */
    var appsPermitidas: String
        get() = s("apps_permitidas", "{}")
        set(v) = put("apps_permitidas", v)

    // ===== Anti-Robo =====
    var antiRobo: Boolean
        get() = p.getBoolean("anti_robo", false)
        set(v) = p.edit().putBoolean("anti_robo", v).apply()
    /** PIN de ULTRON: "sal:hash" PBKDF2, nunca el PIN */
    var pinHash: String
        get() = s("pin_hash")
        set(v) = put("pin_hash", v)
    var contactoConfianza: String
        get() = s("contacto_confianza").trim()
        set(v) = put("contacto_confianza", v.trim())
    var simHuella: String
        get() = s("sim_huella")
        set(v) = put("sim_huella", v)
    var bloqueado: Boolean
        get() = p.getBoolean("bloqueado", false)
        set(v) = p.edit().putBoolean("bloqueado", v).commit().let { }
    var motivoBloqueo: String
        get() = s("motivo_bloqueo")
        set(v) = put("motivo_bloqueo", v)
    var brilloMax: Boolean
        get() = p.getBoolean("brillo_max", false)
        set(v) = p.edit().putBoolean("brillo_max", v).apply()
    var intentos: Int
        get() = p.getInt("intentos", 0)
        set(v) = p.edit().putInt("intentos", v).commit().let { }
    var esperaHasta: Long
        get() = p.getLong("espera_hasta", 0L)
        set(v) = p.edit().putLong("espera_hasta", v).commit().let { }
    /** Tus frases (MAYÚSCULAS, sin acentos). Solo desde tu número de confianza. */
    var fraseBloqueo: String
        get() = s("frase_bloqueo").ifEmpty { AntiRobo.FRASE_BLOQUEO }
        set(v) = put("frase_bloqueo", v)
    var fraseDesbloqueo: String
        get() = s("frase_desbloqueo").ifEmpty { AntiRobo.FRASE_DESBLOQUEO }
        set(v) = put("frase_desbloqueo", v)
    /** La alarma dice "Este celular es de ULTRON" */
    var alarmaConVoz: Boolean
        get() = p.getBoolean("alarma_con_voz", false)
        set(v) = p.edit().putBoolean("alarma_con_voz", v).apply()
    var intentosLog: String
        get() = s("intentos_log", "[]")
        set(v) = put("intentos_log", v)

    /** Manual de bienvenida: se muestra hasta que le das "Ya entendí" */
    var manualVisto: Boolean
        get() = p.getBoolean("manual_visto", false)
        set(v) = p.edit().putBoolean("manual_visto", v).apply()

    var focoActivo: Boolean
        get() = p.getBoolean("foco_activo", false)
        set(v) = p.edit().putBoolean("foco_activo", v).apply()
    var focoHasta: Long
        get() = p.getLong("foco_hasta", 0L)
        set(v) = p.edit().putLong("foco_hasta", v).apply()

    // ===== Apagado programado =====
    var apagadoHora: String
        get() = s("apagado_hora", "23:00")
        set(v) = put("apagado_hora", v)
    var apagadoActivo: Boolean
        get() = p.getBoolean("apagado_activo", false)
        set(v) = p.edit().putBoolean("apagado_activo", v).apply()
    /** "hoy", "diario" o "lunvie" */
    var apagadoRepetir: String
        get() = s("apagado_repetir", "hoy")
        set(v) = put("apagado_repetir", v)

    var calendarioPedido: Boolean
        get() = p.getBoolean("calendario_pedido", false)
        set(v) = p.edit().putBoolean("calendario_pedido", v).apply()

    // ===== Solo mi voz =====
    /** "Solo responderme a mí": prendido por default (si apagas = modo fiesta, responde a cualquiera) */
    var soloYo: Boolean
        get() = p.getBoolean("solo_yo", true)
        set(v) = p.edit().putBoolean("solo_yo", v).apply()
    /** Palabra para llamarlo */
    var palabraClave: String
        get() = s("palabra_clave").trim().ifEmpty { WakeWord.DEFAULT }
        set(v) = put("palabra_clave", v.trim())
    /** Tu nombre, para "No eres Sergio" */
    var miNombre: String
        get() = s("mi_nombre").trim()
        set(v) = put("mi_nombre", v.trim())
    /** Huella de voz: 13 números en JSON (nunca el audio) */
    var huellaVoz: String
        get() = s("huella_voz")
        set(v) = put("huella_voz", v)
    /** El reconocedor de este cel no acepta el audio de ULTRON (no se puede verificar la voz) */
    var audioPropioNoJala: Boolean
        get() = p.getBoolean("audio_propio_no", false)
        set(v) = p.edit().putBoolean("audio_propio_no", v).apply()

    /** "Ver mi pantalla": APAGADO por default */
    var verPantalla: Boolean
        get() = p.getBoolean("ver_pantalla", false)
        set(v) = p.edit().putBoolean("ver_pantalla", v).apply()

    /** El permiso de contactos se pide una sola vez al abrir la app */
    var contactosPedidos: Boolean
        get() = p.getBoolean("contactos_pedidos", false)
        set(v) = p.edit().putBoolean("contactos_pedidos", v).apply()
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
