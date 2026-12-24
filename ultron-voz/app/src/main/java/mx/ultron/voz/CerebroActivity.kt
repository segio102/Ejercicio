package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import mx.ultron.voz.BajaCerebro.Paso
import mx.ultron.voz.CerebroLocal.Modelo

/** Panel CEREBRO: el Normal y el Coder (PRO), cómo va la descarga y el botón Cargar. Se descarga solo con WiFi, no picándole al título. */
class CerebroActivity : Activity() {
    private lateinit var caja: LinearLayout
    private val dp by lazy { resources.displayMetrics.density }
    private var pintado = ""
    /** Lo que cambia cada segundo en cada tarjeta */
    private class Vista(val estado: TextView, val barra: ProgressBar?, val cuanto: TextView?)
    private val vistas = HashMap<Modelo, Vista>()
    private lateinit var en: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private val relojR = object : Runnable { override fun run() { pintar(); main.postDelayed(this, 1000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), px(16), px(16), px(24)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) })
    }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; BajaCerebro.retomar(this); BajaCerebro.alVer(this); relojR.run() }
    override fun onPause() { Sistema.appVisible = false; main.removeCallbacks(relojR); super.onPause() }

    private fun px(n: Int) = (n * dp).toInt()
    private fun texto(t: String, tam: Float, color: String = "#FFFFFF", negritas: Boolean = false, arriba: Int = 8) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); if (negritas) setTypeface(null, Typeface.BOLD)
    }.also { en.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) }) }
    private fun boton(t: String, fuerte: Boolean = true, al: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 17f; setTextColor(Color.WHITE)
        backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (fuerte) "#FF1A1A" else "#330000"))
        setOnClickListener { al(); pintar() }
    }.also { en.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, px(if (fuerte) 60 else 52)).apply { topMargin = px(12) }) }

    /** Cada segundo. Solo vuelve a armar la pantalla si algo cambió de paso. */
    private fun pintar() {
        val e = CerebroLocal.estado
        val clave = Modelo.values().joinToString { "${BajaCerebro.paso(this, it)}" } + "|$e|${CerebroLocal.cargado}|${CerebroLocal.trabajando}|${Plan.pro}|${BajaCerebro.ocupado}"
        if (clave != pintado) { pintado = clave; armar() }
        for ((m, v) in vistas) {
            val p = BajaCerebro.paso(this, m)
            val yo = CerebroLocal.cargado == m
            v.estado.text = when {
                p != Paso.LISTO -> BajaCerebro.estado(this, m)
                yo && e == CerebroLocal.Estado.LISTO -> if (m == Modelo.CODER) "Cargado. Ya hace código sin internet." else "Cargado. Ya contesta sin internet."
                e == CerebroLocal.Estado.CARGANDO && (yo || CerebroLocal.cargado == null) && cargando == m -> "Cargando..."
                else -> "Descargado"
            }
            v.barra?.progress = BajaCerebro.pct(this, m)
            v.cuanto?.text = BajaCerebro.cuanto(this, m)
        }
    }
    private var cargando = Modelo.NORMAL

    private fun armar() {
        caja.removeAllViews(); vistas.clear(); en = caja
        texto("CEREBRO", 24f, "#FF2A2A", negritas = true, arriba = 0).letterSpacing = 0.1f
        tarjeta(Modelo.NORMAL, "Contesta dentro de tu celular cuando no hay internet: para platicar, preguntas, explicar e ideas.")
        tarjeta(Modelo.CODER, "Hace código dentro de tu celular, sin internet.")
        en = caja
        texto("Con internet ULTRON usa tus keys. Sin internet se carga y contesta solo. En tu celular tarda más que con internet.", 15f, "#AAAAAA", arriba = 16)
        texto("Lo que le preguntas se queda en tu celular.", 14f, "#999999", arriba = 10)
        // La pantalla se queda prendida mientras baja o carga
        val p = BajaCerebro.paso(this)
        if (p == Paso.BAJANDO || p == Paso.CORTADA || p == Paso.REVISANDO || CerebroLocal.estado == CerebroLocal.Estado.CARGANDO) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun tarjeta(m: Modelo, para: String) {
        en = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.tarjeta); setPadding(px(18), px(16), px(18), px(20)) }
        caja.addView(en, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(14) })
        val p = BajaCerebro.paso(this, m)
        val e = CerebroLocal.estado
        texto(m.nombre + if (m == Modelo.CODER) " · PRO" else "", 20f, negritas = true, arriba = 0)
        texto(para, 16f, "#CCCCCC", arriba = 2)
        texto("${m.dato} · 4.7 GB · se descarga una sola vez", 14f, "#999999", arriba = 4)
        if (m == Modelo.CODER && !Plan.pro) {
            texto(Plan.ES_PRO, 18f, "#FF6A5E", negritas = true, arriba = 14)
            boton("Ver PRO", false) { Plan.abrir(this) }
            if (p == Paso.LISTO) borrar(m)
            return
        }
        val estado = texto("", 20f, if (p == Paso.FALLO) "#FFB74D" else "#FFFFFF", negritas = true, arriba = 16)
        var barra: ProgressBar? = null; var cuanto: TextView? = null
        if (p in listOf(Paso.BAJANDO, Paso.BUSCANDO_WIFI, Paso.CORTADA, Paso.PAUSADA, Paso.REVISANDO)) {
            barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100; scaleY = 3f; progressTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A")); progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#552222"))
            }.also { en.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, px(28)).apply { topMargin = px(10) }) }
            if (p != Paso.REVISANDO) cuanto = texto("", 15f, "#CCCCCC", arriba = 2)
        }
        vistas[m] = Vista(estado, barra, cuanto)
        val otro = BajaCerebro.ocupado && BajaCerebro.cual != m
        when (p) {
            Paso.BAJANDO, Paso.CORTADA -> {
                texto("No cierres ULTRON. Deja la pantalla prendida y el cargador conectado.", 15f, "#FFB74D", arriba = 10)
                boton("Pausar", false) { BajaCerebro.pausar() }; cancelar(m)
            }
            Paso.BUSCANDO_WIFI -> {
                texto("Conéctate al WiFi y empieza sola. Con datos móviles no se descarga.", 15f, "#FFB74D", arriba = 10)
                boton("Reconexión de WiFi y datos") { conexion() }; cancelar(m)
            }
            Paso.PAUSADA -> { if (otro) texto(ESPERA, 15f, "#FFB74D") else boton("Seguir") { BajaCerebro.empezar(this, m) }; cancelar(m) }
            Paso.FALLO -> boton("Intentar de nuevo") { BajaCerebro.empezar(this, m) }
            Paso.NADA -> if (otro) texto(ESPERA, 15f, "#FFB74D") else boton("Descargar", m == Modelo.NORMAL) { BajaCerebro.empezar(this, m) }
            Paso.REVISANDO -> {}
            Paso.LISTO -> {
                val no = CerebroLocal.porQueNo(this)
                if (no != null) texto(no, 15f, "#FFB74D")
                else if (CerebroLocal.cargado != m && e != CerebroLocal.Estado.CARGANDO) {
                    if (CerebroLocal.cargado == null && CerebroLocal.pocaMemoria(this)) texto("Queda poca memoria libre. Cierra otras apps para que vaya más rápido.", 15f, "#FFB74D")
                    boton("Cargar") { cargando = m; CerebroLocal.cargar(this, m) { bien -> if (!bien) Toast.makeText(applicationContext, "No se pudo cargar. Cierra otras apps e intenta de nuevo.", Toast.LENGTH_LONG).show(); if (!isFinishing) pintar() } }
                } else if (CerebroLocal.cargado == m && e == CerebroLocal.Estado.LISTO && !CerebroLocal.trabajando) boton("Apagar y liberar memoria", false) { CerebroLocal.dormir() }
                borrar(m)
            }
        }
    }
    private val ESPERA = "Espera a que termine la otra descarga."

    private fun borrar(m: Modelo) = boton(if (m == Modelo.CODER) "Borrar Coder" else "Borrar cerebro", false) {
        AlertDialog.Builder(this).setTitle(if (m == Modelo.CODER) "¿Borrar el Coder?" else "¿Borrar el cerebro?").setMessage("Se liberan 4.7 GB. Para usarlo otra vez hay que descargarlo.")
            .setPositiveButton("Borrar") { _, _ -> if (m == Modelo.NORMAL) Ajustes.cerebroNo = true; CerebroLocal.borrar(this, m); pintar() }.setNegativeButton("No", null).show()
    }

    private fun cancelar(m: Modelo) = boton("Cancelar", false) {
        AlertDialog.Builder(this).setTitle("¿Cancelar la descarga?").setMessage("Se borra lo que llevas. Para detenerla un rato, usa Pausar.")
            .setPositiveButton("Borrar") { _, _ -> BajaCerebro.cancelar(this, m); pintar() }.setNegativeButton("No", null).show()
    }

    /** La pantalla Internet de ULTRON */
    private fun conexion() = try { startActivity(Intent().setClassName(this, "mx.ultron.voz.hogar.InternetActivity")) } catch (_: ActivityNotFoundException) { startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) }
}
