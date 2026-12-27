package mx.ultron.voz

import android.content.Context
import android.content.SharedPreferences

/** Las voces de Fish Audio (reference_id). La principal es Ultron en español latino: fish.audio/m/<id> */
const val FISH_ULTRON = "ff105709250048efa71c536cfe112bc4"
/** La segunda, solo en PRO */
const val FISH_GOJO = "4659ee01c0be46dfa77e4148a7c3607d"

/** Todo se guarda en SharedPreferences del celular. Ninguna key va escrita en el código. */
object Ajustes {
    private lateinit var p: SharedPreferences
    lateinit var ctx: Context
        private set

    /** ¿Es ULTRON Prueba, la que se instala junto a la normal? (PRUEBA=1 en build-local.sh). No abre el micrófono sola, para no pelearlo con la otra. */
    val esPrueba get() = ctx.packageName == "mx.ultron.voz.prueba"

    fun init(c: Context) {
        if (!::p.isInitialized) {
            ctx = c.applicationContext
            p = ctx.getSharedPreferences("ultron", Context.MODE_PRIVATE)
            if (p.all.isEmpty()) p.edit().putBoolean("nuevo", true).commit()
            pasarNombre()
            quitarElevenLabs()
            cerebroDeAhora()
            Metal.vestirTodo(ctx)
        }
    }

    /** Hasta la 7.8, quien no había escrito su nombre era "Sergio". Ese nombre se guarda una sola vez en Ajustes, donde ya se puede cambiar; de ahí en adelante manda lo que diga Ajustes. */
    private fun pasarNombre() {
        if (p.getBoolean("nombre_pasado", false)) return
        val e = p.edit().putBoolean("nombre_pasado", true)
        if (!nuevo && miNombre.isEmpty()) e.putString("mi_nombre", "Sergio")
        e.commit()
    }

