package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Ajustes > Skills > "Vigilar a Claude": interruptor, cómo va, prueba, registro y lo que falte para que funcione */
class VigiaAjustes(private val a: Activity, private val caja: LinearLayout) {
    companion object { const val NOMBRE = "Vigilar a Claude" }
    private val dp = a.resources.displayMetrics.density

    fun pintar() {
        VigiaService.iniciar(a)              // si estaba prendida y Android la cerró, sigue
        caja.removeAllViews()
        fun txt(t: String, color: String = "#AAAAAA", tam: Float = 13f) = caja.addView(TextView(a).apply { text = t; setTextColor(Color.parseColor(color)); textSize = tam; setPadding(0, (6 * dp).toInt(), 0, 0) })
        fun boton(t: String, click: () -> Unit) = caja.addView(Button(a).apply {
            text = t; isAllCaps = false; setTextColor(Color.WHITE); backgroundTintList = ColorStateList.valueOf(Color.parseColor("#330000")); setOnClickListener { click() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (52 * dp).toInt()).apply { topMargin = (4 * dp).toInt() })

        val on = Ajustes.vigilar
        caja.addView(Switch(a).apply {
            text = NOMBRE; setTextColor(Color.WHITE); textSize = 16f; minHeight = (48 * dp).toInt(); isChecked = on
            setOnCheckedChangeListener { _, si -> if (si) Vigia.encender(a) else Vigia.apagar(a, "La apagaste"); caja.post { pintar() } }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (18 * dp).toInt() })
        txt(if (on) "✓ Prendida. ${Vigia.lineaYCuenta(a)}" else "✗ apagada" + Vigia.linea(a).let { if (it.isEmpty() || it == "La apagaste") "" else ". $it" }, "#FFFFFF", 15f)
        txt("Mientras duermes, revisa Termux cada 3 minutos. Si Claude Code se paró y pasan 5 minutos sin cambios, le escribe que siga. Si hay límite, espera a la hora en que se restablece. Máximo ${Vigilante.MAXIMO} mensajes por noche (de 12 del día a 12 del día). Nunca contesta permisos ni contraseñas por ti.")

        if (on) {
            val acc = UltronAccessibilityService.activo(a) && UltronAccessibilityService.instancia != null
            txt("Lo que necesita", "#FF5555", 15f)
            paso(::txt, Vigia.hayTermux(a), "Termux instalado")
            paso(::txt, acc, "Accesibilidad de Ultron")
            if (!acc) boton("Activar Accesibilidad") { abre(UltronAccessibilityService.intentAjustes(a), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            paso(::txt, Avisos.permiso(a), "Notificaciones")
            if (!Avisos.permiso(a)) boton("Activar notificaciones") {
                if (Build.VERSION.SDK_INT >= 33 && (!Ajustes.permisosPedidos || a.shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS))) a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 5)
                else abre(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName), Intent(Settings.ACTION_SETTINGS))
            }
            paso(::txt, Sistema.bateriaLibre(a), "Batería de Ultron sin restricciones")
            if (!Sistema.bateriaLibre(a)) boton("Quitar límite de batería a Ultron") { abre(Sistema.pantallaBateria(a), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            if (Vigia.hayTermux(a)) {
                val libre = try { a.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(Vigia.TERMUX) } catch (_: Exception) { false }
                paso(::txt, libre, "Batería de Termux sin restricciones")
                if (!libre) { txt("Android no me deja hacerlo por ti. Pica el botón, entra a Batería y escoge Sin restricciones."); boton("Abrir ajustes de Termux") { abre(Vigia.ajustesTermux(), Intent(Settings.ACTION_SETTINGS)) } }
            }
            txt("Antes de dormir: conecta el cargador. Baja la barra, abre la notificación de Termux y pica Acquire wakelock. Deja Termux al frente con Claude abierto y no bloquees el cel: la pantalla se queda prendida con poco brillo. Si se bloquea, no puedo ver ni escribir.", "#DDDDDD", 14f)
            if (Build.VERSION.SDK_INT >= 31) txt("Si en Termux sale \"signal 9\", Android cerró la sesión y a Claude con ella. Para evitarlo, ${Vigia.PROCESOS} Si no ves esas opciones: Acerca del teléfono y toca 7 veces Número de compilación.", "#DDDDDD", 14f)
            boton("Abrir Termux") { if (!Vigia.abrirTermux(a)) aviso("No pude abrir Termux. Ábrelo tú.") }
        }
        boton("Prueba ahora") { Vigia.prueba(a) }
        txt(Vigia.ultimaPrueba(a).ifEmpty { "Prueba ahora abre Termux, te dice qué ve y si puede escribir. No escribe nada." })
        boton("Ver registro") { val r = Vigia.registro(a); AlertDialog.Builder(a).setTitle("Registro de $NOMBRE").setMessage(r.ifEmpty { "Todavía no hay nada." }).setPositiveButton("Cerrar", null).show() }
        boton("Borrar registro") {
            AlertDialog.Builder(a).setMessage("¿Borro el registro?").setPositiveButton("Borrar") { _, _ -> Vigia.borrarRegistro(a); aviso("Registro borrado") }.setNegativeButton("Cancelar", null).show()
        }
        if (on && !Ajustes.verPantalla) txt("Al apagar esta skill también se apaga la Accesibilidad de Ultron. Si no quieres activarla cada noche, deja prendido el switch Ver mi pantalla.")
    }

    private fun paso(txt: (String, String, Float) -> Unit, listo: Boolean, que: String) = txt((if (listo) "✓ " else "✗ ") + que, if (listo) "#66DD66" else "#FF5555", 15f)
    private fun abre(exacta: Intent, general: Intent) { try { a.startActivity(exacta) } catch (_: Exception) { try { a.startActivity(general) } catch (_: Exception) { aviso("No pude abrir esa pantalla. Búscala en Ajustes del celular.") } } }
    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()
}
