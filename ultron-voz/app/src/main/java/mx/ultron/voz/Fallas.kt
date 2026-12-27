package mx.ultron.voz

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.LinearLayout

/**
 * TODO LO QUE ULTRON DICE CUANDO ALGO FALLA, en un solo lugar: qué pasó y qué puedes hacer.
 * Si falla un modelo o una key, sigue otro solo y en silencio. En el chat nunca salen nombres de modelos ni números de error: eso se ve nada más en Ajustes > KEYS ([ultima]).
 */
object Fallas {
    const val SIN_INTERNET = "Me quedé sin internet. Revisa tu conexión y le seguimos."
    /** La pregunta queda guardada y se contesta sola cuando regrese */
    const val PAUSA = "$SIN_INTERNET Guardé tu pregunta. Mientras, sí te doy la hora, abro apps, prendo la linterna y pongo alarmas."
    /** Hay internet, pero fallaron todas tus keys y el cerebro del cel */
    const val NINGUNO = "No pude conectarme, inténtalo en un momento."
    /** Va con [NINGUNO] cuando lo arreglas tú: la key o el modelo */
    const val REVISA = " Revisa Ajustes > KEYS."
    const val CORTADA = "Me cerré antes de contestarte. Inténtalo otra vez."
    const val SIN_KEYS = "Te falta una key. Pon la de NVIDIA, Groq o Gemini en Ajustes > KEYS."
    /** Pidió código o buscar en internet, que son de PRO: con la de NVIDIA no jalaría */
    const val SIN_KEYS_PRO = "Eso es de PRO y te falta una key. Pon la de Groq o Gemini en Ajustes > KEYS y te doy PRO gratis."
    const val NO_GUARDO = "No se pudo guardar. Revisa que tu cel tenga espacio e inténtalo otra vez."
    private const val DONDE = "Ajustes > KEYS"

    fun falta(nombre: String) = "Te falta la key de $nombre. Ponla en $DONDE."
    fun mala(nombre: String, codigo: Int = 0) = "La key de $nombre no sirve${error(codigo)}. Ponla otra vez en $DONDE."
    /** " (error 429)", o nada si no hubo número */
    fun error(codigo: Int) = if (codigo > 0) " (error $codigo)" else ""

    /**
     * Lo que se dice si no salió una imagen o un video: qué pasó y qué hacer, sin el nombre del servicio ni números de error.
     * [que] = "No pude con esa imagen". [causa] = lo que dijo el servicio; aquí solo sirve para saber qué te toca hacer a ti.
     */
    fun deSkill(que: String, causa: String) = when {
        "se perdió la conexión" in causa || !hayInternet() -> "$que: se perdió la conexión. Revísala e inténtalo otra vez."
        "la foto" in causa -> "$que: no se pudo abrir la foto. Mándala otra vez."
        "te falta la key" in causa -> "$que: te falta la key de Cloudflare, que es gratis. Ponla en Ajustes > Skills."
        MIA.containsMatchIn(causa) -> "$que. Revisa tu key y tu saldo en Ajustes > Skills, o inténtalo en un momento."
        "otra forma" in causa || "no aceptó" in causa -> "$que. Pídelo de otra forma."
        else -> "$que ahorita. Inténtalo en un momento."
    }
    /** Lo que solo tú puedes arreglar */
    private val MIA = Regex("\\b(?:key|token|Account ID|saldo)\\b")
    /** Fallaron con la voz o una foto y no hay otro que siga. Si es tu key, dice dónde se arregla; la causa queda en [ultima]. */
    fun conKey(que: String, causa: String) = que + if (MIA.containsMatchIn(causa)) " Revisa tus keys en $DONDE." else ""

    /** Al chat completo, y a la voz solo lo principal */
    fun di(t: String) {
        Historial.pensando = false
        Historial.agregar("assistant", t, local = true)
        Rescate.decir(t.substringBefore("\n"))
    }

    // ================= La causa de verdad: solo para Ajustes > KEYS =================
    /** "NVIDIA|modelo" → "hora|qué pasó". Aquí no van keys ni preguntas. */
    private fun p() = Ajustes.ctx.getSharedPreferences("fallas", Context.MODE_PRIVATE)
    private const val SEMANA = 7 * 24 * 3600_000L

