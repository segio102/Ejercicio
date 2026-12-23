package mx.ultron.voz

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Ajustes > CÓMO HABLA y Ajustes > AVISOS */
class HablaAjustes(private val a: Activity, private val habla: LinearLayout, private val avisos: LinearLayout) {
    private val dp = a.resources.displayMetrics.density

    private fun txt(c: LinearLayout, t: String, tam: Float = 16f, color: String = "#FFFFFF") = TextView(a).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); setPadding(0, (10 * dp).toInt(), 0, 0)
    }.also { c.addView(it) }

    fun pintar() {
        habla.removeAllViews()
        val nombres = listOf("Mínima (0.2)", "Normal (0.7)", "Máxima (1.0): habla relajado y con bromas")
        val t = txt(habla, "Creatividad: ${nombres[Ajustes.creatividad]}")
        habla.addView(SeekBar(a).apply {
            max = 2; progress = Ajustes.creatividad; minimumHeight = (48 * dp).toInt()
            progressTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A")); thumbTintList = progressTintList
            contentDescription = "Creatividad"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, n: Int, mio: Boolean) { Ajustes.creatividad = n; t.text = "Creatividad: ${nombres[n]}" }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (Oido.faltaPaquete) txt(habla, "⚠️ Tu celular no tiene el español para escuchar sin internet, así que Google convierte tu voz a texto en línea. " +
            "Para que eso no salga del celular: Ajustes del celular > Idioma > Reconocimiento de voz de Google > Sin conexión > Español (México).", 14f, "#FFB74D")

        avisos.removeAllViews()
        avisos.addView(Switch(a).apply {
            text = "ULTRON puede mandarme notificaciones"; textSize = 16f; setTextColor(Color.WHITE); minHeight = (52 * dp).toInt(); isChecked = Ajustes.notificaciones
            val rojo = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Color.parseColor("#FF1A1A"), Color.parseColor("#888888")))
            thumbTintList = rojo; trackTintList = rojo
            setOnCheckedChangeListener { _, on -> Ajustes.notificaciones = on; if (on) pedir() }
        })
        txt(avisos, "Dile \"avísame a las 8 que tome agua\" o \"recuérdame en 10 minutos que saque la basura\". Te avisa aunque esté cerrado, con la voz de Gojo si hay internet. " +
            "Las alarmas y timers suenan siempre.", 14f, "#AAAAAA")
        avisos.addView(Button(a).apply {
            text = "Probar aviso"; setTextColor(Color.WHITE); backgroundTintList = ColorStateList.valueOf(Color.parseColor("#330000"))
            setOnClickListener { probar() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (56 * dp).toInt()).apply { topMargin = (10 * dp).toInt() })
    }

    private fun pedir() { if (!Avisos.permiso(a) && Build.VERSION.SDK_INT >= 33) a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 11) }

    private fun probar() = when {
        !Ajustes.notificaciones -> aviso("Primero activa \"ULTRON puede mandarme notificaciones\".")
        !Avisos.permiso(a) -> { aviso("Da el permiso de Notificaciones y toca de nuevo."); pedir() }
        else -> {
            Tareas.cancelar(a, "prueba")
            val exacta = Tareas.programar(a, "prueba", System.currentTimeMillis() + 10_000, Avisos.PRUEBA)
            aviso("El aviso llegará en 10 segundos. Puedes salir de la app." + if (exacta) "" else " Puede tardar más: activa Alarmas exactas en PERMISOS.")
        }
    }

    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()
}
