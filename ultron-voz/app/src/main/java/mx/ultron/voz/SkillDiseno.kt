package mx.ultron.voz

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import mx.ultron.voz.DisenoKit.Tipo
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * SKILL DISEÑADOR (disenador-ultron): pantallas, páginas, logos en SVG, tarjetas y prompts para fondos, todo estilo neon.
 * Lo piensa Groq con tu key. Sin Groq, lo hace el 7B en el chat local. "Más neon" se hace aquí mismo, sin internet.
 */
object SkillDiseno {
    const val FRASE = "Listo, compa. Quedó bien perro. ¿Lo dejamos así o le metemos más neon?"
    const val PREGUNTA_CAPTURA = "¿Te lo hago así de chido, compa?"
    private const val HOLA = "Va, compa. Modo diseñador prendido. ¿Qué te diseño: una app, una página, un logo, una tarjeta o un fondo?"
    private const val OFF = "La skill de diseñador está apagada, compa. Préndela en Ajustes, en Skills."
    private const val ESPERA = "Espérame tantito, compa, todavía estoy haciendo lo otro."
    const val SIN_CEREBRO = "Para diseñar ocupo el turbo de Groq, compa. La key es gratis: pégala en Ajustes, en Cerebro Turbo Groq."
    private const val SIN_OJOS = "Para ver tu captura ocupo el turbo de Groq prendido y con internet, compa."

    /** "Modo diseñador": lo que escribas que no sea un comando se vuelve diseño. Se apaga con "sal del modo diseñador" o al cerrar ULTRON. */
    var modo = false
        set(v) { field = v; Historial.repintar() }
    private var turno = 0
    /** Lo que se vio en la última captura, por si dices "sí, hazlo" */
    private var visto = ""

    fun cancelar() { turno++ }
    fun esDiseno(archivo: String) = DisenoKit.tipoDe(archivo) != null
    /** El último diseño del chat que todavía existe */
    fun ultimo(): Mensaje? = Historial.todos().lastOrNull { it.media.isNotEmpty() && esDiseno(it.media) && Skills.archivo(it.media).exists() }

    // ================= Lo que dices =================
    private const val YO = "^(?:(?:oye|hey|ey) )?(?:(?:compa|ultron|jefe|bro|carnal) )*(?:por favor |porfa )?(?:(?:me )?(?:puedes|podrias) |(?:quiero|necesito) que (?:me )?)?"
    private const val HAZ = "(?:haz|hazme|hacer|hacerme|hagas|crea|creame|crear|crearme|genera|generame|arma|armame|quiero|necesito|dame)"
    private const val FIN = "(?: (?:compa|ultron|jefe|bro|por favor|porfa))*$"
    private val PRENDE = Regex("$YO(?:(?:activa|prende|pon|ponte|entra|cambia|cambiate|pasa|pasate|usa|abre) )?(?:(?:en|a|al|el|tu) )*modo (?:disenador|diseno)$FIN")
    private val PRENDE2 = Regex("$YO$HAZ (?:un |otro )?diseno(?: (?:chido|nuevo|perron|perro|pro))*$FIN")
    private val APAGA = Regex("$YO(?:sal|salte|apaga|quita|desactiva|termina|cierra|ya no|deja) (?:(?:de|del|el|tu) )*modo (?:disenador|diseno)$FIN|^modo normal$")
    private const val COSA = "(?:pantalla|login|interfaz|pagina|pagina web|sitio|sitio web|landing|landing page|portafolio|tienda|tarjeta|tarjetita|invitacion|banner|flyer|volante)"
    /** Sin "quiero" ni "dame": "quiero una tarjeta de crédito" no es un diseño */
    private const val CREA = "(?:haz|hazme|hacer|hacerme|hagas|crea|creame|crear|crearme|genera|generame|arma|armame)"
    private val PIDE = Regex("$YO(?:$HAZ (?:un |otro |el )?(?:nuevo )?diseno|$CREA (?:un |una |otro |otra |el |la |mi )?(?:nuevo |nueva )?$COSA) (.{3,})$")
    private val DISENA = Regex("$YO(?:disena|disename|disenar|disenarme|disenes) (.{3,})$")
    private val EN_CODIGO = Regex("$YO$CREA (?:un |una |el |la )?(?:logo|logotipo|icono|escudo|insignia)\\b.*\\b(?:svg|codigo)\\b.*$")
    /** Ya en modo diseñador: aquí también los logos y los fondos */
    private val EN_MODO = Regex("$YO(?:$HAZ|dibuja|dibujame) (?:un |una |otro |otra |el |la |mi )?(?:nuevo |nueva )?(?:diseno|$COSA|menu|catalogo|logo|logotipo|icono|escudo|insignia|fondo|fondo de pantalla|wallpaper|app|aplicacion|perfil|chat)\\b.*$")

