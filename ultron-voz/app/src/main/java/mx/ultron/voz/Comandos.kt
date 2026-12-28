package mx.ultron.voz

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.SpeechRecognizer
import android.provider.Settings
import android.view.KeyEvent
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Calendar

/**
 * Decide si lo que dijiste es un comando o va al cerebro.
 * Regla: todo en segundo plano (servicio, API o intent). Nada de Accesibilidad ni tocar otras apps.
 * Si una tarea ocupa abrir otra app, primero pregunta "Esto ocupa abrir X, ¿lo abro?".
 */
object Comandos {
    private val APPS = LinkedHashMap<String, String>()
    private val NOMBRES = HashMap<String, String>()
    private const val TELEFONO = "tel"
    private const val ULTRON = "ultron"

    init {
        app("WhatsApp", "com.whatsapp", "whatsapp", "whats", "wasap", "guasap")
        app("YouTube", "com.google.android.youtube", "youtube", "you tube", "yutub")
        app("Spotify", "com.spotify.music", "spotify")
        app("Canva", "com.canva.editor", "canva", "kanva", "canba")
        app("Duolingo", "com.duolingo", "duolingo", "duo lingo", "dulingo")
        app("Claude", "com.anthropic.claude", "claude", "clod", "cloud")
        app("Notas", "com.samsung.android.app.notes", "notas", "nota", "samsung notes")
        app("Reloj", "com.sec.android.app.clockpackage", "reloj", "alarmas")
        app("Call of Duty", "com.activision.callofduty.shooter", "call of duty", "cal of duty", "calof", "cod")
        app("Cámara", "com.sec.android.app.camera", "camara", "la camara")
        app("Maps", "com.google.android.apps.maps", "maps", "mapas", "google maps")
        app("Teléfono", TELEFONO, "telefono", "marcador")
        app("ULTRON", ULTRON, "ultron", "la app", "tu app")
    }

    private fun app(nombre: String, paquete: String, vararg dichos: String) {
        for (d in dichos) APPS[d] = paquete
        NOMBRES[paquete] = nombre
    }

    private val MANDAR = Regex("^(mandale|manda|mandar|enviale|envia|enviar|escribele)\\s+(un\\s+)?(mensaje|whatsapp|wasap|msj)?\\s*(de whatsapp\\s+|por whatsapp\\s+)?a\\s+(.+?)\\s+(que diga|que dice|diciendo|que)\\s+(.+)$")
    /** "Mándale a Pedro hola" (sin "que"): el nombre se saca buscando en tus contactos */
    private val MANDAR_SIN_QUE = Regex("^(mandale|manda|mandar|enviale|envia|enviar|escribele)\\s+(un\\s+)?(mensaje|whatsapp|wasap|msj)?\\s*(de whatsapp\\s+|por whatsapp\\s+)?a\\s+(.+)$")
    /** "dile que…" sola ya NO es mandar (eso es platicar). Solo contéstale / respóndele. */
    private val CONTESTAR = Regex("^(contestale|respondele|contesta que|responde que)\\s+(que\\s+)?(.+)$")
    /** "dile a Pedro que ya voy" */
    private val DILE_A = Regex("^(dile|avisale|comentale)\\s+a\\s+(.+?)\\s+que\\s+(.+)$")
    private val LLAMAR = Regex("^(llama|llamale|marca|marcale|haz una llamada)\\s+(a\\s+)?(.+)$")
    private val LLEVAME = Regex("^(llevame|como llego|ruta|navega|vamos)\\s+(a|al|hacia|hasta)\\s+(.+)$")
    // ----- YouTube, Instagram y TikTok -----
    private const val YT = "(youtube|you tube|yutub|yutu)"
    private const val IG = "(instagram|insta|ig)"
    private const val TT = "(tiktok|tik tok|tic toc|tic tok|tik toc|tictoc)"
    private val YT_SHORTS = Regex("^(abre|abreme|pon|ponme|ve a|entra a|quiero ver|ver)\\s+(los\\s+|unos\\s+)?shorts(\\s+(de|en)\\s+$YT)?$")
    private val YT_PON = Regex("^(pon|ponme|reproduce|pon me)\\s+en\\s+$YT\\s+(a\\s+|el\\s+|la\\s+)?(.+)$")
    private val YT_BUSCA = Regex("^(busca|buscame|abre)\\s+en\\s+$YT\\s+(a\\s+)?(.+)$")
    private val YT_PAUSA = Regex("^(pausa|pausala|pausar|para|deten|detén)\\s+(el\\s+)?(video|youtube|you tube|el video de youtube)$")
    private val YT_SIGUE = Regex("^(siguiente video|el siguiente video|otro video|siguiente en youtube|pasale al siguiente video|pon el siguiente video)$")
    private val IG_DM = Regex("^(mandale|manda|enviale|envia|escribele)\\s+(un\\s+)?(mensaje\\s+|dm\\s+|md\\s+)?(por|en)\\s+$IG\\s+a\\s+(.+?)(\\s+(que diga|que dice|diciendo|que)\\s+(.+))?$")
    private val IG_DM2 = Regex("^(mandale|manda|enviale|envia|escribele)\\s+(un\\s+)?(mensaje\\s+|dm\\s+|md\\s+)?a\\s+(.+?)\\s+(por|en)\\s+$IG(\\s+(que diga|que dice|diciendo|que)\\s+(.+))?$")
    private val IG_DMS = Regex("^(abre|abreme|ve a|entra a|ensename|revisa)\\s+(mis\\s+|los\\s+)?(mensajes|dms|md|directos|bandeja|inbox)\\s+(de|del|en)\\s+$IG$")
    private val IG_REELS = Regex("^(abre|abreme|pon|ponme|ve a|entra a|ver|quiero ver)\\s+(los\\s+|unos\\s+)?(reels|reel|rils)(\\s+(de|en)\\s+$IG)?$")
    private val IG_PERFIL = Regex("^(abre|abreme|ve a|entra a|ensename|busca)\\s+(el\\s+)?$IG\\s+de\\s+(.+)$")
    private val IG_ABRE = Regex("^(abre|abreme|entra a)\\s+(el\\s+)?$IG$")
    private val TT_BUSCA = Regex("^(busca|buscame|pon|ponme)\\s+en\\s+$TT\\s+(.+)$")
    private val TT_BUSCA2 = Regex("^(busca|buscame)\\s+(.+?)\\s+en\\s+$TT$")
    private val TT_INBOX = Regex("^(abre|abreme|ve a|entra a|revisa)\\s+(mis\\s+|los\\s+|el\\s+)?(mensajes|inbox|bandeja|dms|md)\\s+(de|del|en)\\s+$TT$")
    private val TT_PERFIL = Regex("^(abre|abreme|ve a|entra a|ensename)\\s+(el\\s+)?$TT\\s+de\\s+(.+)$")
    private val TT_ABRE = Regex("^(abre|abreme|entra a|pon)\\s+(el\\s+)?$TT$")
    private val TT_DM = Regex("^(mandale|manda|enviale|envia|escribele)\\s+.*\\b(por|en)\\s+$TT\\b.*$")
    private val YOUTUBE = Regex("^(busca|buscame|pon|ponme|reproduce)\\s+(.+?)\\s+en\\s+(youtube|you tube|yutub)$")
    private val INTERNET = Regex("^(busca|buscame|investiga|googlea)\\s+(en internet\\s+|en google\\s+)?(.+?)(\\s+en internet|\\s+en google)?$")
    /** "pon mi playlist de gym", "ponme la lista gym", "reproduce la playlist que se llama x" */
    private val PLAYLIST = Regex("^(pon|ponme|reproduce|toca)\\s+(?:en\\s+spotify\\s+)?(mi |la |una |mis )?(playlist|playlists|lista de reproduccion|lista)\\s+(de |del |que se llama |llamada )?(.+?)(\\s+en\\s+spotify)?$")
    private val SPOTIFY = Regex("^(pon|ponme|reproduce|toca)\\s+(?:en\\s+spotify\\s+)?(.+?)(\\s+en\\s+spotify)?$")
    private val EN_SPOTIFY = Regex("(?i)\\s+en\\s+spotify[\\s.,;!?]*$")
    /** "pon música", "pon Spotify": sin decir qué, abre Spotify en Inicio */
    private val PON_MUSICA = Regex("^(pon|ponme|reproduce|toca)\\s+(en\\s+spotify\\s+)?(algo de\\s+|mi\\s+|la\\s+)?(musica|spotify|playlist|playlists)(\\s+en\\s+spotify)?$")
    private val ALARMA = Regex("^(pon(me)?\\s+)?(una\\s+)?(alarma|despiertame)\\s+(para\\s+)?(manana\\s+)?(a las|para las|a la|para la|en la|en las)\\s+(.+)$")
    private val TEMPORIZADOR = Regex("^(pon(me)?\\s+)?(un\\s+)?(temporizador|timer|cronometro)\\s+(de\\s+|por\\s+)?(.+)$")
    private val RECUERDAME = Regex("^(recuerdame|recordarme|avisame|avisarme|ponme un aviso|pon un aviso|ponme un recordatorio|pon un recordatorio|recordatorio)\\s+(.+)$")
    private val ABRIR = Regex("^(abre|abrir|abreme|inicia|lanza|entra a|entra en)\\s+(.+)")
    private val LINTERNA = Regex("^(prende|prendeme|enciende|apaga|apagame|pon|quita)?\\s*(la\\s+)?(linterna|lampara|flash)$")
    private val WIFI_BT = Regex("^(prende|enciende|activa|apaga|desactiva|quita|pon)\\s+(el\\s+)?(wifi|wi fi|bluetooth|blutu|bluetu)$")

    private val ENTRENADOR = Regex("^(?:oye )?(?:ultron )?(?:(?:abre|abreme|activa|pon|ponme|entra al?|inicia|quiero(?: el)?|usa) )?(?:el |mi )?(?:modo (?:entrenador|ejercicio|entrenamiento)|entrenador(?: personal)?|ritmo|fuercitas|pulso final)$|^(?:oye )?(?:ultron )?(?:quiero|vamos a|ponme a) (?:entrenar|hacer ejercicio)$")
    /** Solo abrir. "pon / activa / inicia modo escuela" sigue siendo el Modo Foco (FOCO_ON). */
    private val ESCUELA = Regex("^(?:(?:oye|ultron|por favor) )*(?:(?:(?:abre|abreme|muestrame|ve al|entra al|quiero(?: el)?) )?(?:el |mi )?modo escuela|(?:abre|abreme) (?:(?:el|la|mi|modulo|de) )*escuela)$")

    private val h = Handler(Looper.getMainLooper())

    // ================= Esperas: comando después de "A sus órdenes" y confirmación sí/no =================
    private var esperandoComando = false
    private var turnoComando = 0
    private var limiteComando = Long.MAX_VALUE
    private var confirmar: (() -> Unit)? = null
    private var limiteConfirmar = Long.MAX_VALUE
    /** Solo en "¿Lo envío a X?": si contestas otro nombre, cambia el destinatario y vuelve a preguntar */
    private var corregir: ((String) -> Unit)? = null
    /** "¿Cuál? ¿Pedro García o Pedro López?": recibe lo que contestas */
    private var elegirResp: ((String, String) -> Unit)? = null
    private var limiteElegir = Long.MAX_VALUE
    private var preguntaActual = ""
    private var siNoActual = ""
    /** La pregunta trae algo de tu diario: ni ella ni tu respuesta se guardan, y la dice la voz del cel */
    private var privada = false
    /** ¿Lo dijiste hablando?, ¿y el micrófono no estaba seguro de lo que oyó? */
    private var porVoz = false
    private var dudoso = false
    fun oyo(r: Bundle?) { dudoso = r?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()?.let { it > 0f && it < 0.5f } == true }      // 0 o -1 = no lo dice
    /** Cada pregunta trae el suyo: el reloj de una que ya contestaste no cierra la siguiente */
    private var turnoPregunta = 0
    private val NO = Regex("^(no|nel|nop|cancela|cancelalo|cancelado|cancelar|olvidalo|dejalo|mejor no|para|detente|ya no)$|^(no|cancela|cancelalo|cancelado|olvidalo|dejalo) (lo |la |le )?(mandes|envies|hagas|abras|llames|gracias|nada|ya|mejor)\\b.*")
    /** "a Sergio", "no, a Sergio", "no, para Sergio", "mejor a Sergio", "es para Sergio", "Sergio" */
    private val OTRO_NOMBRE = Regex("^(no\\s+)?(mejor\\s+|es\\s+|era\\s+|no es a\\s+)?(?:(a|para|al|con)\\s+)?(.+)$")

    // Un "sí" tiene que ser la frase completa: "va, mejor luego", "ok, espérate" o "abre YouTube" no mandan nada
    private const val SI_ES = "(?:si+|sip|simon|claro(?: que si)?|por supuesto|dale|va(?: que va)?|vale|sale|andale|orale|ok|okey|okay|oki|arre|jalo|correcto|exacto|asi es|esta bien|de acuerdo|adelante|perfecto|hazlo|hazle|(?:si )?(?:lo )?quiero)"
    /** "mejor" solo antes: "mejor sí" es sí, pero "ok, mejor…" es que ya cambiaste de idea */
    private const val SI_RELLENO = "(?:oye|ultron|pues|ya|ahora|bueno|por favor|porfa|porfavor|gracias|jefe|compa|de una vez|asi)"
    /** "mándalo", "bórrala"… solo cuentan si es lo que se preguntó: "bórralo" no contesta "¿Lo envío?" */
    private val SI_HAZLO = listOf("envio" to "manda|envia", "llamo" to "llama|marca", "abro|abra" to "abre", "borro" to "borra|elimina|quita", "reemplazo" to "reemplaza|cambia",
        "programo" to "programa|pon", "sigo" to "sigue|descarga|baja", "desactivo" to "desactiva|apaga|quita", "leo" to "lee", "anoto" to "anota|guarda|apunta")
    private fun esSi(c: String, pregunta: String = preguntaActual): Boolean {
        val q = normalizar(pregunta)
        val hazlo = SI_HAZLO.filter { (en, _) -> Regex("\\b(?:$en)\\b").containsMatchIn(q) }.joinToString("|") { it.second }
        val si = if (hazlo.isEmpty()) SI_ES else "(?:$SI_ES|(?:$hazlo)r?(?:me|le|se)?(?:l[oae]s?)?(?: (?:el mensaje|el whatsapp|whatsapp|el telefono|la nota|mis notas|todas|la escucha))?|abrir(?:lo)? whatsapp)"
        return c.matches(Regex("(?:(?:$SI_RELLENO|mejor) )*$si(?: (?:$si|$SI_RELLENO))*"))
    }
    /** Con una de estas, aunque empiece con "va" o "ok", todavía no quieres */
    private val ALTO = setOf("no", "nel", "nop", "nah", "nunca", "nada", "cancela", "cancelar", "cancelalo", "cancelala", "cancelado", "olvidalo", "olvidala", "dejalo", "dejala", "deja", "dejame", "detente", "alto",
        "espera", "esperate", "esperame", "esperar", "aguanta", "aguantame", "aguantate", "mejor", "luego", "despues", "rato", "tarde", "todavia", "aun", "manana", "ahorita", "ver", "dia")
    private fun esNo(c: String): Boolean { val p = c.split(" "); return c.matches(NO) || p[0] == "no" || p.size <= 7 && p.any { it in ALTO } }
    /** En "¿A qué hora?" o "¿Qué lugar?" sí vale "mañana" o "más tarde" */
    private val ESPERATE = Regex("(?:(?:no|ok|va|mejor|si) )*(?:espera|esperate|esperame|aguanta|aguantame|luego|mejor luego|al rato)")

