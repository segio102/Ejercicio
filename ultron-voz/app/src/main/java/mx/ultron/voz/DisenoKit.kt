package mx.ultron.voz

/**
 * El kit neon del modo diseñador: res/raw/kit_web.css, kit_logo.svg y kit_app.kt.
 * El cerebro solo escribe la marca del kit y aquí se cambia por el kit completo: así el código sale entero, siempre
 * con el mismo estilo, y cabe en lo que Groq deja escribir por minuto.
 */
object DisenoKit {
    enum class Tipo(val ext: String, val lengua: String, val nombre: String) {
        WEB("html", "html", "HTML + CSS"), LOGO("svg", "svg", "SVG"), APP("kt", "kotlin", "Jetpack Compose"), PROMPT("txt", "", "Prompt")
    }
    fun tipoDe(archivo: String) = Tipo.values().firstOrNull { archivo.endsWith(".${it.ext}") }

    const val MARCA_CSS = "/*KIT*/"
    const val MARCA_SVG = "<!--KIT-->"
    const val MARCA_APP = "// KIT"

    private fun leer(id: Int) = Ajustes.ctx.resources.openRawResource(id).use { it.readBytes().toString(Charsets.UTF_8).trim() }
    private val css by lazy { leer(R.raw.kit_web) }
    private val svg by lazy { leer(R.raw.kit_logo) }
    private val app by lazy { leer(R.raw.kit_app) }

    private val CSS_PUESTO = Regex("/\\* KIT NEON DE ULTRON \\*/[\\s\\S]*?/\\* FIN DEL KIT \\*/")
    private val SVG_PUESTO = Regex("<!-- KIT NEON DE ULTRON -->[\\s\\S]*?<!-- FIN DEL KIT -->")
    private val APP_PUESTO = Regex("// KIT NEON DE ULTRON[\\s\\S]*?// FIN DEL KIT")
    private val MARCA_CSS_R = Regex("/\\*\\s*KIT\\s*\\*/")
    private val MARCA_SVG_R = Regex("<!--\\s*KIT\\s*-->")
    private val MARCA_APP_R = Regex("(?m)^\\s*//\\s*KIT\\s*$")
    private val IMPORT = Regex("(?m)^\\s*import\\s+[\\w.*]+(?:\\s+as\\s+\\w+)?;?\\s*$")
    private val PAQUETE = Regex("(?m)^\\s*package\\s+[\\w.]+;?\\s*$")

    private fun Regex.poner(t: String, que: String) = replaceFirst(t, Regex.escapeReplacement(que))

    // ================= Completar: de la marca al código entero =================
    fun completar(t: Tipo, codigo: String): String = when (t) {
        Tipo.WEB -> web(codigo.trim())
        Tipo.LOGO -> logo(codigo.trim())
        Tipo.APP -> compose(codigo.trim())
        Tipo.PROMPT -> codigo.trim()
    }

