package mx.ultron.voz

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * SKILL CANVA: prepara el título, el texto, el llamado a la acción, los colores y la idea de imagen, copia el texto y abre Canva.
 * Nunca inventa precios ni ofertas: si el cerebro pone una cifra que tú no dijiste, su texto se tira y sale el de aquí.
 * No depende de R ni de Ajustes: lo suyo se guarda aparte, en "canva".
 */
object Canva {
    /** [medida] = lo que hay que poner en Canva > Crear > Tamaño personalizado. El link de POST abre el lienzo en blanco (canva.dev, Deep linking); los demás, la página de ese tamaño. */
    enum class Tipo(val nombre: String, val medida: String, val link: String) {
        POST("Post", "1080 × 1080 px", "https://www.canva.com/login/?redirect=%2Fdesign%3Fcreate%26type%3DTABQqs5Kbyc"),
        HISTORIA("Historia", "1080 × 1920 px", "https://www.canva.com/create/instagram-stories/"),
        FLYER("Flyer", "21 × 29.7 cm", "https://www.canva.com/create/flyers/"),
        LOGO("Logo", "500 × 500 px", "https://www.canva.com/create/logos/"),
        MENU("Menú", "21 × 29.7 cm", "https://www.canva.com/create/restaurant-menus/"),
        PORTADA("Portada", "1640 × 924 px", "https://www.canva.com/create/facebook-covers/")
    }
    class Diseno(val tipo: Tipo, val titulo: String, val texto: String, val llamado: String, val imagen: String, val colores: List<String>, val fecha: Long = System.currentTimeMillis()) {
        /** Lo que se pega en Canva */
        val paraPegar get() = listOf(titulo, texto, llamado).filter { it.isNotEmpty() }.joinToString("\n")
    }

    const val PAQUETE = "com.canva.editor"
    const val PREGUNTA_TIPO = "¿Qué tamaño quieres? ¿Post, historia o flyer?"
    const val PREGUNTA_TEXTO = "¿Qué quieres que diga? Ejemplo: tacos a 25 pesos."
    const val PREGUNTA_LOGO = "¿Qué nombre lleva el logo?"
    const val PREGUNTA_MENU = "¿Qué productos y precios lleva? Ejemplo: tacos 25, refresco 20."
    const val PREGUNTA_COLORES = "¿Qué colores quieres? Si no tienes preferencia, di: los que sean."
    const val PEGAR = "Ya te dejé el texto copiado. Solo pégalo en Canva."
    private const val ESPERA = "Un momento. La tarea anterior sigue en proceso."
    private const val MAXIMO = 50
    private const val PACIENCIA_MS = 25_000L
    private const val VENCE_MS = 120_000L

    private val main = Handler(Looper.getMainLooper())
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("canva", Context.MODE_PRIVATE)

    // ================= Lo guardado =================
    fun disenos(c: Context): List<Diseno> = try {
        val a = JSONArray(p(c).getString("disenos", "[]"))
        (0 until a.length()).mapNotNull { i -> try { a.getJSONObject(i).let { o ->
            val k = o.getJSONArray("colores")
            Diseno(Tipo.valueOf(o.getString("tipo")), o.getString("titulo"), o.optString("texto"), o.optString("llamado"), o.optString("imagen"), (0 until k.length()).map { k.getString(it) }, o.getLong("fecha"))
        } } catch (_: Exception) { null } }
    } catch (_: Exception) { emptyList() }

    private fun poner(c: Context, l: List<Diseno>) = p(c).edit().putString("disenos", JSONArray().apply {
        l.take(MAXIMO).forEach { d -> put(JSONObject().put("tipo", d.tipo.name).put("titulo", d.titulo).put("texto", d.texto).put("llamado", d.llamado).put("imagen", d.imagen).put("colores", JSONArray(d.colores)).put("fecha", d.fecha)) }
    }.toString()).apply()
    /** El más nuevo va primero */
    fun guardar(c: Context, d: Diseno) = poner(c, listOf(d) + disenos(c))
    fun borrar(c: Context, d: Diseno) = poner(c, disenos(c).filterNot { it.fecha == d.fecha && it.titulo == d.titulo })

