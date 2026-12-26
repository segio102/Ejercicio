package mx.ultron.voz

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import mx.ultron.voz.DisenoKit.Tipo
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * SKILL DISEÑADOR (disenador-ultron): pantallas, páginas, logos en SVG, tarjetas y prompts para fondos, todo estilo neon.
 * Lo piensa Groq con tu key y, si no puede, Gemini. "Más neon" se hace aquí mismo, sin internet.
 */
object SkillDiseno {
    val FRASE get() = Tono.di("Diseño terminado. ¿Se queda así o aumento el neon?", "Listo, compa. Quedó bien perro. ¿Lo dejamos así o le metemos más neon?")
    val PREGUNTA_CAPTURA get() = Tono.di("¿Aplico estos cambios al diseño?", "¿Te lo hago así de chido, compa?")
    private const val HOLA = "Modo diseñador activado. ¿Qué diseño necesitas: una app, una página, un logo, una tarjeta o un fondo?"
    private const val OFF = "La skill de diseñador está apagada. Actívala en Ajustes, en Skills."
    private const val ESPERA = "Un momento. La tarea anterior sigue en proceso."
    private val SIN_KEY get() = Cerebro.falta("Groq")
    private val SIN_OJOS get() = Cerebro.falta("NVIDIA o Gemini")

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
            c.matches(APAGA) -> { usuario(); modo = false; Comandos.responder("Modo diseñador desactivado.") }
            c.matches(PRENDE) || c.matches(PRENDE2) -> { usuario(); si { modo = true; Comandos.responderYEsperar(HOLA) } }
            c.matches(REVISA) && SkillImagen.fotoDelChat() != null -> { usuario(); si { criticar(ctx, SkillImagen.fotoDelChat()!!) } }
            deCaptura && c.matches(SI) -> { usuario(); si { hacer(ctx, Tipo.WEB, "Rediseña esta pantalla y arregla lo que tiene mal.\n$visto", "Tu captura, mejorada") } }
            deCaptura && c.matches(ASI) -> { usuario(); Comandos.responder("Entendido.") }
            meContesta && c.matches(ASI) -> { usuario(); Comandos.responder("El diseño se queda así.") }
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
        if (!modo || !Ajustes.skillDiseno || !Plan.pro) return false
        Historial.agregar("user", t, local = true)
        val c = normalizar(t)
        val hecho = ultimo()
        si { if (hecho != null && c.matches(CAMBIA)) cambiar(ctx, hecho, t) else hacer(ctx, tipoPara(c), t, t) }
        return true
    }

    private fun si(hacer: () -> Unit) = when {
        !Ajustes.skillDiseno -> Comandos.responder(OFF)
        !Plan.pro -> Comandos.responder("${Plan.ES_PRO} El modo diseñador no viene en GRATIS.")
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
        if (t == Tipo.PROMPT) { Comandos.responder("Es un prompt. Indica qué cambio necesitas y lo genero de nuevo."); return }
        val nuevo = DisenoKit.masNeon(t, Skills.archivo(m.media).readText(), mas)
        if (nuevo == null) { Comandos.responder(if (mas) "El neon ya está al máximo." else "El brillo ya está al mínimo."); return }
        entregar(t, nuevo, m.texto, if (mas) "Brillo aumentado en todo el diseño." else "Brillo reducido.")
    }

    private fun entregar(t: Tipo, codigo: String, titulo: String, resumen: String) {
        val f = Skills.nuevo("diseno", t.ext)
        f.writeText(codigo)
        Historial.agregarMedia("assistant", titulo, f.name)
        Skills.avisar(Ajustes.ctx, "Tu diseño está listo", titulo)
        Skills.alCallar { Comandos.responderYEsperar("$resumen\n$FRASE") }
    }

    // ================= Hacerlo =================
    private const val POR_MINUTO = 7800      // lo que Groq deja por minuto con la key gratis: lo que lee más lo que escribe
    private const val MAXIMO = 6000
    private fun mide(t: String) = t.length * 10 / 32 + 1

    /** "Ver cómo queda": una pantalla de Compose no se puede ver en el chat, así que se pasa a HTML */
    fun verCompose(ctx: Context, m: Mensaje) = si { hacer(ctx, Tipo.WEB, "Pasa esta pantalla de Jetpack Compose a HTML, idéntica, para verla en el celular.", m.texto, m) }

    private fun cambiar(ctx: Context, m: Mensaje, cambio: String) {
        val antes = DisenoKit.tipoDe(m.media)!!
        hacer(ctx, dicho(normalizar(cambio)) ?: antes, "Cámbiale esto y deja lo demás igual: $cambio", m.texto, m)
    }

    private fun hacer(ctx: Context, t: Tipo, que: String, titulo: String, sobre: Mensaje? = null) {
        val c = ctx.applicationContext
        if (!GroqTurbo.prendido && !Gemini.hay) { Comandos.responder(SIN_KEY); return }
        if (!hayInternet(c)) { Comandos.responder(SIN_INTERNET); return }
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
        val ANDO = if (viejo == null) "Diseñando..." else "Aplicando el cambio..."
        Historial.trabajando = ANDO
        Skills.hilo.execute {
            var falla = ""
            var resumen = ""
            var codigo: String? = null
            try {
                val avisa = { s: String -> Skills.main.post { if (sigue()) Historial.trabajando = s.ifEmpty { ANDO } }; Unit }
                var r = pensar(reglas, pide, maximo, sigue, avisa)
                if (sigue() && (r.cortado || sacar(r.texto)?.third == true)) {
                    // Se cortó: que lo haga más corto, nunca se entrega a medias
                    r = pensar(reglas, "$pide\n\nHazlo más corto, máximo 80 renglones, pero completo.", maximo, sigue, avisa)
                }
                val s = sacar(r.texto)
                if (r.cortado || s?.third == true) falla = "el resultado fue demasiado largo. Pídelo por partes, por ejemplo solo la portada"
                else if (s == null) resumen = r.texto.take(700)      // no era un diseño: solo contestó
                else { resumen = s.first; codigo = DisenoKit.completar(t, s.second).let { x -> if (nivel != null && nivel != 1.0 && DisenoKit.nivel(t, x) != null) DisenoKit.ponerNivel(t, x, nivel) else x } }
            } catch (e: GroqTurbo.NoPudo) { falla = NO_PUDE }
            catch (e: Exception) { Log.e("ULTRON", "Diseño: ${e.javaClass.simpleName}"); falla = "el diseño llegó mal" }
            Skills.main.post {
                if (!sigue()) return@post
                Historial.trabajando = null
                when {
                    falla == NO_PUDE -> Skills.alCallar { Comandos.responder(if (hayInternet(c)) "No me salió el diseño ahorita. Inténtalo en un momento." else SIN_INTERNET) }
                    falla.isNotEmpty() -> Skills.alCallar { Comandos.responder("No me salió el diseño: ${falla.trimEnd('.')}.${if ("Pídelo" in falla) "" else " Inténtalo otra vez."}") }
                    codigo == null -> Skills.alCallar { Comandos.responder(resumen) }
                    else -> entregar(t, codigo, titulo.take(140), resumen.ifEmpty { deCajon(t) })
                }
            }
        }
    }

    private fun deCajon(t: Tipo) = when (t) {
        Tipo.PROMPT -> "Prompt para tu fondo listo. Cópialo y pégalo en tu app de imágenes."
        Tipo.LOGO -> "Logo listo con degradado neon y brillo."
        else -> "Diseño listo con fondo negro, botones neon y animación."
    }

    /** (resumen, código, ¿se cortó?) o null si no trae código */
    internal fun sacar(r: String): Triple<String, String, Boolean>? {
        val m = Regex("```[\\w+#.-]*[ \\t]*\\n([\\s\\S]*?)(```|$)").findAll(r).maxByOrNull { it.groupValues[1].length } ?: return null
        val codigo = m.groupValues[1].trim()
        if (codigo.length < 20) return null
        val dicho = Regex("RESUMEN:\\s*(.+)").find(r.removeRange(m.range))?.groupValues?.get(1).orEmpty()
        return Triple(dicho.replace(Regex("[*`_#]"), "").trim().take(300), codigo, m.groupValues[2].isEmpty())
    }

    /** Fallaron las keys: la causa se ve solo en Ajustes > KEYS */
    private const val NO_PUDE = "no pude"

    /** Groq y, si no puede, Gemini en silencio. Fuera del hilo principal. */
    private fun pensar(reglas: String, pide: String, maximo: Int, sigue: () -> Boolean, avisa: (String) -> Unit): GroqTurbo.Largo {
        if (GroqTurbo.prendido) try {
            return GroqTurbo.pensarLargo(JSONArray().put(JSONObject().put("role", "system").put("content", reglas)).put(JSONObject().put("role", "user").put("content", pide)), maximo, !Gemini.hay, sigue, avisa).also { Fallas.bien("Groq") }
        } catch (e: GroqTurbo.NoPudo) { if (sigue()) Fallas.causa("Groq", e.dicho); if (!Gemini.hay || !sigue()) throw e }
        try { return Gemini.pensar(reglas, emptyList(), pide, sigue, 16_000).let { GroqTurbo.Largo(it.texto, it.cortado) } }
        catch (e: Gemini.NoPudo) { throw GroqTurbo.NoPudo(e.dicho) }
    }

    // ================= Tu captura =================
    private val OJO get() = "Eres ULTRON, diseñador de apps y páginas. ${Ajustes.yo} te manda una foto o captura de un diseño. Le gusta lo neon, cyberpunk y futurista: negro, azul eléctrico, morado y cyan, botones redondos con brillo y letra gruesa. " +
        "Contesta así, y nada más:\nVEO: qué pantalla es, sus textos y sus partes de arriba a abajo (máximo 70 palabras).\nCRITICA: háblale a ${Ajustes.yo} en español de México, ${Tono.di("con tono profesional, directo y sin modismos", "como compa")}. Di los 2 o 3 puntos más débiles y cómo corregir cada uno, concreto: " +
        "\"${Tono.di("El botón es muy pequeño: conviene hacerlo más grande y en color cyan", "Compa, ese botón está muy chiquito, hazlo más grande y ponle color cyan")}\". Máximo 70 palabras, sin listas. Solo lo que de verdad se ve en la imagen. Si no es un diseño, di qué es y qué diseño le harías."

    private const val NO_FOTO = "No pude analizar la foto ahorita. Inténtalo en un momento."

    /** NVIDIA no acepta fotos pesadas dentro de la petición: se queda en menos de 180 KB ya en base64 */
    private const val NVIDIA_MAX = 130_000

    /** De 1280 de alto se leen bien las letras de una captura. [maximo] = lo más que puede pesar; 0 = lo que salga. */
    private fun chica(f: File, lado: Float = 1280f, maximo: Int = 0): ByteArray {
        val b = BitmapFactory.decodeFile(f.path) ?: throw java.io.IOException("no es foto")
        val k = lado / maxOf(b.width, b.height)
        val x = if (k < 1) Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true) else b
        for (q in listOf(85, 65, 45)) ByteArrayOutputStream().also { x.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray().let { if (maximo == 0 || it.size <= maximo) return it }
        return chica(f, lado * 0.7f, maximo)
    }

    /** Lee tu captura: con Nemotron escogido la ve primero NVIDIA y luego Gemini; si no, al revés. Solo cuando lo pides o en modo diseñador: esa foto sí sale del cel. */
    fun criticar(ctx: Context, archivo: String) {
        val c = ctx.applicationContext
        if (!Gemini.hay && !Nvidia.hay) { Comandos.responder(SIN_OJOS); return }
        if (!hayInternet(c)) { Comandos.responder(SIN_INTERNET); return }
        Comandos.yaContesto()
        val mio = ++turno
        val sigue = { mio == turno }
        Historial.trabajando = "Analizando tu diseño..."
        Skills.hilo.execute {
            var falla = ""
            var veo = ""
            var critica = ""
            try {
                val f = Skills.archivo(archivo)
                val pide = "Revisa esta imagen."
                fun nvidia() = Nemotron.pensar(OJO, emptyList(), pide, false, sigue, foto = chica(f, if (AhorroDatos.on) 768f else 1280f, NVIDIA_MAX))
                fun gemini() = Gemini.pensar(OJO, emptyList(), pide, sigue, 6000, chica(f)).texto
                val r = if (Cerebro.conNemotron) try { nvidia() } catch (e: Nemotron.NoPudo) { if (!Gemini.hay || !sigue()) throw e; gemini() }
                    else if (!Gemini.hay) nvidia()
                    else try { gemini() } catch (e: Gemini.NoPudo) { if (!Nvidia.hay || !sigue()) throw e; try { nvidia() } catch (_: Nemotron.NoPudo) { throw e } }
                veo = Regex("VEO:\\s*([\\s\\S]*?)(?=CR[IÍ]TICA:|$)").find(r)?.groupValues?.get(1)?.trim().orEmpty()
                critica = (Regex("CR[IÍ]TICA:\\s*([\\s\\S]+)").find(r)?.groupValues?.get(1) ?: r).replace(Regex("[*`_#]"), "").trim().take(700)
            } catch (e: Gemini.NoPudo) { falla = if (hayInternet(c)) Fallas.conKey(NO_FOTO, e.dicho) else SIN_INTERNET }
            catch (e: Nemotron.NoPudo) { falla = if (hayInternet(c)) Fallas.conKey(NO_FOTO, if (e.codigo in listOf(403, 404, 410)) "key" else e.dicho) else SIN_INTERNET }
            catch (e: Exception) { Log.e("ULTRON", "Captura: ${e.javaClass.simpleName}"); falla = "No pude abrir la foto. Mándala otra vez." }
            Skills.main.post {
                if (!sigue()) return@post
                Historial.trabajando = null
                if (critica.isEmpty()) { Skills.alCallar { Comandos.responder(falla.ifEmpty { NO_FOTO }) }; return@post }
                visto = "Lo que trae: $veo\nLo que hay que arreglar: $critica"
                Skills.avisar(c, "Análisis de tu diseño listo", critica)
                Skills.alCallar { Comandos.responderYEsperar("$critica\n$PREGUNTA_CAPTURA") }
            }
        }
    }
}
