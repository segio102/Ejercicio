package mx.ultron.voz

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Lo que piensa la skill "Vigilar a Claude", sin nada de Android: entra el texto de Termux y el reloj, sale qué hacer.
 * Aquí no se escribe ni se toca nada; eso lo hace VigiaService. El texto no se guarda: solo su huella.
 */
object Vigilante {
    const val MENSAJE = "Sigue con la siguiente tarea. No me preguntes, decide tú con tu criterio, guarda el avance y continúa hasta terminar. Si algo falla, arréglalo y sigue."
    const val MIN = 60_000L
    const val HORA = 60 * MIN
    /** Cada cuánto se revisa */
    const val REVISA = 3 * MIN
    /** Cuánto debe llevar la pantalla sin cambios */
    const val QUIETO = 5 * MIN
    /** Señales dudosas de que trabaja ("tareas en ejecución" en un texto viejo, un shell de fondo): si nada cambia en esto, ya no cuentan */
    const val DUDA = 30 * MIN
    const val MAXIMO = 20
    const val ERRORES = 3
    const val FALLAS = 2
    /** Las ventanas de uso de Claude duran 5 horas. Un límite sin hora se intenta una vez cada tanto así. */
    const val SIN_HORA = 5 * HORA
    /** Un ratito después de la hora que dice Claude, por si su reloj va atrás */
    const val MARGEN = 2 * MIN

    // ================= Leer la pantalla =================
    enum class Ve { VACIA, TRABAJA, DUDA, CUADRO, CON_TEXTO, MENU_LIMITE, PERMISO, CLAVE, SHELL, /** Android mató la sesión de Termux (signal 9) */ MATADA, OTRA }

    /** [duro] = ya no te deja seguir; si no, solo avisa que está cerca. [hora] = cómo lo dice ("2:30am"), para reconocer el mismo aviso */
    class Limite(val duro: Boolean, val frase: String, val hora: String) { val firma get() = "$duro|$hora" }

    class Pantalla(val ve: Ve, val cuadro: String, val limite: Limite?, val error: String?, val huella: String, val contesto: Boolean, /** A qué altura de la terminal está el cuadro, de 0 a 1 */ val altura: Float = 0.5f) {
        val conCuadro get() = ve == Ve.CUADRO || ve == Ve.CON_TEXTO || ve == Ve.DUDA
    }

