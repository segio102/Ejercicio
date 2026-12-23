package mx.ultron.voz

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/** "El cerebro de ULTRON no está instalado": elegir, descargar y ver cómo va. Sale en vez del chat. */
class PantallaCerebro(private val a: Activity, private val caja: LinearLayout, private val conQwen: (Qwen) -> Unit, private val sinCerebro: () -> Unit) {
    private val dp = a.resources.displayMetrics.density
    /** Los de voz son aparte del Qwen. En gama baja no se ofrece el que no aguanta: con 4 GB solo Gemma (1.3 GB de RAM), con menos ninguno. */
    private val deVoz = when { Cerebro7B.gb(a) <= 3 -> emptyList(); Cerebro7B.gamaBaja(a) -> listOf(ModeloCerebro.LISTO); else -> ModeloCerebro.values().toList() }
    private var elegido = ModeloCerebro.recomendado(a).takeIf { it in deVoz } ?: ModeloCerebro.LISTO
    private var error = ""
    private var pintado = ""
    private var barra: ProgressBar? = null
    private var como: TextView? = null

    private fun txt(t: String, tam: Float, color: String = "#FFFFFF", negrita: Boolean = false, arriba: Int = 12) = TextView(a).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); gravity = Gravity.CENTER
        if (negrita) setTypeface(null, Typeface.BOLD)
        setPadding(0, (arriba * dp).toInt(), 0, 0)
    }.also { caja.addView(it) }

    private fun boton(t: String, fondo: String, alto: Int, click: () -> Unit) = caja.addView(Button(a).apply {
        text = t; setTextColor(Color.WHITE); textSize = if (alto > 66) 19f else 15f; isAllCaps = false
        backgroundTintList = ColorStateList.valueOf(Color.parseColor(fondo))
        setOnClickListener { click() }
    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (alto * dp).toInt()).apply { topMargin = (14 * dp).toInt() })

    /** Se llama cada segundo mientras se ve: solo vuelve a armar la pantalla si cambió de paso */
    fun pintar() {
        val v = DescargaCerebro.avance(a)
        val bajando = v.paso in listOf(DescargaCerebro.Paso.BAJANDO, DescargaCerebro.Paso.ESPERANDO, DescargaCerebro.Paso.REVISANDO)
        val aviso = if (v.paso == DescargaCerebro.Paso.FALLO) v.texto else error
        val clave = "$bajando|${v.paso == DescargaCerebro.Paso.REVISANDO}|$elegido|$aviso"
        if (clave != pintado) { pintado = clave; armar(bajando, v.paso == DescargaCerebro.Paso.REVISANDO, aviso) }
        barra?.progress = v.pct
        como?.text = v.texto
    }

    private fun armar(bajando: Boolean, revisando: Boolean, aviso: String) {
        caja.removeAllViews(); barra = null; como = null
        txt("El cerebro de ULTRON no está instalado", 25f, "#FF2A2A", negrita = true, arriba = 4)
        if (!ModeloCerebro.sePuede()) {
            txt("Tu celular es de 32 bits y el cerebro solo funciona en los de 64. Sin él, ULTRON abre apps, envía WhatsApp, programa alarmas y responde lo básico.", 17f, "#DDDDDD")
            boton("USAR MODO SIN CEREBRO", "#FF1A1A", 64) { sinCerebro() }
            return
        }
        val m = if (bajando) ModeloCerebro.values().firstOrNull { it.name == Ajustes.descargaModelo } ?: elegido else elegido
        val baja = Cerebro7B.gamaBaja(a)
        txt(if (bajando || !baja) "Descarga su cerebro una sola vez. Pesa ${m.pesa}. Después ya no necesita internet." else "Descarga su cerebro una sola vez. Después ya no necesita internet.", 17f, "#DDDDDD")
        if (!bajando && baja) qwen()
        if (bajando) {
            barra = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100; scaleY = 3f; progressTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A"))
                progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#552222"))
            }.also { caja.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (28 * dp).toInt()).apply { topMargin = (22 * dp).toInt() }) }
            como = txt("", 17f, arriba = 6)
            txt("Mantén el WiFi activo. Puedes salir de ULTRON: la descarga continúa.", 14f, "#AAAAAA")
            if (!revisando) boton("Cancelar descarga", "#330000", 52) { DescargaCerebro.cancelar(a); pintar() }
        } else {
            if (baja && deVoz.isNotEmpty()) txt("El cerebro local, para conversar por voz:", 15f, "#DDDDDD", arriba = 22)
            for (x in deVoz) opcion(x)
            if (aviso.isNotEmpty()) txt("⚠️ $aviso", 15f, "#FFB74D")
            if (deVoz.isNotEmpty()) boton("DESCARGAR CEREBRO", if (baja) "#550000" else "#FF1A1A", 68) { error = DescargaCerebro.empezar(a, elegido) ?: ""; pintar() }
            if (!baja) { qwen() }
        }
        txt("No necesita key. No se conecta a internet. Todo se queda en tu celular.", 14f, "#AAAAAA")
        boton("USAR MODO SIN CEREBRO", "#330000", 56) { sinCerebro() }
    }

    /** Los 3 cerebros de ULTRON CODE */
    private fun qwen() {
        if (SinCode.fuera) return
        txt("Descargar ULTRON CODE", 20f, negrita = true, arriba = 22)
        txt("Dentro de tu celular: sin internet y para código.", 15f, "#DDDDDD", arriba = 2)
        for (q in ElegirCerebro.TODOS) boton(ElegirCerebro.letrero(a, q), ElegirCerebro.color(a, q), 66) { conQwen(q) }
        txt(Cerebro7B.consejo(a), 15f, "#DDDDDD")
    }

    private fun opcion(x: ModeloCerebro) {
        val si = x == elegido
        val nota = if (x == ModeloCerebro.recomendado(a)) "  ·  recomendado" else ""
        caja.addView(TextView(a).apply {
            text = "${if (si) "◉" else "○"}  ${x.nombre} · ${x.pesa}$nota\n${x.para}\nEs ${x.quien}. Necesita ${ModeloCerebro.decirPeso(x.espacio)} libres."
            textSize = 15f; setTextColor(Color.parseColor(if (si) "#FFFFFF" else "#BBBBBB"))
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 14 * dp; setColor(Color.parseColor(if (si) "#2A0000" else "#111111"))
                setStroke(((if (si) 2 else 1) * dp).toInt(), Color.parseColor(if (si) "#FF1A1A" else "#444444"))
            }
            contentDescription = "${x.nombre}, ${x.pesa}. ${x.para}" + if (si) " Elegido." else ""
            isClickable = true
            setOnClickListener { elegido = x; error = ""; pintar() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (12 * dp).toInt() })
    }
}