    private fun web(c: String): String {
        if (CSS_PUESTO.containsMatchIn(c)) return c
        var r = c
        if (!Regex("<html[\\s>]", RegexOption.IGNORE_CASE).containsMatchIn(r)) {
            val body = if (Regex("<body[\\s>]", RegexOption.IGNORE_CASE).containsMatchIn(r)) r else "<body>\n$r\n</body>"
            r = "<!doctype html>\n<html lang=\"es\">\n<head><title>Diseño</title></head>\n$body\n</html>"
        }
        if (!Regex("^\\s*<!doctype", RegexOption.IGNORE_CASE).containsMatchIn(r)) r = "<!doctype html>\n$r"
        val head = Regex("<head[^>]*>", RegexOption.IGNORE_CASE)
        if (!head.containsMatchIn(r)) r = Regex("<html[^>]*>", RegexOption.IGNORE_CASE).replaceFirst(r, "$0\n<head></head>")
        if (!r.contains("name=\"viewport\"")) r = head.replaceFirst(r, "$0\n<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
        if (!r.contains("charset", ignoreCase = true)) r = head.replaceFirst(r, "$0\n<meta charset=\"utf-8\">")
        // Se le olvidó la marca: el kit va antes de su estilo, para que el suyo mande
        if (!MARCA_CSS_R.containsMatchIn(r)) {
            val estilo = Regex("<style[^>]*>", RegexOption.IGNORE_CASE)
            r = if (estilo.containsMatchIn(r)) estilo.replaceFirst(r, "$0\n$MARCA_CSS\n") else Regex("</head>", RegexOption.IGNORE_CASE).replaceFirst(r, "<style>\n$MARCA_CSS\n</style>\n</head>")
        }
        return MARCA_CSS_R.poner(r, css).let { MARCA_CSS_R.replace(it, "") }
    }

    private fun logo(c: String): String {
        if (SVG_PUESTO.containsMatchIn(c)) return c
        val abre = Regex("<svg[^>]*>")
        var r = c.substringAfter("?>").trim()
        if (!abre.containsMatchIn(r)) return r
        if (!abre.find(r)!!.value.contains("xmlns=")) r = r.replaceFirst("<svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"")
        if (!MARCA_SVG_R.containsMatchIn(r)) r = abre.replaceFirst(r, "$0\n$MARCA_SVG")
        return MARCA_SVG_R.poner(r, svg).let { MARCA_SVG_R.replace(it, "") }
    }

    /** Junta los import arriba (Kotlin no los deja en otro lado) y pone el kit antes de la pantalla */
    private fun compose(c: String): String {
        if (APP_PUESTO.containsMatchIn(c)) return c
        val paquete = PAQUETE.find(c)?.value?.trim() ?: "package com.tuapp"
        val delKit = app.substringBefore("// KIT NEON DE ULTRON").trim().lines()
        val todos = delKit.toSet()
        val suyos = IMPORT.findAll(c).map { it.value.trim().trimEnd(';') }.filter { i -> i !in todos && "${i.substringBeforeLast('.')}.*" !in todos }.distinct().toList()
        val cuerpo = MARCA_APP_R.replace(IMPORT.replace(PAQUETE.replace(c, ""), ""), "").trim()
        return "$paquete\n\n${(delKit + suyos).joinToString("\n")}\n\n${APP_PUESTO.find(app)!!.value}\n\n${cuerpo.replace(Regex("\\n{3,}"), "\n\n")}\n"
    }

    /** Lo que contestó el 7B: si puso la marca del kit, sale con el kit completo */
    fun completarMensaje(t: String) = Regex("```[\\w]*[ \\t]*\\n([\\s\\S]*?)```").replace(t) { m ->
        if (MARCA_CSS_R.containsMatchIn(m.groupValues[1])) "```html\n${completar(Tipo.WEB, m.groupValues[1])}\n```" else m.value
    }

    /** Al revés: cambia el kit por su marca, para mandárselo al cerebro sin gastar de más */
    fun encoger(t: Tipo, codigo: String): String = when (t) {
        Tipo.WEB -> CSS_PUESTO.poner(codigo, MARCA_CSS)
        Tipo.LOGO -> SVG_PUESTO.poner(codigo, MARCA_SVG)
        Tipo.APP -> {
            val delKit = app.substringBefore("// KIT NEON DE ULTRON").trim().lines().toSet()
            APP_PUESTO.poner(codigo, MARCA_APP).lines().filter { it.trim() !in delKit || it.isBlank() }.joinToString("\n").replace(Regex("\\n{3,}"), "\n\n")
        }
        Tipo.PROMPT -> codigo
    }

    // ================= "Métele más neon": aquí en el cel, al instante y sin internet =================
    private val PASOS = doubleArrayOf(0.4, 1.0, 1.7, 2.4)
    private val PERILLA = mapOf(Tipo.WEB to Regex("(--neon:)([\\d.]+)"), Tipo.APP to Regex("(const val NEON = )([\\d.]+)(?=f)"), Tipo.LOGO to Regex("(<feGaussianBlur stdDeviation=\")([\\d.]+)"))

    fun nivel(t: Tipo, codigo: String): Double? {
        val v = PERILLA[t]?.find(codigo)?.groupValues?.get(2)?.toDoubleOrNull() ?: return null
        return if (t == Tipo.LOGO) v / 7 else v
    }
    fun ponerNivel(t: Tipo, codigo: String, n: Double): String {
        val v = "%.1f".format(java.util.Locale.US, if (t == Tipo.LOGO) n * 7 else n)
        return PERILLA[t]!!.replaceFirst(codigo, "$1$v")
    }
    /** null = ya no se puede más (o menos) */
    fun masNeon(t: Tipo, codigo: String, mas: Boolean): String? {
        val hay = nivel(t, codigo) ?: return null
        val n = (if (mas) PASOS.firstOrNull { it > hay + 0.05 } else PASOS.lastOrNull { it < hay - 0.05 }) ?: return null
        return ponerNivel(t, codigo, n)
    }

    // ================= Lo que sabe el cerebro =================
    private const val ESTILO = "Estilo de Sergio: neon, cyberpunk, futurista, como Iron Man o ULTRON. Negro, azul eléctrico, morado y cyan. " +
        "Evita: solo blanco y negro, botones cuadrados, colores apagados. Siempre degradados, sombras suaves, bordes redondeados y animación. Letra gruesa y grande, que se lea en un celular. "
    private const val WEB_KIT = "Escribe un HTML completo. En <style> pon primero $MARCA_CSS tal cual: ahí se mete solo el kit, no lo escribas. Prohibido volver a definir :root, body o una clase del kit: ya traen su neon (solo si te piden otro color, cambia ese color). Después nada más el CSS de tus clases nuevas, corto.\n" +
        "Clases del kit: pantalla (app de celular), sitio (página web), pila (columna), fila, entre, centro, llena, rejilla, titulo (h1 con degradado), neon, btn, btn linea, btn ancho, btn redondo, vidrio (tarjeta), " +
        "campo (label con input adentro), chip, avatar, foto (cuadro de color con un emoji), burbuja, burbuja mia, switch (input checkbox), tabs (menú de abajo, con a y a.on), reactor (div vacío que late y gira), aparece (entrada, con style=\"--i:1\").\n" +
        "Variables: --azul --morado --cyan --negro --texto --suave --grad. Texto de verdad y del tema, en español, nada de lorem ipsum. Sin imágenes ni enlaces de internet: usa emojis, SVG o CSS. Nada de texto tapado ni fuera de la pantalla."
    private const val SVG_KIT = "Escribe un SVG completo con viewBox=\"0 0 512 512\". Justo después de <svg ...> pon $MARCA_SVG tal cual: ahí se mete solo el kit con sus degradados: no los vuelvas a definir.\n" +
        "Del kit usa: fill=\"url(#fondo)\" para el fondo, url(#neon) degradado cyan-azul-morado, url(#acero) metal claro, url(#nucleo) luz del centro, filter=\"url(#brillo)\", class=\"late\" y class=\"gira\". " +
        "Pocas figuras, grandes, con una idea clara del tema, centradas y sin salirse. Que se entienda en pequeño. Si lleva texto: font-family=\"Inter,Roboto,sans-serif\" font-weight=\"900\" text-anchor=\"middle\"."
    private const val APP_KIT = "Escribe la pantalla en Kotlin con Jetpack Compose y Material 3, completa y que compile. Empieza con $MARCA_APP en su renglón: ahí se mete solo el kit con sus import, no los escribas.\n" +
        "Del kit usa: FondoNeon { } (columna con scroll), TituloNeon(\"texto\"), BotonNeon(\"texto\", Modifier.fillMaxWidth(), linea = false) { alPicar }, TarjetaNeon { }, CampoNeon(valor, { valor = it }, \"Etiqueta\", clave = false), Reactor(140.dp), Modifier.brillo(Cyan), " +
        "colores Negro Azul Morado Cyan Blanco Suave y el pincel Degradado. Un @Composable principal con nombre Pantalla…. Textos en español. Sin librerías extra ni íconos de material: usa emojis. " +
        "Tamaños de letra con fontSize = 16.sp, nunca MaterialTheme.typography. Lo que se escribe va en un var con remember. Así se usa:\n" +
        "@Composable\nfun PantallaEjemplo() {\n    var correo by remember { mutableStateOf(\"\") }\n    FondoNeon {\n        TituloNeon(\"Hola\")\n        TarjetaNeon {\n            CampoNeon(correo, { correo = it }, \"Correo\")\n" +
        "            BotonNeon(\"ENTRAR\", Modifier.fillMaxWidth()) { }\n        }\n        Text(\"¿Se te olvidó?\", color = Suave, fontSize = 16.sp)\n    }\n}"
    private const val PROMPT_KIT = "Escribe el prompt perfecto, en inglés, para que otra app genere un fondo de pantalla de celular: vertical 9:16, 720x1600, sujeto, luz, color, ambiente, lente y detalles, con aire arriba para el reloj, sin texto ni marcas de agua. Un solo párrafo de menos de 90 palabras."

    fun reglas(t: Tipo) = "Eres ULTRON en modo diseñador: haces diseños de nivel profesional. ${Tono.di("Tu tono es profesional: directo y claro, sin bromas ni modismos.", "Tu tono es relajado, como un compa.")} $ESTILO\n" +
        when (t) { Tipo.WEB -> WEB_KIT; Tipo.LOGO -> SVG_KIT; Tipo.APP -> APP_KIT; Tipo.PROMPT -> PROMPT_KIT } +
        "\nContesta así, y nada más:\nRESUMEN: ${Tono.di("Diseño listo con", "Compa, te puse")} … (una frase corta en español con lo que hiciste de verdad, sin etiquetas ni nombres de clases" +
        (if (t == Tipo.LOGO) "; di cómo se ve" else "") + ")\n```${t.lengua}\nel código completo, sin cortar, máximo 130 renglones\n```\n" +
        "Si el mensaje no pide un diseño, contesta en una o dos frases sin código."

    /** Para los cerebros del cel: sin CSS propio. Con el kit entero, el 4B lo volvía a escribir y no acababa. */
    fun reglasCortas() = " Si te piden un diseño: escribe un solo HTML corto, de máximo 45 renglones. El CSS ya está hecho: en <style> va solo $MARCA_CSS y nada más. No escribas CSS ni style=. " +
        "Usa solo estas clases: sitio (todo adentro), titulo, neon, vidrio (tarjeta), pila, fila, rejilla, btn, btn linea, campo, chip. Textos del tema, en español, y emojis en lugar de imágenes. Sigue esta forma:\n" +
        "```html\n<!DOCTYPE html>\n<html lang=\"es\">\n<head>\n<title>Panadería Sol</title>\n<style>$MARCA_CSS</style>\n</head>\n<body>\n<div class=\"sitio pila\">\n<h1 class=\"titulo\">Panadería Sol</h1>\n<p>Pan caliente todos los días</p>\n<a class=\"btn\">Pedir ahora</a>\n" +
        "<div class=\"rejilla\">\n<div class=\"vidrio\"><h2 class=\"neon\">🥐 Cuernitos</h2><p>\$15</p></div>\n<div class=\"vidrio\"><h2 class=\"neon\">🎂 Pasteles</h2><p>\$250</p></div>\n</div>\n</div>\n</body>\n</html>\n```\nAl final, di en una frase qué incluye."
}
