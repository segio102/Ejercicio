package mx.ultron.voz

import android.app.Activity
import android.app.TimePickerDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Ajustes > APAGADO PROGRAMADO */
class ApagadoAjustes(private val a: Activity, private val caja: LinearLayout) {
    private val dp = a.resources.displayMetrics.density

    fun pintar() {
        caja.removeAllViews()
        val (hh, mm) = Apagado.horaDe(Ajustes.apagadoHora) ?: (23 to 0)
        fun txt(t: String, color: String = "#AAAAAA", tam: Float = 14f) = TextView(a).apply {
            text = t; setTextColor(Color.parseColor(color)); textSize = tam; setPadding(0, (8 * dp).toInt(), 0, 0)
        }.also { caja.addView(it) }
        fun boton(t: String, click: () -> Unit) = Button(a).apply {
            text = t; setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#330000"))
            setOnClickListener { click() }
        }.also { caja.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (56 * dp).toInt())) }

        caja.addView(Switch(a).apply {
            text = "Apagado programado"; setTextColor(Color.WHITE); textSize = 16f
            minHeight = (48 * dp).toInt(); isChecked = Ajustes.apagadoActivo
            setOnCheckedChangeListener { _, on ->
                if (on) { val c = Apagado.programar(a, hh, mm, Ajustes.apagadoRepetir); aviso("Te apago el cel ${FechaVoz.decirCuando(c)}.") }
                else Apagado.cancelar(a)
                pintar()
            }
        })
        txt(Apagado.descripcion()?.let { "⏻ Activo: $it." } ?: "Apagado.", "#FFFFFF", 15f)

        boton("Hora: ${Apagado.bonita(hh, mm)}") {
            TimePickerDialog(a, { _, h, m ->
                Ajustes.apagadoHora = Apagado.hhmm(h, m)
                if (Ajustes.apagadoActivo) Apagado.programar(a, h, m, Ajustes.apagadoRepetir)
                pintar()
            }, hh, mm, false).show()
        }

        txt("Repetir:", "#FFFFFF", 15f)
        val grupo = RadioGroup(a)
        listOf(Apagado.HOY to "Hoy", Apagado.DIARIO to "Todos los días", Apagado.LUNVIE to "Lun-Vie").forEachIndexed { i, (clave, nombre) ->
            grupo.addView(RadioButton(a).apply {
                id = 9100 + i; text = nombre; setTextColor(Color.WHITE)
                buttonTintList = ColorStateList.valueOf(Color.parseColor("#FF5555"))
                isChecked = Ajustes.apagadoRepetir == clave
                setOnClickListener {
                    Ajustes.apagadoRepetir = clave
                    if (Ajustes.apagadoActivo) Apagado.programar(a, hh, mm, clave)
                    pintar()
                }
            })
        }
        caja.addView(grupo)

        boton("Probar ahora (abre el menú de apagar)") { Apagado.abrirMenuYApagar(a, picar = false) }
        txt((if (UltronAccessibilityService.activo(a)) "✓ " else "✗ ") +
            "Para que ULTRON pueda picarle a Apagar solo, prende ULTRON ver y usar el cel en Accesibilidad.", "#CCCCCC")
        txt("5 minutos antes te aviso. Si tu cel pide confirmar, te dejo el botón para que tú le des el último toque.")
    }

    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()
}