    /** Los 3 colores de tu negocio, o vacío si no los has puesto */
    fun misColores(c: Context): List<String> = p(c).getString("colores", "")!!.split(",").filter { it.isNotEmpty() }
    fun ponerColores(c: Context, l: List<String>) = p(c).edit().putString("colores", l.joinToString(",")).apply()

    // ================= Colores =================
    val COLORES = linkedMapOf("rojo" to "#E53935", "naranja" to "#FB8C00", "amarillo" to "#FDD835", "verde" to "#43A047", "azul" to "#1E63D6", "celeste" to "#4FC3F7", "turquesa" to "#26C6DA",
        "morado" to "#8E24AA", "rosa" to "#EC407A", "cafe" to "#6D4C41", "beige" to "#EAD9BD", "dorado" to "#D4AF37", "gris" to "#9E9E9E", "blanco" to "#FFFFFF", "negro" to "#111111")
    private val OTROS = mapOf("roja" to "rojo", "rojos" to "rojo", "amarilla" to "amarillo", "anaranjado" to "naranja", "azul cielo" to "celeste", "azul claro" to "celeste", "lila" to "morado", "violeta" to "morado", "purpura" to "morado",
        "rosado" to "rosa", "marron" to "cafe", "crema" to "beige", "oro" to "dorado", "plata" to "gris", "plateado" to "gris", "blanca" to "blanco", "negra" to "negro")
    private val DE_FABRICA = listOf("#E53935", "#FFFFFF", "#111111")
    private val COLOR = (OTROS.keys + COLORES.keys).sortedByDescending { it.length }.joinToString("|")
    fun coloresDe(t: String): List<String> = Regex("\\b($COLOR)\\b").findAll(normalizar(t)).map { COLORES[OTROS[it.value] ?: it.value]!! }.distinct().take(3).toList()
    fun nombreColor(hex: String) = COLORES.entries.firstOrNull { it.value.equals(hex, true) }?.key?.replace("cafe", "café") ?: hex

    // ================= Lo que dices =================
    private const val YO = "^(?:(?:oye|hey|ey|ultron|compa|jefe|por favor|porfa) )*(?:(?:me )?(?:puedes|podrias) |(?:quiero|necesito) que (?:me )?)?"
    private const val HAZ = "(?:haz|hazme|hacer|hacerme|hagas|crea|creame|crear|crearme|crees|genera|generame|arma|armame|disena|disename|prepara|preparame|quiero|necesito)"
    private const val COSA = "(diseno|post|publicacion|flyer|flayer|volante|anuncio|historia|story|logo|logotipo|menu|lista de precios|portada)"
    private val PIDE = Regex("$YO$HAZ (?:un |una |otro |otra |el |la |mi )?(?:nuevo |nueva )?$COSA(?: (?:nuevo|nueva|sencillo|sencilla))?(?: (.+))?$")
    private val PARA_NEGOCIO = Regex("$YO(?:un )?diseno para mi negocio$")
    private val ABRE = Regex("$YO(?:abre|abreme|abrir|inicia|entra a|entra en) (?:la app de |la |el )?(?:canva|kanva|canba)(?: por favor)?$")
    private val PANTALLA = Regex("$YO(?:abre|abreme|muestra|muestrame|ensename|ver|dame) mis disenos(?: de canva)?$")
    private val EN_CANVA = Regex("\\b(?:en|con|de) (?:canva|kanva|canba)\\b")
    /** Esto lo sigue haciendo el diseñador: pantallas, páginas y código */
    private val DEL_DISENADOR = Regex("\\b(?:app|apps|aplicacion|pagina|web|sitio|pantalla|login|interfaz|html|css|svg|codigo|landing|portafolio|tarjeta|tarjetita|invitacion|fondo|wallpaper|neon|cyberpunk|chido|perron|estilo ultron|compose|kotlin)\\b")
    private val DE_NEGOCIO = Regex("\\b(?:instagram|insta|facebook|whatsapp|redes|negocio|empresa|marca|tienda|local|puesto|restaurante|oferta|ofertas|promo|promocion|venta|vender|descuento|\\w{3,}[eé]ria)\\b|\\d")
    private val MENU_DE_CASA = Regex("\\b(?:semana|semanal|semanales|dieta|saludable|bajar de peso|para cenar|mi familia)\\b")
    private val NO = Regex("^(?:no|nel|cancela|cancelar|cancelalo|olvidalo|dejalo|ya no|mejor no|no gracias)$")
    private val CUALQUIERA = Regex("^(?:los que sean|las que sean|los que quieras|el que sea|cualquiera|cualquier color|no se|no|me da igual|da igual|tu elige|elige tu|elige|escoge tu|sin preferencia|los mejores)$")
    /** Con una pregunta pendiente, esto sigue siendo una orden y no el texto del diseño */
    private val ES_ORDEN = Regex("^(?:oye |ultron )*(?:abre|abreme|pon|ponme|apaga|prende|enciende|sube|baja|subele|bajale|manda|mandale|llama|llamale|busca|recuerdame|que hora|duermete|despierta|usa|activa|desactiva|hazme|haz|gaste|cuanto|modo)\\b.*$")
    private val HUECO = Regex("^(?:(?:para|de|en|con|sobre|mi|un|una|el|la|los|las|y|negocio|empresa|marca|tienda|local|oferta|ofertas|promo|promocion|venta|ventas|vender|redes|sociales|mis|\\w{3,}eria|restaurante|puesto) ?)*$")

