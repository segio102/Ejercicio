package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** Ajustes > APPS PERMITIDAS: un switch por app, y agregar las que quieras */
class AppsAjustes(private val a: Activity, private val caja: LinearLayout, private val alCambiar: () -> Unit) {
    private val dp = a.resources.displayMetrics.density
    private val nombres = mapOf("whatsapp" to "WhatsApp", "spotify" to "Spotify", "youtube" to "YouTube", "chrome" to "Chrome (navegador)",
        "camara" to "Cámara", "galeria" to "Galería", "llamadas" to "Llamadas", "mensajes" to "Mensajes", "instagram" to "Instagram",
        "tiktok" to "TikTok", "facebook" to "Facebook", "banco" to "Bancos (nunca)", "configuracion" to "Configuración (nunca)")

    fun pintar() {
        caja.removeAllViews()
        fun interruptor(t: String, si: Boolean, se: Boolean, cambiar: (Boolean) -> Unit) = caja.addView(Switch(a).apply {
            text = t; textSize = 16f; minHeight = (48 * dp).toInt(); isChecked = si; isEnabled = se
            setTextColor(Color.parseColor(if (se) "#FFFFFF" else "#777777"))
            setOnCheckedChangeListener { _, on -> cambiar(on) }
        })
        caja.addView(TextView(a).apply {
            text = "ULTRON solo abre las activadas. Si no está aquí, no la abre."
            setTextColor(Color.parseColor("#AAAAAA")); textSize = 14f; setPadding(0, (8 * dp).toInt(), 0, 0)
        })
        for (clave in UltronAppPermissions.allowedApps.keys)
            interruptor(nombres[clave] ?: clave, UltronAppPermissions.canOpen(clave), clave !in UltronAppPermissions.NUNCA) {
                UltronAppPermissions.poner(clave, it); alCambiar()
            }
        // Las que tú agregaste: apagarla la quita de la lista
        for ((pkg, nombre) in UltronAppPermissions.agregadas())
            interruptor(nombre, true, true) { UltronAppPermissions.quitar(pkg); caja.post { pintar() } }
        caja.addView(Button(a).apply {
            text = "Agregar otra app"; setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#330000"))
            setOnClickListener { elegir() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (56 * dp).toInt()))
    }

    private fun elegir() {
        val l = UltronAppPermissions.porAgregar(a)
        AlertDialog.Builder(a).setTitle("¿Cuál puede abrir ULTRON?")
            .setItems(l.map { it.second }.toTypedArray()) { _, k -> UltronAppPermissions.agregar(a, l[k].first); pintar() }
            .setNegativeButton("Cancelar", null).show()
    }
}
