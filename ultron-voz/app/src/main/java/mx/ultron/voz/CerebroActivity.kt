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

/** Panel CEREBRO: cómo va la descarga y el botón Cargar. Se descarga solo con WiFi, no picándole al título. */
class CerebroActivity : Activity() {
    private lateinit var caja: LinearLayout
    private val dp by lazy { resources.displayMetrics.density }
    private var pintado = ""
    private lateinit var estado: TextView
    private var barra: ProgressBar? = null
    private var cuanto: TextView? = null
    private val main = Handler(Looper.getMainLooper())
    private val relojR = object : Runnable { override fun run() { pintar(); main.postDelayed(this, 1000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(16), px(20), px(24)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) })
    }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; BajaCerebro.retomar(this); BajaCerebro.alVer(this); relojR.run() }
    override fun onPause() { Sistema.appVisible = false; main.removeCallbacks(relojR); super.onPause() }

    private fun px(n: Int) = (n * dp).toInt()
    private fun texto(t: String, tam: Float, color: String = "#FFFFFF", negritas: Boolean = false, arriba: Int = 8) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); if (negritas) setTypeface(null, Typeface.BOLD)
    }.also { caja.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) }) }
    private fun boton(t: String, fuerte: Boolean = true, al: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 17f; setTextColor(Color.WHITE)
        backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (fuerte) "#FF1A1A" else "#330000"))
        setOnClickListener { al(); pintar() }
    }.also { caja.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, px(if (fuerte) 60 else 52)).apply { topMargin = px(12) }) }

    /** Cada segundo. Solo vuelve a armar la pantalla si cambió de paso. */
    private fun pintar() {
        val p = BajaCerebro.paso(this)
        val e = CerebroLocal.estado
        val clave = "$p|$e|${CerebroLocal.trabajando}"
        if (clave != pintado) { pintado = clave; armar(p, e) }
        estado.text = when {
            p != Paso.LISTO -> BajaCerebro.estado(this)
            e == CerebroLocal.Estado.CARGANDO -> "Cargando..."
            e == CerebroLocal.Estado.LISTO -> "Cargado. Ya contesta sin internet."
            else -> "Descargado"
        }
        barra?.progress = BajaCerebro.pct(this)
        cuanto?.text = BajaCerebro.cuanto(this)
    }

    private fun armar(p: Paso, e: CerebroLocal.Estado) {
        caja.removeAllViews(); barra = null; cuanto = null
        texto("CEREBRO", 24f, "#FF2A2A", negritas = true, arriba = 0).letterSpacing = 0.1f
        texto("Normal", 20f, negritas = true, arriba = 14)
        texto("Contesta dentro de tu celular cuando no hay internet: para platicar, preguntas, explicar e ideas.", 16f, "#CCCCCC", arriba = 2)
        texto("Qwen2.5-7B-Instruct · 4.7 GB · se descarga una sola vez", 14f, "#999999", arriba = 4)
        estado = texto("", 20f, if (p == Paso.FALLO) "#FFB74D" else "#FFFFFF", negritas = true, arriba = 22)
        val va = p in listOf(Paso.BAJANDO, Paso.BUSCANDO_WIFI, Paso.CORTADA, Paso.PAUSADA, Paso.REVISANDO)
        if (va) {
            barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100; scaleY = 3f; progressTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A")); progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#552222"))
            }.also { caja.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, px(28)).apply { topMargin = px(10) }) }
            if (p != Paso.REVISANDO) cuanto = texto("", 15f, "#CCCCCC", arriba = 2)
        }
        // La pantalla se queda prendida mientras baja o carga
        if (p == Paso.BAJANDO || p == Paso.CORTADA || p == Paso.REVISANDO || e == CerebroLocal.Estado.CARGANDO) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        when (p) {
            Paso.BAJANDO, Paso.CORTADA -> {
                texto("No cierres ULTRON. Deja la pantalla prendida y el cargador conectado.", 15f, "#FFB74D", arriba = 10)
                boton("Pausar", false) { BajaCerebro.pausar() }; cancelar()
            }
            Paso.BUSCANDO_WIFI -> {
                texto("Conéctate al WiFi y empieza sola. Con datos móviles no se descarga.", 15f, "#FFB74D", arriba = 10)
                boton("Reconexión de WiFi y datos") { conexion() }; cancelar()
            }
            Paso.PAUSADA -> { boton("Seguir") { BajaCerebro.empezar(this) }; cancelar() }
            Paso.FALLO -> boton("Intentar de nuevo") { BajaCerebro.empezar(this) }
            Paso.NADA -> boton("Descargar") { BajaCerebro.empezar(this) }
            Paso.REVISANDO -> {}
            Paso.LISTO -> {
                val no = CerebroLocal.porQueNo(this)
                if (no != null) texto(no, 15f, "#FFB74D")
                else if (e == CerebroLocal.Estado.DORMIDO) {
                    if (CerebroLocal.pocaMemoria(this)) texto("Queda poca memoria libre. Cierra otras apps para que vaya más rápido.", 15f, "#FFB74D")
                    boton("Cargar") { CerebroLocal.cargar(this) { bien -> if (!bien) Toast.makeText(applicationContext, "No se pudo cargar. Cierra otras apps e intenta de nuevo.", Toast.LENGTH_LONG).show(); if (!isDestroyed) pintar() } }
                } else if (e == CerebroLocal.Estado.LISTO && !CerebroLocal.trabajando) boton("Apagar y liberar memoria", false) { CerebroLocal.dormir() }
                boton("Borrar cerebro", false) {
                    AlertDialog.Builder(this).setTitle("¿Borrar el cerebro?").setMessage("Se liberan 4.7 GB. Para usarlo otra vez hay que descargarlo.")
                        .setPositiveButton("Borrar") { _, _ -> Ajustes.cerebroNo = true; CerebroLocal.borrar(this); pintar() }.setNegativeButton("No", null).show()
                }
                texto("Con internet ULTRON usa tus keys. Sin internet se carga y contesta solo. En tu celular tarda más que con internet.", 15f, "#AAAAAA", arriba = 16)
            }
        }
        texto("Lo que le preguntas se queda en tu celular.", 14f, "#999999", arriba = 16)
    }

    private fun cancelar() = boton("Cancelar", false) {
        AlertDialog.Builder(this).setTitle("¿Cancelar la descarga?").setMessage("Se borra lo que llevas. Para detenerla un rato, usa Pausar.")
            .setPositiveButton("Borrar") { _, _ -> BajaCerebro.cancelar(this); pintar() }.setNegativeButton("No", null).show()
    }

    /** La pantalla Internet de ULTRON */
    private fun conexion() = try { startActivity(Intent().setClassName(this, "mx.ultron.voz.hogar.InternetActivity")) } catch (_: ActivityNotFoundException) { startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) }
}