    /** Lo que se va juntando mientras te pregunta */
    class Pedido(var tipo: Tipo? = null, var tema: String = "", var exacto: Boolean = false, var colores: List<String> = emptyList())
    private var pedido: Pedido? = null
    private var falta = ""
    private var vence = 0L
    private var turno = 0

    fun tipoDe(c: String): Tipo? = when {
        Regex("\\b(?:logo|logotipo)\\b").containsMatchIn(c) -> Tipo.LOGO
        Regex("\\b(?:menu|precios)\\b").containsMatchIn(c) -> Tipo.MENU
        Regex("\\bportada\\b").containsMatchIn(c) -> Tipo.PORTADA
        Regex("\\b(?:historia|historias|story|stories|estado de whatsapp|estados)\\b").containsMatchIn(c) -> Tipo.HISTORIA
        Regex("\\b(?:flyer|flayer|volante|anuncio)\\b").containsMatchIn(c) -> Tipo.FLYER
        Regex("\\b(?:post|pos|publicacion|instagram|insta|facebook|cuadrado)\\b").containsMatchIn(c) -> Tipo.POST
        else -> null
    }

    /** ¿Es para Canva? null = no era de esto */
    fun entender(c: String, original: String): Pedido? {
        val enCanva = EN_CANVA.containsMatchIn(c)
        if (c.matches(PARA_NEGOCIO)) return Pedido()
        val m = PIDE.find(c) ?: return null
        val cosa = m.groupValues[1]; val resto = m.groupValues[2]
        if (!enCanva) {
            if (SkillDiseno.modo || DEL_DISENADOR.containsMatchIn(resto)) return null
            // "hazme una historia de terror" es un cuento y "hazme un logo de un dragón" es una imagen
            if (cosa == "historia" && !DE_NEGOCIO.containsMatchIn(resto)) return null
            if (cosa.startsWith("logo") && resto.matches(Regex("(?:de|con) (?:un|una) .*")) && !DE_NEGOCIO.containsMatchIn(resto)) return null
            if (cosa == "menu" && MENU_DE_CASA.containsMatchIn(resto)) return null
        }
        var t = if (resto.isEmpty()) "" else comoLoDijiste(original, resto).trim(' ', '.', ',', '!', '?')
        val r = Pedido(if (cosa == "diseno") tipoDe(resto) else tipoDe(cosa))
        // "…con colores rojo y negro", "…en rojo y negro"
        Regex("(?i)[, ]*(?:\\b(?:con|en|de|usa|usando|y)\\s+)?(?:\\b(?:los|mis)\\s+)?\\bcolor(?:es)?\\b.*$|[, ]*\\b(?:en|de color)\\s+(?:$COLOR|café|púrpura|marrón)\\b.*$").find(t)?.let { k ->
            val l = coloresDe(k.value)
            if (l.isNotEmpty() || Regex("(?i)mis colores|colores de mi negocio").containsMatchIn(k.value)) { r.colores = l; t = t.substring(0, k.range.first) }
        }
        Regex("(?i)\\bque\\s+(?:diga|ponga)\\b:?\\s*(.+)$").find(t)?.let { r.tema = it.groupValues[1].trim(' ', '"', '“', '”', '.'); r.exacto = true; return r }
        t = Regex("(?i)\\s*\\b(?:para|en|con|de)\\s+(?:mi\\s+|una?\\s+)?(?:canva|instagram|insta|facebook|whatsapp|redes(?: sociales)?|post|flyer|historia|story|estados?)\\b(?:\\s+(?:de|en)\\s+(?:instagram|facebook|whatsapp))?").replace(t, " ").trim()
        if (!normalizar(t).matches(HUECO)) r.tema = limpiar(t, r.tipo == Tipo.LOGO)
        return r
    }

