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
 * También los botones que salen abajo de una falla en el chat. No se guardan: salen de lo que dice el mensaje, y por eso siguen ahí al volver a abrir.
 */
object Fallas {
    const val SIN_INTERNET = "Me quedé sin internet. Revisa tu conexión y le seguimos."
    /** La pregunta queda guardada y se contesta sola cuando regrese */
    const val PAUSA = "$SIN_INTERNET Guardé tu pregunta."
    const val MODELO = "Ese modelo no me contestó. Te cambio a Nemotron o inténtalo otra vez."
    private const val NEMOTRON = "Nemotron no me contestó"
    const val NO_SUPO = "Nemotron no sabe ese dato y no busca en internet. Pregúntalo de otra forma o cámbiate a Gemini."
    const val BUSQUEDA = "No pude buscar en internet ahorita. Inténtalo otra vez en un rato."
    const val CORTADA = "Me cerré antes de contestarte. Inténtalo otra vez."
    const val SIN_KEYS = "Te falta tu key. Ponla en Ajustes > KEYS."
    const val NO_GUARDO = "No se pudo guardar. Revisa que tu cel tenga espacio e inténtalo otra vez."
    private const val DONDE = "Ajustes > KEYS"

    fun falta(nombre: String) = "Te falta la key de $nombre. Ponla en $DONDE."
    fun mala(nombre: String, codigo: Int = 0) = "La key de $nombre no sirve${error(codigo)}. Ponla otra vez en $DONDE."
    /** " (error 429)", o nada si no hubo número */
    fun error(codigo: Int) = if (codigo > 0) " (error $codigo)" else ""

    /** [corto] = "error 429" o "tardó demasiado". [mas] = la causa con palabras, si hace falta. */
    fun nemotron(corto: String, mas: String = "") = "$NEMOTRON ($corto). Inténtalo otra vez o cámbiate a Gemini." + if (mas.isEmpty()) "" else "\nQué pasó: $mas"
    fun nemotronKey(codigo: Int) = "$NEMOTRON (error $codigo). Tu key de NVIDIA no sirve: ponla otra vez en $DONDE o cámbiate a Gemini."

    // ================= Por qué no contestó cada uno =================
    private val causas = LinkedHashMap<String, String>()
    fun limpia() = synchronized(causas) { causas.clear() }
    fun causa(quien: String, dicho: String) = synchronized(causas) { causas[quien] = dicho.trim().trimEnd('.') }
    private fun porque() = synchronized(causas) { if (causas.isEmpty()) "" else "\nQué pasó: " + causas.values.distinct().joinToString(". ") { it.replaceFirstChar { c -> c.uppercase() } } + "." }

    /** Todos fallaron y sí hay internet. La pregunta ya está en el chat. */
    fun ninguno(q: Cerebro.Pide) = (if (q == Cerebro.Pide.BUSCAR && Cerebro.escogido == Cerebro.Quien.NEMOTRON && !Cerebro.esperaNemotron) BUSQUEDA else MODELO) + porque()

    /** Al chat completo, y a la voz solo lo principal */
    fun di(t: String) {
        Historial.pensando = false
        Historial.agregar("assistant", t, local = true)
        Rescate.decir(t.substringBefore("\n"))
    }

    // ================= Los botones =================
    /** Lo último que se preguntó, con el archivo que traía pegado. Solo en RAM. */
    private var pregunta = ""
    private var completa = ""
    fun pregunto(t: String, manda: String) { pregunta = t; completa = manda }

    private fun esFalla(t: String) = listOf(MODELO, "$NEMOTRON (", NO_SUPO, BUSQUEDA, CORTADA).any { t.startsWith(it) }

    /** Los que van abajo de este mensaje: (lo que dice, qué hace). Vacío = no es una falla, o ya preguntaste otra cosa. */
    fun salidas(a: Context, m: Mensaje): List<Pair<String, () -> Unit>> {
        if (m.rol != "assistant" || !m.local || Ajustes.bloqueado || Historial.pensando) return emptyList()
        val l = Historial.todos()
        val i = l.indexOfLast { it === m }
        if (i < 0 || l.drop(i + 1).any { it.rol == "user" }) return emptyList()
        val s = ArrayList<Pair<String, () -> Unit>>()
        val p = if (i > 0) l[i - 1].takeIf { it.rol == "user" && it.media.isEmpty() } else null
        if (esFalla(m.texto) && p != null) {
            if (m.texto.startsWith(MODELO)) s += "Cambiar a Nemotron" to { cambiar(a, m, p, Cerebro.Quien.NEMOTRON) }
            if (m.texto.startsWith(NEMOTRON) || m.texto.startsWith(NO_SUPO)) s += "Cambiar a Gemini" to { cambiar(a, m, p, Cerebro.Quien.GEMINI) }
            s += "Intentar otra vez" to { otraVez(a, m, p) }
        }
        if (DONDE in m.texto) s += "Abrir KEYS" to { keys(a) }
        return s
    }

    private fun cambiar(a: Context, m: Mensaje, p: Mensaje, q: Cerebro.Quien) {
        val falta = Cerebro.faltaDe(q)
        if (falta.isNotEmpty()) { if (Historial.todos().lastOrNull()?.texto != falta) di(falta); return }      // sin su key no se cambia
        Cerebro.elegido = q
        otraVez(a, m, p)
    }

    /** La misma pregunta, en el mismo lugar: la falla se quita y sale la respuesta */
    private fun otraVez(a: Context, m: Mensaje, p: Mensaje) {
        val manda = if (p.texto == pregunta) completa else p.texto
        Historial.quitarDos(p, m)
        GroqTurbo.olvidarFallas(); Nvidia.olvidarFalla()      // que no sigan descansando
        if (manda != p.texto || !Entrega.comando(a, p.texto)) Cerebro.preguntar(a, p.texto, manda)
    }

    fun keys(a: Context) = Sistema.abrir(a, Intent(a, AjustesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("ir", "keys"), "Ajustes", avisar = false)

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