    fun esperandoRespuesta(): Boolean {
        val ahora = SystemClock.elapsedRealtime()
        return (confirmar != null && ahora < limiteConfirmar) || (esperandoComando && ahora < limiteComando) ||
            (elegirResp != null && ahora < limiteElegir)
    }

    /** Solo dijiste "Oye ULTRON": contesta y espera el comando 10 segundos (contados al terminar de hablar) */
    fun esperarComando() = Voz.decir(A_SUS_ORDENES, alTerminar = esperar())

    /** Se acabó la plática con una pregunta en el aire: no se hace nada. Un "sí" de más tarde ya no manda nada. */
    fun olvidarPregunta() {
        val habia = confirmar != null || elegirResp != null
        val t = if (confirmar != null) siNoActual else "Cancelado."
        esperandoComando = false; confirmar = null; corregir = null; elegirResp = null
        if (habia) Historial.agregar("assistant", t, local = true)
    }

    /** Contestaste de otra forma (una foto, un botón): ya no espera tu voz */
    fun yaContesto() { esperandoComando = false }

    /** Contesta y te escucha 10 segundos sin que repitas la palabra clave: "¿Te la hago otra vez o te la cambio, jefe?" */
    fun responderYEsperar(t: String) = responder(t, esperar())

    private fun esperar(): () -> Unit {
        esperandoComando = true
        limiteComando = Long.MAX_VALUE
        val turno = ++turnoComando
        return fin@{
            if (turno != turnoComando || !esperandoComando) return@fin
            limiteComando = SystemClock.elapsedRealtime() + WakeWord.VENTANA_MS
            vencer(WakeWord.VENTANA_MS, 0) { if (turno == turnoComando) esperandoComando = false }   // se vuelve a dormir
        }
    }

    /** Pregunta ("¿Lo envío a mamá?", "Esto ocupa abrir WhatsApp, ¿lo abro?") y espera "sí" o "no" 5 segundos. Si no contestas, no lo hace. */
    @JvmOverloads internal fun preguntar(pregunta: String, siNo: String = "No se envió.", alCorregir: ((String) -> Unit)? = null, privado: Boolean = false, accion: () -> Unit) {
        esperandoComando = false
        confirmar = accion
        corregir = alCorregir
        preguntaActual = pregunta
        siNoActual = siNo
        privada = privado
        limiteConfirmar = Long.MAX_VALUE
        val turno = ++turnoPregunta
        val viva = { turno == turnoPregunta && confirmar === accion }
        fun corre(ms: Long) {
            if (!viva() || limiteConfirmar != Long.MAX_VALUE) return
            limiteConfirmar = SystemClock.elapsedRealtime() + ms
            vencer(ms, 0) { if (viva()) { confirmar = null; corregir = null; responder(siNo) } }
        }
        decir(pregunta, privado) { corre(if (Platica.activa) CORTADA_MS else 5000L) }      // en la plática, el micrófono apenas se va a abrir
        siLaCallan({ viva() && limiteConfirmar == Long.MAX_VALUE }) { corre(CORTADA_MS) }
    }

    /** Pregunta "¿Cuál? …" y espera tu respuesta 6 segundos */
    @JvmOverloads fun preguntarCual(pregunta: String, siNo: String = "No se envió.", privado: Boolean = false, alContestar: (String, String) -> Unit) {
        esperandoComando = false
        confirmar = null; corregir = null
        elegirResp = alContestar
        preguntaActual = pregunta
        privada = privado
        limiteElegir = Long.MAX_VALUE
        val turno = ++turnoPregunta
        val viva = { turno == turnoPregunta && elegirResp === alContestar }
        fun corre(ms: Long) {
            if (!viva() || limiteElegir != Long.MAX_VALUE) return
            limiteElegir = SystemClock.elapsedRealtime() + ms
            vencer(ms, 0) { if (viva()) { elegirResp = null; responder(siNo) } }
        }
        decir(pregunta, privado) { corre(if (Platica.activa) CORTADA_MS else 6000L) }
        siLaCallan({ viva() && limiteElegir == Long.MAX_VALUE }) { corre(CORTADA_MS) }
    }

    /** Callaste a ULTRON a media pregunta (o abriste la plática, o habló de otra cosa): la voz ya no avisa que acabó, y la pregunta no se queda viva para siempre */
    private fun siLaCallan(sinReloj: () -> Boolean, vuelta: Int = 0, corre: () -> Unit) {
        h.postDelayed({ if (sinReloj()) { if (!Voz.hablando || vuelta > 180) corre() else siLaCallan(sinReloj, vuelta + 1, corre) } }, 500)
    }
    private const val CORTADA_MS = 10_000L

    /** Contestaste esa pregunta con su botón. true = seguía viva y ya no espera nada; las demás no se tocan. */
    fun yaContesto(accion: () -> Unit): Boolean {
        if (confirmar !== accion) return false
        confirmar = null; corregir = null
        Voz.parar()
        return true
    }

    /** Al vencer el tiempo: si estás hablando justo en ese momento, espera un poco más (una vez) */
    private fun vencer(ms: Long, intento: Int, alVencer: () -> Unit) {
        h.postDelayed({
            val platica = Platica.oyendo && intento < 4
            if (intento == 0 && EscuchaService.instancia?.oyendoAlgo() == true || platica) {
                val mas = if (platica) 5000L else 2500L
                val nuevo = SystemClock.elapsedRealtime() + mas
                if (esperandoComando) limiteComando = nuevo
                if (confirmar != null) limiteConfirmar = nuevo
                if (elegirResp != null) limiteElegir = nuevo
                vencer(mas, intento + 1, alVencer)
            } else alVencer()
        }, ms)
    }

    // ================= Entrada =================
    /** Punto de entrada del chat y de la voz */
    fun procesar(ctx: Context, texto: String, porVoz: Boolean = false) {
        val t = texto.trim()
        if (t.isEmpty()) return
        val c = normalizar(t)
        this.porVoz = porVoz
        VigiaService.uso()
        esperandoComando = false
        // Anti-Robo: celular bloqueado = ULTRON no obedece a nadie hasta que pongan el PIN
        if (Ajustes.bloqueado) { AntiRobo.mostrarBloqueo(ctx); responder("Celular bloqueado. Ingresa tu PIN."); return }
        // El código de PRO: se revisa aparte y en el chat queda tapado
        if (!Plan.revisar(c, t) { atender(ctx, c, t) }) atender(ctx, c, t)
    }

    private const val NO_ENTENDI = "No entendí la respuesta. "
    private const val DI = " Di sí o no."

    private fun atender(ctx: Context, c: String, t: String) {
        // ¿Contestando "¿Cuál?"?
        val cual = elegirResp
        if (cual != null) {
            elegirResp = null
            if (privada) Historial.agregarEfimero("user", t) else Historial.agregar("user", t, local = true)
            if (c.matches(NO) || c.matches(ESPERATE)) responder("Cancelado.") else cual(c, t)
            return
        }
        // ¿Contestando "sí" o "no"?
        val pendiente = confirmar
        if (pendiente != null) {
            val corr = corregir
            confirmar = null
            corregir = null
            if (privada) Historial.agregarEfimero("user", t) else Historial.agregar("user", t, local = true)
            val nuevo = if (corr != null) nombreCorregido(c) else null
            when {
                nuevo != null -> corr!!(nuevo)               // "a Sergio": cambia el destinatario y vuelve a preguntar
                esSi(c, if (privada) preguntaActual.substringBefore(':') else preguntaActual) -> pendiente()      // lo que diga la nota no cambia qué cuenta como "sí"
                esNo(c) -> responder("Cancelado.")
                else -> preguntar("$NO_ENTENDI${preguntaActual.removePrefix(NO_ENTENDI).removeSuffix(DI)}$DI", siNoActual, corr, privada, pendiente)
            }
            return
        }
        // "Sí, desactívala" cuando ya se había acabado el tiempo de esa pregunta. Un "ok" o "perfecto" tarde no la apaga: puede ser por otra cosa.
        if (Historial.todos().lastOrNull()?.texto == SIGUE && esSi(c, BATERIA) && (SystemClock.elapsedRealtime() - bateriaA < 10 * 60_000L && Regex("\\b(?:si+|sip|simon)\\b").containsMatchIn(c) || Regex("\\b(?:desactiv|apag|quit)").containsMatchIn(c))) { Historial.agregar("user", t, local = true); apagarEscucha(ctx); return }
        // ¿Contestando el cuestionario? (A, B o C)
        if (Cuestionario.activo) {
            val op = Cuestionario.opcionDicha(c)
            if (op >= 0) { Historial.agregar("user", t, local = true); responder(Cuestionario.contestar(op)); return }
            if (c.matches(QUIZ_FIN)) { Historial.agregar("user", t, local = true); Cuestionario.cancelar(); responder("Cuestionario terminado."); return }
        }
        // "mi plan", "cuántas preguntas me quedan"
        Plan.orden(ctx, c)?.let { Historial.agregar("user", t, local = true); responder(it); return }
        if (!Plan.comando(c)) {
            if (!Nvidia.pegoKey(t)) { Historial.agregar("user", t, local = true); responder(Plan.SIN_COMANDOS) }
            return
        }
        if (ejecutar(ctx, c, t)) return
        // Reglas rápidas (hola, quién eres, cuentas): al instante, sin IA
        val rapido = UltronComandos.detectar(t)
        if (rapido != null) {
            Historial.agregar("user", t, local = true)
            responder(rapido)
            return
        }
        if (SkillDiseno.libre(ctx, t)) return
        // Lo demás lo piensa el cerebro
        Cerebro.preguntar(ctx, t)
    }

    /** Respuesta de un comando: burbuja en el chat + voz */
    /** ¿Contestaste otro nombre en vez de sí/no? Devuelve el nombre nuevo o null. */
    private fun nombreCorregido(c: String): String? {
        if (esSi(c) || c.matches(NO)) return null
        val m = OTRO_NOMBRE.find(c.replace(Regex("^si (?=(?:a|para|al) )"), "")) ?: return null
        val nombre = m.groupValues[4].trim()
        val conMarca = m.groupValues[3].isNotEmpty()
        if (nombre.isEmpty() || nombre.split(" ").let { p -> p.size > 3 || p.any { it in ALTO } }) return null      // "mejor luego" no es un nombre
        // Sin "a"/"para": solo si de verdad es un nombre que conozco
        if (!conMarca && Contactos.buscar(nombre).isEmpty() && NotisService.instancia?.chatDe(nombre) == null) return null
        return nombre
    }

    fun responder(t: String, alTerminar: (() -> Unit)? = null) {
        Historial.agregar("assistant", t, local = true)
        Voz.decir(t, alTerminar = alTerminar)
    }

    /** Lo que sale de tu pantalla, tus mensajes o tu calendario: no se guarda, y lo dice la voz del cel para que no salga a internet */
    private fun responderPrivado(t: String, alTerminar: (() -> Unit)? = null) { Historial.agregarEfimero("assistant", t); Voz.decirAqui(t, alTerminar) }
    private fun decir(t: String, privado: Boolean, alTerminar: () -> Unit) = if (privado) responderPrivado(t, alTerminar) else responder(t, alTerminar)