    // Contestando "¿Lo dejamos así o le metemos más neon?"
    private val ASI = Regex("^(?:no|nel|asi|(?:no )?(?:asi )?(?:dejalo|dejala|dejemoslo|esta bien|esta chido|esta perro|me gusta|quedo chido|quedo bien)(?: asi)?|no gracias|ya no|ya quedo)$FIN")
    private val MAS = Regex("^(?:(?:si|sale|va|simon|ok|dale|claro) )*(?:(?:ponle|metele|mete|metemosle|meterle|echale|dale|subele|quiero|con|le metemos|le ponemos) )?(?:(?:mucho|un poco|poquito|tantito) )?mas (?:neon|brillo|luz|glow)$FIN|^(?:sube|subele) (?:al|el) (?:neon|glow)$FIN")
    private val MENOS = Regex("^(?:(?:si|sale|va|ok|mejor|no) )*(?:(?:ponle|metele|dale|bajale|quiero|con|quitale) )?(?:(?:un poco|poquito|tantito) )?(?:menos|al|tanto) (?:neon|brillo|luz|glow)$FIN")
    private val SI = Regex("^(?:(?:si|sale|va|simon|ok|dale|claro|orale|arre|metele|hazlo|hazmelo|hazla|jalo) ?)+$FIN")
    private val CAMBIA = Regex("^(?:(?:si|sale|va|ok|mejor|no|pero|ahora) )*(?:cambia|cambiale|cambialo|cambiala|cambiame|ponle|agregale|anadele|metele|echale|quitale|borrale|hazlo|hazla|haz el|haz la|haz los|haz las|pon el|pon la|pon los|pon las|que sea|que tenga|que diga|que este|pasalo|pasala|conviertelo|traducelo|mueve|sube|baja|agranda|achica) (?:.{2,})$")
    private val NO_ES = Regex("\\b(cancion|musica|spotify|volumen|alarma|despertador|linterna|wifi|bluetooth|modo foco|modo avion|cerebro|groq|whatsapp|youtube|recordatorio|calendario|pantalla del cel|brillo de la pantalla)\\b")

    // Con una captura tuya en el chat
    private val REVISA = Regex("$YO(?:revisa|revisame|checa|checame|critica|criticame|mejora|mejorame|analiza|opina de|opina sobre|califica|que opinas de|que piensas de|que tal|que te parece|como ves|como se ve|que le ves mal a|que esta mal en|que le falta a|que le cambio a|que le cambiarias a|arregla) " +
        "(?:(?:el|la|este|esta|mi|ese|esa) )?(?:nuevo |nueva )?(?:diseno|captura|pantalla|interfaz|app|pagina|foto|imagen|logo)\\b(?: .*)?$")

    /** true = era para el diseñador */
    fun comando(ctx: Context, c: String, original: String): Boolean {
        val usuario = { Historial.agregar("user", original, local = true) }
        val ult = Historial.todos().lastOrNull { it.rol != "whats" && it.rol != "evento" }
        val meContesta = ult != null && ult.rol == "assistant" && ult.texto.endsWith(FRASE)
        val deCaptura = ult != null && ult.rol == "assistant" && ult.texto.endsWith(PREGUNTA_CAPTURA) && visto.isNotEmpty()
        val hecho = if (meContesta || modo) ultimo() else null
        val neonDicho = meContesta || "neon" in c || "glow" in c      // "más brillo" suelto es el de la pantalla del cel

        when {
            c.matches(APAGA) -> { usuario(); modo = false; Comandos.responder("Va, compa. Salí del modo diseñador.") }
            c.matches(PRENDE) || c.matches(PRENDE2) -> { usuario(); si { modo = true; Comandos.responderYEsperar(HOLA) } }
            c.matches(REVISA) && SkillImagen.fotoDelChat() != null -> { usuario(); si { criticar(ctx, SkillImagen.fotoDelChat()!!) } }
            deCaptura && c.matches(SI) -> { usuario(); si { hacer(ctx, Tipo.WEB, "Rediseña esta pantalla y arregla lo que tiene mal.\n$visto", "Tu captura, más chida") } }
            deCaptura && c.matches(ASI) -> { usuario(); Comandos.responder("Va, compa.") }
            meContesta && c.matches(ASI) -> { usuario(); Comandos.responder("Va, compa. Ahí queda.") }
            hecho != null && (neonDicho && c.matches(MAS) || meContesta && c.matches(SI)) -> { usuario(); si { neon(hecho, true) } }
            hecho != null && neonDicho && c.matches(MENOS) -> { usuario(); si { neon(hecho, false) } }
            hecho != null && meContesta && c.matches(CAMBIA) && !NO_ES.containsMatchIn(c) -> { usuario(); si { cambiar(ctx, hecho, original) } }
            (c.matches(PIDE) || c.matches(DISENA) || c.matches(EN_CODIGO) || modo && c.matches(EN_MODO)) -> { usuario(); si { hacer(ctx, tipoPara(c), original, original) } }
            else -> return false
        }
        return true
    }