    /** El final de la frase con sus acentos y mayúsculas. "1,500.50" al normalizar son 3 palabras: por eso no se cuentan. */
    private fun comoLoDijiste(original: String, resto: String): String {
        val l = original.trim().split(Regex("\\s+"))
        return l.indices.map { l.drop(it).joinToString(" ") }.firstOrNull { normalizar(it) == resto } ?: resto
    }

    private fun limpiar(t: String, logo: Boolean): String {
        var s = t.trim(' ', ',', '.', '"')
        while (true) {
            val n = s.replace(Regex("(?i)^(?:y|para|de|sobre|que|anunciando|anunciar|vender|promocionar|mi (?:negocio|empresa|marca|tienda|local|puesto|restaurante|[a-zñ]{3,}er[ií]a))\\b[,:]?\\s*"), "").let { if (logo) it.replace(Regex("(?i)^(?:llamad[oa]|se llama|el nombre|nombre)\\s+"), "") else it }
            if (n == s || n.isEmpty()) return s
            s = n
        }
    }

    /** true = era para Canva. Se llama desde Comandos. */
    fun comando(ctx: Context, c: String, original: String): Boolean {
        val usuario = { Historial.agregar("user", original, local = true) }
        if (c.matches(ABRE)) { usuario(); pedido = null; abrirApp(ctx); return true }
        if (c.matches(PANTALLA)) { usuario(); val i = Intent(ctx, CanvaActivity::class.java); Comandos.responder("Tus diseños."); Sistema.abrir(ctx, i, "tus diseños"); return true }
        entender(c, original)?.let {
            usuario()
            if (Historial.trabajando != null) Comandos.responder(ESPERA) else { pedido = it; seguir(ctx) }
            return true
        }
        val q = pedido ?: return false
        if (SystemClock.elapsedRealtime() > vence) { pedido = null; return false }
        if (falta != "colores" && c.matches(NO) || falta == "colores" && c != "no" && c.matches(NO)) { usuario(); pedido = null; Comandos.responder("Diseño cancelado."); return true }
        when (falta) {
            "tipo" -> q.tipo = tipoDe(c) ?: return false
            "texto" -> {
                if (c.isEmpty() || c.matches(ES_ORDEN) || Negocio.gastosDe(original.lowercase(Locale.ROOT)) != null) return false
                q.tema = original.trim().replace(Regex("(?i)^que (?:diga|ponga)\\s+"), "").trim(' ', '"', '“', '”', '.'); q.exacto = true
            }
            "colores" -> { val l = coloresDe(c); if (l.isEmpty() && !c.matches(CUALQUIERA)) return false; q.colores = l.ifEmpty { DE_FABRICA } }
        }
        usuario(); seguir(ctx)
        return true
    }

