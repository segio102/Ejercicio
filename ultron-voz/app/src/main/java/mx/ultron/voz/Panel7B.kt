package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import mx.ultron.voz.Descarga7B.Paso

/** En la pantalla principal: "Descargar ULTRON CODE" (abre los 3 cerebros), cómo va la descarga y el switch ULTRON / ULTRON CODE */
class Panel7B(private val a: Activity) {
    private val boton = a.findViewById<Button>(R.id.btnDescargarCode)
    private val caja = a.findViewById<View>(R.id.caja7B)
    private val barra = a.findViewById<ProgressBar>(R.id.barra7B)
    private val texto = a.findViewById<TextView>(R.id.texto7B)
    private val pausa = a.findViewById<Button>(R.id.btnPausar7B)
    private val sw = a.findViewById<Switch>(R.id.swModo)
    private var visto: Paso? = null
    private val relojR = Runnable { pintar() }

    init {
        boton.setOnClickListener { elegir() }
        pausa.setOnClickListener { if (Descarga7B.paso(a) == Paso.PAUSADA || Descarga7B.paso(a) == Paso.FALLO) picar(Descarga7B.cual()) else { Descarga7B.pausar(); pintar() } }
        a.findViewById<Button>(R.id.btnCancelar7B).setOnClickListener {
            AlertDialog.Builder(a).setTitle("¿Cancelar la descarga?").setMessage("Se borrará lo descargado. Para detenerla solo un momento, usa Pausar.")
                .setPositiveButton("Borrar") { _, _ -> Descarga7B.cancelar(a); pintar() }.setNegativeButton("No", null).show()
        }
        sw.setOnCheckedChangeListener { _, local ->
            if (!local) return@setOnCheckedChangeListener
            if (ChatLocal.abrir(a) != Sistema.ABIERTA) { sw.isChecked = false; Toast.makeText(a, Cerebro7B.PRIMERO, Toast.LENGTH_LONG).show() }
        }
    }

    private fun elegir() = ElegirCerebro(a) { pintar() }.mostrar()
    /** Un cerebro, sin pasar por la lista */
    fun picar(q: Qwen) = ElegirCerebro(a) { pintar() }.picar(q)

    fun pintar() {
        boton.removeCallbacks(relojR)
        val p = Descarga7B.paso(a)
        if (sw.isChecked) sw.isChecked = false      // aquí siempre es ULTRON; ULTRON CODE es la otra pantalla
        // Con otro cerebro puesto, aquí mismo está el que le conviene a tu cel
        val falta = p == Paso.LISTO && !Cerebro7B.recomendado(a).instalado(a)
        Nvidia.verDescarga(boton, if (p == Paso.NADA || falta) View.VISIBLE else View.GONE)
        boton.text = if (falta) "Cambiar cerebro de ULTRON CODE" else "Descargar ULTRON CODE"
        caja.visibility = if (p == Paso.NADA || p == Paso.LISTO) View.GONE else View.VISIBLE
        if (p != Paso.NADA && p != Paso.LISTO) {
            barra.progress = Descarga7B.pct(a)
            texto.text = Descarga7B.texto(a)
            pausa.text = when (p) { Paso.PAUSADA -> "Seguir"; Paso.FALLO -> "Intentar de nuevo"; else -> "Pausar" }
            if (Sistema.appVisible) boton.postDelayed(relojR, 1000)
        }
        if (visto != null && visto != Paso.LISTO && p == Paso.LISTO) Toast.makeText(a, "Descarga completa. Usa el switch para activar ULTRON CODE.", Toast.LENGTH_LONG).show()
        visto = p
    }

    fun parar() = boton.removeCallbacks(relojR)
}