    /** En modo diseñador, lo que no fue comando también es para el diseñador */
    fun libre(ctx: Context, t: String): Boolean {
        if (!modo || !Ajustes.skillDiseno) return false
        Historial.agregar("user", t, local = true)
        val c = normalizar(t)
        val hecho = ultimo()
        si { if (hecho != null && c.matches(CAMBIA)) cambiar(ctx, hecho, t) else hacer(ctx, tipoPara(c), t, t) }
        return true
    }

    /** Para el cerebro del cel: ¿esto pide un diseño? */
    fun esPedido(t: String) = normalizar(t).let { c -> c.matches(PIDE) || c.matches(DISENA) }

    private fun si(hacer: () -> Unit) = when {
        !Ajustes.skillDiseno -> Comandos.responder(OFF)
        Historial.trabajando != null -> Comandos.responder(ESPERA)
        else -> hacer()
    }

    private val DICE_APP = Regex("\\b(compose|kotlin|android)\\b")
    private val DICE_WEB = Regex("\\b(html|css|web|pagina|sitio|landing|portafolio|tienda|tarjeta|tarjetita|invitacion|menu|catalogo|banner|flyer|volante)\\b")
    fun tipoPara(c: String): Tipo = dicho(c) ?: when {
        Regex("\\b(logo|logotipo|icono|escudo|insignia)\\b").containsMatchIn(c) && !Regex("\\b(pantalla|pagina|tarjeta|app) ").containsMatchIn(c) -> Tipo.LOGO
        Regex("\\b(fondo de pantalla|wallpaper|prompt)\\b|\\bfondo (?:para|de) (?:mi |el )?(?:cel|celular|telefono)\\b").containsMatchIn(c) -> Tipo.PROMPT
        DICE_WEB.containsMatchIn(c) -> Tipo.WEB
        Regex("\\b(pantalla|login|interfaz|app|aplicacion|chat|perfil|ajustes)\\b").containsMatchIn(c) -> Tipo.APP
        Regex("\\bfondo\\b").containsMatchIn(c) -> Tipo.PROMPT
        else -> Tipo.WEB
    }
    /** El formato que dijiste con todas sus letras, o null */
    private fun dicho(c: String) = when {
        Regex("\\bsvg\\b").containsMatchIn(c) -> Tipo.LOGO
        DICE_APP.containsMatchIn(c) -> Tipo.APP
        Regex("\\b(html|css)\\b").containsMatchIn(c) -> Tipo.WEB
        else -> null
    }

    // ================= Más o menos neon =================
    private fun neon(m: Mensaje, mas: Boolean) {
        val t = DisenoKit.tipoDe(m.media)!!
        if (t == Tipo.PROMPT) { Comandos.responder("Ese es un prompt, compa. Dime qué le cambio y lo hago otra vez."); return }
        val nuevo = DisenoKit.masNeon(t, Skills.archivo(m.media).readText(), mas)
        if (nuevo == null) { Comandos.responder(if (mas) "Ya está al máximo de neon, compa. Más y se te funde el cel." else "Ya está en lo más bajito, compa."); return }
        entregar(t, nuevo, m.texto, if (mas) "Compa, le subí el brillo a todo." else "Compa, le bajé al brillo.")
    }

    private fun entregar(t: Tipo, codigo: String, titulo: String, resumen: String) {
        val f = Skills.nuevo("diseno", t.ext)
        f.writeText(codigo)
        Historial.agregarMedia("assistant", titulo, f.name)
        Skills.avisar(Ajustes.ctx, "Tu diseño está listo 🔥", titulo)
        Skills.alCallar { Comandos.responderYEsperar("$resumen\n$FRASE") }
    }

    // ================= Hacerlo =================
    private const val POR_MINUTO = 7800      // lo que Groq deja por minuto con la key gratis: lo que lee más lo que escribe
    private const val MAXIMO = 6000
    private fun mide(t: String) = t.length * 10 / 32 + 1