    private val RAYA = Regex("[─━═╌-]{8,}")
    private val PICO = Regex("^\\s*[│|┃]?\\s*[❯>›](?:\\s|$)(.*)$")
    /** El que gira: "✽ Pensando… (esc to interrupt · 45s)". Con · * y + solo si es puro texto, que también son viñetas. "✻ Churned for 2m" es que ya acabó */
    private val GIRA = Regex("^\\s*(?:[✢✳✶✻✽∗]\\s+[^…]{2,120}|[·*+]\\s+\\p{L}[\\p{L}' \\-]{1,60})(?:…|\\.\\.\\.)\\s*(?:\\(.*)?$")
    private val INTERRUMPE = Regex("esc (?:to|para) (?:int|can?celar la tarea)")
    private val TAREAS = Regex("tareas? en (?:ejecucion|curso|segundo plano)|(?:tasks?|agents?|shells?) (?:still )?running|running (?:tasks?|agents?)")
    private val FONDO = Regex("\\b\\d+ (?:background )?(?:shells?|bash(?:es)?|monitors?|tasks?|agents?|tareas?|agentes?)\\b")
    private val OPCION = Regex("^\\s*[│|┃]?\\s*[❯›>]\\s*(?:\\d{1,2}[.)]|\\[[ x✔]?])\\s*\\S")
    private val MENU = Regex("do you want to|would you like to|do you trust|enter to (?:select|confirm|continue|submit)|esc to (?:cancel|exit|reject)|to navigate|tab to amend|\\(y/n\\)|\\[y/n]|\\[s/n]|yes, (?:and|i|proceed|allow)|press enter to|select login method|" +
        "quieres (?:continuar|permitir|proceder|hacer|crear|ejecutar)|deseas (?:continuar|permitir)|confias en|enter para|esc para (?:cancelar|salir)|si, y no volver")
    private val CLAVE = Regex("(?:\\[sudo]|password|passphrase|contrasena|clave|passcode|token|api key|username|usuario).{0,60}:\\s*$")
    /** El renglón donde una terminal espera un comando: "~ $", "#", "❯", "➜  ~ git:(main)" */
    private val SHELL = Regex("^(?:.{0,90}[$#]|(?:.{0,90}\\s)?[❯➜»λ%>]|➜\\s+\\S+(?: git:\\(.*)?)\\s*$")
    /** Lo que Termux deja al acabarse la sesión: "[Process completed (signal 9) - press Enter]" */
    private val ACABO = Regex("^\\[(?:process completed|proceso (?:completado|terminado))\\b")
    /** La raya de abajo del cuadro, sin nada escrito encima: si Claude murió, lo que sigue se pinta sobre ella */
    private val CIERRE = Regex("^\\s*[╰└─━═╌-]{4}.*")
    /** Lo que Claude pone debajo de su cuadro. Casi siempre va con 2 espacios; pegado a la orilla solo se acepta si dice algo de esto. */
    private val PIE = Regex("^(?:[⏵⏸●○◯◉⏺✻✽✢✳✶]|\\? for shortcuts|\\? para )|shift\\+tab|esc (?:to|para) |% (?:de )?conte(?:xt|xto)\\b|context left|cerca del? .{0,20}limite|background tasks|tareas? en (?:ejecucion|curso|segundo plano)")
    private val CORTE = Regex("^\\s*[●⏺⎿✻✽✢✳✶└]")
    /** El aviso de verdad: empieza su renglón y dice de quién es el límite o cuándo se restablece. "Arreglé el texto límite alcanzado" no es un aviso. */
    private const val CUAL = "(?:usage|session|weekly|daily|monthly|(?:5|five)[- ]?hour|opus|sonnet|haiku)"
    private const val CUAL_ES = "(?:de uso|de (?:la |tu )?sesion|semanal|diario|mensual|de (?:las )?5 horas)"
    private const val CLARO = "you(?:['’]ve| have) (?:hit|reached|exceeded) your [^.·]{0,30}?limit|you(?:['’]re| are) (?:now )?out of (?:extra |free )?usage|(?:claude )?(?:ai )?$CUAL limit (?:reached|exceeded)|" +
        "(?:has |ya )?(?:alcanzaste|llegaste|alcanzado|agotaste|superaste) (?:el |tu |al )?limite $CUAL_ES|limite $CUAL_ES (?:alcanzado|agotado|superado)"
    private const val SUELTO = "(?:claude )?limit (?:reached|exceeded)|(?:has |ya )?(?:alcanzaste|llegaste|alcanzado|agotaste|superaste) (?:el |tu |al )?limite|limite (?:alcanzado|agotado|superado)"
    private const val CUANDO = "\\s*[.,·∙•-]*\\s*(?:(?:your |tu |el )?limit[e]? (?:will )?)?(?:resets?|se (?:restablece|reinicia|renueva))"
    private const val ORILLA = "^(?:[●⏺⎿└⚠✻!]\\s*)*(?:error: )?"
    private val DURO = Regex("$ORILLA(?:(?:$CLARO)(?=\\s*(?:[·∙•(]|$)|$CUANDO)|(?:$SUELTO)(?=$CUANDO))")
    private val DURO_SOLO = Regex("$ORILLA(?:$CLARO)[.!]?$")
    private val CERCA = Regex("(?:approaching|close to|near|nearing) [^.·]{0,30}?limit|\\d+ ?% (?:of|del?) [^.·]{0,30}?limit[e]?|weekly limit|limite semanal|cerca del? [^.·]{0,20}?limite|se restablece|se reinicia|\\bresets? (?=at |in |on |\\d|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|mon|tue|wed|thu|fri|sat|sun)")
    /** Esos límites no son los de uso: la conversación muy larga y los topes por minuto se tratan como error */
    private val OTRO_LIMITE = Regex("context|contexto|rate limit|character|output|file size|token limit")
    private val ERROR = Regex("api error|\\berror:|\\berror \\d{3}|request timed out|connection error|fetch failed|overloaded|invalid api key|please run /login|token has expired|credit balance|prompt is too long|context limit|limite de contexto|rate limit|usage policy")
    private val PIDE_HORA = Regex("(?:resets?|se restablece(?:ra)?|restablecimiento|se reinicia(?:ra)?|se renueva|available again|disponible)\\b")

