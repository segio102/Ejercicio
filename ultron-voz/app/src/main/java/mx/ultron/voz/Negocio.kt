package mx.ultron.voz

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * MODO NEGOCIO / MODO AHORRO: lo que ganas, lo que gastas y cuánto falta para tu meta.
 * Todo se guarda en el cel y no se le manda a ningún cerebro: las cuentas las hace este archivo.
 * El dinero va en centavos. Un día que no se registró no suma: ULTRON nunca inventa un ahorro.
 */
object Negocio {
    class Plan(val ingreso: Long, val gasto: Long, val meta: Long, val paraQue: String, val fecha: String, val dia: Long, val inicial: Long = 0, val desde: String = clave())
    class Gasto(val monto: Long, val en: String)
    /** [ingreso] null = ganaste lo de siempre */
    class Dia(val clave: String, var ingreso: Long? = null, val gastos: ArrayList<Gasto> = ArrayList())

    const val TIPO = "negocio"
    private const val HORA = "21:00"
    private const val DIA_MS = 86_400_000L

    // ================= Lo guardado =================
    private var leido: String? = null
    private var o = JSONObject()
    private fun datos(): JSONObject {
        val s = Ajustes.negocio
        if (s != leido) { o = try { JSONObject(s) } catch (_: Exception) { JSONObject() }; leido = s }
        return o
    }
    private fun guardar(cambio: JSONObject.() -> Unit) { datos().cambio(); val s = o.toString(); Ajustes.negocio = s; leido = s }

    val activo get() = datos().optBoolean("activo") && plan != null
    val hora: String get() = datos().optString("hora", HORA)
    val plan: Plan? get() = datos().optJSONObject("plan")?.let {
        Plan(it.getLong("ingreso"), it.getLong("gasto"), it.getLong("meta"), it.optString("paraQue"), it.optString("fecha"), it.optLong("dia"), it.optLong("inicial"), it.optString("desde"))
    }