    /** Borra lo que ya no se usa: ElevenLabs y la voz de Gemini. La voz es solo Fish. */
    private fun quitarElevenLabs() {
        KeyVieja.rescatar()
        cifrarFish()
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

    /** Tenías guardado un cerebro que ya no está en la lista: queda Nemotron. Lo que escogiste a mano (Gemini, Automático o Nemotron) no se toca. */
    private fun cerebroDeAhora() {
        val x = p.getString("cerebro_nube", null) ?: return
        if (x !in listOf("", "gemini", "nemotron")) p.edit().putString("cerebro_nube", "nemotron").putBoolean("cerebro_solo", true).commit()
    }

    /** Hasta la 7.6 la key de Fish se guardaba sin cifrar. Se pasa a Llaves y la vieja se borra cuando la cifrada ya se lee. */
    private fun cifrarFish() {
        val k = (p.getString("key_fish", null) ?: return).filter { !it.isWhitespace() }
        if (!Firma.original(ctx)) return
        // Ya pusiste otra, o eso no era una key: solo se borra
        if (k.length >= 16 && Llaves.de(Llaves.FISH).isEmpty() && !Llaves.aparte(Llaves.FISH, k)) return
        p.edit().remove("key_fish").commit()
    }

    private fun s(k: String, def: String = "") = p.getString(k, def) ?: def
    private fun put(k: String, v: String) = p.edit().putString(k, v).apply()

    var keyFish: String
        // Mientras el cel no deje cifrar la de antes, la voz no se pierde
        get() = Llaves.de(Llaves.FISH).ifEmpty { if (p.contains("key_fish") && Firma.original(ctx)) s("key_fish").trim() else "" }
        set(v) { if (v.isBlank()) Llaves.borrar(Llaves.FISH) else Llaves.guardar(Llaves.FISH, v); p.edit().remove("key_fish").apply() }
    /** Una línea por contacto: nombre=5512345678 */
    var contactosTexto: String
        get() = s("contactos")
        set(v) = put("contactos", v)
    var historialJson: String
        get() = s("historial", "[]")
        set(v) = put("historial", v)
    /** reference_id de Fish. Vacío = Ultron. GRATIS solo trae la de Ultron. */
    var codigoFish: String
        get() = if (Modulos.vozPro) s("codigo_fish").trim().ifEmpty { FISH_ULTRON } else FISH_ULTRON
        set(v) = put("codigo_fish", v.trim())

    /** Creatividad: 0 = mínima, 1 = normal, 2 = máxima. Al máximo, ULTRON habla relajado (Tono) */
    var creatividad: Int
        get() = p.getInt("creatividad", 1)
        set(v) = p.edit().putInt("creatividad", v.coerceIn(0, 2)).apply()
    /** Modo Negocio (JSON): el plan y lo de cada día. commit: que quede aunque cierres la app en ese momento. */
    var negocio: String
        get() = s("negocio", "{}")
        set(v) { p.edit().putString("negocio", v).commit() }
    val temperatura get() = doubleArrayOf(0.2, 0.7, 1.0)[creatividad]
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
    /** Skill "Vigilar a Claude". Apagada de fábrica y solo la prende él, a mano */
    var vigilar: Boolean
        get() = p.getBoolean("vigilar", false)
        set(v) = p.edit().putBoolean("vigilar", v).commit().let { }
    /** El video que ya se pidió y sigue en camino (JSON, sin key). "" = ninguno */
    var videoPendiente: String
        get() = s("video_pendiente", "")
        set(v) = put("video_pendiente", v)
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
        get() = p.getBoolean("escucha", !esPrueba)
        set(v) = p.edit().putBoolean("escucha", v).apply()
    /** Modo segundo plano: servicio "ULTRON activo" prendido (se apaga desde 👂, Ajustes o la notificación) */
    var segundoPlano: Boolean
        // Recién instalado no se prende sola hasta que acabas el tutorial. Si ya usabas Ultron, o tú la prendiste o apagaste, manda lo tuyo.
        get() = p.getBoolean("segundo_plano", !esPrueba && (manualVisto || !nuevo))
        set(v) { p.edit().putBoolean("segundo_plano", v).apply { if (!v) remove("oreja_viva") }.apply() }
    /** Cuándo se vio viva la escucha por última vez (Regreso): así se sabe si Android la cerró. "" = no estaba, o la apagaste tú. */
    var orejaViva: String
        get() = s("oreja_viva")
        set(v) = put("oreja_viva", v)
    var inicioAlPrender: Boolean
        get() = p.getBoolean("inicio_al_prender", !esPrueba)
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

    /** La pregunta "¿Borro los archivos viejos?" se hace una sola vez */
    var viejosPreguntado: Boolean
        get() = p.getBoolean("viejos_preguntado", false)
        set(v) = p.edit().putBoolean("viejos_preguntado", v).apply()
    /** Ya se quitaron las llaves que no son de ninguno de los servicios de ahora */
    var llavesLimpias: Boolean
        get() = p.getBoolean("llaves_limpias", false)
        set(v) = p.edit().putBoolean("llaves_limpias", v).apply()

    /** El cerebro local se está bajando: si se corta o se apaga el cel, le sigue */
    var cerebroBajando: Boolean
        get() = p.getBoolean("cerebro_bajando", false)
        set(v) = p.edit().putBoolean("cerebro_bajando", v).apply()
    /** Cuál se está bajando: el id de CerebroLocal.Modelo */
    var cerebroCual: String
        get() = s("cerebro_cual", "normal")
        set(v) = put("cerebro_cual", v)
    /** Quién contesta el chat con internet: "nemotron" (así viene), "gemini" o "" = Automático */
    val cerebroNube: String get() = s("cerebro_nube", "nemotron")
    /** ¿Lo escogiste tú? Si nunca escogiste, o lo puso ULTRON al actualizar, no. */
    val cerebroAMano: Boolean get() = p.contains("cerebro_nube") && !p.getBoolean("cerebro_solo", false)
    fun escogeCerebro(id: String) = p.edit().putString("cerebro_nube", id).remove("cerebro_solo").apply()
    /** Ya se dijo que Nemotron ocupa la key de NVIDIA */
    var avisoNemotron: Boolean
        get() = p.getBoolean("aviso_nemotron", false)
        set(v) = p.edit().putBoolean("aviso_nemotron", v).apply()
    /** El que escogiste con "Usar este". "" = todavía no escoges. */
    var cerebroUso: String
        get() = s("cerebro_uso")
        set(v) = put("cerebro_uso", v)
    /** Para el que se está bajando dijiste que sí a gastar tus datos */
    var cerebroDatos: Boolean
        get() = p.getBoolean("cerebro_datos", false)
        set(v) = p.edit().putBoolean("cerebro_datos", v).apply()
    /** Lo que está contestando el cerebro local. Si al abrir sigue aquí, Android cerró ULTRON a media respuesta. */
    var localPregunta: String
        get() = s("local_pregunta")
        set(v) { p.edit().putString("local_pregunta", v).commit() }

    /** El tutorial: se abre solo hasta que lo terminas o lo saltas. Quien ya lo vio en otra versión no lo ve otra vez a la fuerza. */
    var manualVisto: Boolean
        get() = p.getBoolean("manual_visto", false)
        set(v) = p.edit().putBoolean("manual_visto", v).apply()
    /** Acabas de terminar el tutorial por primera vez: por media hora no salen anuncios. No se guarda. */
    @Volatile var estrenaHasta = 0L
    val estrena get() = android.os.SystemClock.elapsedRealtime() < estrenaHasta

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
    /** Se instaló desde cero con la 7.4 o una más nueva: nada viene prendido hasta que lo escojas */
    val nuevo get() = p.getBoolean("nuevo", false)
    /** Ya viste "¿Qué quieres instalar?" */
    var modulosVistos: Boolean
        get() = p.getBoolean("modulos_vistos", false)
        set(v) = p.edit().putBoolean("modulos_vistos", v).apply()
    /** El link de Netlify, cuando ya se sabe */
    var sitio: String
        get() = s("sitio")
        set(v) = put("sitio", v)
    /** Cuándo se buscó por última vez si hay ULTRON nuevo */
    var revisado: Long
        get() = p.getLong("revisado", 0L)
        set(v) = p.edit().putLong("revisado", v).apply()
    /** Cómo te dice en sus respuestas: tu nombre de Ajustes, o "compa" si no lo has puesto */
    val yo get() = miNombre.ifEmpty { "compa" }
    /** Tu nombre, el que escribiste en Ajustes. Vacío = no lo has puesto. */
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

    /** En esta sesión ya se pidió el micrófono: no se insiste. No se guarda. */
    @Volatile var micPedido = false
    /** Ya se pidió el permiso de contactos */
    var contactosPedidos: Boolean
        get() = p.getBoolean("contactos_pedidos", false)
        set(v) = p.edit().putBoolean("contactos_pedidos", v).apply()
    /** Android ya te preguntó por Notificaciones (hasta la 7.9.2 se pedían junto con los demás, al abrir) */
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
