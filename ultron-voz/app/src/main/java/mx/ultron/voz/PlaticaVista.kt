package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast

/** El botón "Hablar con Ultron" (arriba, junto al título) y su pantalla: arriba la foto y el chat, abajo cómo va y los botones "Callar" y "Terminar plática" */
class PlaticaVista(internal val a: Activity, private val soltarMic: () -> Unit) {
    companion object {
        const val PEDIR_MIC = 21
        const val SIN_PERMISO = "No tengo permiso de usar el micrófono y así no te puedo oír. Dámelo en los permisos de ULTRON y pica Hablar con Ultron otra vez."
        private const val SIN_OIDO = "Tu celular no tiene con qué pasar tu voz a texto. Instala o activa la app de Google y pica Hablar con Ultron otra vez. Mientras, escríbeme en el chat."
        private const val GOOGLE = "com.google.android.googlequicksearchbox"
        /** Lo que se queda a la vista mientras platican */
        private val SE_QUEDAN = setOf(R.id.barraArriba, R.id.cajaFoto, R.id.scroll, R.id.panelPlatica)

        /** ¿Hay quien pase la voz a texto? Si no, dice qué hacer. También es para el 🎤 del chat. */
        fun hayOido(a: Activity): Boolean {
            if (SpeechRecognizer.isRecognitionAvailable(a)) return true
            AlertDialog.Builder(a).setTitle("No te puedo oír").setMessage(SIN_OIDO).setNegativeButton("Ahora no", null)
                .setPositiveButton("Instalar Google") { _, _ -> ver(a, "market://details?id=$GOOGLE") || ver(a, "https://play.google.com/store/apps/details?id=$GOOGLE") || run { Toast.makeText(a, "Búscala en tu tienda de apps: Google.", Toast.LENGTH_LONG).show(); true } }.show()
            return false
        }
        private fun ver(a: Activity, link: String) = try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))); true } catch (_: Exception) { false }

        /** Dijiste que no al micrófono */
        fun sinPermiso(a: Activity) {
            AlertDialog.Builder(a).setTitle("Falta el micrófono").setMessage(SIN_PERMISO).setNegativeButton("Ahora no", null)
                .setPositiveButton("Abrir permisos") { _, _ -> try { a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}"))) } catch (_: Exception) { Toast.makeText(a, "Ábrelos en los ajustes de tu celular: Apps, ULTRON, Permisos.", Toast.LENGTH_LONG).show() } }.show()
        }
    }

    private val panel = a.findViewById<View>(R.id.panelPlatica)
    private val estado = a.findViewById<TextView>(R.id.estadoPlatica)
    private val oido = a.findViewById<TextView>(R.id.oidoPlatica)
    private val callar = a.findViewById<Button>(R.id.btnCallar)
    private val hablar = a.findViewById<Button>(R.id.btnHablar)
    private val escondidos = ArrayList<View>()

    init {
        Metal.barra(panel, false)
        hablar.setOnClickListener { picar() }
        callar.setOnClickListener { Platica.callar() }
        a.findViewById<Button>(R.id.btnTerminar).setOnClickListener { Platica.terminar() }
    }

    fun picar() {
        if (Platica.activa) return
        if (Ajustes.bloqueado) { AntiRobo.mostrarBloqueo(a); return }
        if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { a.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PEDIR_MIC); return }
        if (hayOido(a)) { soltarMic(); Platica.empezar(this) }
    }

    /** Android avisa antes de regresar a esta pantalla: por eso se espera tantito */
    fun permiso(r: IntArray) { if (r.isNotEmpty()) { if (r[0] == PackageManager.PERMISSION_GRANTED) panel.postDelayed({ if (Sistema.appVisible) picar() }, 500) else sinPermiso(a) } }

    internal fun abrir() {
        a.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(panel.windowToken, 0)
        a.currentFocus?.clearFocus()
        // Lo demás se guarda para dejarle lugar al chat, y regresa igual al terminar
        val todo = panel.parent as ViewGroup
        escondidos.clear()
        for (i in 0 until todo.childCount) todo.getChildAt(i).let { if (it.id !in SE_QUEDAN && it.visibility == View.VISIBLE) { escondidos.add(it); it.visibility = View.GONE } }
        hablar.visibility = View.INVISIBLE      // está arriba, con el título: guarda su lugar
        panel.visibility = View.VISIBLE
        panel.keepScreenOn = true      // si se apaga la pantalla, se corta la plática
        pintar()
        Historial.repintar()      // y el chat baja hasta lo último
    }

    internal fun cerrar() {
        panel.keepScreenOn = false
        panel.visibility = View.GONE
        for (v in escondidos) v.visibility = View.VISIBLE
        escondidos.clear()
        hablar.visibility = View.VISIBLE
        Historial.repintar()
    }

    internal fun pintar() {
        val r = Platica.reglas
        val (t, color, abajo) = when (r.estado) {
            PlaticaReglas.Estado.ESCUCHO -> if (r.micAbierto) Triple("Te escucho", "#66DD66", r.oido.ifEmpty { "Habla normal, yo me doy cuenta cuando acabas." }) else Triple("Un momento…", "#CCCCCC", "Abriendo el micrófono.")
            PlaticaReglas.Estado.PIENSO -> Triple("Pensando…", "#FFC107", "Si ya no lo quieres, pica Callar.")
            else -> if (r.repite) Triple("Otra vez", "#FFC107", Platica.NO_TE_OI) else Triple("Hablando", "#FF5A4A", "Pica Callar para hablar tú.")
        }
        estado.text = t; estado.setTextColor(Color.parseColor(color))
        oido.text = abajo
        callar.isEnabled = r.estado != PlaticaReglas.Estado.ESCUCHO
        callar.setTextColor(Color.parseColor(if (callar.isEnabled) "#FFFFFF" else "#8A8A8A"))
    }
}
