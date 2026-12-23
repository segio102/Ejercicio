package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import mx.ultron.voz.Descarga7B.Paso

/** Los 3 cerebros de ULTRON CODE: LIGERO, MEDIANO y COMPLETO. Si instalado lo usa; si no, lo baja. [alCambiar] = vuelve a pintar tu pantalla. */
class ElegirCerebro(private val a: Activity, private val alCambiar: () -> Unit) {
    companion object {
        val TODOS = listOf(Qwen.Q15, Qwen.Q4, Qwen.Q7)
        fun letrero(a: Activity, q: Qwen) = "${q.apodo.uppercase()} ${q.corto} · ${q.pesa}" + (if (Cerebro7B.activo(a) == q) " · en uso" else if (q.instalado(a)) " · instalado" else "") + "\n" + q.para
        /** El que te conviene va en rojo fuerte */
        fun color(a: Activity, q: Qwen) = if (q == Cerebro7B.recomendado(a)) "#FF1A1A" else "#550000"
    }

    fun mostrar() {
        val dp = a.resources.displayMetrics.density
        val l = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding((20 * dp).toInt(), (12 * dp).toInt(), (20 * dp).toInt(), 0) }
        val d = AlertDialog.Builder(a).setTitle("Cerebros de ULTRON CODE").setView(ScrollView(a).apply { addView(l) }).setNegativeButton("Ahora no", null).create()
        for (q in TODOS) l.addView(Button(a).apply {
            text = letrero(a, q); isAllCaps = false; setTextColor(0xFFFFFFFF.toInt()); textSize = 15f
            backgroundTintList = ColorStateList.valueOf(android.graphics.Color.parseColor(color(a, q)))
            setOnClickListener { d.dismiss(); picar(q) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = (10 * dp).toInt() })
        l.addView(TextView(a).apply { text = Cerebro7B.consejo(a); textSize = 15f; gravity = android.view.Gravity.CENTER })
        d.show()
    }

    /** Un botón de cerebro: primero revisa la RAM, luego que no se gaste tus datos sin preguntar */
    fun picar(q: Qwen) {
        val no = Cerebro7B.porQueNo(a, q)
        val mejor = Cerebro7B.recomendado(a)
        when {
            q.instalado(a) -> usar(q)
            no == Cerebro7B.noPuede(q) -> AlertDialog.Builder(a).setMessage(no).setPositiveButton("Descargar el ligero") { _, _ -> tomar(Qwen.Q15) }.setNegativeButton("Ahora no", null).show()
            no != null -> decir(no)
            Cerebro7B.justo(a, q) && q.temporal(a).length() == 0L -> AlertDialog.Builder(a).setMessage("Tu celular tiene ${Cerebro7B.gb(a)} GB de RAM: el ${q.apodo} funciona al límite. Para usarlo hay que cerrar las otras apps.")
                .setPositiveButton("Descargar el ${q.apodo}") { _, _ -> conRed(q) }.setNegativeButton("Usar el ${mejor.apodo}") { _, _ -> tomar(mejor) }.show()
            else -> conRed(q)
        }
    }

    private fun tomar(q: Qwen) = if (q.instalado(a)) usar(q) else conRed(q)
    private fun usar(q: Qwen) {
        if (ChatLocal.parcial != null) { Toast.makeText(a, "Espera a que termine o detén la respuesta.", Toast.LENGTH_SHORT).show(); return }
        Cerebro7B.usar(q)
        Toast.makeText(a, "Cerebro ${q.apodo} activado.", Toast.LENGTH_LONG).show()
        alCambiar()
    }
    private fun conRed(q: Qwen) {
        if (Descarga7B.enDatos(a)) AlertDialog.Builder(a).setTitle("Conexión con datos móviles").setMessage("El cerebro pesa ${q.pesa}. ¿Esperar a tener WiFi?")
            .setPositiveButton("Esperar WiFi") { _, _ -> ya(q) }.setNegativeButton("Usar mis datos") { _, _ -> Ajustes.datos7B = true; ya(q) }.show()
        else ya(q)
    }
    private fun ya(q: Qwen) {
        val no = Descarga7B.empezar(a, q)
        if (no != null) decir(no) else if (Descarga7B.paso(a) != Paso.LISTO) Toast.makeText(a, "Descargando el cerebro ${q.apodo}. Recibirás un aviso al terminar.", Toast.LENGTH_LONG).show()
        alCambiar()
    }
    private fun decir(t: String) { AlertDialog.Builder(a).setMessage(t).setPositiveButton("Aceptar", null).show() }
}
