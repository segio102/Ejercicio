package mx.ultron.voz

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/** Las gráficas del Modo Negocio: barras por día (semana) o una línea que sube (mes y todo). Verde = trabajado, gris = $0, amarillo = hoy. */
class GraficaView(ctx: Context) : View(ctx) {
    enum class Vista { SEMANA, MES, TODO }
    var vista = Vista.SEMANA; private set
    private var dias: List<String> = emptyList()
    var elegido: String? = null; private set
    var alElegir: (String) -> Unit = {}

    private val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private var izq = 0f; private var paso = 1f

    fun poner(v: Vista, dias: List<String>, elegido: String?) {
        vista = v; this.dias = dias; this.elegido = elegido?.takeIf { it in dias }
        contentDescription = if (v == Vista.SEMANA) "Gráfica de esta semana. " + dias.joinToString(". ") { Jornada.detalle(it) }
            else "Gráfica de ${if (v == Vista.MES) "este mes" else "todo"}. Llevas aproximadamente ${Jornada.pesos(Jornada.llevas(dias))}."
        invalidate()
    }

    private fun escribe(c: Canvas, t: String, x: Float, y: Float, tam: Float, color: Int, ancho: Float = 0f) {
        letra.textSize = tam * sp; letra.color = color
        if (ancho > 0) letra.measureText(t).let { if (it > ancho) letra.textSize *= ancho / it }
        c.drawText(t, x, y, letra)
    }

    override fun onDraw(c: Canvas) { if (dias.isEmpty()) return; if (vista == Vista.SEMANA) barras(c) else linea(c) }

    private fun barras(c: Canvas) {
        val hoy = Negocio.clave()
        izq = 0f; paso = width / 7f
        val base = height - 34 * dp; val alto = base - 30 * dp
        val max = maxOf(dias.maxOf { Jornada.ganado(it) ?: 0 }, Jornada.ingreso, 1)
        for ((i, k) in dias.withIndex()) {
            val x = paso * i + paso / 2; val g = Jornada.ganado(k); val esHoy = k == hoy
            val h = when { g != null && g > 0 -> maxOf(alto * g / max, 14 * dp); k > hoy || esHoy && g == null -> if (Jornada.toca(k)) alto * 0.35f else 10 * dp; else -> 10 * dp }
            val r = RectF(x - paso * 0.36f, base - h, x + paso * 0.36f, base)
            pincel.style = Paint.Style.FILL
            pincel.color = when { g != null && g > 0 -> VERDE; g != null -> GRIS; esHoy -> AMARILLO_BAJO; k > hoy -> FUTURO; else -> GRIS }
            c.drawRoundRect(r, 6 * dp, 6 * dp, pincel)
            if (esHoy || k == elegido) { pincel.style = Paint.Style.STROKE; pincel.strokeWidth = 2.5f * dp; pincel.color = if (esHoy) AMARILLO else Color.WHITE; c.drawRoundRect(r, 6 * dp, 6 * dp, pincel) }
            val t = when { g != null -> Jornada.pesos(g); k >= hoy -> "?"; Jornada.toca(k) -> "?"; else -> "\$0" }
            escribe(c, t, x, r.top - 8 * dp, 15f, Color.WHITE, paso * 0.96f)
            escribe(c, CORTOS[i], x, height - 12 * dp, 14f, if (esHoy) AMARILLO else Color.WHITE, paso * 0.9f)
        }
        pincel.style = Paint.Style.FILL; pincel.color = GRIS; c.drawRect(0f, base, width.toFloat(), base + dp, pincel)
    }

    private fun linea(c: Canvas) {
        val hoy = Negocio.clave()
        val base = height - 34 * dp; val techo = 34 * dp
        izq = 14 * dp; paso = if (dias.size > 1) (width - 2 * izq) / (dias.size - 1) else 1f
        pincel.style = Paint.Style.FILL; pincel.color = GRIS; c.drawRect(0f, base, width.toFloat(), base + dp, pincel)
        val hechos = dias.filter { it <= hoy }
        var suma = 0L
        val totales = hechos.map { suma += Jornada.ganado(it) ?: 0; suma }
        val max = maxOf(suma, if (vista == Vista.MES) Jornada.vasAGanar(dias) else 0, 1)
        fun y(v: Long) = base - (base - techo) * v / max
        fun x(i: Int) = if (dias.size > 1) izq + paso * i else width / 2f
        val camino = Path(); val abajo = Path()
        for ((i, v) in totales.withIndex()) { if (i == 0) { camino.moveTo(x(0), y(v)); abajo.moveTo(x(0), base); abajo.lineTo(x(0), y(v)) } else { camino.lineTo(x(i), y(v)); abajo.lineTo(x(i), y(v)) } }
        abajo.lineTo(x(totales.size - 1), base); abajo.close()
        pincel.color = Color.argb(60, 46, 204, 113); c.drawPath(abajo, pincel)
        pincel.style = Paint.Style.STROKE; pincel.strokeWidth = 4 * dp; pincel.strokeJoin = Paint.Join.ROUND; pincel.color = VERDE; c.drawPath(camino, pincel)
        pincel.style = Paint.Style.FILL
        val chico = if (dias.size > 62) 0f else 3.5f * dp
        for (i in hechos.indices) {
            val k = hechos[i]; val esHoy = k == hoy
            pincel.color = when { k == elegido -> Color.WHITE; esHoy -> AMARILLO; (Jornada.ganado(k) ?: 0) > 0 -> VERDE; else -> GRIS_CLARO }
            val radio = if (k == elegido || esHoy) 7 * dp else chico
            if (radio > 0) c.drawCircle(x(i), y(totales[i]), radio, pincel)
        }
        // Lo que llevas, junto al punto de hoy, sin salirse
        val t = Jornada.pesos(suma); letra.textSize = 20 * sp; val medio = letra.measureText(t) / 2
        escribe(c, t, x(hechos.size - 1).coerceIn(medio + 4 * dp, maxOf(medio + 4 * dp, width - medio - 4 * dp)), y(suma) - 14 * dp, 20f, Color.WHITE)
        for (i in if (dias.size == 1) listOf(0) else listOf(0, (dias.size - 1) / 2, dias.size - 1).distinct()) {
            val n = dias[i].split("-"); val e = "${n[2].toInt()} ${MESES[n[1].toInt() - 1]}"
            letra.textSize = 14 * sp; val m = letra.measureText(e) / 2
            escribe(c, e, x(i).coerceIn(m, width - m), height - 12 * dp, 14f, if (dias[i] == hoy) AMARILLO else Color.WHITE)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (dias.isEmpty()) return false
        if (e.action == MotionEvent.ACTION_UP) {
            val i = (if (vista == Vista.SEMANA) (e.x / paso).toInt() else Math.round((e.x - izq) / paso)).coerceIn(0, dias.size - 1)
            elegido = dias[i]; invalidate(); performClick(); alElegir(dias[i])
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }

    companion object {
        val VERDE = Color.parseColor("#2ECC71"); val GRIS = Color.parseColor("#666666"); val GRIS_CLARO = Color.parseColor("#999999"); val FUTURO = Color.parseColor("#3A3A3A")
        val AMARILLO = Color.parseColor("#FFD600"); val AMARILLO_BAJO = Color.parseColor("#5C4D00")
        private val CORTOS = listOf("LUN", "MAR", "MIE", "JUE", "VIE", "SAB", "DOM")
        private val MESES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    }
}