    private fun ejecutar(ctx: Context, c: String, original: String): Boolean {
        val usuario = { Historial.agregar("user", original, local = true) }

        // ----- TV, bocinas, alarmas e internet -----
        if (Hogar.comando(ctx, c, original)) return true

        // ----- "hazme un post para vender tacos a 25 pesos", "abre Canva" -----
        if (Canva.comando(ctx, c, original)) return true

        // ----- "hoy gasté 150 en comida", "¿cuánto llevo guardado?", "modo negocio" -----
        AhorroDatos.comando(c)?.let { usuario(); responder(it); return true }
        Negocio.comando(ctx, original)?.let { usuario(); if (it.isNotEmpty()) responder(it); return true }

        // ----- "abre módulos", "instala Fuercitas" -----
        Modulos.comando(ctx, c)?.let { usuario(); if (it.isNotEmpty()) responder(it); return true }

        // ----- "modo entrenador", "abre Ritmo" -----
        if (c.matches(ENTRENADOR) && !Fuercitas.instalado(ctx)) { usuario(); responder(EntrenadorActivity.FALTA); Modulos.abrir(ctx); return true }
        if (c.matches(ENTRENADOR)) { usuario(); responder("Modo Entrenador."); Sistema.abrir(ctx, Intent(ctx, EntrenadorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Modo Entrenador", avisar = false); return true }

        // ----- "explícame un tema", "hazme un examen", "repásame lo que fallé", "seguir estudiando" -----
        Rapidos.comando(c)?.let {
            usuario()
            responder(it.dice)
            Sistema.abrir(ctx, Rapidos.intento(ctx, it.ir).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Modo Escuela", avisar = false)
            return true
        }

        // ----- "modo escuela", "abre escuela" -----
        if (c.matches(ESCUELA)) {
            usuario()
            responder("Modo Escuela.")
            Sistema.abrir(ctx, Intent(ctx, EscuelaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Modo Escuela", avisar = false)
            return true
        }

        // ----- "dame el archivo", "guárdalo como juego.py", "abre mi archivo juego.py y arréglalo" -----
        if (Entrega.comando(ctx, original)) return true

        // ----- "descarga el cerebro", "usa el cerebro local", "borra el cerebro" -----
        CerebroLocal.comando(ctx, c)?.let { usuario(); if (it.isNotEmpty()) responder(it); return true }

        // ----- "prueba mis keys", "borrar key de Groq" -----
        Nvidia.comando(ctx, c)?.let { usuario(); responder(it); return true }

        // ----- "modo diseñador", "hazme un diseño de…", "métele más neon" -----
        if (SkillDiseno.comando(ctx, c, original)) return true

        // ----- "hazme una imagen de…", "hazme un video de…", "hazla estilo ULTRON", "anímame esto" -----
        if (Skills.comando(ctx, original)) return true

        // ----- Dormir / despertar -----
        if (c.matches(APAGA_ESCUCHA)) { usuario(); apagarEscucha(ctx); return true }
        if (c.matches(Regex("^(duermete|apagate|apaga te|deja de escuchar|desactivate)\\b.*"))) {
            usuario(); Ajustes.escuchaActiva = false
            EscuchaService.instancia?.actualizarEscucha()
            responder("Escucha desactivada. Para activarla di ${Ajustes.palabraClave}, despierta.")
            return true
        }
        if (c.matches(Regex("^(despierta|despiertate|enciendete|prendete|activate)\\b.*"))) {
            usuario(); Ajustes.escuchaActiva = true; Ajustes.segundoPlano = true
            val e = EscuchaService.instancia
            if (e != null) e.actualizarEscucha() else EscuchaService.iniciar(ctx)
            responder("Escucha activada.")
            return true
        }

        // ----- YouTube, Instagram y TikTok (antes que WhatsApp: "mándale a Pedro por Instagram") -----
        if (redes(ctx, c, original, usuario)) return true

        // ----- WhatsApp -----
        MANDAR.find(c)?.let { m ->
            usuario(); mandarWhatsApp(ctx, m.groupValues[5], mensajeOriginal(original, m.groupValues[7]))
            return true
        }
        MANDAR_SIN_QUE.find(c)?.let { m ->
            // "mándale a pedro hola": prueba 3, 2 y 1 palabras como nombre hasta encontrarlo en tus contactos
            val palabras = m.groupValues[5].split(" ")
            if (palabras.size < 2) return@let
            val k = (minOf(3, palabras.size - 1) downTo 1).firstOrNull { k ->
                val nombre = palabras.take(k).joinToString(" ")
                Contactos.buscar(nombre).isNotEmpty() || NotisService.instancia?.chatDe(nombre) != null
            } ?: 1
            val nombre = palabras.take(k).joinToString(" ")
            val msg = palabras.drop(k).joinToString(" ")
            usuario(); mandarWhatsApp(ctx, nombre, mensajeOriginal(original, msg))
            return true
        }
        if (mensajes(ctx, c, usuario)) return true
        DILE_A.find(c)?.let { m ->
            val nombre = m.groupValues[2]
            // Solo si es alguien real (Contactos, Mis redes o un chat de WhatsApp). Si no, es plática normal.
            if (!destinatarioReal(nombre)) return@let
            usuario(); mandarWhatsApp(ctx, nombre, mensajeOriginal(original, m.groupValues[3]))
            return true
        }
        CONTESTAR.find(c)?.let { m ->
            val n = NotisService.instancia
            val w = n?.ultimoWhats
            // Nunca inventa destinatario: si el último chat no es alguien real (p. ej. un bot), es plática
            if (w != null && !destinatarioReal(w.quien)) return@let
            usuario()
            val msg = mensajeOriginal(original, m.groupValues[3])
            if (!UltronAppPermissions.deja("whatsapp")) return true
            when {
                n == null -> faltaNotis()
                w == null -> responder("No hay un mensaje para contestar.")
                else -> preguntar("¿Lo envío a ${w.quien}?", alCorregir = { otro -> mandarWhatsApp(ctx, otro, msg) }) {
                    responder(if (n.contestar(w, msg)) "Mensaje enviado." else "No pude contestar desde la notificación. Ábrela y contéstale ahí.")
                }
            }
            return true
        }
        LEER_NOTIS.find(c)?.let { m ->
            usuario(); leerNotis(ctx, todas = m.groupValues[3].isNotEmpty(), una = m.value.contains("notificacion") && !m.value.contains("notificaciones"))
            return true
        }

        // ----- 5.7: notas, foco, lugares, cuestionario, despertador con resumen -----
        if (antiRoboVoz(ctx, c, usuario)) return true
        if (apagadoVoz(ctx, c, usuario)) return true
        if (nuevos57(ctx, c, original, usuario)) return true

        // ----- Alarmas, timers y recordatorios (propios, en segundo plano) -----
        ALARMA.find(c)?.let { m ->
            val hm = horaDe(m.groupValues[8]) ?: return@let
            usuario()
            val cuando = Tareas.proxima(hm.first, hm.second, manana = m.groupValues[6].isNotEmpty())
            avisoExacta(ctx, Tareas.programar(ctx, "alarma", cuando, ""), "Alarma a las ${Tareas.decirHora(cuando)}.")
            return true
        }
        TEMPORIZADOR.find(c)?.let { m ->
            val seg = segundosDe(m.groupValues[6]) ?: return@let
            usuario()
            avisoExacta(ctx, Tareas.programar(ctx, "timer", System.currentTimeMillis() + seg * 1000L, duracion(seg)),
                "Temporizador de ${duracion(seg)}.")
            return true
        }
        CUANDO_TERMINE.find(c)?.let { m ->
            usuario()
            cuandoTermine(ctx, tramo(original, c, (m.groups[2] ?: m.groups[4])!!.range))
            return true
        }
        RECUERDAME.find(c)?.let { m ->
            usuario()
            recordar(ctx, tramo(original, c, m.groups[2]!!.range))
            return true
        }
        if (c.matches(Regex("^(que|cuales) (alarmas|recordatorios|avisos|temporizadores|pendientes) (tengo|hay)$"))) {
            usuario()
            val l = Tareas.lista().filter { it.tipo in listOf("alarma", "timer", "recordatorio", "resumen") }
            responder(if (l.isEmpty()) "No tienes alarmas ni recordatorios." else l.joinToString(". ") { t ->
                when (t.tipo) { "alarma" -> "Alarma"; "timer" -> "Temporizador"; "resumen" -> "Despertador con resumen"; else -> "Aviso de ${t.texto.removePrefix("que ")}" } +
                    " a las ${Tareas.decirHora(t.cuando)}"
            } + ".")
            return true
        }
        Regex("^(cancela|borra|quita)\\s+(la |las |el |los |mis |todas las |todos los )?(alarmas?|recordatorios?|avisos?|temporizador(es)?|timers?|pendientes)$").find(c)?.let { m ->
            usuario()
            val tipo = when { m.groupValues[3].startsWith("alarma") -> "alarma"; m.groupValues[3].startsWith("record") || m.groupValues[3].startsWith("aviso") -> "recordatorio"
                m.groupValues[3].startsWith("pend") -> null; else -> "timer" }
            val n = Tareas.cancelar(ctx, tipo)
            responder(if (n == 0) "No había nada que cancelar." else "Cancelados: $n.")
            return true
        }

        // ----- Calendario -----
        if (calendario(ctx, c, original, usuario)) return true

        // ----- Linterna, WiFi, Bluetooth -----
        LINTERNA.find(c)?.let { m ->
            usuario()
            val v = m.groupValues[1]
            val prender = when { v.startsWith("apag") || v == "quita" -> false; v.isEmpty() -> null; else -> true }
            val r = Sistema.linterna(ctx, prender)
            responder(when (r) { null -> "No pude usar la linterna. Cierra la cámara e inténtalo otra vez."; true -> "Linterna encendida."; false -> "Linterna apagada." })
            return true
        }
        WIFI_BT.find(c)?.let { m ->
            usuario()
            val wifi = m.groupValues[3].startsWith("wi")
            val nombre = if (wifi) "WiFi" else "Bluetooth"
            // Android no deja a ninguna app prenderlos sola: hay que abrir el panel
            // Sin preguntar (solo llamadas y WhatsApp piden "sí")
            responder("Android no permite cambiar el $nombre directamente. Toca la notificación para abrir el panel.")
            val i = if (wifi) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            Sistema.ofrecerAjustes(ctx, i, "el panel de $nombre")
            return true
        }

        // ----- Llamar y rutas: ocupan abrir otra app -----
        LLAMAR.find(c)?.let { m -> usuario(); llamar(ctx, m.groupValues[3]); return true }
        LLEVAME.find(c)?.let { m ->
            usuario()
            if (!UltronAppPermissions.dejaPaquete(ctx, "com.google.android.apps.maps")) return true
            val lugar = mensajeOriginal(original, m.groupValues[3])
            Sistema.abrir(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(lugar)))
                .setPackage("com.google.android.apps.maps"), "Maps")
            responder("Ruta a $lugar.")
            return true
        }

        // ----- Spotify: solo abre la app buscando lo que pediste, sin tu cuenta -----
        if (c.matches(PON_MUSICA)) { usuario(); UltronSpotify.abrir(ctx); return true }
        if (!c.contains(Regex("\\ben $YT$"))) PLAYLIST.find(c)?.let { m ->
            usuario()
            UltronSpotify.buscar(ctx, paraSpotify(original, m.groupValues[5]), playlist = true)
            return true
        }

        // ----- Música sin abrir la app -----
        val musica = when {
            c.matches(Regex("^(pausa|pausala|pausar|pausa la musica|para la musica|deten la musica|quita la musica)$")) -> "pausa"
            c.matches(Regex("^(sigue|siguele|continua|reanuda|play|dale play|quita la pausa)$")) -> "play"
            c.matches(Regex("^(siguiente|siguiente cancion|la que sigue|otra cancion|cambia la cancion|salta(la)?)$")) -> "siguiente"
            c.matches(Regex("^(anterior|cancion anterior|la anterior|regresa la cancion)$")) -> "anterior"
            c.matches(Regex("^(que cancion es|que cancion es esta|como se llama (esta|la) cancion|que suena|que esta sonando)$")) -> "cual"
            else -> null
        }
        if (musica != null) { usuario(); controlarMusica(ctx, musica); return true }

        // ----- Buscar -----
        YOUTUBE.find(c)?.let { m ->
            // "pon Peso Pluma en YouTube" / "busca Peso Pluma en YouTube": ya lo pediste, se abre directo
            usuario()
            val q = mensajeOriginal(original.replace(Regex("(?i)\\s+en\\s+(youtube|you tube|yutub)\\s*$"), ""), m.groupValues[2])
            youtube(ctx, q, poner = !m.groupValues[1].startsWith("busca"))
            return true
        }
        INTERNET.find(c)?.let { m ->
            if (Nvidia.hayPlatica) { Cerebro.preguntar(ctx, original); return true }
            usuario()
            val q = mensajeOriginal(original.replace(Regex("(?i)\\s+en (internet|google)\\s*$"), ""), m.groupValues[3])
            if (!hayInternet(ctx)) { responder(SIN_INTERNET); return true }
            Historial.pensando = true
            Wikipedia.buscar(q) { Historial.pensando = false; responder(it ?: Cerebro.falta("Tavily")) }
            return true
        }

        // ----- Abrir apps: solo cuando tú dices "abre…" -----
        ABRIR.find(c)?.let { m ->
            val clave = UltronAppPermissions.claveDicha(m.groupValues[2])
            val pkg = if (clave == "banco") null else buscarApp(m.groupValues[2])   // "la app del banco" no es ULTRON
            if (pkg != null) { usuario(); abrirApp(ctx, pkg); return true }
            // Las de tu lista por como les dices: "abre la galería", "abre el banco"
            if (clave != null) {
                usuario()
                if (!UltronAppPermissions.deja(clave)) return true
                val i = UltronAppPermissions.intentDe(ctx, clave)
                val dicho = mensajeOriginal(original, m.groupValues[2])
                if (i == null) responder("No tienes esa app.") else { responder("Abriendo $dicho."); Sistema.abrir(ctx, i, dicho) }
                return true
            }
            // Cualquier otra app instalada por su nombre ("abre Netflix")
            val otra = Sistema.appPorNombre(ctx, mensajeOriginal(original, m.groupValues[2])) ?: return@let
            val i = ctx.packageManager.getLaunchIntentForPackage(otra) ?: return@let
            usuario()
            if (!UltronAppPermissions.dejaPaquete(ctx, otra)) return true
            val nombre = try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(otra, 0)).toString() } catch (_: Exception) { "la app" }
            responder("Abriendo $nombre.")
            Sistema.abrir(ctx, i, nombre)
            return true
        }
        if (!c.contains(Regex("\\b(alarma|temporizador|timer|linterna)\\b"))) SPOTIFY.find(c)?.let { m ->
            usuario()
            val artista = m.groupValues[2].replace(Regex("^(musica|canciones|algo) de\\s+"), "")
            UltronSpotify.buscar(ctx, paraSpotify(original, artista), playlist = false)
            return true
        }

        // ----- Ver y usar el cel: solo cuando tú lo pides (todo local, nada a internet) -----
        if (usarCel(ctx, c, original, usuario)) return true

        if (c.matches(Regex("^(que hora es|dime la hora|la hora)$"))) { usuario(); responder(hora()); return true }
        if (c.matches(Regex("^(silencio|callate|detente|alto)$"))) { usuario(); Cerebro.callar(); Voz.parar(); return true }
        // "Ultron WhatsApp" sin verbo (solo frases cortas): eso es pedir abrirla
        if (c.split(" ").size <= 3) buscarApp(c)?.takeIf { it != ULTRON }?.let { usuario(); abrirApp(ctx, it); return true }
        return false
    }

    private val VER = Regex("^(que dice aqui|que dice ahi|que dice esto|que dice la pantalla|que hay en (la |mi )?pantalla|que estoy viendo|que ves|que ves en (la |mi )?pantalla|que tengo en (la |mi )?pantalla|leeme esto|lee esto|leeme lo que dice|leeme la pantalla|lee la pantalla)$")
    private val PICALE = Regex("^(picale|pica|picarle|dale click|dale clic|dale clik|presiona|aprieta|pulsa|apachurra)\\s+(a\\s+|en\\s+|al\\s+|el\\s+|la\\s+|el boton( de)?\\s+|en el boton( de)?\\s+)?(.+)$")
    private val BAJALE = Regex("^(bajale|baja|mas abajo|scroll abajo|baja la pantalla|bajale tantito|desliza abajo|para abajo)$")
    private val SUBELE = Regex("^(subele|sube|mas arriba|scroll arriba|sube la pantalla|subele tantito|desliza arriba|para arriba)$")
    private val ATRAS = Regex("^(regresate|regresa|atras|ve para atras|ve pa tras|vete para atras|dale atras|pagina anterior)$")
    private val ESCRIBE = Regex("^(escribe|escribeme|teclea)\\s+(.+)$")

    /** "¿Qué dice aquí?", "pícale a Enviar", "bájale", "súbele", "regrésate", "escribe hola" */
    private fun usarCel(ctx: Context, c: String, original: String, usuario: () -> Unit): Boolean {
        val accion = when {
            c.matches(VER) -> "ver"
            c.matches(BAJALE) -> "abajo"
            c.matches(SUBELE) -> "arriba"
            c.matches(ATRAS) -> "atras"
            PICALE.matches(c) -> "picale"
            ESCRIBE.matches(c) && !c.matches(Regex("^escribe(le)?\\s+a\\s+.+\\s+que\\s+.+$")) -> "escribe"
            else -> return false
        }
        usuario()
        val s = servicioCel(ctx) ?: return true
        // En un banco, nada. En las que no autorizaste, no pica ni escribe (ni pica el icono de una prohibida).
        val enPantalla = s.appEnPantalla()
        val inicio = enPantalla != null && enPantalla == pantallaInicio(ctx)
        val icono = if (inicio && accion == "picale") Sistema.appPorNombre(ctx, PICALE.find(c)!!.groupValues[5]) else null
        if (enPantalla != null && accion != "atras" && (UltronAppPermissions.esBanco(ctx, enPantalla) ||
                accion in listOf("picale", "escribe") && !inicio && !UltronAppPermissions.canOpenPackage(ctx, enPantalla) ||
                icono != null && !UltronAppPermissions.canOpenPackage(ctx, icono))) {
            responder(UltronAppPermissions.negado()); return true
        }
        when (accion) {
            "ver" -> {
                val leido = s.leer()
                if (leido == null) { responder("No hay texto en la pantalla. Si estás en ULTRON, abre la otra app y pregunta desde ahí."); return true }
                val (app, texto) = leido
                val corto = if (texto.length > 700) texto.take(700).substringBeforeLast(' ') + ". Hay más texto." else texto
                responderPrivado("En $app dice: " + corto.replace("\n", ". "))
            }
            "abajo" -> responder(if (s.scrollAbajo()) "Listo." else "No se pudo bajar.")
            "arriba" -> responder(if (s.scrollArriba()) "Listo." else "No se pudo subir.")
            "atras" -> { s.presionarAtras(); responder("Listo.") }
            "picale" -> {
                val que = mensajeOriginal(original, PICALE.find(c)!!.groupValues[5])
                responder(if (s.clickPorTexto(que)) "Se tocó $que." else "No encontré $que en la pantalla.")
            }
            "escribe" -> {
                val txt = mensajeOriginal(original, ESCRIBE.find(c)!!.groupValues[2])
                responder(if (s.escribir(txt)) "Texto escrito: $txt." else "No encontré dónde escribir. Toca el campo de texto y repite el comando.")
            }
        }
        return true
    }

    internal fun pantallaInicio(ctx: Context) = ctx.packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

    /** El servicio listo; si falta permiso pide "Dame permiso para ver tu pantalla" y deja la notificación para dárselo */
    private fun servicioCel(ctx: Context): UltronAccessibilityService? {
        val s = UltronAccessibilityService.instancia
        if (Ajustes.verPantalla && s != null && UltronAccessibilityService.activo(ctx)) return s
        Ajustes.verPantalla = true   // tú lo pediste: al prender ULTRON en Accesibilidad ya queda listo
        responder("Falta el permiso para ver tu pantalla: solo cuando me lo pides leo el texto que tengas abierto, nunca contraseñas, y no sale de tu cel. Toca la notificación y activa ULTRON ver y usar el celular.")
        Sistema.ofrecerAjustes(ctx, UltronAccessibilityService.intentAjustes(ctx), "Accesibilidad")
        return null
    }

    // ================= YouTube, Instagram y TikTok =================
    private fun redes(ctx: Context, c: String, original: String, usuario: () -> Unit): Boolean {
        if (c.matches(YT_SHORTS)) { usuario(); Redes.abrirShorts(ctx, ""); return true }
        YT_PON.find(c)?.let { m -> usuario(); youtube(ctx, mensajeOriginal(original, m.groupValues[4]), poner = true); return true }
        YT_BUSCA.find(c)?.let { m -> usuario(); youtube(ctx, mensajeOriginal(original, m.groupValues[4]), poner = false); return true }
        if (c.matches(YT_PAUSA)) { usuario(); Redes.pausarYouTube(ctx); return true }
        if (c.matches(YT_SIGUE)) { usuario(); Redes.siguienteYouTube(ctx); return true }

        (IG_DM.find(c)?.let { m -> m.groupValues[6] to m.groupValues[9] }
            ?: IG_DM2.find(c)?.let { m -> m.groupValues[4] to m.groupValues[9] })?.let { (nombre, msg) ->
            usuario(); if (!UltronAppPermissions.deja("instagram")) return true
            val mensaje = if (msg.isEmpty()) "" else mensajeOriginal(original, msg)
            conArroba(nombre, Redes.RED_IG) { u, quien -> Redes.abrirDMInstagram(ctx, u, mensaje, quien) }
            return true
        }
        if (c.matches(IG_DMS)) { usuario(); if (!UltronAppPermissions.deja("instagram")) return true; Redes.abrirDMsInstagram(ctx); return true }
        if (c.matches(IG_REELS)) { usuario(); if (!UltronAppPermissions.deja("instagram")) return true; Redes.abrirReels(ctx); return true }
        IG_PERFIL.find(c)?.let { m ->
            usuario(); if (!UltronAppPermissions.deja("instagram")) return true; conArroba(m.groupValues[4], Redes.RED_IG) { u, _ -> Redes.abrirInstagram(ctx, u) }; return true
        }
        if (c.matches(IG_ABRE)) { usuario(); if (!UltronAppPermissions.deja("instagram")) return true; Redes.abrirInstagram(ctx, null); return true }

        if (c.matches(TT_DM)) {
            usuario(); if (!UltronAppPermissions.deja("tiktok")) return true; responder("TikTok no permite que otras apps envíen mensajes. Abriendo tu bandeja de TikTok.")
            Redes.abrirInboxTikTok(ctx); return true
        }
        (TT_BUSCA.find(c)?.groupValues?.get(3) ?: TT_BUSCA2.find(c)?.groupValues?.get(2))?.let { q ->
            usuario(); if (!UltronAppPermissions.deja("tiktok")) return true; Redes.buscarTikTok(ctx, mensajeOriginal(original.replace(Regex("(?i)\\s+en\\s+tik\\s*t[oa][kc]\\s*$"), ""), q)); return true
        }
        if (c.matches(TT_INBOX)) { usuario(); if (!UltronAppPermissions.deja("tiktok")) return true; Redes.abrirInboxTikTok(ctx); return true }
        TT_PERFIL.find(c)?.let { m ->
            usuario(); if (!UltronAppPermissions.deja("tiktok")) return true; conArroba(m.groupValues[4], Redes.RED_TT) { u, _ -> Redes.abrirPerfilTikTok(ctx, u) }; return true
        }
        if (c.matches(TT_ABRE)) { usuario(); if (!UltronAppPermissions.deja("tiktok")) return true; Redes.abrirTikTok(ctx); return true }
        return false
    }

    /** "shorts" nunca se busca como video normal: abre Shorts (con tema si lo dijiste) */
    private fun youtube(ctx: Context, q: String, poner: Boolean) {
        val n = normalizar(q)
        if (Regex("\\bshorts?\\b").containsMatchIn(n)) {
            val tema = q.replace(Regex("(?i)\\b(youtube|los|unos|shorts?)\\b"), " ").trim()
                .replace(Regex("(?i)^(de|del|sobre|con)\\s+"), "").replace(Regex("\\s+"), " ").trim()
            Redes.abrirShorts(ctx, tema)
            return
        }
        if (poner) Redes.ponerYouTube(ctx, q) else Redes.buscarYouTube(ctx, q)
    }

    /**
     * Saca el @ de esa persona: guardado en Mis redes, o lo que dijiste si ya es un @ ("arroba pedro punto g").
     * Si no lo sabe pregunta "¿Cuál es el @ de Pedro en Instagram?" y lo guarda para la próxima.
     */
    private fun conArroba(dicho: String, red: String, usar: (usuario: String, quien: String) -> Unit) {
        Redes.yaEsUsuario(dicho)?.let { usar(it, it); return }
        val quien = Redes.quien(dicho)
        (Redes.arroba(quien, red) ?: Redes.arroba(dicho, red))?.let { usar(it, quien); return }
        fun preguntarArroba(p: String) {
            preguntarCual(p, "Cancelado.") { c, _ ->
                val u = Redes.limpiarUsuario(c)
                if (u == null) preguntarArroba("El @ no se escuchó con claridad. ¿Cuál es el @ de $quien en $red? Puedes decir punto y guion bajo.")
                else { Redes.guardar(quien, red, u); usar(u, quien) }
            }
        }
        preguntarArroba("¿Cuál es el @ de $quien en $red?")
    }

    /** ¿Es alguien que de verdad existe? Contactos, Mis redes, o un número. Los bots, no. */
    private fun destinatarioReal(nombre: String): Boolean {
        val n = normalizar(nombre)
        if (n.contains(Regex("\\b(ai|ia|bot|chatgpt|gemini)\\b"))) return false
        if (nombre.count { it.isDigit() } >= 8) return true
        if (Contactos.buscar(nombre).isNotEmpty()) return true
        if (Redes.arroba(nombre, Redes.RED_IG) != null || Redes.arroba(nombre, Redes.RED_TT) != null) return true
        return NotisService.instancia?.chatDe(nombre) != null
    }

    // ================= Calendario (CalendarContract del cel; nunca la IA, nunca inventa) =================
    private const val CAL = "(calendario|agenda)"
    private val CAL_PON1 = Regex("^(pon|ponme|agrega|agregame|anota|anotame|apunta|apuntame|mete|guarda|agenda|agendame)\\s+(en|a|al)\\s+(mi |el |la )?$CAL\\s+(.+)$")
    private val CAL_PON2 = Regex("^(pon|ponme|agrega|agregame|anota|anotame|apunta|apuntame|mete|guarda)\\s+(.+?)\\s+(en|a|al)\\s+(mi |el |la )?$CAL\\b\\s*(.*)$")
    private val CAL_AGENDA = Regex("^(agenda|agendame)\\s+(.+)$")
    private val CAL_QUE = Regex("^(y )?(que|q) (tengo que hacer|tengo pendiente|tengo agendado|tengo|hay)\\b\\s*(.*)$")
    private val CAL_MI_AGENDA = Regex("^(mi|ver mi|lee mi|leeme mi|dime mi) $CAL( de| para)?\\s*(.*)$")
    private val CAL_PROXIMO = Regex("^(cual es |que es |dime )?(mi )?(proximo|siguiente) (evento|pendiente|cita|compromiso)( en mi $CAL)?$")
    private val CAL_CUANDO = Regex("^(cuando|a que hora|que dia) (tengo|es|son|me toca|toca) (el |la |los |las |mi |mis )?(.+?)( en mi $CAL)?$")
    private val CAL_BORRA1 = Regex("^(borra|borrame|elimina|quita|quitame|cancela)\\s+(el evento |la cita |el |la |mi )?(.+?)\\s+(de|del)\\s+(mi |el |la )?$CAL$")
    private val CAL_BORRA2 = Regex("^(borra|borrame|elimina|quita|cancela)\\s+(el evento |la cita |el |la |mi )?(.+)$")
    private val ALARMA_PARA = Regex("^(pon(me)?\\s+)?(una\\s+)?alarma\\s+(para|de)\\s+(el |la |mi )?(.+)$")

    /** Texto original (con acentos) de un pedazo del texto normalizado */
    private fun tramo(original: String, c: String, r: IntRange): String {
        if (r.isEmpty()) return ""
        val toks = Normalizer.normalize(original.trim(), Normalizer.Form.NFC).split(Regex("\\s+")).filter { normalizar(it).isNotEmpty() }
        if (toks.joinToString(" ") { normalizar(it) } != c) return c.substring(r).trim()
        val antes = c.substring(0, r.first).split(" ").count { it.isNotEmpty() }
        val n = c.substring(r).split(" ").count { it.isNotEmpty() }
        return toks.drop(antes).take(n).joinToString(" ").trim('¿', '?', '¡', '!', '.', ',')
    }

    /** Respuesta que NO se guarda en el historial (solo burbuja local + voz) */
    private fun responderLocal(t: String, alTerminar: (() -> Unit)? = null) {
        Historial.agregarEfimero("assistant", t)
        Voz.decir(t, alTerminar = alTerminar)
    }

    private fun burbujaEvento(e: Calendario.Evento) =
        Historial.agregarEvento("📅 ${e.titulo} - ${FechaVoz.corto(e.inicio, e.todoElDia)}", e.id, e.inicio)

    private fun decirEvento(e: Calendario.Evento) =
        if (e.todoElDia) "${FechaVoz.decirDia(e.inicio)} todo el día ${e.titulo}" else "${FechaVoz.decirCuando(e.inicio)} ${e.titulo}"

    private fun calendario(ctx: Context, c: String, original: String, usuario: () -> Unit): Boolean {
        // ----- Agregar -----
        val pon = CAL_PON1.find(c)?.let { tramo(original, c, it.groups[5]!!.range) }
            ?: CAL_PON2.find(c)?.let { m -> (tramo(original, c, m.groups[2]!!.range) + " " + (m.groups[6]?.let { tramo(original, c, it.range) } ?: "")).trim() }
            ?: CAL_AGENDA.find(c)?.let { m -> val p = FechaVoz.entender(m.groupValues[2]); if (p.tieneHora || p.dia != null) tramo(original, c, m.groups[2]!!.range) else null }
        if (pon != null) {
            usuario()
            if (!Calendario.permiso(ctx)) { responder(Calendario.SIN_PERMISO); return true }
            agregarAlCalendario(ctx, FechaVoz.entender(pon), alarma = false)
            return true
        }
        // ----- Alarma para un evento -----
        ALARMA_PARA.find(c)?.let { m ->
            val que = tramo(original, c, m.groups[6]!!.range)
            val plan = FechaVoz.entender(que)
            val ev = if (Calendario.permiso(ctx)) Calendario.buscarEvento(plan.titulo).firstOrNull { it.inicio > System.currentTimeMillis() } else null
            usuario()
            when {
                ev != null -> {
                    avisoExacta(ctx, Tareas.programar(ctx, "alarma", ev.inicio, ev.titulo),
                        "Alarma programada para ${ev.titulo} ${FechaVoz.decirCuando(ev.inicio)}.", privado = true)
                    burbujaEvento(ev)
                }
                !Calendario.permiso(ctx) && !plan.tieneHora -> responder(Calendario.SIN_PERMISO)
                else -> agregarAlCalendario(ctx, plan, alarma = true)
            }
            return true
        }
        // ----- ¿Qué tengo hoy / mañana / el viernes? -----
        val diaPedido: Pair<Long, String>? = run {
            val rest = CAL_QUE.find(c)?.groupValues?.get(4) ?: CAL_MI_AGENDA.find(c)?.groupValues?.get(4) ?: return@run null
            val enCal = Regex("\\b(en )?(mi |el |la )?$CAL\\b").containsMatchIn(rest) || CAL_MI_AGENDA.matches(c)
            val r = rest.replace(Regex("\\b(en |de )?(mi |el |la )?$CAL\\b"), " ").replace(Regex("^\\s*(para|en|de)\\s+"), " ").trim()
            if (r.isEmpty()) return@run if (enCal) System.currentTimeMillis() to "hoy" else null
            val d = FechaVoz.soloDia(r) ?: return@run null
            d.timeInMillis to FechaVoz.decirDia(d.timeInMillis)
        }
        if (diaPedido != null) {
            usuario()
            if (!Calendario.permiso(ctx)) { responder(Calendario.SIN_PERMISO); return true }
            val (ms, cuando) = diaPedido
            val l = Calendario.eventosDe(ms)
            val Cuando = cuando.replaceFirstChar { it.uppercase() }
            if (l.isEmpty()) responderPrivado(if (cuando == "hoy") "Hoy no tienes eventos en tu calendario." else "$Cuando no tienes eventos en tu calendario.")
            else {
                val partes = l.map { e -> if (e.todoElDia) "todo el día ${e.titulo}" else "a las ${FechaVoz.decirHora(e.inicio)} ${e.titulo}" }
                val lista = if (partes.size == 1) partes[0] else partes.dropLast(1).joinToString(", ") + " y " + partes.last()
                responderPrivado("$Cuando tienes ${l.size}: $lista.")
                l.forEach { burbujaEvento(it) }
            }
            return true
        }
        if (c.matches(CAL_PROXIMO)) {
            usuario()
            if (!Calendario.permiso(ctx)) { responder(Calendario.SIN_PERMISO); return true }
            val e = Calendario.proximoEvento()
            if (e == null) responderPrivado("No tienes eventos próximos en tu calendario.") else { responderPrivado("Próximo evento: ${decirEvento(e)}."); burbujaEvento(e) }
            return true
        }
        // ----- ¿Cuándo tengo dentista? -----
        CAL_CUANDO.find(c)?.let { m ->
            val que = m.groupValues[4]
            val conTengo = m.groupValues[2] == "tengo" || m.groupValues[2] == "me toca" || m.groupValues[5].isNotEmpty()
            if (!Calendario.permiso(ctx)) { if (!conTengo) return@let; usuario(); responder(Calendario.SIN_PERMISO); return true }
            val e = Calendario.buscarEvento(que).firstOrNull { it.fin > System.currentTimeMillis() }
            if (e == null && !conTengo) return@let          // "¿cuándo es navidad?" es plática
            usuario()
            if (e == null) responderPrivado("No encontré $que en tu calendario.")
            else { responderPrivado("Tienes ${e.titulo} ${if (e.todoElDia) FechaVoz.decirDia(e.inicio) + " todo el día" else FechaVoz.decirCuando(e.inicio)}."); burbujaEvento(e) }
            return true
        }
        // ----- Borrar (siempre pregunta) -----
        val borrar = CAL_BORRA1.find(c)?.let { it.groupValues[3] to true } ?: CAL_BORRA2.find(c)?.let { it.groupValues[3] to false }
        if (borrar != null) {
            val (que, dijoCal) = borrar
            if (!Calendario.permiso(ctx)) { if (!dijoCal) return false; usuario(); responder(Calendario.SIN_PERMISO); return true }
            val ahora = System.currentTimeMillis()
            val l = Calendario.buscarEvento(que)
            val e = l.firstOrNull { it.fin > ahora } ?: l.lastOrNull()
            if (e == null) { if (!dijoCal) return false; usuario(); responderPrivado("No encontré $que en tu calendario."); return true }
            usuario()
            borrarDelCalendario(e)
            return true
        }
        return false
    }

    /** "Avísame cuando Claude termine", "avísame cuando acabe mi hermana" */
    private val CUANDO_TERMINE = Regex("^(?:avisame|avisarme|recuerdame|dime) cuando (?:(ya )?(.+?) (?:ya )?(?:termine|termines|acabe|terminen|acaben|este listo|este lista)|(ya )?(?:termine|acabe) (.+?))( (?:de|con|el|la|su|lo) .*)?$")

    /** No lo puede ver: ofrece avisarte a una hora. "Sí" = a esa, o di otra ("a las 6"). */
    private fun cuandoTermine(ctx: Context, dicho: String) {
        val quien = dicho.replace(Regex("^(?i)mis? ")) { if (it.value.trim().length > 2) "tus " else "tu " }
        val cinco = 5 * 60_000L
        val hora = (System.currentTimeMillis() + 30 * 60_000L + cinco - 1) / cinco * cinco
        val cosa = "que revises si $quien ya terminó"
        fun poner(cuando: Long) =
            avisoExacta(ctx, Tareas.programar(ctx, "recordatorio", cuando, cosa), "Aviso programado a las ${FechaVoz.decirHora(cuando)}: $cosa." + Avisos.pero(ctx))
        preguntarCual("No tengo acceso a lo que hace $quien, ${Ajustes.yo}. ¿Programo un aviso a las ${FechaVoz.decirHora(hora)} para que revises si ya terminó?",
            siNo = "Aviso no programado.") { c, o ->
            val otra = FechaVoz.entender(o).inicio()
            when {
                otra != null -> poner(otra)
                esSi(c) -> poner(hora)
                else -> responder("Aviso no programado.")
            }
        }
    }

    /** "Recuérdame llamar a Pedro en 10 minutos": alarma propia (AlarmaReceiver) + evento en el calendario si hay permiso */
    private fun recordar(ctx: Context, que: String) {
        val plan = FechaVoz.entender(que)
        // "que saque la basura en 10 min" o "en 10 min que saque la basura"
        val n = normalizar(que)
        val cosa = Avisos.cosa(plan.titulo, dijoQue = n.startsWith("que ") || n.contains("que " + normalizar(plan.titulo)))
        val titulo = cosa.removePrefix("que ")
        if (!plan.tieneHora) {
            preguntarCual("¿A qué hora lo programo?", siNo = "Recordatorio no programado.") { c2, o ->
                val extra = if (Regex("^(a las|a la|en |al |dentro de|manana|hoy|el |pasado)").containsMatchIn(c2)) o else "a las $o"
                if (!FechaVoz.entender(extra).tieneHora) { responderLocal("No entendí la hora. Di por ejemplo: en 10 minutos o a las 5."); return@preguntarCual }
                recordar(ctx, "$que $extra")
            }
            return
        }
        val cuando = plan.inicio() ?: return
        val exacta = Tareas.programar(ctx, "recordatorio", cuando, cosa)
        val texto = "${if (cosa.startsWith("que ")) "Aviso programado:" else "Recordatorio programado:"} $cosa ${if (plan.exacto != null && cuando - System.currentTimeMillis() < 3 * 3_600_000L) "a las " + FechaVoz.decirHora(cuando) else FechaVoz.decirCuando(cuando)}." + Avisos.pero(ctx)
        if (exacta) responderLocal(texto) else responderLocal("$texto Activa Alarmas exactas en Ajustes para que sea al minuto.")
        if (Calendario.permiso(ctx)) Calendario.agregarEvento(titulo, cuando, cuando + 30 * 60_000L, "Recordatorio de ULTRON", -1)?.let { id ->
            burbujaEvento(Calendario.Evento(id, titulo, cuando, cuando + 30 * 60_000L, "", ""))
        }
    }

    private fun borrarDelCalendario(e: Calendario.Evento) {
        // Sin preguntar (solo llamadas y WhatsApp piden "sí"): lo borra y te dice cuál fue
        val cuando = if (e.todoElDia) FechaVoz.decirDia(e.inicio) else FechaVoz.decirCuando(e.inicio).replaceFirst("el ", "del ")
        if (Calendario.borrarEvento(e.id)) { Historial.quitarEvento(e.id); responderPrivado("Evento eliminado: ${e.titulo} $cuando.") }
        else responderLocal("No se pudo eliminar. Bórralo en tu Calendario.")
    }

    /** Pregunta lo que falte (día u hora), nunca inventa. Duración 1 hora; aviso 15 min antes. */
    private fun agregarAlCalendario(ctx: Context, plan: FechaVoz.Plan, alarma: Boolean) {
        val titulo = plan.titulo.ifEmpty { "Evento" }
        if (!plan.tieneHora) {
            if (plan.dia == null) preguntarCual("¿Para qué día lo programo?", siNo = "No se guardó.") { _, o ->
                val p = FechaVoz.entender(o)
                if (!p.tieneHora && p.dia == null) { responderLocal("No entendí la fecha. Di por ejemplo: mañana a las 5."); return@preguntarCual }
                agregarAlCalendario(ctx, FechaVoz.Plan(titulo, p.dia, p.hh, p.mm, p.exacto).also { it.diaSemana = p.diaSemana }, alarma)
            } else preguntarCual("¿A qué hora lo programo?", siNo = "No se guardó.") { c2, o ->
                val p = FechaVoz.entender(if (Regex("^(a las|a la|en |al |para las)").containsMatchIn(c2)) o else "a las $o")
                if (!p.tieneHora) { responderLocal("No entendí la hora. Di por ejemplo: a las 5."); return@preguntarCual }
                agregarAlCalendario(ctx, FechaVoz.Plan(titulo, plan.dia, p.hh, p.mm, p.exacto).also { it.diaSemana = plan.diaSemana }, alarma)
            }
            return
        }
        if (!Calendario.permiso(ctx)) { responder(Calendario.SIN_PERMISO); return }
        val inicio = plan.inicio() ?: return
        val id = Calendario.agregarEvento(titulo, inicio, inicio + 3_600_000L, "Lo puso ULTRON", if (alarma) -1 else 15)
        if (id == null) { responderLocal(Calendario.SIN_CALENDARIO); return }
        val cuando = FechaVoz.decirCuando(inicio)
        if (alarma) avisoExacta(ctx, Tareas.programar(ctx, "alarma", inicio, titulo), "Evento agregado a tu calendario con alarma: $titulo $cuando.", privado = true)
        else responderPrivado("Evento agregado a tu calendario: $titulo $cuando. Recibirás un aviso 15 minutos antes.")
        burbujaEvento(Calendario.Evento(id, titulo, inicio, inicio + 3_600_000L, "", ""))
    }

    // ================= 5.7: Notas, Modo foco, Lugares, Cuestionario, Despertador con resumen, Batería =================
    private val FOCO_ON = Regex("^(ponme|pon|activa|prende|entra a|entra en|inicia)\\s+(el )?modo (foco|escuela|estudio|concentracion|tarea)\\s*(por |de |durante )?(.*)$")
    private val FOCO_OFF = Regex("^(quitame|quita|desactiva|apaga|termina|sal del|salte del|sal de) (el )?modo (foco|escuela|estudio|concentracion|tarea)$")
    private val LUGAR = Regex("^cuando (llegue|este|entre|salga|me vaya) (a|al|en|de|del) (la |el |mi |los |las )?(.+?),? (recuerdame|avisame|dime|que me recuerdes|me recuerdas) (que |de )?(.+)$")
    private val LUGAR_AL_REVES = Regex("^(.+?) cuando (llegue|este|entre|salga|me vaya) (a|al|en|de|del) (la |el |mi |los |las )?(.+)$")
    private val LUGAR_AQUI = Regex("^(este lugar es|aqui es|guarda este lugar como|guarda aqui como|este es|estoy en) (la |el |mi )?(casa|escuela|trabajo|chamba|metro|gym|gimnasio|oficina|.+)$")
    private val QUIZ = Regex("^(hazme|haz|dame|ponme) (un |una )?(cuestionario|examen|quiz|prueba|preguntas) (de|sobre|del) (.+)$|^preguntame (de|sobre|del) (.+)$")
    private val QUIZ_FIN = Regex("^(ya no|ya|para|parale|termina|cancela|basta|deja el|sal del) ?(el )?(cuestionario|examen|quiz)?$")
    private val DESPIERTA_RESUMEN = Regex("^(despiertame|levantame|ponme el despertador|pon el despertador)\\s+(manana\\s+)?(a las|a la|para las)\\s+(.+?)\\s+con (mi |el |un )?resumen$")

    // ================= Anti-Robo por voz (tu propio cel) =================
    private fun faltaAntiRobo(): String? {
        val f = ArrayList<String>()
        if (!AntiRobo.hayPin()) f.add("tu PIN")
        if (!MiVoz.entrenada()) f.add("entrenar tu voz")
        if (Ajustes.contactoConfianza.isBlank()) f.add("tu número de confianza")
        return if (f.isEmpty()) null else f.joinToString(", ").replace(Regex(", ([^,]+)$"), " y $1")
    }

    private fun abrirAntiRobo(ctx: Context, elegirAlarma: Boolean = false) =
        Sistema.abrir(ctx, Intent(ctx, AjustesActivity::class.java).putExtra("ir", "antirobo").putExtra("elegirAlarma", elegirAlarma), "Ajustes")

    private fun antiRoboVoz(ctx: Context, c: String, usuario: () -> Unit): Boolean {
        val t = c.removePrefix("ultron ").trim()
        when {
            t.matches(Regex("^(probar|prueba|prueba la|probar la) alarma( del anti ?rr?obo)?$")) -> {
                usuario(); responder("Prueba de alarma, 5 segundos."); AntiRobo.sonar(ctx, 5)
            }
            t.matches(Regex("^(probar|prueba|prueba el|probar el) bloqueo$")) -> {
                usuario()
                if (!AntiRobo.hayPin()) { responder("Primero crea tu PIN en Ajustes, Anti-Robo."); abrirAntiRobo(ctx); return true }
                responder("Bloqueo de prueba. Intenta salir con Inicio; en 10 segundos se quita solo.")
                AntiRobo.probarBloqueo(ctx)
            }
            t.matches(Regex("^(probar|prueba|prueba la|probar la|probar mi) (cara|huella|desbloqueo facial)$")) -> {
                usuario()
                if (!AntiRobo.hayPin()) { responder("Primero crea tu PIN en Ajustes, Anti-Robo."); abrirAntiRobo(ctx); return true }
                if (BloqueoActivity.puedeCara(ctx)) responder("Bloqueo de prueba con cara. Toca el botón de tu cara o huella; en 20 segundos se quita solo.")
                else responder("Tu celular no tiene cara ni huella segura registrada, así que solo sale el PIN. Regístrala en Ajustes del celular, Seguridad. En 20 segundos se quita solo.")
                AntiRobo.probarBloqueo(ctx, 20)
            }
            t.matches(Regex("^(cambiar|cambia|cambiame) (mi |la )?frase de desbloqueo$")) -> {
                usuario(); cambiarFrase(desbloqueo = true)
            }
            t.matches(Regex("^(cambiar|cambia|cambiame) (mi |la )?frase( de bloqueo)?$")) -> {
                usuario(); cambiarFrase(desbloqueo = false)
            }
            t.matches(Regex("^(cambiar|cambiame) (mi |la )?alarma( del anti ?rr?obo)?$|^cambia (mi |la )?alarma del anti ?rr?obo$")) -> {
                usuario(); responder("Elige tu audio: tu voz, una sirena u otro."); abrirAntiRobo(ctx, elegirAlarma = true)
            }
            t.matches(Regex("^(activa|activar|prende|prender|enciende) (el |mi )?anti ?rr?obo$")) -> {
                usuario()
                val falta = faltaAntiRobo()
                if (falta != null) { responder("Para activar el Anti-Robo falta $falta. Abriendo Ajustes."); abrirAntiRobo(ctx) }
                else { AntiRobo.activar(ctx); responder("Anti-Robo activado. Si te roban, manda ${Ajustes.fraseBloqueo} desde tu número de confianza.") }
            }
            t.matches(Regex("^(configura|configurar|configurame) (el |mi )?anti ?rr?obo$")) -> {
                usuario()
                val falta = faltaAntiRobo()
                responder(if (falta == null) "La configuración está completa. Ahí puedes cambiar tus frases y tu alarma." else "Falta $falta. También puedes cambiar tus frases y tu alarma.")
                abrirAntiRobo(ctx)
            }
            t.matches(Regex("^(me robaron|me lo robaron|me robaron el cel|me robaron el celular|me robaron mi cel|me robaron mi celular)$")) -> {
                usuario()
                responder("Desde tu número de confianza manda ${Ajustes.fraseBloqueo} por SMS o WhatsApp: se bloquea, suena tu alarma y te llega la ubicación. Desde otro celular: ULTRON BLOQUEAR y tu PIN. Y entra a Encontrar mi dispositivo de Google.")
            }
            else -> return false
        }
        return true
    }

    // ================= Apagado programado (tu cel) =================
    private val APAGA = Regex("^(apaga|apagame|apagar|apagues) (mi |el )?(cel|celular|telefono)\\s*(.*?)\\s*(a las|a la|para las|como a las)\\s+(.+)$")
    private val PROGRAMA_APAGADO = Regex("^(programa|programame|pon|ponme|agenda) (un |el )?apagado( programado)?\\s*(.*?)\\s*(a las|a la|para las)\\s+(.+)$")
    private val QUIERO_APAGADO = Regex("^quiero que (se apague|apagues|me apagues)( mi| el)?( cel| celular| telefono)?\\s*(.*?)\\s*(a las|a la)\\s+(.+)$")

    private fun apagadoVoz(ctx: Context, c: String, usuario: () -> Unit): Boolean {
        val t = c.removePrefix("ultron ").trim()
        if (t.matches(Regex("^(cancela|cancelar|quita|quitame|borra|desactiva) (el |mi )?apagado( programado)?$"))) {
            usuario()
            val habia = Ajustes.apagadoActivo
            Apagado.cancelar(ctx)
            responder(if (habia) "Apagado programado cancelado." else "No había un apagado programado.")
            return true
        }
        if (t.matches(Regex("^(que|cuales) apagados? (tengo|hay)( programados?)?$|^(tengo|hay) (algun )?apagado( programado)?$"))) {
            usuario()
            responder(Apagado.descripcion()?.let { "Tienes apagado programado $it." } ?: "No tienes apagados programados.")
            return true
        }
        val m = APAGA.find(t) ?: PROGRAMA_APAGADO.find(t) ?: QUIERO_APAGADO.find(t) ?: return false
        val todo = (m.groupValues[4] + " " + m.groupValues[6]).trim()
        val repetir = when {
            Regex("\\b(todos los dias|diario|cada dia|siempre|diariamente)\\b").containsMatchIn(todo) -> Apagado.DIARIO
            Regex("\\b(entre semana|de lunes a viernes|lunes a viernes|dias de escuela)\\b").containsMatchIn(todo) -> Apagado.LUNVIE
            else -> Apagado.HOY
        }
        val horaTxt = m.groupValues[6].replace(Regex("\\b(todos los dias|diario|cada dia|siempre|diariamente|entre semana|de lunes a viernes|lunes a viernes|dias de escuela|hoy)\\b"), " ").trim()
        val h = Horas.horaConPeriodo(horaTxt) ?: return false
        // Sin "de la noche/am/pm": para apagar el cel se toma de la noche/tarde (se confirma antes)
        val hh = if (!h.third && h.first in 1..11) h.first + 12 else h.first
        val mm = h.second
        usuario()
        val dia = if (repetir == Apagado.HOY) {
            val cuando = Apagado.proxima(hh, mm, Apagado.HOY)
            if (FechaVoz.decirDia(cuando) == "hoy") "hoy" else "mañana"
        } else Apagado.repetirTexto(repetir)
        preguntar("¿Programo el apagado del celular $dia a las ${Apagado.bonita(hh, mm)}?", "Apagado no programado.") {
            Apagado.programar(ctx, hh, mm, repetir)
            val extra = if (!UltronAccessibilityService.activo(ctx)) " Activa ULTRON ver y usar el celular en Accesibilidad para que ULTRON pueda tocar Apagar." else ""
            responder("Apagado programado $dia a las ${Apagado.bonita(hh, mm)}. Recibirás un aviso 5 minutos antes.$extra")
        }
        return true
    }

    private fun cambiarFrase(desbloqueo: Boolean) {
        val cual = if (desbloqueo) "desbloqueo" else "bloqueo"
        preguntarCual("¿Cuál es tu nueva frase de $cual?", "Sin cambios.") { _, o ->
            val f = AntiRobo.limpiarFrase(o)
            val otra = if (desbloqueo) Ajustes.fraseBloqueo else Ajustes.fraseDesbloqueo
            when {
                !AntiRobo.fraseValida(f) -> responder("La frase es muy corta o muy larga. Usa de 6 a 40 letras.")
                f == otra -> responder("No puede ser igual a tu frase de ${if (desbloqueo) "bloqueo" else "desbloqueo"}.")
                else -> {
                    if (desbloqueo) Ajustes.fraseDesbloqueo = f else Ajustes.fraseBloqueo = f
                    AntiRobo.registrar("Frase de $cual cambiada")
                    responder("Frase de $cual guardada: $f. Solo funciona desde tu número de confianza.")
                }
            }
        }
    }

    // ================= Diario y notas (solo en tu cel: ni Fish, ni el cerebro, ni el chat guardado) =================
    private const val BORRA = "(?:borra|borrame|elimina|quita)"
    /** Grupo 1 = lo que se anota; vacío = no dijiste qué */
    private val NOTA_PON = Regex("^(?:(?:apuntame|apunta|anota|anotame)(?: esto(?! (?:es|fue|no|me)\\b))?|(?:guarda|guardame|haz|hazme|toma) (?:una )?nota|(?:guarda|guardame) (?:esto|en mi diario)(?! (?:en (?!mi diario)|como )))(?: en mi diario)?(?: (?:de )?que)?(?: (.+))?$")
    private val NOTA_LEE = Regex("^(que tengo apuntado|que tengo anotado|leeme mis notas|lee mis notas|mis notas|que notas tengo|dime mis notas|cuales son mis notas|(?:lee|leeme) mi diario)$")
    /** Grupo 1 = ya pasó, seguro es del diario; grupo 2 = de cuándo */
    private val NOTA_DIA = Regex("^(?:(?:dime|leeme|lee) )?(?:((?:que|q|lo que) (?:me )?(?:anote|apunte|anotaste|apuntaste)(?: en (?:mi |el )?diario)?|mi diario)|que tengo (?:anotado|apuntado)|(?:que |mis |las )?notas(?: tengo| hay)?)(?: (?:de |del )?(.+))?$")
    private val NOTA_BORRA_TODAS = Regex("^$BORRA (?:(?:todas )?(?:mis |las )?notas|(?:todo )?mi diario)$")
    private val NOTA_BORRA_ULTIMA = Regex("^$BORRA (?:la |mi )?ultima nota(?: (?:que (?:anote|apunte|guarde)|de mi diario|del diario))?$")
    private val NOTA_BORRA = Regex("^$BORRA (?:la |mi )?nota (?:de |que dice |que )?(.+)$")
    private val DIARIO_ABRE = Regex("^(?:abre|abreme|ver|muestrame|ensename) (?:mi diario|mis notas)$")
    /** Se quedó a medias: "anota que hoy fui a la" */
    private val A_MEDIAS = Regex("(?:^| )(?:que|de|del|la|el|los|las|un|una|y|o|a|al|en|con|para|por|mi|mis|le|me|se)$")
    private const val DESBLOQUEA_BORRAR = "Desbloquea tu cel para borrar notas."

    /** "Oye Ultron, por favor…" y "…, porfa": no son parte de la orden ni de la nota */
    private val ANTES = Regex("^(?:(?:oye|ultron|por favor|porfa) )+")
    private val DESPUES = Regex("(?: (?:por favor|porfa|ultron))+$")
    private fun diario(ctx: Context, todo: String, dicho: String): Boolean {
        val usuario = { Historial.agregarEfimero("user", dicho) }
        val sin = todo.replace(ANTES, "")
        val c = sin.replace(DESPUES, "")
        val original = if (c == todo) dicho else tramo(dicho, todo, (todo.length - sin.length).let { it until it + c.length })
        if (!Regex("\\b(calendario|agenda)\\b").containsMatchIn(c)) NOTA_PON.find(c)?.let { m ->
            usuario(); anotar(m.groups[1]?.let { tramo(original, c, it.range) } ?: "")
            return true
        }
        if (c.matches(DIARIO_ABRE)) {
            usuario()
            if (!conCandado(ctx)) { responder("Tu diario."); Sistema.abrir(ctx, Intent(ctx, DiarioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Tu diario", avisar = false) }
            return true
        }
        if (c.matches(NOTA_LEE)) { usuario(); leerNotas(ctx, Notas.todas(), "Tienes", "No tienes notas guardadas."); return true }
        NOTA_DIA.find(c)?.let { m ->
            val seguro = m.groupValues[1].isNotEmpty(); val cuando = m.groupValues[2]
            val dia = Notas.dia(cuando)
            when {
                dia != null -> { val d = Notas.decirDia(dia.timeInMillis); usuario(); leerNotas(ctx, Notas.deDia(dia), "$d anotaste", "$d no anotaste nada.") }
                !seguro -> return@let
                cuando.isEmpty() -> { usuario(); leerNotas(ctx, Notas.todas(), "Tienes", "No tienes notas guardadas.") }
                Notas.CUANDO.containsMatchIn(cuando) -> { usuario(); responder("Dime un día: hoy, ayer, el martes o el 3 de diciembre.") }
                else -> return@let      // "¿qué anotaste del partido?": plática
            }
            return true
        }
        if (c.matches(NOTA_BORRA_TODAS)) {
            usuario()
            val n = Notas.todas().size
            if (conCandado(ctx, DESBLOQUEA_BORRAR) || ilegibles()) return true
            if (n == 0) responder("No tienes notas guardadas.")
            else preguntar("¿Borro todas tus notas? Son $n. Ya no se pueden recuperar.", "No se borraron.") {
                if (!conCandado(ctx, DESBLOQUEA_BORRAR)) responder(if (Notas.borrarTodas()) "Se borraron todas tus notas." else "No pude borrar tus notas. Siguen guardadas.")
            }
            return true
        }
        val ultima = c.matches(NOTA_BORRA_ULTIMA)
        val que = if (ultima) "" else NOTA_BORRA.find(c)?.groupValues?.get(1) ?: return false
        usuario()
        if (conCandado(ctx, DESBLOQUEA_BORRAR) || ilegibles()) return true
        val nota = (if (ultima) Notas.todas() else Notas.buscar(que)).firstOrNull()
        if (nota == null) responderPrivado(if (ultima) "No tienes notas guardadas." else "No tienes ninguna nota de $que.")
        else preguntar("¿Borro esta nota: ${recorte(nota.texto, 100)}? Ya no se puede recuperar.", "No se borró.", privado = true) {
            if (!conCandado(ctx, DESBLOQUEA_BORRAR)) responder(if (Notas.borrar(nota.id)) "Nota borrada." else DiarioActivity.NO_BORRO)
        }
        return true
    }

    private fun anotar(t: String) {
        val corto = normalizar(t)
        if (corto.isEmpty()) { preguntarCual("¿Qué guardo?", "No se guardó nada.", privado = true) { _, o -> anotar(o) }; return }
        val guarda = {
            val p = t.trim().split(Regex("\\s+"))
            responderPrivado(if (Notas.agregar(t)) "Anotado: ${if (p.size > 8) p.take(8).joinToString(" ").trimEnd(',', '.') + "…" else t.trim().trimEnd('.') + "."}" else DiarioActivity.NO_GUARDO)
        }
        // Lo que se oyó mal, muy corto o a medias se repite antes de guardarlo
        if (porVoz && (dudoso || !corto.contains(' ') || A_MEDIAS.containsMatchIn(corto))) preguntar("¿Anoto esto: ${recorte(t, 200)}?", "No se anotó.", privado = true, accion = guarda)
        else guarda()
    }

    private fun ilegibles() = Notas.ilegibles.also { if (it) responder(Notas.NO_LEO) }

    /** Más de 5: primero dice cuántas y pregunta */
    private fun leerNotas(ctx: Context, l: List<Notas.Nota>, dice: String, ninguna: String) {
        if (conCandado(ctx) || ilegibles()) return
        val lee = { responderPrivado("$dice ${if (l.size == 1) "1 nota" else "${l.size} notas"}: " + l.mapIndexed { i, n -> "${i + 1}. ${recorte(n.texto, 200).trimEnd('.')}" }.joinToString(". ") + ".") }
        when {
            l.isEmpty() -> responderPrivado(ninguna)
            l.size > 5 -> preguntar("$dice ${l.size} notas. ¿Te las leo todas?", "No las leí.", privado = true) { if (!conCandado(ctx)) lee() }
            else -> lee()
        }
    }

    private fun nuevos57(ctx: Context, c: String, original: String, usuario: () -> Unit): Boolean {
        if (diario(ctx, c, original)) return true
        // ----- Modo foco -----
        FOCO_ON.find(c)?.let { m ->
            val resto = m.groupValues[5].trim()
            val seg = if (resto.isEmpty()) 3600 else Horas.segundosDe(resto) ?: return@let
            val min = (seg / 60).coerceAtLeast(1)
            usuario()
            val dnd = Foco.activar(ctx, min)
            val tiempo = if (min % 60 == 0) (if (min == 60) "1 hora" else "${min / 60} horas") else "$min minutos"
            if (dnd) responder("Modo foco activado por $tiempo. Solo recibirás avisos de tu mamá o de tu contacto de confianza.")
            else {
                responder("Modo foco activado por $tiempo: solo recibirás avisos de tu mamá o de tu contacto de confianza. Para silenciar todo el celular falta el permiso de No molestar: toca la notificación.")
                Sistema.ofrecerAjustes(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), "No molestar")
            }
            return true
        }
        if (c.matches(FOCO_OFF)) {
            usuario(); Foco.desactivar(ctx); responder("Modo foco desactivado.")
            return true
        }
        // ----- Recordatorio por lugar -----
        LUGAR_AQUI.find(c)?.let { m ->
            if (m.groupValues[1] == "estoy en" || m.groupValues[1] == "este es") return@let   // muy común en plática
            usuario()
            val nombre = tramo(original, c, m.groups[3]!!.range)
            if (!Lugares.permiso(ctx)) { responder("Activa Ubicación en Ajustes para guardar lugares."); return true }
            Lugares.guardarAqui(ctx, nombre) { ok ->
                responder(if (ok) "Ubicación guardada: $nombre." else "No se pudo obtener tu ubicación. Activa el GPS e intenta otra vez.")
            }
            return true
        }
        val lugar = LUGAR.find(c)?.let { m -> Triple(m.groupValues[3] + tramo(original, c, m.groups[4]!!.range), tramo(original, c, m.groups[7]!!.range), m.groupValues[1].startsWith("salg") || m.groupValues[1] == "me vaya") }
            ?: if (RECUERDAME.containsMatchIn(c)) RECUERDAME.find(c)?.let { r ->
                LUGAR_AL_REVES.find(r.groupValues[2])?.let { m ->
                    val off = r.groups[2]!!.range.first
                    Triple(m.groupValues[4] + tramo(original, c, (m.groups[5]!!.range.first + off)..(m.groups[5]!!.range.last + off)),
                        tramo(original, c, (m.groups[1]!!.range.first + off)..(m.groups[1]!!.range.last + off)),
                        m.groupValues[2].startsWith("salg") || m.groupValues[2] == "me vaya")
                }
            } else null
        if (lugar != null) {
            usuario()
            val (donde, que, salir) = lugar
            recordarEnLugar(ctx, donde, que, salir)
            return true
        }
        if (c.matches(Regex("^(cancela|borra|quita) (los |mis )?recordatorios (por|de) lugar(es)?$"))) {
            usuario(); val n = Lugares.cancelarTodos(ctx)
            responder(if (n == 0) "No tenías recordatorios por lugar." else "Recordatorios eliminados: $n.")
            return true
        }
        // ----- Cuestionario -----
        QUIZ.find(c)?.let { m ->
            val tema = tramo(original, c, (m.groups[5] ?: m.groups[7])!!.range)
            usuario()
            if (!Cerebro.puedeCuestionario) { responder(Cerebro.falta("Groq")); return true }
            if (!hayInternet(ctx)) { responder(SIN_INTERNET); return true }
            if (Plan.sinPreguntas) { responder(Plan.yaNoHay()); return true }
            responder("Preparando 5 preguntas de $tema. Un momento.")
            Cuestionario.generarCuestionario(ctx, tema) { primera ->
                if (primera == null) responder("No me salió el cuestionario. Inténtalo otra vez o pídelo de otro tema.")
                else responder("$primera Contesta A, B o C.")
            }
            return true
        }
        // ----- Despertador con resumen -----
        DESPIERTA_RESUMEN.find(c)?.let { m ->
            val hm = Horas.horaDe(m.groupValues[4]) ?: return@let
            usuario()
            val cuando = Tareas.proxima(hm.first, hm.second, manana = m.groupValues[2].isNotEmpty())
            avisoExacta(ctx, Tareas.programar(ctx, "resumen", cuando, ""),
                "Despertador programado ${FechaVoz.decirCuando(cuando)} con tu resumen: calendario, notas y mensajes.")
            return true
        }
        return false
    }

    private fun recordarEnLugar(ctx: Context, donde: String, que: String, salir: Boolean) {
        if (!Lugares.permiso(ctx)) { responder("Activa Ubicación en Ajustes para usar recordatorios por lugar."); return }
        val aviso = { if (!Lugares.permisoSiempre(ctx)) " Importante: activa Ubicación todo el tiempo en Ajustes para que funcione con el celular guardado." else "" }
        val listo = { lat: Double, lon: Double ->
            Lugares.agregar(ctx, que, donde, lat, lon, salir)
            responder("Recordatorio guardado. Cuando ${if (salir) "salgas de" else "llegues a"} $donde recibirás: $que." + aviso())
        }
        Lugares.lugarGuardado(donde)?.let { (lat, lon) -> listo(lat, lon); return }
        val pedirDireccion = {
            preguntarCual("¿Qué lugar es? Dime la dirección. O cuando estés ahí dime: este lugar es $donde.", "No se guardó.") { _, dir ->
                Lugares.buscarDireccion(ctx, dir) { r -> if (r == null) responder("No encontré esa dirección.") else listo(r.first, r.second) }
            }
        }
        // Solo busca en el mapa si parece dirección (trae número o coma); "la escuela" sola no se adivina
        if (Regex("\\d|,").containsMatchIn(donde) || donde.trim().split(" ").size >= 3)
            Lugares.buscarDireccion(ctx, donde) { r -> if (r == null) pedirDireccion() else listo(r.first, r.second) }
        else pedirDireccion()
    }

    /** EscuchaService: batería baja. Pregunta y SOLO apaga la escucha si dices "sí". */
    fun preguntarBateria(ctx: Context, pct: Int) {
        bateriaA = SystemClock.elapsedRealtime()
        preguntar("Te queda $pct% de batería, $BATERIA$DI", SIGUE) { apagarEscucha(ctx) }
    }
    private var bateriaA = -600_000L
    private const val BATERIA = "¿desactivo la escucha para ahorrar energía?"
    private const val SIGUE = "La escucha sigue activa."
    /** "desactiva la escucha", "apaga la escucha" */
    private val APAGA_ESCUCHA = Regex("(?:(?:oye|ultron|por favor|si|ya) )*(?:desactiva|desactivar|apaga|apagar|quita|quitar) (?:la |tu |el modo )?escucha(?: (?:por favor|permanente|ultron))*")
    private fun apagarEscucha(ctx: Context) {
        Ajustes.segundoPlano = false
        EscuchaService.detener(ctx)
        responder("Escucha desactivada. Las alarmas y el Anti-Robo siguen.")
    }

    private fun faltaNotis() = responder("Activa Leer notificaciones en Ajustes para leer tus mensajes.")
    private fun faltaNotisMensajes() = responder("No hay mensajes nuevos guardados. Activa Lectura de notificaciones en Ajustes para leerlos.")

    // ================= Leer mensajes y notificaciones (solo cuando tú lo pides, nunca inventa) =================
    private val LEER_ULTIMO = Regex("^(leelo|leemelo|que dice|que me dijo|que me dijeron|((lee|leeme|lee me|leer|dime|cual es|cual fue|que dice|que decia) )?(el |mi )?ultimo (mensaje|whats|whatsapp|wasap)|(lee|leeme|lee me|leer|dime|que dice|que decia) (el|mi) (mensaje|whats|whatsapp|wasap))$")
    private val LEER_NOTIS = Regex("^((que|cuales|lee|leeme|lee me|leer|dime|tengo|hay|que dicen|que decian) )?(todas )?((las|mis) )?(ultimas )?notificaciones( tengo| hay| nuevas| me llegaron| me han llegado| llegaron)?$|^que me (llego|ha llegado)( hoy)?$|^me llego algo( nuevo)?$|^((lee|leeme|lee me|leer|dime|cual es|cual fue|que dice|que decia) )?((la|mi) )?(ultima )?notificacion$")
    private val LEER_MENSAJES = Regex("^(lee|leeme|leer|dime|lee me)( todos)? (mis |los |mis ultimos |los ultimos )?(mensajes|whats|whatsapps|wasaps|mensajes de whatsapp)( nuevos)?$")
    private val TENGO_MENSAJES = Regex("^(tengo|hay|me llegaron|me llego) (algun |algunos )?(mensajes?|whats|whatsapps?|wasaps?)( nuevos?)?$|^(me escribio|me escribieron) (alguien|algo)$|^quien me escribio$")
    private val QUE_DIJO = Regex("^(que|q) (me )?(dijo|escribio|mando|puso|contesto|respondio) (.+)$|^(lee|leeme|lee me) (el mensaje|el ultimo mensaje|los mensajes|lo que me (dijo|mando|escribio)) de (.+)$")

    /** "qué dice (el mensaje de) mamá", "último mensaje de mamá". Grupo 1 = pediste un mensaje; grupo 2 = de quién. */
    private val QUE_DICE = Regex("^(?:(?:que|q) (?:dice|dicen|decia) |(?:cual (?:es|fue) )?(?=(?:el |mi )?ultimo ))((?:el |los |mi |mis )?(?:ultimos? )?(?:mensajes?|whats|whatsapps?|wasaps?) (?:de |del ))?(.+)$")
    /** Eso es de tu pantalla o plática: "qué dice la Biblia sobre…" */
    private val NO_ES_NADIE = Regex("\\b(sobre|acerca|pantalla|aqui|ahi|esto|eso)\\b")

    private const val DESBLOQUEA = "Desbloquea tu cel y te las leo."
    private fun conCandado(ctx: Context, dice: String = DESBLOQUEA) = NotificacionesService.candado(ctx).also { if (it) responder(dice) }
    /** El botón de la burbuja 📩 */
    fun leerBurbuja(ctx: Context, texto: String) { if (!conCandado(ctx)) Voz.decirAqui(texto) }

    /** De quién quieres oír el mensaje, y si de verdad existe. null = es plática. */
    private fun queDice(ctx: Context, c: String): String? {
        val m = QUE_DICE.find(c) ?: return null
        val nombre = m.groupValues[2].trim()
        if (nombre.isEmpty() || nombre.split(" ").size > 4 || NO_ES_NADIE.containsMatchIn(nombre)) return null
        if (NotisService.activo(ctx) && NotificacionesService.ultimoDe(nombre, exacto = true) != null) return nombre
        // "la Biblia", "la ley", "el doctor": sin un mensaje suyo no se sabe si es alguien
        if (nombre.contains(Regex("^(el|la|los|las|un|una|en|de)\\b"))) return null
        return nombre.takeIf { m.groupValues[1].isNotEmpty() || Contactos.buscar(it).isNotEmpty() }
    }

    /** Varias seguidas, cada una con su punto */
    private fun unir(l: List<NotificacionesService.Msg>) = l.joinToString(". ") { it.decir().trimEnd('.') } + "."

    /** Desde el historial de las últimas 20, no solo lo que sigue en la barra */
    private fun leerNotis(ctx: Context, todas: Boolean, una: Boolean) {
        if (conCandado(ctx)) return
        if (!NotisService.activo(ctx)) { faltaNotis(); return }
        val cuantas = NotificacionesService.cuantas(todas)
        val l = NotificacionesService.ultimas(if (todas) 20 else if (una) 1 else 5, todas)
        val vivas = if (todas) NotificacionesService.vivas(ctx, NotisService.instancia?.activas() ?: emptyList()) else emptyList()
        if (l.isEmpty() && vivas.isEmpty()) {
            responder("No hay notificaciones nuevas." + if (NotificacionesService.cuantas(true) > 0) " Para las del clima y el sistema, dime: lee todas mis notificaciones." else ""); return
        }
        NotificacionesService.leidos(l.map { it.ultimo })
        var t = l.joinToString(" ") { n ->
            val antes = n.msgs.count { it !== n.ultimo && !it.leido }
            unir(listOf(n.ultimo)) + when (antes) { 0 -> ""; 1 -> " Hay 1 mensaje antes de ese."; else -> " Hay $antes mensajes antes de ese." }
        }
        if (vivas.isNotEmpty()) t = (t + " Ahorita en tu barra: " + vivas.joinToString(". ") { it.corto().trimEnd('.') } + ".").trim()
        if (!una && cuantas > l.size) t += " Y ${cuantas - l.size} más: dime, lee todas mis notificaciones."
        responderPrivado(t)
    }

    private fun mensajes(ctx: Context, c: String, usuario: () -> Unit): Boolean {
        val lista: (List<NotificacionesService.Msg>) -> String = { l -> NotificacionesService.leidos(l); unir(l) }
        val whats = c.contains("whats") || c.contains("wasap")
        if ((c.matches(LEER_ULTIMO) || c.matches(LEER_MENSAJES) || c.matches(TENGO_MENSAJES)) && NotificacionesService.candado(ctx)) { usuario(); responder(DESBLOQUEA); return true }
        when {
            c.matches(LEER_ULTIMO) -> {
                usuario()
                if (!NotisService.activo(ctx)) { faltaNotisMensajes(); return true }
                // Sin mensajes de nadie: lo último que te llegó
                val m = NotificacionesService.ultimo(whats) ?: if (whats) null else NotificacionesService.ultimas(1).firstOrNull()?.ultimo
                if (m == null) responder("No tienes mensajes nuevos.") else responderPrivado(lista(listOf(m)))
                return true
            }
            c.matches(LEER_MENSAJES) -> {
                usuario()
                if (!NotisService.activo(ctx)) { faltaNotisMensajes(); return true }
                val l = NotificacionesService.noLeidos(whats).takeLast(3)
                val u = NotificacionesService.ultimo(whats)
                if (l.isNotEmpty()) responderPrivado(lista(l))
                else if (u != null) responderPrivado("No tienes mensajes nuevos. El último: " + unir(listOf(u)))
                else responder("No tienes mensajes nuevos.")
                return true
            }
            c.matches(TENGO_MENSAJES) -> {
                usuario()
                if (!NotisService.activo(ctx)) { faltaNotisMensajes(); return true }
                val todos = NotificacionesService.noLeidos(whats)
                val l = todos.takeLast(3)
                if (todos.isEmpty()) responder("No tienes mensajes nuevos.") else responderPrivado(when {
                    todos.size == 1 -> "Sí, tienes 1: " + lista(l)
                    else -> "Sí, tienes ${todos.size}: " + l.dropLast(1).also { NotificacionesService.leidos(it) }
                        .joinToString(", ") { it.decir().trimEnd('.') } + " y " + lista(listOf(l.last())) +
                        (if (todos.size > 3) " Para los demás, dime: lee mis mensajes." else "")
                })
                return true
            }
        }
        val dice = queDice(ctx, c)
        val m = QUE_DIJO.find(c)
        if (dice == null && m == null) return false
        val nombre = (dice ?: m!!.groupValues[4].ifEmpty { m.groupValues[8] }).replace(Regex("\\s+(en|por) (el )?(whats|whatsapp|wasap)$"), "").trim()
        if (nombre.isEmpty() || nombre.split(" ").size > 4) return false
        val conMe = dice != null || m!!.groupValues[2].isNotEmpty() || m.groupValues[5].isNotEmpty()
        val msg = if (NotisService.activo(ctx)) NotificacionesService.ultimoDe(nombre, exacto = dice != null) else null
        // "¿Qué dijo Einstein…?" es plática para el cerebro; solo si es alguien tuyo o dijiste "me"
        if (msg == null && !conMe && !destinatarioReal(nombre)) return false
        usuario()
        if (conCandado(ctx)) return true
        when {
            !NotisService.activo(ctx) -> faltaNotisMensajes()
            msg != null -> responderPrivado(lista(listOf(msg)))
            !UltronAppPermissions.canOpen("whatsapp") -> responder("No hay mensajes nuevos de $nombre.")
            else -> preguntar("No hay mensajes nuevos de $nombre, ¿quieres que abra WhatsApp?", siNo = "WhatsApp no se abrió.") {
                val i = ctx.packageManager.getLaunchIntentForPackage("com.whatsapp")
                if (i == null) responder("No tienes WhatsApp.") else { Sistema.abrir(ctx, i, "WhatsApp"); responder("Abriendo WhatsApp.") }
            }
        }
        return true
    }

    private fun avisoExacta(ctx: Context, exacta: Boolean, texto: String, privado: Boolean = false) {
        val sinPermiso = if (Avisos.permiso(ctx) || "Notificaciones" in texto) "" else " Pero falta el permiso de Notificaciones: sin él no va a sonar. Actívalo en Ajustes > PERMISOS."
        val t = (if (exacta) texto else "$texto Activa Alarmas exactas en Ajustes para que sea al minuto.") + sinPermiso
        if (privado) responderPrivado(t) else responder(t)
    }

    private fun buscarApp(nombre: String): String? {
        for ((dicho, pkg) in APPS) if (Regex(".*\\b" + Regex.escape(dicho) + "\\b.*").matches(nombre)) return pkg
        return null
    }

    /** Dijiste "abre X": la abre (eso ya es pedirlo) */
    private fun abrirApp(ctx: Context, pkg: String) {
        if (pkg != ULTRON && !(if (pkg == TELEFONO) UltronAppPermissions.deja("llamadas") else UltronAppPermissions.dejaPaquete(ctx, pkg))) return
        val i = when (pkg) {
            ULTRON -> Intent(ctx, MainActivity::class.java)
            TELEFONO -> Intent(Intent.ACTION_DIAL)
            else -> ctx.packageManager.getLaunchIntentForPackage(pkg)
                ?: if (NOMBRES[pkg] == "Cámara") UltronAppPermissions.intentDe(ctx, "camara") else null
        }
        if (i == null) { responder(if (pkg == UltronSpotify.PAQUETE) UltronSpotify.noInstalado() else "No tienes esa app."); return }
        i.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        responder("Abriendo ${NOMBRES[pkg]}.")
        Sistema.abrir(ctx, i, NOMBRES[pkg] ?: "la app")
    }

    /** Lo que se busca en Spotify, como lo dijiste y sin el "en Spotify" ni el punto final */
    private fun paraSpotify(original: String, normal: String) =
        mensajeOriginal(original.replace(EN_SPOTIFY, ""), normal).trimEnd('.', ',', ';', '!', '?', ' ')

    /** El texto con acentos tal como lo dijiste */
    fun mensajeOriginal(original: String, normal: String): String {
        val nfc = Normalizer.normalize(original.trim(), Normalizer.Form.NFC)
        val palabras = normal.split(" ").size
        val orig = nfc.split(Regex("\\s+"))
        return if (orig.size >= palabras) orig.takeLast(palabras).joinToString(" ") else normal
    }

    /**
     * "Mándale a [nombre] que [mensaje]": lo manda completo, solo después de tu "sí".
     * 1) Si esa persona te escribió, contesta desde la notificación sin abrir WhatsApp.
     * 2) Si no, abre el chat con el mensaje escrito y la Accesibilidad le da enviar (switch "Auto-enviar WhatsApp").
     *    Sin Accesibilidad: deja el mensaje escrito y te avisa.
     */
    private fun mandarWhatsApp(ctx: Context, nombreDicho: String, mensaje: String) {
        if (!UltronAppPermissions.deja("whatsapp")) return
        val n = NotisService.instancia
        val chat = n?.chatDe(nombreDicho)
        if (n != null && chat != null) {
            preguntar("¿Lo envío a $nombreDicho?", alCorregir = { otro -> mandarWhatsApp(ctx, otro, mensaje) }) {
                responder(if (n.contestar(chat, mensaje)) "Mensaje enviado a $nombreDicho." else "No se pudo enviar desde la notificación. Abre WhatsApp y mándalo ahí.")
            }
            return
        }
        // Busca en tus contactos: 1 = directo, 2 o más = "¿Cuál?", 0 = no lo tengo (nunca inventa número)
        conContacto(nombreDicho) { contacto -> confirmarWhatsApp(ctx, contacto, mensaje) }
    }

    /** Encuentra al contacto: si hay varios pregunta "¿Cuál? ¿Pedro García o Pedro López?" */
    private fun conContacto(nombreDicho: String, usar: (Contactos.Contacto) -> Unit) {
        val lista = Contactos.buscar(nombreDicho)
        when {
            // Nunca inventa destinatario: pregunta "¿A quién?" (di "no" para cancelar)
            lista.isEmpty() ->
                if (Contactos.permiso()) preguntarCual("No encontré ese contacto. ¿A quién lo envío?") { _, original -> conContacto(original, usar) }
                else responder("No encontré ese contacto. Activa el permiso de contactos en Ajustes.")
            lista.size == 1 -> usar(lista[0])
            else -> {
                val opciones = lista.take(4)
                val nombres = opciones.map { it.nombre }
                val pregunta = "¿Cuál? ¿" + nombres.dropLast(1).joinToString(", ") + " o " + nombres.last() + "?"
                fun preguntarOtraVez(p: String) {
                    preguntarCual(p) { c, _ ->
                        val elegido = Contactos.elegir(c, opciones)
                        if (elegido != null) usar(elegido) else preguntarOtraVez("No entendí la respuesta. $pregunta")
                    }
                }
                preguntarOtraVez(pregunta)
            }
        }
    }

    private fun confirmarWhatsApp(ctx: Context, contacto: Contactos.Contacto, mensaje: String) {
        val quien = contacto.nombre
        val numero = contacto.numero
        preguntar("¿Lo envío a $quien?", alCorregir = { otro -> mandarWhatsApp(ctx, otro, mensaje) }) {
            val texto = URLEncoder.encode(mensaje, "UTF-8").replace("+", "%20")
            val wa = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$numero?text=$texto")).setPackage("com.whatsapp")
            val env = EnviarService.instancia
            if (Ajustes.autoEnviar && env != null) {
                Sistema.abrir(ctx, wa, "WhatsApp")
                env.enviar(quien, mensaje)
            } else {
                Sistema.abrir(ctx, wa, "WhatsApp")
                responder("El mensaje quedó escrito. Activa el auto-enviar en Ajustes.")
            }
        }
    }

    private fun llamar(ctx: Context, dicho: String) {
        if (!UltronAppPermissions.deja("llamadas")) return
        val digitos = dicho.filter { it.isDigit() }
        if (digitos.length >= 10) { marcar(ctx, dicho, digitos); return }
        conContacto(dicho) { c -> marcar(ctx, c.nombre, if (c.numero.length > 10) "+" + c.numero else c.numero) }
    }

    private fun marcar(ctx: Context, dicho: String, num: String) {
        preguntar("Esto requiere abrir el teléfono. ¿Le llamo a $dicho?", "Cancelado.") {
            val directo = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            val i = Intent(if (directo) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$num"))
            responder("Llamando.") { Sistema.abrir(ctx, i, "el teléfono") }
        }
    }

    // ================= Música =================
    private fun controlarMusica(ctx: Context, accion: String) {
        val mc = NotisService.reproductor(ctx)
        if (accion == "cual") {
            if (!NotisService.activo(ctx)) { responder("Activa Leer notificaciones en Ajustes para saber qué se reproduce."); return }
            val md = mc?.metadata
            val titulo = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            val artista = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            responder(when {
                titulo.isNullOrBlank() -> "No hay nada en reproducción."
                artista.isNullOrBlank() -> "Es $titulo."
                else -> "Es $titulo, de $artista."
            })
            return
        }
        val tc = mc?.transportControls
        when (accion) {
            "pausa" -> if (tc != null) tc.pause() else teclaMusica(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE)
            "play" -> if (tc != null) tc.play() else teclaMusica(ctx, KeyEvent.KEYCODE_MEDIA_PLAY)
            "siguiente" -> if (tc != null) tc.skipToNext() else teclaMusica(ctx, KeyEvent.KEYCODE_MEDIA_NEXT)
            "anterior" -> if (tc != null) tc.skipToPrevious() else teclaMusica(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
        // Siempre avisa lo que hizo
        responder(when (accion) { "pausa" -> "Pausado."; "play" -> "Reproduciendo."; "siguiente" -> "Siguiente canción."; else -> "Canción anterior." })
    }

    private fun teclaMusica(ctx: Context, code: Int) {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    /** "tomar agua en 20 minutos", "a las 5 sacar la basura", "mañana a las 8 que llame al doctor" → (cuándo, qué) */
    fun recordatorio(t: String): Pair<Long, String>? {
        val c = normalizar(t)
        val en = Regex("\\b(en|dentro de)\\s+((\\d+|[a-z]+)\\s+(horas?|minutos?|segundos?)(\\s+y\\s+(\\d+|[a-z]+)\\s+minutos?)?|media hora)").find(c)
        val alas = Regex("\\b(manana\\s+)?(a las|a la)\\s+((\\d{1,2}|[a-z]+)([: ]\\d{2})?(\\s+y\\s+(media|cuarto|\\d{1,2}))?(\\s+de la\\s+(manana|tarde|noche))?)").find(c)
        val (cuando, quitar) = when {
            en != null -> {
                val seg = segundosDe(en.groupValues[2]) ?: return null
                (System.currentTimeMillis() + seg * 1000L) to en.value
            }
            alas != null -> {
                val hm = horaDe(alas.groupValues[3]) ?: return null
                Tareas.proxima(hm.first, hm.second, manana = alas.groupValues[1].isNotEmpty()) to alas.value
            }
            else -> return null
        }
        // Quita la parte de la hora de lo que dijiste, conservando los acentos
        val palabras = Normalizer.normalize(t.trim(), Normalizer.Form.NFC).split(Regex("\\s+")).toMutableList()
        val normales = palabras.map { normalizar(it) }
        val fuera = quitar.trim().split(" ")
        val i = (0..normales.size - fuera.size).firstOrNull { normales.subList(it, it + fuera.size) == fuera }
        if (i != null) repeat(fuera.size) { palabras.removeAt(i) }
        while (palabras.isNotEmpty() && normalizar(palabras[0]) in setOf("que", "de", "")) palabras.removeAt(0)
        return cuando to palabras.joinToString(" ").trim().ifEmpty { "lo que me pediste" }
    }

    // ================= Horas y números (viven en Horas, Calendario.kt) =================
    fun horaDe(s: String) = Horas.horaDe(s)
    fun segundosDe(s: String) = Horas.segundosDe(s)

    private fun duracion(seg: Int): String {
        val h = seg / 3600; val m = seg % 3600 / 60; val s = seg % 60
        val p = ArrayList<String>()
        if (h > 0) p.add(if (h == 1) "1 hora" else "$h horas")
        if (m > 0) p.add(if (m == 1) "1 minuto" else "$m minutos")
        if (s > 0) p.add(if (s == 1) "1 segundo" else "$s segundos")
        return p.joinToString(" y ")
    }

    private fun hora(): String {
        val c = Calendar.getInstance()
        val h = if (c.get(Calendar.HOUR) == 0) 12 else c.get(Calendar.HOUR)
        val m = c.get(Calendar.MINUTE)
        return (if (h == 1) "Es la una" else "Son las $h") + (if (m == 0) " en punto." else " con $m.")
    }
}
