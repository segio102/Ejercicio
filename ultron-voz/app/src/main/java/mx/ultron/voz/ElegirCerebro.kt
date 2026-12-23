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

/** Los 3 cerebros de ULTRON CODE: LIGERO, MEDIANO y COMPLETO. Si ya lo tienes lo usa; si no, lo baja. [alCambiar] = vuelve a pintar tu pantalla. */
class ElegirCerebro(private val a: Activity, private val alCambiar: () -> Unit) {
    companion object {
        val TODOS = listOf(Qwen.Q15, Qwen.Q4, Qwen.Q7)
        fun letrero(a: Activity, q: Qwen) = "${q.apodo.uppercase()} ${q.corto} · ${q.pesa}" + (if (Cerebro7B.activo(a) == q) " · lo estás usando" else if (q.instalado(a)) " · ya lo tienes" else "") + "\n" + q.para
        /** El que te conviene va en rojo fuerte */
        fun color(a: Activity, q: Qwen) = if (q == Cerebro7B.recomendado(a)) "#FF1A1A" else "#550000"
    }

    fun mostrar() {
        val dp = a.resources.displayMetrics.density
        val l = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding((20 * dp).toInt(), (12 * dp).toInt(), (20 * dp).toInt(), 0) }
        val d = AlertDialog.Builder(a).setTitle("Cerebros de ULTRON CODE").setView(ScrollView(a).apply { addView(l) }).setNegativeButton("Ahorita no", null).create()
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
            no == Cerebro7B.noPuede(q) -> AlertDialog.Builder(a).setMessage(no).setPositiveButton("Bajar el ligero") { _, _ -> tomar(Qwen.Q15) }.setNegativeButton("Ahorita no", null).show()
            no != null -> decir(no)
            Cerebro7B.justo(a, q) && q.temporal(a).length() == 0L -> AlertDialog.Builder(a).setMessage("Tu cel tiene ${Cerebro7B.gb(a)} GB: el ${q.apodo} le queda justo. Para usarlo vas a tener que cerrar tus otras apps, compa.")
                .setPositiveButton("Bajar el ${q.apodo}") { _, _ -> conRed(q) }.setNegativeButton("Mejor el ${mejor.apodo}") { _, _ -> tomar(mejor) }.show()
            else -> conRed(q)
        }
    }

    private fun tomar(q: Qwen) = if (q.instalado(a)) usar(q) else conRed(q)
    private fun usar(q: Qwen) {
        if (ChatLocal.parcial != null) { Toast.makeText(a, "Espera a que acabe, o párame primero.", Toast.LENGTH_SHORT).show(); return }
        Cerebro7B.usar(q)
        Toast.makeText(a, "Listo, compa. Ya uso el cerebro ${q.apodo}.", Toast.LENGTH_LONG).show()
        alCambiar()
    }
    private fun conRed(q: Qwen) {
        if (Descarga7B.enDatos(a)) AlertDialog.Builder(a).setTitle("Estás con tus datos").setMessage("El cerebro pesa ${q.pesa}. ¿Espero a que tengas WiFi?")
            .setPositiveButton("Esperar WiFi") { _, _ -> ya(q) }.setNegativeButton("Usar mis datos") { _, _ -> Ajustes.datos7B = true; ya(q) }.show()
        else ya(q)
    }
    private fun ya(q: Qwen) {
        val no = Descarga7B.empezar(a, q)
        if (no != null) decir(no) else if (Descarga7B.paso(a) != Paso.LISTO) Toast.makeText(a, "Va, compa. Bajando el cerebro ${q.apodo}. Te aviso cuando esté.", Toast.LENGTH_LONG).show()
        alCambiar()
    }
    private fun decir(t: String) { AlertDialog.Builder(a).setMessage(t).setPositiveButton("Va", null).show() }
}