    /** Minúsculas, sin acentos y con un solo espacio: así un renglón partido por lo angosto del cel se lee completo */
    fun plano(t: String) = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()
        .replace(Regex("[│┃|]"), " ").replace(Regex("[\\s\\p{Z}]+"), " ").trim()
    /** Sin ningún espacio, para comparar lo que hay en el cuadro */
    fun junto(t: String) = Normalizer.normalize(t, Normalizer.Form.NFC).replace(Regex("[\\s\\p{Z}\\u200B│┃]+"), "")
    private val NUESTRO = junto(MENSAJE)
    fun esNuestro(cuadro: String) = junto(cuadro) == NUESTRO

    private fun huella(t: String): String = java.security.MessageDigest.getInstance("SHA-256").digest(t.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    /** Los renglones del cuadro para escribir: (raya de arriba, primer renglón, raya de abajo) */
    private fun cuadro(l: List<String>): Triple<Int, Int, Int>? {
        for (i in l.indices.reversed()) {
            if (i == 0 || !PICO.matches(l[i]) || !RAYA.containsMatchIn(l[i - 1])) continue
            val abajo = (i + 1 until l.size).firstOrNull { RAYA.containsMatchIn(l[it]) } ?: continue
            if (!CIERRE.matches(l[abajo])) continue
            return Triple(i - 1, i, abajo)
        }
        return null
    }

    fun ver(texto: String): Pantalla {
        val l = texto.replace('\u00a0', ' ').replace("\r", "").split('\n').map { it.trimEnd() }
        if (l.all { it.isBlank() }) return Pantalla(Ve.VACIA, "", null, null, "", false)
        val c = cuadro(l)
        val arriba = if (c == null) l else l.subList(0, c.first)
        val abajo = if (c == null) emptyList() else l.subList(c.third + 1, l.size)
        val escrito = if (c == null) "" else (c.second until c.third).joinToString(" ") { i ->
            (if (i == c.second) PICO.find(l[i])!!.groupValues[1] else l[i]).replace(Regex("^\\s*[│┃]|[│┃]\\s*$"), "").trim() }.trim()

        // Solo cuenta lo que pasó después del último mensaje mandado: un límite o un error de antes que sigue arriba ya es viejo
        val ultimo = arriba.indices.lastOrNull { PICO.find(arriba[it])?.groupValues?.get(1)?.isNotBlank() == true && !OPCION.containsMatchIn(arriba[it]) }
        val desde = if (ultimo == null) 0 else (ultimo + 1 until arriba.size).firstOrNull { arriba[it].isBlank() || CORTE.containsMatchIn(arriba[it]) } ?: arriba.size
        val nuevo = arriba.subList(desde, arriba.size).filter { it.isNotBlank() }
        val nuestro = ultimo != null && junto(arriba.subList(ultimo, desde).joinToString("")).drop(1).startsWith(NUESTRO.take(40))

        val pie = plano(abajo.joinToString(" "))
        val gira = arriba.indices.filter { GIRA.matches(arriba[it]) || GIRA.matches(arriba[it] + " " + (arriba.getOrNull(it + 1)?.trim() ?: "")) }
        val vivo = pie + " " + gira.joinToString(" ") { plano(arriba.subList(it, minOf(it + 4, arriba.size)).joinToString(" ")) }
        val todo = plano(l.joinToString(" "))
        val limite = limite(plano(nuevo.joinToString(" ")) + " · " + pie, (nuevo + "·" + abajo).joinToString(" "), avisoDuro(abajo) ?: avisoDuro(nuevo))
        // El cuadro puede ser viejo: si Claude ya salió, lo de ahora está en los últimos renglones (o encima del cuadro)
        val fin = (if (c == null) l else l.subList(c.second + 1, l.size)).filter { it.isNotBlank() }.takeLast(10)
        val acabo = fin.indices.firstOrNull { ACABO.containsMatchIn(plano(fin[it])) }
        val ultimoRenglon = if (c == null) plano(fin.last()) else plano(abajo.lastOrNull { it.isNotBlank() } ?: "")

        val ve = when {
            acabo != null -> if (plano(fin.drop(acabo).take(2).joinToString(" ")).contains("signal 9)")) Ve.MATADA else Ve.SHELL
            CLAVE.containsMatchIn(ultimoRenglon) -> Ve.CLAVE
            SHELL.matches(ultimoRenglon) && (c == null || !abajo.last { it.isNotBlank() }.startsWith("  ")) -> Ve.SHELL
            c != null && (Regex("^\\d{1,2}[.)]").containsMatchIn(escrito) || MENU.containsMatchIn(pie) || abajo.any { OPCION.containsMatchIn(it) }) -> menu(limite, pie)
            abajo.any { it.isNotBlank() && !it.startsWith("  ") && !PIE.containsMatchIn(plano(it)) } -> Ve.OTRA       // debajo hay algo que no es de Claude: un comando, less, vim…
            INTERRUMPE.containsMatchIn(vivo) || TAREAS.containsMatchIn(vivo) -> Ve.TRABAJA
            c == null && (MENU.containsMatchIn(todo) || l.any { OPCION.containsMatchIn(it) }) -> menu(limite, todo)
            c != null && (gira.isNotEmpty() || TAREAS.containsMatchIn(todo) || INTERRUMPE.containsMatchIn(todo) || FONDO.containsMatchIn(pie)) -> Ve.DUDA
            c != null -> if (escrito.isEmpty()) Ve.CUADRO else Ve.CON_TEXTO
            else -> Ve.OTRA
        }
        // El pie del cuadro no entra a la huella: ahí Claude pone relojes y porcentajes que cambian solos
        val h = huella((if (c == null || ve in listOf(Ve.OTRA, Ve.SHELL, Ve.CLAVE, Ve.MATADA)) l else l.subList(0, c.third)).joinToString("\n") { it.trim() }.trim())
        return Pantalla(ve, escrito, limite, error(nuevo), h, nuestro && nuevo.isNotEmpty() && escrito.isEmpty(), if (c == null) 0.5f else (c.second + 0.5f) / l.size)
    }

    private fun menu(limite: Limite?, t: String) =
        if ((limite != null || t.contains("limit")) && Regex("stop and wait|wait for limit|extra usage|upgrade|add funds|esperar|uso extra|mejorar").containsMatchIn(t)) Ve.MENU_LIMITE else Ve.PERMISO

    /** El último límite que sale: gana el que ya no deja seguir sobre el que solo avisa */
    private fun limite(t: String, original: String, aviso: String?): Limite? {
        fun buscar(r: Regex) = r.findAll(t).lastOrNull { !OTRO_LIMITE.containsMatchIn(t.substring(maxOf(0, it.range.first - 12), it.range.last + 1)) }
        val duro = aviso?.let { a -> Regex.fromLiteral(a).findAll(t).lastOrNull() }; val m = duro ?: buscar(CERCA) ?: return null
        val frase = t.substring(m.range.first, minOf(t.length, m.range.last + 160))
        val zona = Regex("\\(([A-Za-z]+(?:/[A-Za-z_+\\-0-9]+){0,2})\\)").findAll(original).map { it.groupValues[1] }.lastOrNull { frase.contains(it.lowercase()) } ?: ""
        fun horaEn(x: String) = PIDE_HORA.findAll(x).firstNotNullOfOrNull { q -> x.substring(q.range.last + 1).trim().take(70).takeIf { cuando(it, "", 0, ZoneId.of("UTC"), true) != null }?.let(::recorte) } ?: ""
        val pide = PIDE_HORA.find(frase)
        val hora = horaEn(frase).ifEmpty { horaEn(t.substring(maxOf(0, m.range.first - 120), m.range.first)) }
        return Limite(duro != null, (if (pide == null) frase.take(60) else frase.substring(0, pide.range.last + 1)).trim(), if (hora.isEmpty()) "" else "$hora|$zona")
    }

    /** El último renglón que es el aviso del límite (o null). Un renglón angosto puede seguir en los de abajo; el pie lo pone a la derecha, tras varios espacios. */
    private fun avisoDuro(l: List<String>): String? {
        for (i in l.indices.reversed()) {
            val partes = l[i].split(Regex("\\s{3,}")).filter { it.isNotBlank() }
            for (k in partes.indices.reversed()) {
                val seguido = if (k == partes.size - 1) (listOf(partes[k]) + l.drop(i + 1).take(2)).joinToString(" ") else partes[k]
                val m = DURO.find(plano(seguido)) ?: DURO_SOLO.find(plano(partes[k])) ?: continue
                if (!OTRO_LIMITE.containsMatchIn(m.value)) return m.value
            }
        }
        return null
    }

    private fun error(l: List<String>): String? {
        val fin = l.takeLast(10)
        val i = fin.indices.lastOrNull { ERROR.containsMatchIn(plano(fin[it])) } ?: return null
        return fin.subList(i, minOf(fin.size, i + 2)).joinToString(" ") { it.trim() }.replace(Regex("^[●⏺⎿└\\s]+"), "").take(160)
    }
    /** El mismo error aunque cambien la hora, los números o el id del pedido */
    fun firmaError(e: String) = plano(e).replace(Regex("req_\\w+|[0-9a-f]{8,}(?:-[0-9a-f]{4,})*"), "#").replace(Regex("\\d+"), "#").replace(Regex("[^a-z# ]"), " ").replace(Regex(" +"), " ").trim().take(70)

    // ================= La hora en que se restablece =================
    private val MESES = listOf("jan|ene", "feb", "mar", "apr|abr", "may", "jun", "jul", "aug|ago", "sep", "oct", "nov", "dec|dic")
    private const val MES = "(jan|ene|feb|mar(?!tes)|apr|abr|may|jun|jul|aug|ago|sep|oct|nov|dec|dic)[a-z]*\\.?"
    private val EN = Regex("^(?:in|en|dentro de) (?:(\\d+) ?d(?:ays?|ias?)?\\b,? ?)?(?:(\\d+) ?h(?:rs?|ours?|oras?)?\\b,? ?(?:y |and )?)?(?:(\\d+) ?m(?:in(?:utes?|utos?)?)?\\b)?")
    private val FECHA_EN = Regex("\\b$MES (\\d{1,2})(?:st|nd|rd|th)?(?:,? (20\\d\\d))?")
    private val FECHA_ES = Regex("\\b(\\d{1,2}) (?:de )?$MES(?: (?:de(?:l)? )?(20\\d\\d))?")
    private val DIA = Regex("\\b(mon|tue|wed|thu|fri|sat|sun|lunes|martes|miercoles|jueves|viernes|sabado|domingo)[a-z]*")
    private val DIAS = listOf("mon|lunes", "tue|martes", "wed|miercoles", "thu|jueves", "fri|viernes", "sat|sabado", "sun|domingo")
    private val RELOJ = Regex("(?<![\\d:/])(\\d{1,2})(?::(\\d{2}))? ?(a\\.? ?m\\b|p\\.? ?m\\b)?")

    private fun recorte(t: String): String { val m = RELOJ.findAll(t).lastOrNull { it.groupValues[2].isNotEmpty() || it.groupValues[3].isNotEmpty() }; return (if (m == null) t.take(24) else t.take(m.range.last + 1)).trim() }

    private fun reloj(t: String): LocalTime? {
        for (m in RELOJ.findAll(t)) {
            val (h, mi, ap) = m.destructured
            val sola = Regex("(?:at|a las?|las?) $").containsMatchIn(t.substring(0, m.range.first))
            if (mi.isEmpty() && ap.isEmpty() && !sola) continue
            var hh = h.toInt(); val mm = mi.ifEmpty { "0" }.toInt()
            if (ap.startsWith("p") && hh < 12) hh += 12
            if (ap.startsWith("a") && hh == 12) hh = 0
            if (hh == 24) hh = 0
            if (hh > 23 || mm > 59) continue
            return LocalTime.of(hh, mm)
        }
        return null
    }

    /**
     * A qué hora se restablece, en milisegundos. null = no lo dice.
     * Con pura hora: la siguiente después de [visto]. Si faltara más de 5 horas y no es el límite semanal, es que esa hora ya pasó.
     */
    fun cuando(hora: String, zona: String, visto: Long, del: ZoneId, semanal: Boolean): Long? {
        val t = hora.trim()
        EN.find(t)?.let { m ->
            val (d, h, mi) = m.destructured
            if (d + h + mi != "") return visto + ((d.toLongOrNull() ?: 0) * 24 * 60 + (h.toLongOrNull() ?: 0) * 60 + (mi.toLongOrNull() ?: 0)) * MIN
        }
        val z = if (zona.isEmpty()) del else try { ZoneId.of(ZoneId.getAvailableZoneIds().firstOrNull { it.equals(zona, true) } ?: zona) } catch (_: Exception) { del }
        val hoy = Instant.ofEpochMilli(visto).atZone(z).toLocalDate()
        fun ms(d: LocalDate, r: LocalTime) = d.atTime(r).atZone(z).toInstant().toEpochMilli()
        fun mes(s: String) = MESES.indexOfFirst { s in it.split('|') } + 1
        fun fecha(m: String, d: String, a: String): LocalDate? = try {
            if (a.isNotEmpty()) LocalDate.of(a.toInt(), mes(m), d.toInt())
            else listOf(-1, 0, 1).mapNotNull { try { LocalDate.of(hoy.year + it, mes(m), d.toInt()) } catch (_: Exception) { null } }.minByOrNull { Math.abs(ChronoUnit.DAYS.between(hoy, it)) }   // 28 dic visto el 2 de enero ya pasó
        } catch (_: Exception) { null }
        val en = FECHA_EN.find(t); val es = FECHA_ES.find(t)
        val m = if (es != null && (en == null || es.range.first < en.range.first)) es else en
        if (m != null) {
            val g = m.groupValues
            val dia = (if (m === es) fecha(g[2], g[1], g[3]) else fecha(g[1], g[2], g[3])) ?: return null
            return ms(dia, reloj(t.replaceRange(m.range, " ")) ?: LocalTime.MIDNIGHT)
        }
        val r = reloj(t)
        DIA.find(t)?.let { d ->
            val n = DIAS.indexOfFirst { x -> x.split('|').any { it == d.groupValues[1] } } + 1
            var dia = hoy
            while (dia.dayOfWeek != DayOfWeek.of(n)) dia = dia.plusDays(1)
            val q = ms(dia, r ?: LocalTime.MIDNIGHT)
            return if (q > visto - 10 * MIN) q else ms(dia.plusDays(7), r ?: LocalTime.MIDNIGHT)
        }
        if (r == null) return null
        val manana = Regex("\\b(?:tomorrow|manana)\\b").containsMatchIn(t)
        if (manana) return ms(hoy.plusDays(1), r)
        val sig = ms(hoy, r).let { if (it > visto - 10 * MIN) it else ms(hoy.plusDays(1), r) }
        return if (!semanal && sig - visto > SIN_HORA + 15 * MIN) visto else sig
    }

    // ================= Lo que se acuerda (se guarda por si Android cierra a Ultron) =================
    class Estado {
        var huella = ""; var desde = 0L; var vistas = 0
        /** La noche va de las 12 del día a las 12 del día siguiente: pasada la medianoche no empieza otra cuenta */
        var noche = ""; var mandados = 0
        var limite = ""; var limiteVisto = 0L; var limiteHasta = 0L; var limiteUsado = ""; var limiteVeces = 0; var escapes = 0
        var error = ""; var errores = 0
        /** Se mandó el mensaje y todavía no se ve que Claude reaccione */
        var espera = false; var enviado = 0L; var huellaEnvio = ""; var enters = 0
        /** Lo que él dejó escrito en el cuadro (su huella) */
        var ajeno = ""
        /** El último aviso que se anotó, para no repetirlo cada 3 minutos */
        var aviso = ""
        /** Veces seguidas que no se pudo escribir con la pantalla así */
        var fallas = 0; var huellaFalla = ""

        fun texto() = listOf(huella, desde, vistas, noche, mandados, limite.replace('\n', ' '), limiteVisto, limiteHasta, limiteUsado.replace('\n', ' '), limiteVeces, escapes, error, errores, espera, enviado, huellaEnvio, enters, ajeno, aviso, fallas, huellaFalla).joinToString("\n")
        companion object {
            fun de(t: String): Estado = Estado().apply {
                val v = t.split('\n'); if (v.size < 19) return@apply
                try {
                    huella = v[0]; desde = v[1].toLong(); vistas = v[2].toInt(); noche = v[3]; mandados = v[4].toInt(); limite = v[5]; limiteVisto = v[6].toLong(); limiteHasta = v[7].toLong(); limiteUsado = v[8]
                    limiteVeces = v[9].toInt(); escapes = v[10].toInt(); error = v[11]; errores = v[12].toInt(); espera = v[13].toBoolean(); enviado = v[14].toLong(); huellaEnvio = v[15]; enters = v[16].toInt(); ajeno = v[17]; aviso = v[18]; if (v.size > 20) { fallas = v[19].toInt(); huellaFalla = v[20] }
                } catch (_: Exception) { return Estado() }
            }
        }
    }

    fun noche(ahora: Long, zona: ZoneId): String = Instant.ofEpochMilli(ahora).atZone(zona).minusHours(12).toLocalDate().toString()

    // ================= Decidir =================
    enum class Haz { NADA, ESCRIBIR, SOLO_ENTER, ESCAPE, AVISAR, DETENER }
    /** Por qué. Cada uno se anota una vez, no en cada revisión. */
    enum class Por { TRABAJA, CAMBIA, ESPERA, LIMITE, SIN_REACCION, TEXTO_TUYO, VACIA, PERMISO, CLAVE, SHELL, MATADA, OTRA, PARADO, TOPE, ERROR, MENU_LIMITE, NO_ESCRIBE }
    class Decision(val haz: Haz, val por: Por, val hasta: Long = 0, val error: String? = null)

    private fun nada(p: Por, hasta: Long = 0) = Decision(Haz.NADA, p, hasta)

    /** Una revisión. Cambia [e]; quien llama lo guarda. */
    fun decide(p: Pantalla, e: Estado, ahora: Long, zona: ZoneId): Decision {
        noche(ahora, zona).let { if (e.noche != it) { e.noche = it; e.mandados = 0 } }
        if (p.ve == Ve.VACIA) return Decision(Haz.AVISAR, Por.VACIA)
        val cambio = p.huella != e.huella
        if (cambio) { e.huella = p.huella; e.desde = ahora; e.vistas = 1 } else { e.vistas++; if (e.desde > ahora) e.desde = ahora }   // si movieron el reloj para atrás, se cuenta de nuevo
        val quieto = if (e.vistas < 2) 0 else ahora - e.desde
        if (e.espera && (p.ve == Ve.TRABAJA || p.huella != e.huellaEnvio && !esNuestro(p.cuadro) || p.contesto)) { e.espera = false; e.enters = 0 }

        if (p.ve == Ve.TRABAJA) { soltarLimite(e); return nada(Por.TRABAJA) }          // "cerca del límite" mientras trabaja no estorba

        val l = p.limite
        if (l != null && (p.conCuadro || p.ve == Ve.MENU_LIMITE || p.ve == Ve.OTRA)) {
            if (e.limite != l.firma) {
                e.limite = l.firma; e.limiteVisto = ahora
                val repetido = e.limiteUsado == l.firma && ahora - e.enviado < 12 * HORA           // ya se intentó con esa hora y sigue igual
                if (!repetido) e.limiteVeces = 0
                val (h, z) = l.hora.split('|').let { it[0] to (it.getOrNull(1) ?: "") }
                val hora = if (repetido || h.isEmpty()) null else cuando(h, z, ahora, zona, Regex("week|seman").containsMatchIn(l.frase))
                e.limiteHasta = when {
                    hora != null && hora - ahora < 8 * 24 * HORA -> if (hora <= ahora) ahora else hora + MARGEN
                    repetido && e.limiteVeces <= 1 -> ahora + DUDA
                    l.duro -> ahora + SIN_HORA
                    else -> ahora + DUDA
                }
            }
            if (ahora < e.limiteHasta) return nada(Por.LIMITE, e.limiteHasta)
            if (p.ve == Ve.MENU_LIMITE) return if (e.escapes < 3) Decision(Haz.ESCAPE, Por.MENU_LIMITE) else Decision(Haz.AVISAR, Por.MENU_LIMITE)
        } else if (p.ve == Ve.MENU_LIMITE) return Decision(Haz.AVISAR, Por.MENU_LIMITE)
        else if (l == null && cambio) soltarLimite(e)

        when (p.ve) {
            Ve.PERMISO -> return if (quieto > 0) Decision(Haz.AVISAR, Por.PERMISO) else nada(Por.CAMBIA)
            Ve.CLAVE -> return if (quieto > 0) Decision(Haz.AVISAR, Por.CLAVE) else nada(Por.CAMBIA)
            Ve.SHELL -> return if (quieto > 0) Decision(Haz.AVISAR, Por.SHELL) else nada(Por.CAMBIA)
            Ve.MATADA -> return if (quieto > 0) Decision(Haz.AVISAR, Por.MATADA) else nada(Por.CAMBIA)
            Ve.OTRA -> return if (quieto >= QUIETO) Decision(Haz.AVISAR, Por.OTRA) else nada(Por.CAMBIA)
            Ve.DUDA -> if (quieto < DUDA) return nada(Por.TRABAJA)
            else -> {}
        }
        if (cambio) return nada(Por.CAMBIA)
        if (quieto < QUIETO) return nada(Por.ESPERA, e.desde + QUIETO)
        if (e.fallas >= FALLAS && e.huellaFalla == p.huella) return Decision(Haz.AVISAR, Por.NO_ESCRIBE)
        if (e.espera) {
            // El mensaje quedó escrito y el Enter no entró: se repite el Enter, nunca el mensaje
            if (esNuestro(p.cuadro) && e.enters < 2) return Decision(Haz.SOLO_ENTER, Por.PARADO)
            return Decision(Haz.AVISAR, Por.SIN_REACCION)
        }
        if (p.cuadro.isNotEmpty() && e.ajeno == junto(p.cuadro).let(::huella)) return Decision(Haz.AVISAR, Por.TEXTO_TUYO)
        if (e.mandados >= MAXIMO) return Decision(Haz.DETENER, Por.TOPE)
        if (p.error != null && firmaError(p.error) == e.error && e.errores + 1 >= ERRORES) return Decision(Haz.DETENER, Por.ERROR, error = p.error)
        return Decision(if (esNuestro(p.cuadro)) Haz.SOLO_ENTER else Haz.ESCRIBIR, Por.PARADO)
    }

    private fun soltarLimite(e: Estado) { e.limite = ""; e.limiteVisto = 0; e.limiteHasta = 0; e.escapes = 0 }

    /** Ya se dio Enter. [antes] = lo que se veía al decidir, [despues] = lo que se ve unos segundos después */
    fun mandado(e: Estado, antes: Pantalla, despues: Pantalla?, ahora: Long) {
        if (!e.espera) {
            e.mandados++
            val f = antes.error?.let(::firmaError) ?: ""
            e.errores = if (f.isEmpty()) 0 else if (f == e.error) e.errores + 1 else 1
            e.error = f
            if (antes.limite != null) { e.limiteUsado = antes.limite.firma; e.limiteVeces++ }
            soltarLimite(e)
        }
        e.enters++; e.enviado = ahora; e.espera = true; e.ajeno = ""; e.fallas = 0
        val d = despues ?: antes
        e.huella = d.huella; e.huellaEnvio = d.huella; e.desde = ahora; e.vistas = 1
        if (d.ve == Ve.TRABAJA || d.contesto) { e.espera = false; e.enters = 0 }
    }

    /** No se pudo escribir. A las [FALLAS] seguidas ya no se intenta hasta que cambie la pantalla. */
    fun fallo(e: Estado, huella: String) { e.fallas = if (e.huellaFalla == huella) e.fallas + 1 else 1; e.huellaFalla = huella }

    /** Lo que había en el cuadro era de él: no se toca hasta que cambie */
    fun esTuyo(e: Estado, cuadro: String) { e.ajeno = huella(junto(cuadro)) }
}
