package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import mx.ultron.voz.BajaCerebro.Paso
import mx.ultron.voz.CerebroLocal.Modelo

/** Pantalla CEREBROS: los 3 Normales y los 3 Coder (PRO), cada uno en su tarjeta. Ninguno se descarga solo: hay que picarle Descargar. */
class CerebroActivity : Activity() {
    private lateinit var caja: LinearLayout
    private val dp by lazy { resources.displayMetrics.density }
    private var pintado = ""
    /** Lo que cambia cada segundo en cada tarjeta */
    private class Vista(val estado: TextView, val barra: ProgressBar?, val cuanto: TextView?)
    private val vistas = HashMap<Modelo, Vista>()
    private lateinit var en: LinearLayout
    private var cargando: Modelo? = null
    private val main = Handler(Looper.getMainLooper())
    private val relojR = object : Runnable { override fun run() { pintar(); main.postDelayed(this, 1000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), px(16), px(16), px(24)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) })
    }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; BajaCerebro.retomar(this); relojR.run() }
    override fun onPause() { Sistema.appVisible = false; main.removeCallbacks(relojR); super.onPause() }

    private fun px(n: Int) = (n * dp).toInt()
    private fun texto(t: String, tam: Float, color: String = "#FFFFFF", negritas: Boolean = false, arriba: Int = 8) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); if (negritas) setTypeface(null, Typeface.BOLD)
    }.also { en.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) }) }

    /** Uno solo a lo ancho, o dos en la misma fila */
    private fun botones(vararg l: Pair<String, () -> Unit>, fuerte: Boolean = false) {
        val f = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((i, x) in l.withIndex()) f.addView(Button(this).apply {
            text = x.first; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); maxLines = 1
            backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (fuerte && i == 0) "#FF1A1A" else "#330000"))
            setOnClickListener { x.second(); pintar() }
        }, LinearLayout.LayoutParams(0, px(54), 1f).apply { if (i > 0) marginStart = px(10) })
        en.addView(f, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(12) })
    }

    /** Cada segundo. Solo vuelve a armar la pantalla si algo cambió de paso. */
    private fun pintar() {
        val e = CerebroLocal.estado
        val clave = Modelo.values().joinToString { "${BajaCerebro.paso(this, it)}${BajaCerebro.porQueNo(this, it)}" } + "|$e|${CerebroLocal.cargado}|${CerebroLocal.trabajando}|${Plan.pro}|${BajaCerebro.ocupado}|${CerebroLocal.enUso(this)}|${BajaCerebro.hayWifi(this)}|${BajaCerebro.soloDatos(this)}"
        if (clave != pintado) { pintado = clave; armar() }
        for ((m, v) in vistas) {
            val p = BajaCerebro.paso(this, m)
            v.estado.text = when {
                p != Paso.LISTO -> BajaCerebro.estado(this, m)
                e == CerebroLocal.Estado.CARGANDO && cargando == m -> "Prendiéndolo..."
                CerebroLocal.enUso(this) == m -> "En uso"
                else -> "Descargado"
            }
            v.barra?.progress = BajaCerebro.pct(this, m)
            v.cuanto?.text = BajaCerebro.cuanto(this, m)
        }
    }

    private fun armar() {
        caja.removeAllViews(); vistas.clear(); en = caja
        texto("CEREBROS", 24f, "#FF2A2A", negritas = true, arriba = 0).letterSpacing = 0.1f
        val ram = CerebroLocal.ram(this)
        texto((if (ram > 0) "Tu cel: $ram GB de RAM · " else "") + "%.0f GB libres".format(java.util.Locale.US, BajaCerebro.libre(this) / 1e9), 16f, "#DDDDDD", arriba = 2)
        texto("Contestan dentro de tu cel, sin internet. Instala el que quieras: ninguno se baja solo.", 15f, "#AAAAAA", arriba = 4)
        for (coder in listOf(false, true)) {
            en = caja
            texto(if (coder) "DE CÓDIGO · PRO" else "NORMALES", 18f, "#FF6A5E", negritas = true, arriba = 24).letterSpacing = 0.12f
            texto(if (coder) "Hacen tu código." else "Para platicar, tareas, ideas y preguntas.", 15f, "#AAAAAA", arriba = 0)
            val bueno = CerebroLocal.conviene(this, coder)
            for (m in Modelo.values()) if (m.coder == coder) tarjeta(m, m == bueno)
        }
        en = caja
        texto("Con internet ULTRON contesta con sus otros cerebros. Lo que le preguntas al del cel se queda en tu cel.", 14f, "#999999", arriba = 18)
        // La pantalla se queda prendida mientras baja o carga
        val p = BajaCerebro.paso(this)
        if (p == Paso.BAJANDO || p == Paso.CORTADA || p == Paso.REVISANDO || CerebroLocal.estado == CerebroLocal.Estado.CARGANDO) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun tarjeta(m: Modelo, conviene: Boolean) {
        en = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.tarjeta); setPadding(px(18), px(16), px(18), px(18)) }
        caja.addView(en, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(12) })
        val candado = m.coder && !Plan.pro
        val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fila.addView(TextView(this).apply { text = m.nombre; textSize = 20f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (candado) fila.addView(ImageView(this).apply { contentDescription = "Con candado: es PRO"; try { setImageBitmap(assets.open("metal/candado.webp").use { BitmapFactory.decodeStream(it) }) } catch (_: Exception) { } }, LinearLayout.LayoutParams(px(34), px(40)))
        en.addView(fila, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        if (conviene) texto("Este te conviene, we", 14f, negritas = true, arriba = 6).apply {
            background = GradientDrawable().apply { cornerRadius = 8 * dp; setColor(Color.parseColor("#8A0D10")); setStroke(px(1), Color.parseColor("#FF6A5E")) }
            setPadding(px(10), px(4), px(10), px(4)); layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { width = WRAP_CONTENT }
        }
        texto("${m.gama} · cel de ${m.cel} de RAM", 15f, "#CCCCCC", arriba = 6)
        texto("Pesa ${m.peso} · ocupa ${m.ocupa} GB de RAM", 15f, "#CCCCCC", arriba = 0)
        val p = BajaCerebro.paso(this, m)
        if (candado) {
            fun esPro() { AlertDialog.Builder(this).setTitle(Plan.ES_PRO).setMessage("Los cerebros de código no vienen en GRATIS.").setPositiveButton("Ver PRO") { _, _ -> Plan.abrir(this) }.setNegativeButton("Cerrar", null).show() }
            en.setOnClickListener { esPro() }
            // Lo que ya habías bajado siendo PRO, se puede borrar
            if (p == Paso.LISTO) botones("Descargado · PRO" to ::esPro, "Borrar" to { borrar(m) }) else botones("Descargar" to ::esPro)
            return
        }
        val estado = texto("", 18f, if (p == Paso.FALLO) "#FFB74D" else "#FFFFFF", negritas = true, arriba = 12)
        var barra: ProgressBar? = null; var cuanto: TextView? = null
        if (p in listOf(Paso.BAJANDO, Paso.BUSCANDO_WIFI, Paso.CORTADA, Paso.PAUSADA, Paso.REVISANDO)) {
            barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100; scaleY = 3f; progressTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A")); progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#552222"))
            }.also { en.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, px(28)).apply { topMargin = px(6) }) }
            if (p != Paso.REVISANDO) cuanto = texto("", 15f, "#CCCCCC", arriba = 0)
        }
        vistas[m] = Vista(estado, barra, cuanto)
        val otro = BajaCerebro.ocupado && BajaCerebro.cual != m
        val no = if (p == Paso.LISTO) CerebroLocal.porQueNo(this, m) else BajaCerebro.porQueNo(this, m)
        when (p) {
            Paso.BAJANDO, Paso.CORTADA -> { texto("Deja el cargador conectado. Puedes salir: sigue bajando.", 14f, "#FFB74D"); botones("Pausar" to { BajaCerebro.pausar() }, "Cancelar" to { cancelar(m) }) }
            Paso.BUSCANDO_WIFI -> {
                texto("Conéctate al WiFi y sigue sola.", 14f, "#FFB74D")
                if (BajaCerebro.soloDatos(this)) botones("Usar mis datos" to { conDatos(m) })
                botones("Pausar" to { BajaCerebro.pausar() }, "Cancelar" to { cancelar(m) })
            }
            Paso.PAUSADA -> { if (otro) texto(ESPERA, 14f, "#FFB74D"); if (otro) botones("Cancelar" to { cancelar(m) }) else botones("Seguir" to { bajar(m) }, "Cancelar" to { cancelar(m) }, fuerte = true) }
            Paso.FALLO -> {
                if (no == null) botones("Intentar de nuevo" to { bajar(m) }, fuerte = true)
                if (BajaCerebro.bajado(this, m) > 0) botones("Borrar lo que llevas" to { cancelar(m) })
            }
            Paso.NADA -> if (no != null) texto(no, 14f, "#FFB74D", arriba = 4) else if (otro) texto(ESPERA, 14f, "#FFB74D", arriba = 4) else botones("Descargar" to { bajar(m) }, fuerte = conviene)
            Paso.REVISANDO -> texto("Reviso que haya llegado completo.", 14f, "#CCCCCC")
            Paso.LISTO -> {
                if (no != null) texto(no, 14f, "#FFB74D")
                val e = CerebroLocal.estado
                if (no != null || CerebroLocal.enUso(this) == m) {
                    if (CerebroLocal.cargado == m && e == CerebroLocal.Estado.LISTO && !CerebroLocal.trabajando) botones("Apagarlo" to { CerebroLocal.dormir() }, "Borrar" to { borrar(m) }) else botones("Borrar" to { borrar(m) })
                } else botones("Usar este" to { usar(m) }, "Borrar" to { borrar(m) }, fuerte = true)
            }
        }
    }
    private val ESPERA = "Espera a que termine la otra descarga."

    private fun bajar(m: Modelo) = if (BajaCerebro.soloDatos(this)) conDatos(m) else AhorroDatos.antesDe(this, m) { BajaCerebro.empezar(this, m); pintar() }
    private fun conDatos(m: Modelo) {
        AlertDialog.Builder(this).setTitle("No tienes WiFi").setMessage(BajaCerebro.preguntaDatos(this, m))
            .setPositiveButton("Sí, con datos") { _, _ -> AhorroDatos.permiteCerebro(m); BajaCerebro.empezar(this, m, datos = true); pintar() }
            .setNegativeButton("Esperar el WiFi") { _, _ -> AhorroDatos.permiteCerebro(m); BajaCerebro.empezar(this, m); pintar() }.setNeutralButton("No", null).show()
    }

    private fun usar(m: Modelo) {
        if (CerebroLocal.pocaMemoria(this, m)) Toast.makeText(this, "Queda poca memoria libre. Cierra otras apps para que vaya más rápido.", Toast.LENGTH_LONG).show()
        cargando = m
        CerebroLocal.usar(this, m) { bien ->
            cargando = null
            if (!bien) Toast.makeText(applicationContext, "No se pudo prender. Cierra otras apps e inténtalo otra vez.", Toast.LENGTH_LONG).show()
            if (!isFinishing) pintar()
        }
    }

    private fun borrar(m: Modelo) {
        AlertDialog.Builder(this).setTitle("¿Borrar el ${m.nombre}?").setMessage("Se liberan ${m.gb}. Los demás se quedan.")
            .setPositiveButton("Borrar") { _, _ -> CerebroLocal.borrar(this, m); pintar() }.setNegativeButton("No", null).show()
    }
    private fun cancelar(m: Modelo) {
        AlertDialog.Builder(this).setTitle("¿Cancelar la descarga?").setMessage("Se borra lo que llevas. Para detenerla un rato, usa Pausar.")
            .setPositiveButton("Borrar") { _, _ -> BajaCerebro.cancelar(this, m); pintar() }.setNegativeButton("No", null).show()
    }
}