    /** Pregunta lo que falte, de uno en uno, y luego lo hace */
    private fun seguir(ctx: Context) {
        val q = pedido ?: return
        if (q.colores.isEmpty()) q.colores = misColores(ctx)
        falta = if (q.tipo == null) "tipo" else if (q.tema.isEmpty()) "texto" else if (q.colores.isEmpty()) "colores" else ""
        vence = SystemClock.elapsedRealtime() + VENCE_MS
        when (falta) {
            "tipo" -> Comandos.responderYEsperar(PREGUNTA_TIPO)
            "texto" -> Comandos.responderYEsperar(preguntaTexto(q.tipo!!))
            "colores" -> Comandos.responderYEsperar(PREGUNTA_COLORES)
            else -> { pedido = null; porVoz(ctx.applicationContext, q) }
        }
    }
    fun preguntaTexto(t: Tipo) = when (t) { Tipo.LOGO -> PREGUNTA_LOGO; Tipo.MENU -> PREGUNTA_MENU; else -> PREGUNTA_TEXTO }

    private fun porVoz(ctx: Context, q: Pedido) = preparar(ctx, q) { d ->
        val dicho = "Listo. Te preparé ${como(d.tipo)}. Título: ${d.titulo}." + if (d.texto.isEmpty()) "" else " Texto: ${d.texto.replace("\n", ", ").trimEnd('.')}."
        Historial.agregar("assistant", dicho + (if (d.llamado.isEmpty()) "" else "\nLlamado: ${d.llamado}") + "\nColores: ${d.colores.joinToString(", ") { nombreColor(it) }}\nImagen: ${d.imagen}", local = true)
        when (abrir(ctx, d)) {
            Sistema.ABIERTA -> Voz.decir("$dicho Ya te abrí Canva, solo pega el texto.")
            Sistema.NO_ABRIO -> Comandos.responder("No se pudo abrir Canva. El texto quedó copiado y el diseño está guardado.")
        }      // con notificación o sin permiso, Sistema ya lo dijo
    }
    private fun como(t: Tipo) = when (t) { Tipo.POST -> "un post para Instagram"; Tipo.HISTORIA -> "una historia"; Tipo.FLYER -> "un flyer"; Tipo.LOGO -> "un logo"; Tipo.MENU -> "un menú"; Tipo.PORTADA -> "una portada" }

    // ================= Escribir el diseño =================
    /** "tacos a veinticinco pesos" → "Tacos a $25" */
    fun bonito(t: String) = Negocio.conNumeros(t).replace(Regex("(?<![\\d$,.])(?:\\$\\s?)?(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*(?:pesos|varos|mxn)\\b", RegexOption.IGNORE_CASE), "\\$$1").replaceFirstChar { it.uppercase() }