    /** "Ver cómo queda": una pantalla de Compose no se puede ver en el chat, así que se pasa a HTML */
    fun verCompose(ctx: Context, m: Mensaje) = si { hacer(ctx, Tipo.WEB, "Pasa esta pantalla de Jetpack Compose a HTML, igualita, para verla en el cel.", m.texto, m) }

    private fun cambiar(ctx: Context, m: Mensaje, cambio: String) {
        val antes = DisenoKit.tipoDe(m.media)!!
        hacer(ctx, dicho(normalizar(cambio)) ?: antes, "Cámbiale esto y deja lo demás igual: $cambio", m.texto, m)
    }

    private fun hacer(ctx: Context, t: Tipo, que: String, titulo: String, sobre: Mensaje? = null) {
        val c = ctx.applicationContext
        if (!GroqTurbo.prendido || !hayInternet(c)) { sinGroq(c, t, titulo, sobre); return }
        val reglas = DisenoKit.reglas(t)
        val viejo = sobre?.let { val a = DisenoKit.tipoDe(it.media)!!; a to DisenoKit.encoger(a, Skills.archivo(it.media).readText()) }
        val nivel = sobre?.let { DisenoKit.nivel(viejo!!.first, Skills.archivo(it.media).readText()) }
        var pide = que.take(1500)
        if (viejo != null) {
            val con = "Este es el diseño de ahora (${viejo.first.nombre}):\n```${viejo.first.lengua}\n${viejo.second}\n```\n$pide"
            // Muy largo para leerlo y volverlo a escribir en un minuto: se hace de nuevo desde lo que pediste
            pide = if (mide(reglas + con) + mide(viejo.second) + 400 <= POR_MINUTO) con else "Diseño: ${sobre.texto}\n$pide"
        }
        val maximo = minOf(MAXIMO, POR_MINUTO - mide(reglas + pide))
        Comandos.yaContesto()
        val mio = ++turno
        val sigue = { mio == turno }
        val ANDO = if (viejo == null) "Diseñando, compa... 🔥" else "Cambiándolo, compa... 🔥"
        Historial.trabajando = ANDO
        Skills.hilo.execute {
            var falla = ""
            var resumen = ""
            var codigo: String? = null
            try {
                val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", reglas)).put(JSONObject().put("role", "user").put("content", pide))
                val avisa = { s: String -> Skills.main.post { if (sigue()) Historial.trabajando = s.ifEmpty { ANDO } }; Unit }
                var r = GroqTurbo.pensarLargo(msgs, maximo, false, sigue, avisa)
                if (sigue() && (r.cortado || sacar(r.texto)?.third == true)) {
                    // Se cortó: que lo haga más corto, nunca se entrega a medias
                    msgs.put(JSONObject().put("role", "user").put("content", "Hazlo más corto, máximo 80 renglones, pero completo."))
                    r = GroqTurbo.pensarLargo(msgs, maximo, false, sigue, avisa)
                }
                val s = sacar(r.texto)
                if (r.cortado || s?.third == true) falla = "salió tan largo que se cortó. Pídemelo por partes, por ejemplo nomás la portada"
                else if (s == null) resumen = r.texto.take(700)      // no era un diseño: solo contestó
                else { resumen = s.first; codigo = DisenoKit.completar(t, s.second).let { x -> if (nivel != null && nivel != 1.0 && DisenoKit.nivel(t, x) != null) DisenoKit.ponerNivel(t, x, nivel) else x } }
            } catch (e: GroqTurbo.NoPudo) { falla = e.dicho }
            catch (e: Exception) { Log.e("ULTRON", "Diseño: ${e.javaClass.simpleName}"); falla = "algo falló" }
            Skills.main.post {
                if (!sigue()) return@post
                Historial.trabajando = null
                when {
                    falla.isNotEmpty() -> Skills.alCallar { Comandos.responder("No me salió, compa: $falla.") }
                    codigo == null -> Skills.alCallar { Comandos.responder(resumen) }
                    else -> entregar(t, codigo, titulo.take(140), resumen.ifEmpty { deCajon(t) })
                }
            }
        }
    }

    private fun deCajon(t: Tipo) = when (t) {
        Tipo.PROMPT -> "Compa, te armé el prompt para tu fondo. Cópialo y pégalo en tu app de imágenes."
        Tipo.LOGO -> "Compa, te hice el logo con degradado neon y brillo."
        else -> "Compa, te puse fondo negro, botones neon y animación."
    }

