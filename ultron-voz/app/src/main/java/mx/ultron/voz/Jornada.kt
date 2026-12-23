package mx.ultron.voz

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * MODO NEGOCIO: qué días trabajas, cuánto ganas al día y cuánto llevas. De aquí salen las gráficas.
 * Todo se queda en el cel. El dinero va en centavos. Un día sin anotar no suma: ULTRON no inventa lo que ganaste.
 * Los días van de 1 (lunes) a 7 (domingo). La fecha de un día es la clave de Negocio: yyyy-MM-dd.
 */
object Jornada {
    val DIAS = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")
    val PREGUNTAS = listOf(
        "¿Qué días sí puedes trabajar? Dime como: Lunes a Sábado, o solo Lunes, Miércoles y Viernes",
        "¿Cuántas horas trabajas al día?",
        "¿Cuánto ganas al día más o menos? Puede ser aproximado, como \$300, \$500, \$800",
        "¿Trabajas en algo fijo o varía?")

    // ================= Lo guardado =================
    private fun p() = Ajustes.ctx.getSharedPreferences("jornada", Context.MODE_PRIVATE)
    private fun leer(k: String) = try { JSONObject(p().getString(k, "{}") ?: "{}") } catch (_: Exception) { JSONObject() }

    val dias: Set<Int> get() = leer("plan").optJSONArray("dias")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSortedSet() } ?: emptySet()
    val horas: Double get() = leer("plan").optDouble("horas", 0.0)
    val ingreso: Long get() = leer("plan").optLong("ingreso")
    val varia: Boolean get() = leer("plan").optBoolean("varia")
    /** Ya contestaste las preguntas */
    val lista get() = dias.isNotEmpty() && ingreso > 0

    fun guardar(dias: Set<Int>, horas: Double, ingreso: Long, varia: Boolean) {
        p().edit().putString("plan", JSONObject().put("dias", JSONArray(dias.sorted())).put("horas", horas).put("ingreso", ingreso).put("varia", varia).toString()).commit()
        Negocio.mismoIngreso(ingreso)
    }
    /** Cambió en la meta de ahorro: que no haya dos ingresos distintos */
    fun mismoIngreso(c: Long) { if (lista && c > 0 && c != ingreso) guardar(dias, horas, c, varia) }

    /** Lo que marcaste ese día. null = nada */
    fun marcado(clave: String): Long? = leer("marcas").let { if (it.has(clave)) it.getLong(clave) else null }
    fun poner(clave: String, monto: Long) { p().edit().putString("marcas", leer("marcas").put(clave, monto).toString()).commit() }
    /** Lo ganado ese día: null = sin anotar, 0 = no trabajaste */
    fun ganado(clave: String): Long? = marcado(clave) ?: Negocio.dia(clave)?.ingreso

    fun marcar(clave: String, si: Boolean) {
        val v = if (!si) 0L else ganado(clave)?.takeIf { it > 0 } ?: ingreso      // si ya dijiste cuánto, se respeta
        poner(clave, v)
        Negocio.corregirIngreso(clave, v)
    }

    // ================= Las cuentas =================
    /** Al mediodía, para que el cambio de horario no brinque un día */
    fun hoy(): Calendar = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    fun numero(c: Calendar) = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
    private fun cal(clave: String) = hoy().apply { clave.split("-").map { it.toInt() }.let { set(it[0], it[1] - 1, it[2]) } }
    private fun desde(c: Calendar, n: Int) = (0 until n).map { i -> Negocio.clave((c.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, i) }.timeInMillis) }
    fun semana(): List<String> = desde(hoy().apply { add(Calendar.DAY_OF_MONTH, 1 - numero(this)) }, 7)
    fun mes(): List<String> = hoy().let { h -> val n = h.getActualMaximum(Calendar.DAY_OF_MONTH); desde(h.apply { set(Calendar.DAY_OF_MONTH, 1) }, n) }
    /** Desde tu primer día anotado hasta hoy */
    fun todo(): List<String> {
        val hoy = Negocio.clave()
        val primero = (leer("marcas").keys().asSequence().toList() + Negocio.dias().filter { it.ingreso != null }.map { it.clave }).filter { it <= hoy }.minOrNull() ?: return listOf(hoy)
        val dias = ((hoy().timeInMillis - cal(primero).timeInMillis + 43_200_000L) / 86_400_000L).toInt() + 1
        return desde(cal(primero), dias)
    }

    fun toca(clave: String) = numero(cal(clave)) in dias
    fun llevas(l: List<String>) = l.sumOf { ganado(it) ?: 0 }
    /** Ingreso diario por los días que trabajas */
    fun esperado(l: List<String>) = ingreso * l.count { toca(it) }
    /** Lo mismo, pero ya con lo que anotaste: el día que no trabajaste no suma, y el que ganaste otra cantidad va con esa */
    fun vasAGanar(l: List<String>) = l.sumOf { ganado(it) ?: if (toca(it)) ingreso else 0 }
    /** Días de trabajo que faltan en la semana, contando hoy si no lo has anotado */
    fun faltan() = semana().count { it >= Negocio.clave() && toca(it) && ganado(it) == null }

    // ================= Lo que dice =================
    fun pesos(c: Long) = "$" + Negocio.pesos(c)
    fun decirHoras(h: Double) = if (h % 1.0 == 0.0) h.toInt().toString() else h.toString()
    /** "Martes 23" */
    fun nombre(clave: String) = cal(clave).let { "${DIAS[numero(it) - 1]} ${it.get(Calendar.DAY_OF_MONTH)}" }
    fun lista(d: Set<Int>) = d.sorted().joinToString(", ") { DIAS[it - 1] }

    /** "Martes 23: $500 - Sí trabajaste" */
    fun detalle(clave: String): String {
        val g = ganado(clave); val hoy = Negocio.clave()
        return "${nombre(clave)}: " + when {
            g != null && g > 0 -> "${pesos(g)} - Sí trabajaste"
            g != null -> "\$0 - No trabajaste"
            clave > hoy -> if (toca(clave)) "todavía no llega. Te toca trabajar" else "todavía no llega. Es día de descanso"
            !toca(clave) -> "\$0 - Día de descanso"
            else -> "sin anotar. ¿Trabajaste?"
        }
    }

    fun deSemana(): String {
        val n = faltan()
        return "Esta semana llevas aproximadamente ${pesos(llevas(semana()))}, " + (if (n == 0) "ya terminaste tus días." else "te ${if (n == 1) "falta 1 día" else "faltan $n días"} para terminar.") +
            " En total serían como ${pesos(vasAGanar(semana()))}."
    }
    fun deMes() = "Si sigues así, este mes vas a ganar como ${pesos(vasAGanar(mes()))}. Es aproximado."

    /** Solo si de verdad hubo uno mejor que los demás */
    fun mejorDia(): String? {
        val l = semana().mapNotNull { k -> ganado(k)?.takeIf { it > 0 }?.let { k to it } }
        val max = l.maxOfOrNull { it.second } ?: return null
        return l.singleOrNull { it.second == max }?.takeIf { l.size > 1 }?.let { "Mira, en la gráfica ya se ve que el ${DIAS[numero(cal(it.first)) - 1].lowercase()} fue tu mejor día." }
    }

    fun marcarYDecir(clave: String, si: Boolean): String {
        marcar(clave, si)
        return "Listo, ya te puse que ${Negocio.cuando(clave)} ${if (si) "sí" else "no"} trabajaste. Llevas aproximadamente ${pesos(llevas(semana()))} esta semana." +
            if (si && varia && ganado(clave) == ingreso && clave == Negocio.clave()) " Si ganaste otra cantidad, dime: hoy gané 600." else ""
    }
    fun anotar(clave: String, monto: Long, sumar: Boolean): String {
        poner(clave, monto + if (sumar) ganado(clave) ?: ingreso else 0)
        return "Listo. ${Negocio.cuando(clave).replaceFirstChar { it.uppercase() }} ganaste ${pesos(ganado(clave)!!)}. Llevas aproximadamente ${pesos(llevas(semana()))} esta semana."
    }

    // ================= Entender los días =================
    private val NOMBRES = listOf("lun(?:es)?", "mar(?:tes)?", "mie(?:rcoles)?", "jue(?:ves)?", "vie(?:rnes)?", "sab(?:ados?)?", "dom(?:ingos?)?")
    private val UN_DIA = NOMBRES.joinToString("|")
    private fun cual(t: String) = NOMBRES.indexOfFirst { t.matches(Regex(it)) } + 1

    /** "Lunes a Sábado", "lunes, miércoles y viernes", "todos menos domingo". Vacío = no se entendió. */
    fun entenderDias(texto: String): Set<Int> {
        val c = normalizar(texto).replace(Regex("[-–/]"), " ")
        val partes = c.split(Regex("\\b(?:menos|excepto|salvo|descanso)\\b"), limit = 2)
        val r = sortedSetOf<Int>()
        fun leer(t: String): Set<Int> {
            val s = sortedSetOf<Int>()
            if (Regex("\\b(?:todos|toda la semana|diario|los siete)\\b").containsMatchIn(t)) s.addAll(1..7)
            if (Regex("\\bentre semana\\b").containsMatchIn(t)) s.addAll(1..5)
            if (Regex("\\bfin(?:es)? de semana\\b").containsMatchIn(t)) s.addAll(6..7)
            val resto = Regex("\\b($UN_DIA) (?:a|al|hasta)(?: el)? ($UN_DIA)\\b").replace(t) { m ->
                var d = cual(m.groupValues[1]); val fin = cual(m.groupValues[2])
                while (true) { s.add(d); if (d == fin) break; d = d % 7 + 1 }
                " "
            }
            Regex("\\b(?:$UN_DIA)\\b").findAll(resto).forEach { s.add(cual(it.value)) }
            return s
        }
        r.addAll(leer(partes[0]))
        if (partes.size > 1) { val fuera = leer(partes[1]); if (fuera.isEmpty()) return r; if (r.isEmpty()) r.addAll(1..7); r.removeAll(fuera) }
        return r
    }
    /** "8", "8 horas y media", "ocho" */
    fun entenderHoras(t: String): Double? {
        val c = normalizar(t.replace(',', '.').replace('.', '#'))
        val n = Regex("\\d{1,2}(?:#\\d)?").find(Negocio.conNumeros(c))?.value?.replace('#', '.')?.toDoubleOrNull() ?: return null
        return (n + if ("media" in c) 0.5 else 0.0).takeIf { it > 0 && it <= 24 }
    }

    // ================= Con la voz o en el chat =================
    private const val YO = "^(?:(?:oye|hey|ultron|compa|por favor) )*"
    private const val D = "hoy|ayer|antier|anteayer"
    private val SI = Regex("$YO(?:($D) (?:ya |si )*trabaje|si trabaje(?: ($D))?|trabaje ($D))$")
    private val NO = Regex("$YO(?:($D) (?:no (?:trabaje|fui a trabajar|hubo trabajo)|descanse)|no (?:trabaje|fui a trabajar|hubo trabajo)(?: ($D))?|descanse ($D))$")
    private val DE_SEMANA = Regex("$YO(?:cuanto (?:dinero )?(?:voy a ganar|gano|llevo|he ganado|llevo ganado|gane)(?: ganado)?|como voy)(?: en| a| por)? (?:esta|la) semana$|${YO}como voy(?: en el trabajo| en el negocio| de dinero)?$")
    private val DE_MES = Regex("$YO(?:cuanto (?:dinero )?(?:voy a ganar|gano|llevo|he ganado|llevo ganado|gane)(?: ganado)?|como voy)(?: en| a| al| por)? (?:(?:este|el) )?mes$")
    private val AL_DIA = Regex("$YO(?:cuanto gano(?: al dia| por dia| diario)?|(?:cual es |dime )?mi ingreso(?: diario)?)$")
    private val GRAFICA = Regex("$YO(?:(?:muestrame|ensename|abre|abreme|ver|quiero ver|dame|pon|ponme) )?(?:mi |la |mis |las )?graficas?(?: de (?:mis |mi )?(?:ingresos?|negocio|dinero))?(?: (?:de la |del |de )?(semana|mes|todo))?$")
    private val MIS_DIAS = Regex("$YO(?:(?:cuales son |dime )?mis dias de trabajo|(?:que|cuales) dias (?:puedo trabajar|trabajo|me toca trabajar)|dias que (?:puedo trabajar|trabajo))$")
    private val CAMBIA_DIAS = Regex("$YO(?:cambia|cambiame|edita|actualiza|modifica) mis dias(?: de trabajo)?(?: (.+))?$")
    private val AHORA = Regex("$YO(ahora )?(solo |nomas |nada mas )?(?:trabajo|voy a trabajar|puedo trabajar) (solo |nomas )?((?:(?:de|a|al|y|e|el|los|todos|dias|menos|excepto|entre|semana|fin|fines|hasta|$UN_DIA)(?: |$))+)$")
    private val CAMBIA_INGRESO = Regex("$YO(?:(?:cambia|cambiame|edita|actualiza|modifica|pon) mi ingreso(?: diario)?(?: (.*))?|(?:ahora )?gano (.*\\d.*?|.*\\b(?:cien\\w*|mil|\\w+cientos)\\b.*?) (?:pesos )?(?:al dia|diarios?|por dia|cada dia)|ahora gano (.*))$")

    private fun claveDe(d: String) = when (d) { "ayer" -> Negocio.hace(1); "antier", "anteayer" -> Negocio.hace(2); else -> Negocio.clave() }

    /** null = no era de esto. "" = se abrió la pantalla y ella pregunta. */
    fun comando(ctx: Context, original: String): String? {
        val c = normalizar(original)
        val si = SI.find(c); val no = NO.find(c)
        val dias = CAMBIA_DIAS.find(c)?.let { it.groupValues[1] } ?: AHORA.find(c)?.let { m ->
            // "trabajo el lunes" solo platica; "ahora solo trabajo…" o "trabajo de lunes a viernes" sí lo cambia
            m.groupValues[4].takeIf { (m.groupValues[1] + m.groupValues[2] + m.groupValues[3]).isNotEmpty() || entenderDias(it).size > 1 }
        }
        val gana = if (GRAFICA.matches(c)) null else CAMBIA_INGRESO.find(c)
        val pregunta = c.matches(DE_SEMANA) || c.matches(DE_MES) || c.matches(AL_DIA) || c.matches(MIS_DIAS)
        val grafica = GRAFICA.find(c)
        if (si == null && no == null && dias == null && gana == null && !pregunta && grafica == null) return null
        if (!lista) {
            // Con el Modo Negocio de antes, "hoy no trabajé" ya se anotaba
            if (Negocio.activo && no != null) return null
            // "¿Cómo voy?" suelto puede ser de otra cosa: sin datos no se mete
            if (c.matches(Regex("${YO}como voy$"))) return null
            abrir(ctx, "")
            return if (Sistema.appVisible) "" else "Primero dime qué días trabajas y cuánto ganas. Abre Modo Negocio."
        }
        return when {
            si != null -> marcarYDecir(claveDe(si.groupValues.drop(1).joinToString("")), true)
            no != null -> marcarYDecir(claveDe(no.groupValues.drop(1).joinToString("")), false)
            dias != null -> {
                val d = entenderDias(dias)
                if (d.isEmpty()) { abrir(ctx, "dias"); "" }
                else { guardar(d, horas, ingreso, varia); "Listo. Ahora trabajas: ${lista(d)}. A la semana serían como ${pesos(esperado(semana()))}, aproximado." }
            }
            gana != null -> {
                val m = Negocio.monto(gana.groupValues.drop(1).joinToString(""))?.takeIf { it > 0 }
                if (m == null) { abrir(ctx, "ingreso"); "" }
                else { guardar(dias(), horas, m, varia); "Listo. Tu ingreso diario aproximado es ${pesos(m)}. A la semana serían como ${pesos(esperado(semana()))}." }
            }
            grafica != null -> { val v = grafica.groupValues[1]; abrir(ctx, v.ifEmpty { "semana" }); if (v == "mes") deMes() else mejorDia() ?: deSemana() }
            c.matches(DE_SEMANA) -> deSemana()
            c.matches(DE_MES) -> deMes()
            c.matches(AL_DIA) -> "Ganas aproximadamente ${pesos(ingreso)} al día."
            else -> "Trabajas: ${lista(dias())}." + if (dias().size == 7) "" else " Descansas: ${lista((1..7).toSet() - dias())}."
        }
    }
    private fun dias() = dias

    private fun abrir(ctx: Context, ver: String) =
        Sistema.abrir(ctx, Intent(ctx, NegocioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("ver", ver), "Modo Negocio", avisar = false)

    // ================= Ajustes > Negocio =================
    /** Una tarjeta arriba de KEYS. Con getIdentifier: también corre en el APK que ya trae sus propios recursos. */
    fun ajustes(a: Activity) {
        val keys = a.findViewById<View>(a.resources.getIdentifier("cajaGemini", "id", a.packageName))?.parent as? ViewGroup ?: return
        val padre = keys.parent as? LinearLayout ?: return
        val dp = a.resources.displayMetrics.density
        val t = TextView(a).apply { textSize = 16f; setTextColor(Color.WHITE); setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt()) }
        fun pintar() { t.text = if (!lista) "Falta decirme qué días trabajas y cuánto ganas." else "Días: ${lista(dias)}\nHoras al día: ${decirHoras(horas)}\nIngreso diario aproximado: ${pesos(ingreso)}\nTrabajo: ${if (varia) "varía" else "fijo"}" }
        val caja = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = keys.background?.constantState?.newDrawable()?.mutate()
            setPadding(keys.paddingLeft, keys.paddingTop, keys.paddingRight, keys.paddingBottom)
            addView(TextView(a).apply { text = "NEGOCIO"; textSize = 18f; setTextColor(Color.parseColor("#FF5A5A")); typeface = android.graphics.Typeface.DEFAULT_BOLD; letterSpacing = 0.2f })
            addView(t)
            addView(Button(a).apply { text = "Abrir Modo Negocio"; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); minHeight = (52 * dp).toInt(); backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#330000"))
                setOnClickListener { a.startActivity(Intent(a, NegocioActivity::class.java)) } }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener { override fun onViewAttachedToWindow(v: View) = pintar(); override fun onViewDetachedFromWindow(v: View) {} })
            viewTreeObserver.addOnWindowFocusChangeListener { if (it) pintar() }      // regresas de editarlo
        }
        pintar()
        padre.addView(caja, padre.indexOfChild(keys), LinearLayout.LayoutParams(keys.layoutParams as ViewGroup.MarginLayoutParams))
    }
}