    /** [quien] = la key, como se llama en Ajustes. [que] = el modelo, si fue uno en particular. Sin internet no es culpa de nadie: no se apunta. */
    fun causa(quien: String, dicho: String, que: String = "") {
        if (hayInternet()) p().edit().putString("$quien|$que", "${System.currentTimeMillis()}|${dicho.trim().trimEnd('.')}").apply()
    }
    /** Ya contestó: lo que había fallado ahí se borra */
    fun bien(quien: String, que: String = "") {
        val p = p()
        if (p.contains("$quien|$que") || p.contains("$quien|")) p.edit().remove("$quien|$que").remove("$quien|").apply()
    }
    /** Cambiaste o borraste esa key */
    fun olvida(quien: String) { val p = p(); val l = p.all.keys.filter { it.startsWith("$quien|") }; if (l.isNotEmpty()) p.edit().apply { l.forEach { remove(it) } }.apply() }

    /** Lo último que falló con esa key, para diagnosticar. "" = nada */
    fun ultima(quien: String): String {
        val ya = System.currentTimeMillis()
        return p().all.filterKeys { it.startsWith("$quien|") }.mapNotNull { (k, v) ->
            val hora = v.toString().substringBefore('|').toLongOrNull() ?: return@mapNotNull null
            if (ya - hora !in 0..SEMANA) null else hora to "Falló ${hace(ya - hora)}: " + k.substringAfter('|').let { if (it.isEmpty()) "" else "$it, " } + v.toString().substringAfter('|')
        }.sortedByDescending { it.first }.take(3).joinToString("\n") { it.second }
    }
    /** ¿Lo último que falló con alguna key es de los que solo tú arreglas (401, 403 o 404)? */
    fun tuya() = cualTuya().isNotEmpty()
    /** Con cuál key fue. "" = con ninguna */
    private fun cualTuya(): String {
        val ya = System.currentTimeMillis()
        return p().all.entries.groupBy({ it.key.substringBefore('|') }, { it.value.toString() }).entries
            .firstOrNull { (_, l) -> l.maxByOrNull { it.substringBefore('|').toLongOrNull() ?: 0 }!!.let { ya - (it.substringBefore('|').toLongOrNull() ?: 0) in 0..3600_000L && Regex("\\(error 40[134]\\)").containsMatchIn(it) } }?.key.orEmpty()
    }
    private fun hace(ms: Long) = (ms / 60_000).let { m -> if (m < 1) "hace un momento" else if (m < 60) "hace $m min" else if (m < 48 * 60) "hace ${m / 60} h" else "hace ${m / 1440} días" }

    // ================= Los botones =================
    /** Así empezaban los avisos de antes. Se quedan en tu historial, pero ya sin botones. */
    private val VIEJOS = listOf("Ese modelo no me contestó", "Nemotron no ", "Para usar Nemotron pega")

    /** Los que van abajo de este mensaje: (lo que dice, qué hace). Vacío = no lleva, o ya preguntaste otra cosa. */
    fun salidas(a: Context, m: Mensaje): List<Pair<String, () -> Unit>> {
        if (m.rol != "assistant" || !m.local || Ajustes.bloqueado || Historial.pensando) return emptyList()
        val l = Historial.todos()
        val i = l.indexOfLast { it === m }
        if (i < 0 || l.drop(i + 1).any { it.rol == "user" }) return emptyList()
        val s = ArrayList(AhorroDatos.salidas(a, m))
        if (DONDE in m.texto && VIEJOS.none { m.texto.startsWith(it) }) s += "Abrir KEYS" to { keys(a, Keys.TODAS.firstOrNull { it.nombre in m.texto }?.nombre ?: cualTuya()) }
        return s
    }

    /** [cual] = la key que falta: abre Ajustes ya en su campo. "" = nada más la tarjeta */
    fun keys(a: Context, cual: String = "") = Sistema.abrir(a, Intent(a, AjustesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("ir", "keys").putExtra("key", cual), "Ajustes", avisar = false)

    private var ultimoToque = 0L
    /** null = ese mensaje no lleva botones */
    fun botones(a: Context, m: Mensaje): View? {
        val s = salidas(a, m)
        if (s.isEmpty()) return null
        val dp = a.resources.displayMetrics.density
        return LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            for ((dice, haz) in s) addView(Button(a).apply {
                text = dice; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#5A0000"))
                setOnClickListener { val ya = SystemClock.elapsedRealtime(); if (ya - ultimoToque !in 0..600L) { ultimoToque = ya; haz() } }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (52 * dp).toInt()).apply { topMargin = (4 * dp).toInt() })
        }
    }
}
