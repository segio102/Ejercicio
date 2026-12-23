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

/** En la pantalla principal: el botón "Descargar Cerebro Local", cómo va la descarga y el switch Online / Local */
class Panel7B(private val a: Activity) {
    private val boton = a.findViewById<Button>(R.id.btnDescargar7B)
    private val caja = a.findViewById<View>(R.id.caja7B)
    private val barra = a.findViewById<ProgressBar>(R.id.barra7B)
    private val texto = a.findViewById<TextView>(R.id.texto7B)
    private val pausa = a.findViewById<Button>(R.id.btnPausar7B)
    private val sw = a.findViewById<Switch>(R.id.swModo)
    private var visto: Paso? = null
    private val relojR = Runnable { pintar() }

    init {
        boton.setOnClickListener { picar() }
        pausa.setOnClickListener { if (Descarga7B.paso(a) == Paso.PAUSADA || Descarga7B.paso(a) == Paso.FALLO) picar() else { Descarga7B.pausar(); pintar() } }
        a.findViewById<Button>(R.id.btnCancelar7B).setOnClickListener {
            AlertDialog.Builder(a).setTitle("¿Cancelar la descarga?").setMessage("Se borra lo que ya bajó. Si solo quieres parar un rato, usa Pausar.")
                .setPositiveButton("Borrar") { _, _ -> Descarga7B.cancelar(a); pintar() }.setNegativeButton("No", null).show()
        }
        sw.setOnCheckedChangeListener { _, local ->
            if (!local) return@setOnCheckedChangeListener
            if (ChatLocal.abrir(a) != Sistema.ABIERTA) { sw.isChecked = false; Toast.makeText(a, Cerebro7B.PRIMERO, Toast.LENGTH_LONG).show() }
        }
    }

    /** "Descargar Cerebro Local": revisa que quepa y que no se gaste tus datos sin preguntar */
    fun picar() {
        val no = Cerebro7B.porQueNo()
        when {
            no != null -> decir(no)
            Cerebro7B.ramCorta(a) && Descarga7B.paso(a) == Paso.NADA -> AlertDialog.Builder(a).setTitle("Tu cel tiene ${ModeloCerebro.decirPeso(Cerebro7B.ram(a))} de RAM de verdad")
                .setMessage("El cerebro local ocupa un cel de 8 GB. Con menos se traba o Android lo cierra.").setPositiveButton("Bajarlo de todos modos") { _, _ -> conRed() }.setNegativeButton("Mejor no", null).show()
            else -> conRed()
        }
    }

    private fun conRed() {
        if (Descarga7B.enDatos(a)) AlertDialog.Builder(a).setTitle("Estás con tus datos").setMessage("El cerebro pesa ${ModeloCerebro.decirPeso(Cerebro7B.BYTES)}. ¿Espero a que tengas WiFi?")
            .setPositiveButton("Esperar WiFi") { _, _ -> ya() }.setNegativeButton("Usar mis datos") { _, _ -> Ajustes.datos7B = true; ya() }.show()
        else ya()
    }
    private fun ya() { Descarga7B.empezar(a)?.let { decir(it) }; pintar() }
    private fun decir(t: String) { AlertDialog.Builder(a).setMessage(t).setPositiveButton("Va", null).show() }

    fun pintar() {
        boton.removeCallbacks(relojR)
        val p = Descarga7B.paso(a)
        if (sw.isChecked) sw.isChecked = false      // aquí siempre es Online; Local es la otra pantalla
        boton.visibility = if (p == Paso.NADA) View.VISIBLE else View.GONE
        caja.visibility = if (p == Paso.NADA || p == Paso.LISTO) View.GONE else View.VISIBLE
        if (p != Paso.NADA && p != Paso.LISTO) {
            barra.progress = Descarga7B.pct(a)
            texto.text = Descarga7B.texto(a)
            pausa.text = when (p) { Paso.PAUSADA -> "Seguir"; Paso.FALLO -> "Intentar otra vez"; else -> "Pausar" }
            if (Sistema.appVisible) boton.postDelayed(relojR, 1000)
        }
        if (visto != null && visto != Paso.LISTO && p == Paso.LISTO) Toast.makeText(a, "Listo, compa. Pícale al switch para usar tu cerebro local.", Toast.LENGTH_LONG).show()
        visto = p
    }

    fun parar() = boton.removeCallbacks(relojR)
}