    /** yyyy-MM-dd: así se ordenan solos */
    fun clave(ms: Long = System.currentTimeMillis()): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))
    fun ms(clave: String): Long = try { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(clave)!!.time } catch (_: Exception) { 0 }
    /** El día de hace [n] días. Al mediodía, para que el cambio de horario no brinque un día. */
    fun hace(n: Int): String = clave(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 12); add(Calendar.DAY_OF_MONTH, -n) }.timeInMillis)

    fun dia(clave: String): Dia? = datos().optJSONObject("dias")?.optJSONObject(clave)?.let { d ->
        Dia(clave, if (d.has("i")) d.getLong("i") else null).apply {
            val g = d.optJSONArray("g") ?: JSONArray()
            for (i in 0 until g.length()) g.getJSONArray(i).let { gastos.add(Gasto(it.getLong(0), it.optString(1))) }
        }
    }
    fun dias(): List<Dia> = datos().optJSONObject("dias")?.keys()?.asSequence()?.sorted()?.mapNotNull { dia(it) }?.toList() ?: emptyList()

    private fun poner(d: Dia) = guardar {
        val todos = optJSONObject("dias") ?: JSONObject().also { put("dias", it) }
        todos.put(d.clave, JSONObject().apply { d.ingreso?.let { put("i", it) }; put("g", JSONArray().apply { d.gastos.forEach { put(JSONArray().put(it.monto).put(it.en)) } }) })
        put("ultimo", d.clave)
    }

    /** Guarda el plan y prende el recordatorio. Lo que ya llevas guardado no se pierde. */
    fun activar(ctx: Context, p: Plan? = plan) {
        if (p == null) return
        guardar {
            put("activo", true)
            put("plan", JSONObject().put("ingreso", p.ingreso).put("gasto", p.gasto).put("meta", p.meta).put("paraQue", p.paraQue).put("fecha", p.fecha).put("dia", p.dia).put("inicial", p.inicial).put("desde", p.desde))
        }
        programar(ctx)
        Jornada.mismoIngreso(p.ingreso)
    }
    /** Ya no pregunta en la noche. Tus datos se quedan. */
    fun desactivar(ctx: Context) { guardar { put("activo", false) }; Tareas.cancelar(ctx, TIPO) }
    /** Lo cambiaste en tus días de trabajo: que la meta use el mismo */
    fun mismoIngreso(c: Long) { if (plan != null && plan!!.ingreso != c) guardar { getJSONObject("plan").put("ingreso", c) } }
    /** Si ese día ya tenía su ingreso anotado, que diga lo mismo que la gráfica */
    fun corregirIngreso(clave: String, c: Long) { dia(clave)?.takeIf { it.ingreso != null }?.let { it.ingreso = c; poner(it) } }
    fun borrarRegistros() = guardar { remove("dias"); remove("ultimo") }

    // ================= Las cuentas =================
    fun ingreso(d: Dia) = d.ingreso ?: Jornada.marcado(d.clave) ?: plan?.ingreso ?: 0
    fun gasto(d: Dia) = d.gastos.sumOf { it.monto }
    fun ahorro(d: Dia) = ingreso(d) - gasto(d)
    fun guardado() = (plan?.inicial ?: 0) + dias().sumOf { ahorro(it) }
    fun falta() = ((plan?.meta ?: 0) - guardado()).coerceAtLeast(0)
    fun porciento(): Int { val m = plan?.meta ?: 0; return if (m <= 0) 0 else (guardado() * 100 / m).coerceIn(0, 100).toInt() }
    /** Lo que guardas al día: el promedio de tus últimos 7 días registrados, o lo del plan si apenas empiezas */
    fun ritmo(): Long { val l = dias().takeLast(7); return if (l.isEmpty()) (plan?.let { it.ingreso - it.gasto } ?: 0) else l.sumOf { ahorro(it) } / l.size }
    /** Días para la meta a este ritmo. null = así no se llega. */
    fun diasQueFaltan(): Long? { val r = ritmo(); val f = falta(); return if (f == 0L) 0 else if (r <= 0) null else (f + r - 1) / r }
    fun sePaso(d: Dia) = gasto(d) > (plan?.gasto ?: Long.MAX_VALUE)
    /** Lo que gastaste de más se recupera en 3 días: 350 en vez de 200 → mañana, 150 */
    fun topeManana(d: Dia): Long { val g = plan?.gasto ?: 0; return ((g - (gasto(d) - g + 2) / 3).coerceAtLeast(0)) / 100 * 100 }
    /** Los días sin registrar de la última semana, desde que empezaste. Hoy todavía no cuenta. */
    fun sinRegistrar(): List<String> { val desde = plan?.desde ?: return emptyList(); return (7 downTo 1).map { hace(it) }.filter { it >= desde && dia(it) == null } }

    // ================= Lo que dice =================
    fun pesos(c: Long): String = if (c % 100 == 0L) String.format(Locale.US, "%,d", c / 100) else String.format(Locale.US, "%,.2f", c / 100.0)
    private fun enDias(n: Long) = if (n == 1L) "1 día" else "${String.format(Locale.US, "%,d", n)} días"

    val PREGUNTAS get() = listOf(
        Tono.di("¿Cuál es su ingreso diario?", "Compa, ¿cuánto ganas al día?"),
        Tono.di("¿Cuál es su gasto diario estimado?", "Compa, ¿cuánto gastas al día en comida, camiones, etc?"),
        Tono.di("¿Cuál es su meta de ahorro?", "Compa, ¿cuál es tu meta?"),
        Tono.di("¿Para qué fecha?", "Compa, ¿para cuándo lo quieres?"))

    fun barra() = Tono.di("Lleva ${porciento()}% de su meta", "Llevas ${porciento()}% de tu meta")

    fun tiempo(): String {
        val n = diasQueFaltan()
        return when {
            n == 0L -> Tono.di("Meta alcanzada.", "Compa, ya llegaste a tu meta.")
            n == null -> Tono.di("Tiempo estimado: no disponible. El gasto iguala o supera el ingreso.", "Compa, si sigues así no llegas: estás gastando todo lo que ganas.")
            else -> Tono.di("Tiempo estimado: ${enDias(n)}.", "Compa, si sigues así, en ${enDias(n)} llegas a tu meta.")
        }
    }

    fun progreso(): String {
        val g = pesos(guardado()); val m = pesos(plan?.meta ?: 0)
        return if (falta() == 0L) Tono.di("Progreso: $g de $m. ", "Compa, llevas guardado $g de $m. ") + tiempo()
        else Tono.di("Progreso: $g de $m. Faltan ${pesos(falta())}. ", "Compa, llevas guardado $g, te faltan ${pesos(falta())} para tu meta. ") + tiempo()
    }

    /** "Alerta: Hoy gastó 350. Ahorro de hoy: 50. Ajuste recomendado para mañana: 150 de gasto máximo." */
    fun alerta(d: Dia): String {
        val g = pesos(gasto(d)); val a = ahorro(d)
        return Tono.di("Alerta: Hoy gastó $g. Ahorro de hoy: ${pesos(a)}. Ajuste recomendado para mañana: ${pesos(topeManana(d))} de gasto máximo.",
            if (a >= 0) "Compa, hoy te pasaste, gastaste $g, solo guardaste ${pesos(a)}. Mañana le echas más ganas." else "Compa, hoy te pasaste, gastaste $g, ${pesos(-a)} más de lo que ganaste. Mañana le echas más ganas.")
    }

    private fun delDia(d: Dia) = Tono.di("Ingreso: ${pesos(ingreso(d))}. Gasto: ${pesos(gasto(d))}. Ahorro: ${pesos(ahorro(d))}.",
        "Compa, hoy ganaste ${pesos(ingreso(d))}, gastaste ${pesos(gasto(d))}, ${if (ahorro(d) >= 0) "te guardaste ${pesos(ahorro(d))}" else "te faltaron ${pesos(-ahorro(d))}"}.")

    val FALTA_ANOTAR get() = Tono.di("¿Cuánto gastó hoy? Regístrelo para mantener el control de su meta.", "Compa, ¿cuánto gastaste hoy? Anótalo para no perder tu meta.")

    /** El de todos los días */
    fun reporte(): String {
        val d = dia(clave()) ?: return "$FALTA_ANOTAR ${progreso()}"
        return (if (sePaso(d)) alerta(d) else delDia(d)) + " " + progreso()
    }

    // ================= Registrar =================
    fun cuando(clave: String) = when (clave) { clave() -> "hoy"; hace(1) -> "ayer"; else -> FechaVoz.decirDia(ms(clave)) }

    fun anotarGastos(clave: String, l: List<Gasto>): String {
        val d = dia(clave) ?: Dia(clave)
        d.gastos.addAll(l.filter { it.monto > 0 })
        poner(d)
        val que = l.joinToString(" y ") { pesos(it.monto) + if (it.en.isEmpty()) "" else " en ${it.en}" }
        val c = cuando(clave)
        val listo = if (l.all { it.monto == 0L }) Tono.di("Registrado: sin gastos $c.", "Anotado, compa: $c no gastaste nada.") else Tono.di("Registrado: $que.", "Anotado, compa: $que.")
        return "$listo " + if (sePaso(d) && clave == clave()) alerta(d) else resto(d, c)
    }
    private fun resto(d: Dia, c: String) = Tono.di("Gasto de $c: ${pesos(gasto(d))}. Ahorro de $c: ${pesos(ahorro(d))}. ${barra()}.", "De $c van ${pesos(gasto(d))} gastados y ${pesos(ahorro(d))} guardados. ${barra()}.")

    /** [sumar] = es aparte de lo que ya ganaste ese día */
    fun anotarIngreso(clave: String, monto: Long, sumar: Boolean): String {
        val d = dia(clave) ?: Dia(clave)
        d.ingreso = if (sumar) ingreso(d) + monto else monto
        poner(d)
        if (Jornada.lista) Jornada.poner(clave, d.ingreso!!)
        val c = cuando(clave)
        return Tono.di("Registrado. Ingreso de $c: ${pesos(ingreso(d))}. Ahorro de $c: ${pesos(ahorro(d))}. ${barra()}.", "Anotado, compa: $c ganaste ${pesos(ingreso(d))}, te guardas ${pesos(ahorro(d))}. ${barra()}.")
    }

    fun borrarUltimo(): String {
        val d = datos().optString("ultimo").takeIf { it.isNotEmpty() }?.let { dia(it) }
        if (d == null || d.gastos.isEmpty()) return Tono.di("No hay un gasto para borrar.", "No hay gasto que borrar, compa.")
        val g = d.gastos.removeAt(d.gastos.size - 1)
        poner(d)
        return Tono.di("Gasto borrado: ", "Ya lo borré, compa: ") + pesos(g.monto) + (if (g.en.isEmpty()) "" else " en ${g.en}") + ". ${barra()}."
    }

    /** Lo que de verdad tienes guardado: ajusta la cuenta sin tocar tus días */
    fun tengo(total: Long): String {
        val p = plan ?: return ""
        guardar { getJSONObject("plan").put("inicial", p.inicial + total - guardado()) }
        return progreso()
    }

    // ================= Entender cantidades =================
    private val PALABRA = mapOf("dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13,
        "catorce" to 14, "quince" to 15, "dieciseis" to 16, "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19, "veinte" to 20, "veintiuno" to 21, "veintidos" to 22, "veintitres" to 23, "veinticuatro" to 24,
        "veinticinco" to 25, "veintiseis" to 26, "veintisiete" to 27, "veintiocho" to 28, "veintinueve" to 29, "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60, "setenta" to 70,
        "ochenta" to 80, "noventa" to 90, "cien" to 100, "ciento" to 100, "doscientos" to 200, "trescientos" to 300, "cuatrocientos" to 400, "quinientos" to 500, "seiscientos" to 600, "setecientos" to 700,
        "ochocientos" to 800, "novecientos" to 900)
    private const val N = "\\$?\\s?\\d[\\d,]*(?:\\.\\d{1,2})?(?!\\d|\\.\\d)"

    /** "nueve mil quinientos" y "9 mil" → 9500 y 9000. "un" y "una" se quedan: casi siempre son "un cel". */
    fun conNumeros(t: String): String {
        val p = t.trim().split(Regex("\\s+"))
        val r = ArrayList<String>()
        var i = 0
        while (i < p.size) {
            var total = 0L; var va = 0L; var usadas = 0; var j = i
            while (j < p.size) {
                val w = normalizar(p[j]); val n = PALABRA[w]
                val cifra = if (j == i) p[j].removePrefix("$").replace(",", "").takeIf { it.matches(Regex("\\d{1,6}")) }?.toLong() else if (total > 0 && va == 0L && p[j].matches(Regex("\\d{1,3}"))) p[j].toLong() else null
                if (n != null && (va == 0L || va >= 100 && n < 100 && va % 100 == 0L || va % 100 >= 20 && va % 10 == 0L && n < 10)) va += n
                else if (cifra != null) va = cifra
                else if (w == "mil" && total == 0L) { total = maxOf(va, 1) * 1000; va = 0 }
                else if (w == "y" && va % 100 >= 30 && va % 10 == 0L && j + 1 < p.size && (PALABRA[normalizar(p[j + 1])] ?: 99) < 10) { j++; continue }
                else break
                j++; usadas = j - i
                if (p[j - 1].last() in ",.") break
            }
            // Un número que ya venía en cifras y sin "mil" se queda como lo escribiste
            if (usadas == 0 || usadas == 1 && normalizar(p[i]).let { it !in PALABRA && it != "mil" }) { r.add(p[i]); i++ }
            else { r.add("${total + va}" + p[i + usadas - 1].takeLast(1).takeIf { it in ",." }.orEmpty()); i += usadas }
        }
        return r.joinToString(" ")
    }

    private fun centavos(s: String): Long? = s.replace(Regex("[$,\\s]"), "").toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it in 0..99_999_999_999L }

    /** La cantidad de un texto: la que trae $ o "pesos", la que va después de "de", o la más grande. "iPhone 15 de 9000" → 9000 */
    private fun hallar(t: String): MatchResult? {
        val l = Regex("(?<![\\p{L}\\d.,])$N", RegexOption.IGNORE_CASE).findAll(t).toList()
        return l.firstOrNull { "$" in it.value || t.substring(it.range.last + 1).trimStart().startsWith("peso", true) }
            ?: l.lastOrNull { Regex("\\b(de|cuesta|vale|por|son|a)\\s*$", RegexOption.IGNORE_CASE).containsMatchIn(t.substring(0, it.range.first)) }
            ?: l.maxByOrNull { centavos(it.value) ?: 0 }
    }
    fun monto(texto: String): Long? = hallar(conNumeros(texto))?.let { centavos(it.value) }

    /** "Un cel nuevo de 9000" → 9000 y "Un cel nuevo". null = falta la cantidad. */
    fun meta(texto: String): Pair<Long, String>? {
        val t = conNumeros(texto)
        val m = hallar(t) ?: return null
        val c = centavos(m.value)?.takeIf { it > 0 } ?: return null
        val que = (t.substring(0, m.range.first).trim().replace(Regex("\\s*\\b(de|que cuesta|cuesta|que vale|vale|por|son|a)$", RegexOption.IGNORE_CASE), "") + " " +
            t.substring(m.range.last + 1).trim().replace(Regex("^(pesos|mxn)\\b\\s*", RegexOption.IGNORE_CASE), "").replace(Regex("^(para|en)\\s+", RegexOption.IGNORE_CASE), "")).trim(' ', ',', '.')
        return c to que.replaceFirstChar { it.uppercase() }.take(60)
    }

    private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    /** El día de tu meta, o 0 si no lo dijiste claro ("para las vacaciones"): ahí ULTRON no adivina */
    fun fecha(texto: String, ahora: Long = System.currentTimeMillis()): Long {
        val c = conNumeros(normalizar(texto)).replace(Regex("^(para |antes de |a )+"), "").replace(Regex("^(el|la|los|las) (?=navidad|fin)"), "").trim()
        val hoy = Calendar.getInstance().apply { timeInMillis = ahora; FechaVoz.limpiar(this) }
        fun mes(m: Int, d: Int, a: Int?) = (hoy.clone() as Calendar).apply { set(a ?: get(Calendar.YEAR), m, 1); set(Calendar.DAY_OF_MONTH, d.coerceIn(1, getActualMaximum(Calendar.DAY_OF_MONTH))); if (a == null && !after(hoy)) add(Calendar.YEAR, 1) }.timeInMillis
        val r = Regex("^(?:en|dentro de) (un|una|\\d{1,3}) (dia|semana|mes|ano)(?:e?s)?$").find(c)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: 1
            (hoy.clone() as Calendar).apply { add(when (m.groupValues[2]) { "dia" -> Calendar.DAY_OF_MONTH; "semana" -> Calendar.WEEK_OF_YEAR; "mes" -> Calendar.MONTH; else -> Calendar.YEAR }, n) }.timeInMillis
        } ?: Regex("^(?:el )?(?:(\\d{1,2}) de )?(?:en |finales de |fin de )?(${MESES.joinToString("|")})(?: (?:de |del )?(\\d{4}))?$").find(c)?.let { m ->
            mes(MESES.indexOf(m.groupValues[2]), m.groupValues[1].toIntOrNull() ?: if ("fin" in c) 31 else 1, m.groupValues[3].toIntOrNull())
        } ?: Regex("^(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})$").find(c)?.let { m -> m.groupValues[2].toInt().takeIf { it in 1..12 }?.let { mes(it - 1, m.groupValues[1].toInt(), m.groupValues[3].toInt()) } }
            ?: when (c) { "navidad" -> mes(11, 25, null); "ano nuevo", "fin de ano" -> mes(11, 31, null); else -> FechaVoz.soloDia(c, ahora)?.timeInMillis } ?: 0
        return if (r > ahora) r else 0
    }

    // ================= Con la voz o en el chat =================
    private const val DIA = "hoy|ayer|antier|anteayer"
    private const val SALUDO = "^(?:(?:oye|hey|ey|bueno|ultron|compa|jefe|bro)[, ]+)*"
    private val GASTE = Regex("$SALUDO(?:(?:anota|registra|apunta|agrega|pon)(?:me)?\\s+(?:que\\s+)?)?(?:($DIA)[, ]+)?(?:ya\\s+)?(?:me\\s+)?(?:gast[eé]|(?:un\\s+|otro\\s+)?gasto\\s+de|pagu[eé])\\s+(.+)$")
    private val PIEZA = Regex("($N)\\s*(?:pesos|varos|mxn)?(?:\\s+(?:en|de|por|para|del)\\s+(.+?))?(?=\\s*(?:,|\\by\\b|\\bm[aá]s\\b)\\s*(?:otros\\s+)?\\$?\\d|$)")
    private val ALREVES = Regex("^en\\s+(.+?)\\s+($N)(?:\\s*(?:pesos|varos|mxn))?$")
    private val NADA = Regex("$SALUDO(?:(?:anota|registra|apunta)\\s+(?:que\\s+)?)?(?:($DIA)[, ]+)?no\\s+gast[eé](?:\\s+nada|\\s+dinero)?(?:\\s+($DIA))?$")
    private val GANE = Regex("$SALUDO(?:(?:anota|registra|apunta|agrega)(?:me)?\\s+(?:que\\s+)?)?(?:($DIA)[, ]+)?(?:ya\\s+)?(?:me\\s+)?(gan[eé]|pagaron|cobr[eé]|vend[ií]|(?:un\\s+)?ingreso\\s+(?:extra\\s+)?de)\\s+($N)\\s*(?:pesos|varos|mxn)?(?:\\s+(extra|m[aá]s|de m[aá]s|aparte|adicional(?:es)?|$DIA|(?:en|de|por|con)\\s+.+))?$")
    private val NO_GANE = Regex("$SALUDO(?:($DIA)[, ]+)?(?:no\\s+(?:trabaj[eé]|gan[eé](?:\\s+nada)?|hubo\\s+trabajo)|descans[eé])(?:\\s+($DIA))?$")
    private val CUANTO_GASTE = Regex("$SALUDO(?:cu[aá]nto\\s+(?:dinero\\s+)?(?:he\\s+gastado|llevo\\s+gastado|gast[eé])(?:\\s+hoy)?|(?:dime\\s+|dame\\s+)?(?:mis\\s+gastos|(?:mi\\s+|el\\s+)?(?:reporte|resumen)\\s+(?:de\\s+)?(?:mis\\s+|mi\\s+|del?\\s+)?(?:gastos|ahorros?|negocio))(?:\\s+de\\s+hoy)?)$")
    private val COMO_VOY = Regex("$SALUDO(?:cu[aá]nto\\s+(?:dinero\\s+)?(?:llevo|tengo|he)\\s+(?:guardado|ahorrado)|cu[aá]nto\\s+(?:me\\s+)?falta\\s+para\\s+(?:mi|la)\\s+meta|c[oó]mo\\s+(?:voy|va|vamos)\\s+(?:con\\s+)?(?:mi|la|el)\\s+(?:meta|ahorro|negocio)|(?:en\\s+)?cu[aá]ndo\\s+llego\\s+a\\s+(?:mi|la)\\s+meta|(?:en\\s+)?cu[aá]ntos\\s+d[ií]as\\s+(?:me\\s+faltan|llego|faltan)\\s+(?:para|a)\\s+(?:mi|la)\\s+meta)$")
    private val BORRA = Regex("$SALUDO(?:borra|quita|elimina|cancela)\\s+(?:el\\s+|mi\\s+)?[uú]ltimo\\s+gasto$")
    private val YA_TENGO = Regex("$SALUDO(?:ya\\s+)?(?:tengo|llevo)\\s+(?:ya\\s+)?(?:guardad|ahorrad)os?\\s+($N)(?:\\s*(?:pesos|varos))?$")
    private const val MODO = "(?:el\\s+)?(?:modo\\s+)(?:negocio|ahorro)"
    private val ABRE = Regex("$SALUDO(?:(?:activa|prende|abre|inicia|usa|pon|ponme|entra\\s+a|entra\\s+al|abre|ver)\\s+)?$MODO$|$SALUDO(?:cambia|nueva)\\s+(?:mi\\s+)?meta$")
    private val CIERRA = Regex("$SALUDO(?:desactiva|apaga|quita|cierra|sal\\s+de|sal\\s+del|termina)\\s+$MODO$")
    const val APAGADO = "El Modo Negocio no está activado. Actívelo con el botón MODO NEGOCIO para registrar gastos."

    private const val SIN_META = "Para anotar gastos, pon tu meta de ahorro en Modo Negocio."

    private fun claveDe(d: String) = when (d) { "ayer" -> hace(1); "antier", "anteayer" -> hace(2); else -> clave() }

    /** "gasté 100 en comida y 50 en camiones hoy" → el día y sus gastos. null = no dice cuánto. */
    fun gastosDe(t: String): Pair<String, List<Gasto>>? {
        val m = GASTE.find(t) ?: return null
        var cola = conNumeros(m.groupValues[2]); var dia = m.groupValues[1]
        Regex("[, ]+($DIA)$").find(cola)?.let { dia = it.groupValues[1]; cola = cola.substring(0, it.range.first) }
        ALREVES.find(cola)?.let { a -> centavos(a.groupValues[2])?.let { return claveDe(dia) to listOf(Gasto(it, a.groupValues[1].trim().take(40))) } }
        val l = ArrayList<Gasto>(); var i = 0
        while (i < cola.length) {
            val p = PIEZA.matchAt(cola, i) ?: return null      // "gasté 2 horas en la tarea" no es dinero
            l.add(Gasto(centavos(p.groupValues[1]) ?: return null, p.groupValues[2].trim().trim(',', '.').take(40)))
            i = p.range.last + 1
            Regex("\\s*(?:,|y|m[aá]s)\\s*(?:otros\\s+)?").matchAt(cola, i)?.let { i = it.range.last + 1 }
        }
        return if (l.isEmpty()) null else claveDe(dia) to l
    }

    /** null = no era de esto. "" = ya se abrió la pantalla. */
    fun comando(ctx: Context, original: String): String? {
        val t = original.lowercase(Locale.ROOT).replace(Regex("[¿?¡!\"]"), " ").replace(Regex("\\s+"), " ").trim().trimEnd('.', ',')
        if (t.matches(ABRE)) return abrir(ctx, cambiar = "meta" in t)
        Jornada.comando(ctx, original)?.let { return it }
        if (t.matches(CIERRA)) {
            if (!activo && Jornada.lista) return "No hay una meta de ahorro activa. Tus días y tu gráfica siguen guardados."
            if (!activo) return Tono.di("El Modo Negocio no está activado.", "Ni está prendido, compa.")
            desactivar(ctx)
            return Tono.di("Modo Negocio desactivado. Sus datos quedan guardados.", "Listo, compa. Apagué el modo negocio, tus datos se quedan guardados.")
        }
        val gastos = gastosDe(t)
        val si = activo
        if (gastos != null) return if (si) anotarGastos(gastos.first, gastos.second) else if ("pagu" in t) null else if (Jornada.lista) SIN_META else APAGADO
        val jornada = Jornada.lista
        if (!si && !jornada) return null
        if (si) NADA.find(t)?.let { return anotarGastos(claveDe(it.groupValues[1] + it.groupValues[2]), listOf(Gasto(0, ""))) }
        NO_GANE.find(t)?.let { return anotarIngreso(claveDe(it.groupValues[1] + it.groupValues[2]).let { k -> if (jornada) return Jornada.marcarYDecir(k, false); k }, 0, false) }
        GANE.find(conNumeros(t))?.let { m ->
            var extra = m.groupValues[4]; var dia = m.groupValues[1]
            val c = centavos(m.groupValues[3]) ?: return null
            Regex("\\s*($DIA)$").find(extra)?.let { dia = it.groupValues[1]; extra = extra.substring(0, it.range.first) }
            val k = claveDe(dia)
            val sumar = "extra" in m.groupValues[2] || extra.isNotEmpty() && !Regex("(trabajo|chamba|negocio)$").containsMatchIn(extra) || !m.groupValues[2].startsWith("gan") && dia(k)?.ingreso != null
            if (!si) return Jornada.anotar(k, c, if (m.groupValues[2].startsWith("gan")) sumar else sumar || Jornada.ganado(k) != null)
            return anotarIngreso(k, c, sumar)
        }
        if (!si) return null
        if (t.matches(CUANTO_GASTE)) {
            val d = dia(clave()) ?: return "$FALTA_ANOTAR ${progreso()}"
            return reporte() + if (d.gastos.size < 2) "" else Tono.di(" Detalle: ", " Se te fue en: ") + d.gastos.joinToString(", ") { pesos(it.monto) + if (it.en.isEmpty()) "" else " en ${it.en}" } + "."
        }
        if (t.matches(COMO_VOY)) return progreso()
        if (t.matches(BORRA)) return borrarUltimo()
        YA_TENGO.find(conNumeros(t))?.let { m -> return centavos(m.groupValues[1])?.let { tengo(it) } }
        return null
    }

    private fun abrir(ctx: Context, cambiar: Boolean): String {
        val hay = activo
        val i = Intent(ctx, NegocioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (cambiar) i.putExtra("cambiar", true)
        if (Sistema.abrir(ctx, i, "Modo Negocio", avisar = false) != Sistema.ABIERTA) return ""
        return if (cambiar || !Jornada.lista) "" else Jornada.deSemana() + if (hay) " ${progreso()}" else ""      // sin tus días, la pantalla hace las preguntas
    }

    // ================= Todas las noches =================
    /** Pone el siguiente recordatorio */
    fun programar(ctx: Context) {
        Tareas.cancelar(ctx, TIPO)
        if (!activo) return
        val (h, m) = hora.split(":").map { it.toInt() }
        Tareas.programar(ctx, TIPO, Tareas.proxima(h, m), "")
    }
    fun ponerHora(ctx: Context, h: Int, m: Int) { guardar { put("hora", "%d:%02d".format(Locale.US, h, m)) }; programar(ctx) }
    /** Al abrir ULTRON: si por algo se perdió, lo vuelve a poner */
    fun asegurar(ctx: Context) { if (activo && Tareas.lista().none { it.tipo == TIPO }) programar(ctx) }

    /** Sonó el recordatorio de [cuando]. Con el cel apagado llega al otro día: solo pregunta si ese día quedó sin registrar. */
    fun noche(ctx: Context, cuando: Long) {
        if (!activo) return
        programar(ctx)
        val k = clave(cuando)
        val texto = when {
            k == clave() -> reporte()
            dia(k) != null -> return
            else -> Tono.di("Falta registrar el gasto de ${cuando(k)}. Regístrelo para mantener el control de su meta.", "Compa, no anotaste lo que gastaste ${cuando(k)}. Anótalo para no perder tu meta.")
        }
        val abrir = PendingIntent.getActivity(ctx, TIPO.hashCode(), Intent(ctx, NegocioActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        Sistema.notificar(ctx, "Modo Negocio", texto, abrir, id = TIPO.hashCode())
        Historial.agregar("assistant", "🔔 $texto", local = true)
        if (Sistema.appVisible) Voz.decir(texto)
    }
}
