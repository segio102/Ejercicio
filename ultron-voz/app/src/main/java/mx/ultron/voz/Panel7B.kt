package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import mx.ultron.voz.Descarga7B.Paso

/** En la pantalla principal: "Descargar ULTRON CODE" (abre CEREBRO LIGERO y CEREBRO COMPLETO), cómo va la descarga y el switch ULTRON / ULTRON CODE */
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
            AlertDialog.Builder(a).setTitle("¿Cancelar la descarga?").setMessage("Se borra lo que ya bajó. Si solo quieres parar un rato, usa Pausar.")
                .setPositiveButton("Borrar") { _, _ -> Descarga7B.cancelar(a); pintar() }.setNegativeButton("No", null).show()
        }
        sw.setOnCheckedChangeListener { _, local ->
            if (!local) return@setOnCheckedChangeListener
            if (ChatLocal.abrir(a) != Sistema.ABIERTA) { sw.isChecked = false; Toast.makeText(a, Cerebro7B.PRIMERO, Toast.LENGTH_LONG).show() }
        }
    }

    companion object {
        /** Lo que va abajo de los dos botones */
        fun detalle(a: Activity) = "${Cerebro7B.consejo(a)}\nLigero: Qwen ${Cerebro7B.ligero(a).corto}, ${Cerebro7B.ligero(a).pesa} · Completo: Qwen 7B, ${Qwen.Q7.pesa}"
    }

    /** Los dos botones de la skill ultron-gama-baja. El que te conviene va en rojo fuerte. */
    private fun elegir() {
        val dp = a.resources.displayMetrics.density
        val l = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding((20 * dp).toInt(), (12 * dp).toInt(), (20 * dp).toInt(), 0) }
        val d = AlertDialog.Builder(a).setTitle("Descargar ULTRON CODE").setView(ScrollView(a).apply { addView(l) }).setNegativeButton("Ahorita no", null).create()
        fun uno(t: String, q: Qwen) = l.addView(Button(a).apply {
            text = t; isAllCaps = false; setTextColor(0xFFFFFFFF.toInt()); textSize = 15f
            backgroundTintList = ColorStateList.valueOf(if (q == Cerebro7B.recomendado(a)) 0xFFFF1A1A.toInt() else 0xFF550000.toInt())
            setOnClickListener { d.dismiss(); picar(q) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (64 * dp).toInt()).apply { bottomMargin = (10 * dp).toInt() })
        uno("CEREBRO LIGERO\n(Para gama baja)", Cerebro7B.ligero(a))
        uno("CEREBRO COMPLETO\n(Para gama media / alta)", Qwen.Q7)
        l.addView(TextView(a).apply { text = detalle(a); textSize = 15f; gravity = android.view.Gravity.CENTER })
        d.show()
    }

    /** Un botón de cerebro: primero revisa la RAM, luego que no se gaste tus datos sin preguntar */
    fun picar(q: Qwen) {
        val no = Cerebro7B.porQueNo(a, q)
        val ligero = Cerebro7B.ligero(a)
        when {
            no == Cerebro7B.NO_AGUANTA -> AlertDialog.Builder(a).setMessage(no).setPositiveButton("Bajar el ligero") { _, _ -> conRed(ligero) }.setNegativeButton("Ahorita no", null).show()
            no != null -> decir(no)
            q == Qwen.Q7 && Cerebro7B.recomendado(a).ligero && Descarga7B.paso(a) == Paso.NADA -> AlertDialog.Builder(a).setMessage("Tu cel tiene ${Cerebro7B.gb(a)} GB: el completo le queda justo. Para usarlo vas a tener que cerrar tus otras apps, compa.")
                .setPositiveButton("Bajar el completo") { _, _ -> conRed(q) }.setNegativeButton("Mejor el ligero") { _, _ -> conRed(ligero) }.show()
            else -> conRed(q)
        }
    }

    private fun conRed(q: Qwen) {
        if (Descarga7B.enDatos(a)) AlertDialog.Builder(a).setTitle("Estás con tus datos").setMessage("El cerebro pesa ${ModeloCerebro.decirPeso(q.bytes)}. ¿Espero a que tengas WiFi?")
            .setPositiveButton("Esperar WiFi") { _, _ -> ya(q) }.setNegativeButton("Usar mis datos") { _, _ -> Ajustes.datos7B = true; ya(q) }.show()
        else ya(q)
    }
    private fun ya(q: Qwen) { Descarga7B.empezar(a, q)?.let { decir(it) }; pintar() }
    private fun decir(t: String) { AlertDialog.Builder(a).setMessage(t).setPositiveButton("Va", null).show() }

    fun pintar() {
        boton.removeCallbacks(relojR)
        val p = Descarga7B.paso(a)
        if (sw.isChecked) sw.isChecked = false      // aquí siempre es ULTRON; ULTRON CODE es la otra pantalla
        boton.visibility = if (p == Paso.NADA) View.VISIBLE else View.GONE
        caja.visibility = if (p == Paso.NADA || p == Paso.LISTO) View.GONE else View.VISIBLE
        if (p != Paso.NADA && p != Paso.LISTO) {
            barra.progress = Descarga7B.pct(a)
            texto.text = Descarga7B.texto(a)
            pausa.text = when (p) { Paso.PAUSADA -> "Seguir"; Paso.FALLO -> "Intentar otra vez"; else -> "Pausar" }
            if (Sistema.appVisible) boton.postDelayed(relojR, 1000)
        }
        if (visto != null && visto != Paso.LISTO && p == Paso.LISTO) Toast.makeText(a, "Listo, compa. Pícale al switch para usar ULTRON CODE.", Toast.LENGTH_LONG).show()
        visto = p
    }

    fun parar() = boton.removeCallbacks(relojR)
}