    private val PROMESA = Regex("\\b(?:gratis|gratuito|gratuita|descuento|descuentos|oferta|ofertas|promocion|promociones|rebaja|rebajas|regalo|regalos|mitad de precio|dos por uno|envio|a domicilio|garantia|garantizado|garantizada|24 horas)\\b|%")
    private fun cifras(t: String) = Regex("\\d[\\d,]*(?:\\.\\d+)?").findAll(Negocio.conNumeros(t)).map { it.value.replace(",", "") }.toSet()
    private fun promesas(t: String) = PROMESA.findAll(t.lowercase(Locale.ROOT).let { java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "") }).map { it.value.removeSuffix("es").removeSuffix("s") }.toSet()
    /** ¿Lo que escribió el cerebro trae cifras o promesas que tú no dijiste? */
    fun inventa(tuyo: String, suyo: String) = !cifras(tuyo).containsAll(cifras(suyo)) || !promesas(tuyo).containsAll(promesas(suyo))

    private const val SISTEMA = "Escribes anuncios para pequeños negocios de México, en español profesional, claro y sin modismos. Contestas solo con estas 4 líneas, sin nada más:\n" +
        "TITULO: máximo 5 palabras, llamativo\nTEXTO: una frase de máximo 12 palabras que ayude a vender\nLLAMADO: \"Pide por WhatsApp\" o \"Visítanos hoy\"\nIMAGEN: qué foto poner, máximo 12 palabras\n" +
        "Nunca inventes precios, descuentos, ofertas, envíos, horarios, direcciones ni nombres. Si te dan un precio, ponlo igual en el título o en el texto."

    /** Con el cerebro si se puede; sin él, o si inventa, con los textos de aquí. [listo] recibe el diseño ya guardado. */
    fun preparar(ctx: Context, q: Pedido, listo: (Diseno) -> Unit) {
        val base = deFabrica(q)
        val mio = ++turno
        var dicho = false
        fun fin(d: Diseno) {
            if (dicho || mio != turno) return
            dicho = true; Historial.trabajando = null
            guardar(ctx, d); listo(d)
        }
        if (q.tipo == Tipo.LOGO || q.tipo == Tipo.MENU) { fin(base); return }      // nombre y precios: tal como los dijiste
        Historial.trabajando = "Preparando tu diseño…"
        main.postDelayed({ fin(base) }, PACIENCIA_MS)
        Cerebro.simple(ctx, SISTEMA, "Diseño: ${q.tipo!!.nombre}. " + (if (q.exacto) "El título ya está: \"${base.titulo}\". " else "") + "Anuncio de: ${bonito(q.tema)}") { r -> if (r != null) Plan.contesto(); fin(r?.let { leer(it, q, base) } ?: base) }
    }

    /** Sin cerebro: solo lo que tú dijiste, sin agregar nada que no sepa */
    private fun deFabrica(q: Pedido): Diseno {
        val t = q.tipo!!; val tema = bonito(q.tema)
        val cosa = tema.replace(Regex("(?i)\\s*\\b(?:a|por|de|desde)?\\s*\\$\\s?\\d.*$"), "").trim().ifEmpty { "tu producto" }.replaceFirstChar { it.lowercase() }
        val colores = q.colores.ifEmpty { DE_FABRICA }
        if (t == Tipo.LOGO) return Diseno(t, tema, "", "", "Un ícono sencillo que represente a $tema, de un solo color", colores)
        if (t == Tipo.MENU) return Diseno(t, "Menú", productos(q.tema), "Pide por WhatsApp", "Una foto de tus productos, con fondo limpio", colores)
        return Diseno(t, tema, if (promesas(tema).isEmpty()) "Te esperamos." else "Aprovecha hoy.", "Pide por WhatsApp", "Foto real y de cerca de $cosa, con buena luz y fondo limpio", colores)
    }

    /** "tacos 25, refresco 20 y agua 15" → un producto por línea, con su precio */
    fun productos(t: String): String = Negocio.conNumeros(t).replace(Regex("(?i)\\s*\\b(?:pesos|varos|mxn)\\b"), "").split(Regex("\\s*[,;\\n]\\s*(?!\\d{3}\\b)|(?<=\\d)\\s+y\\s+")).map { it.trim(' ', '.').removePrefix("y ") }.filter { it.isNotEmpty() }
        .joinToString("\n") { l -> l.replace(Regex("(?i)\\s+(?:(?:a|en|cuesta|cuestan|de|por)\\s+)?\\$?\\s?(\\d[\\d,]*(?:\\.\\d{1,2})?)$"), "  \\$$1").replaceFirstChar { it.uppercase() } }

    private fun leer(r: String, q: Pedido, base: Diseno): Diseno? {
        fun linea(n: String) = Regex("(?im)^[\\s*#\\-]*$n[\\s*]*:[\\s*]*(.+)$").find(r)?.groupValues?.get(1)?.trim(' ', '*', '"', '“', '”', '`').orEmpty()
        val titulo = if (q.exacto && base.titulo.length <= 45) base.titulo else linea("T[IÍ]TULO").trimEnd('.')
        val texto = linea("TEXTO")
        if (titulo.isEmpty() || texto.isEmpty() || titulo.length > 60 || texto.length > 140) return null
        val llamado = linea("LLAMADO").let { if (normalizar(it) == "visitanos hoy") "Visítanos hoy" else "Pide por WhatsApp" }
        if (inventa(q.tema, "$titulo $texto") || !cifras("$titulo $texto").containsAll(cifras(q.tema))) return null      // ni inventa ni se come tu precio
        return Diseno(base.tipo, bonito(titulo), bonito(texto), llamado, linea("IMAGEN").take(140).ifEmpty { base.imagen }, base.colores)
    }

    // ================= Abrir Canva =================
    fun instalada(c: Context) = c.packageManager.getLaunchIntentForPackage(PAQUETE) != null

    /** Tú pediste que ULTRON abra Canva: la agrega una vez a Apps permitidas. Si luego la quitas en Ajustes, se respeta. */
    private fun permiso(c: Context) {
        if (p(c).getBoolean("permiso", false)) return
        if (UltronAppPermissions.canOpenPackage(c, PAQUETE) || UltronAppPermissions.agregar(c, PAQUETE)) p(c).edit().putBoolean("permiso", true).apply()
    }

    fun copiar(c: Context, d: Diseno) = try { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("diseño", d.paraPegar)) } catch (_: Exception) { }

    /** Copia el texto y abre Canva en ese tamaño: la app si está, si no el navegador */
    fun abrir(c: Context, d: Diseno): Int {
        copiar(c, d)
        val r = lanzar(c, d.tipo.link)
        if (r == Sistema.ABIERTA) {
            Toast.makeText(c.applicationContext, "$PEGAR\n${d.tipo.nombre}: ${d.tipo.medida}", Toast.LENGTH_LONG).show()
            if (!p(c).getBoolean("sesion", false)) {      // ULTRON no puede ver si Canva la pide: lo avisa la primera vez
                p(c).edit().putBoolean("sesion", true).apply()
                Toast.makeText(c.applicationContext, "Si Canva lo pide: inicia sesión en Canva para continuar.", Toast.LENGTH_LONG).show()
            }
        }
        return r
    }

    private fun lanzar(c: Context, link: String): Int {
        val ver = Intent(Intent.ACTION_VIEW, Uri.parse(link))
        val app = c.packageManager.getLaunchIntentForPackage(PAQUETE) ?: return Sistema.abrir(c, ver, "Canva", avisar = false)
        permiso(c)
        val directo = Intent(ver).setPackage(PAQUETE)
        if (c.packageManager.resolveActivity(directo, 0) != null) {
            val r = Sistema.abrir(c, directo, "Canva", avisar = false)
            if (r != Sistema.NO_ABRIO) return r
        }
        return Sistema.abrir(c, app, "Canva", avisar = false)
    }

    private fun abrirApp(c: Context) {
        val app = c.packageManager.getLaunchIntentForPackage(PAQUETE)
        if (app != null) permiso(c)
        when (Sistema.abrir(c, app ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.canva.com/")), "Canva", avisar = false)) {
            Sistema.ABIERTA -> Comandos.responder("Abriendo Canva.")
            Sistema.NO_ABRIO -> Comandos.responder("No se pudo abrir Canva. Instálalo o ábrelo tú y le seguimos.")
        }
    }

    // ================= El botón de la pantalla principal =================
    /** Se llama al crear MainActivity. Va arriba de la foto de ULTRON. */
    fun principal(a: Activity) {
        try {
            val ancla = a.findViewById<android.view.View>(a.resources.getIdentifier("cajaFoto", "id", a.packageName)) ?: return
            val caja = ancla.parent as LinearLayout
            val dp = a.resources.displayMetrics.density
            // La fila tiene lugar para otro botón junto a Canva: a.window.decorView.findViewWithTag("filaExtra")
            val fila = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; tag = "filaExtra"; setPadding((8 * dp).toInt(), 0, (8 * dp).toInt(), 0) }
            caja.addView(fila, caja.indexOfChild(ancla) + 1, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * dp).toInt()))
            fila.addView(Button(a).apply {
                text = "Canva / Diseños"; isAllCaps = false; textSize = 15f; setTextColor(Color.WHITE); tag = "canva"
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#330000"))
                setOnClickListener { a.startActivity(Intent(a, CanvaActivity::class.java)) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        } catch (_: Exception) { }
    }
}