    /** (resumen, código, ¿se cortó?) o null si no trae código */
    internal fun sacar(r: String): Triple<String, String, Boolean>? {
        val m = Regex("```[\\w+#.-]*[ \\t]*\\n([\\s\\S]*?)(```|$)").findAll(r).maxByOrNull { it.groupValues[1].length } ?: return null
        val codigo = m.groupValues[1].trim()
        if (codigo.length < 20) return null
        val dicho = Regex("RESUMEN:\\s*(.+)").find(r.removeRange(m.range))?.groupValues?.get(1).orEmpty()
        return Triple(dicho.replace(Regex("[*`_#]"), "").trim().take(300), codigo, m.groupValues[2].isEmpty())
    }

    /** Sin Groq: el 4B y el 7B sí pueden con uno chiquito, en el chat local */
    private fun sinGroq(ctx: Context, t: Tipo, titulo: String, sobre: Mensaje?) {
        val porQue = if (GroqTurbo.prendido) "Ahorita no hay internet, compa." else SIN_CEREBRO
        if (t != Tipo.WEB || sobre != null || Cerebro7B.activo(ctx)?.ligero != false) { Comandos.responder(porQue); return }
        if (ChatLocal.abrir(ctx, titulo) == Sistema.ABIERTA) Comandos.responder("Va, compa. Sin Groq te lo hago en ULTRON CODE. Va a tardar.")
    }

    // ================= Tu captura =================
    private const val OJO = "Eres ULTRON, diseñador de apps y páginas. Sergio te manda una foto o captura de un diseño. Le gusta lo neon, cyberpunk y futurista: negro, azul eléctrico, morado y cyan, botones redondos con brillo y letra gruesa. " +
        "Contesta así, y nada más:\nVEO: qué pantalla es, sus textos y sus partes de arriba a abajo (máximo 70 palabras).\nCRITICA: háblale a Sergio en español de México, como compa. Dile las 2 o 3 cosas que están peor y cómo arreglar cada una, concreto: " +
        "\"Compa, ese botón está muy chiquito, hazlo más grande y ponle color cyan\". Máximo 70 palabras, sin listas. Solo lo que de verdad se ve en la imagen. Si no es un diseño, di qué es y qué diseño le harías."

    /** De 1280 de alto se leen bien las letras de una captura */
    private fun chica(f: File): ByteArray {
        val b = BitmapFactory.decodeFile(f.path) ?: throw java.io.IOException("no es foto")
        val k = 1280f / maxOf(b.width, b.height)
        val x = if (k < 1) Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true) else b
        return ByteArrayOutputStream().also { x.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }

    /** Lee tu captura con Groq. Solo cuando lo pides o en modo diseñador: esa foto sí sale del cel. */
    fun criticar(ctx: Context, archivo: String) {
        val c = ctx.applicationContext
        if (!GroqTurbo.prendido || !hayInternet(c)) { Comandos.responder(SIN_OJOS); return }
        Comandos.yaContesto()
        val mio = ++turno
        val sigue = { mio == turno }
        Historial.trabajando = "Viendo tu diseño, compa... 👀"
        Skills.hilo.execute {
            var falla = ""
            var veo = ""
            var critica = ""
            try {
                val foto = "data:image/jpeg;base64," + Base64.encodeToString(chica(Skills.archivo(archivo)), Base64.NO_WRAP)
                val partes = JSONArray().put(JSONObject().put("type", "text").put("text", OJO)).put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", foto)))
                val r = GroqTurbo.pensarLargo(JSONArray().put(JSONObject().put("role", "user").put("content", partes)), 700, true, sigue) { }.texto
                veo = Regex("VEO:\\s*([\\s\\S]*?)(?=CR[IÍ]TICA:|$)").find(r)?.groupValues?.get(1)?.trim().orEmpty()
                critica = (Regex("CR[IÍ]TICA:\\s*([\\s\\S]+)").find(r)?.groupValues?.get(1) ?: r).replace(Regex("[*`_#]"), "").trim().take(700)
            } catch (e: GroqTurbo.NoPudo) { falla = e.dicho }
            catch (e: Exception) { Log.e("ULTRON", "Captura: ${e.javaClass.simpleName}"); falla = "no pude abrir esa foto" }
            Skills.main.post {
                if (!sigue()) return@post
                Historial.trabajando = null
                if (critica.isEmpty()) { Skills.alCallar { Comandos.responder("No pude verla, compa: ${falla.ifEmpty { "Groq no contestó bien" }}.") }; return@post }
                visto = "Lo que trae: $veo\nLo que hay que arreglar: $critica"
                Skills.avisar(c, "Ya vi tu diseño 👀", critica)
                Skills.alCallar { Comandos.responderYEsperar("$critica\n$PREGUNTA_CAPTURA") }
            }
        }
    }
}
