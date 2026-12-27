package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * El puntito sobre la foto: verde = todo bien, amarillo = jala a medias, rojo = no puede trabajar.
 * Al tocarlo dice qué tiene el cerebro, la accesibilidad y el segundo plano, cada uno con su botón para arreglarlo.
 * Solo mira lo que ya está guardado en el cel: no gasta internet ni se queda dando vueltas. No dice modelos ni códigos: eso está en Ajustes > KEYS.
 */
class Semaforo(private val a: Activity, private val pideMic: () -> Unit) {
    enum class Luz(val color: String) { VERDE("#3DFF8C"), AMARILLO("#FFC107"), ROJO("#FF1A1A"), GRIS("#888888") }
    class Renglon(val que: String, val luz: Luz, val dice: String, val boton: String = "", val arreglar: () -> Unit = {})

    private val dp = a.resources.displayMetrics.density
    private fun px(n: Int) = (n * dp).toInt()
    private val punto = View(a)
    private val toca = FrameLayout(a)
    private var desde = 0L
    private var dialogo: AlertDialog? = null
    private var visible = false
    private val pintarR = Runnable { if (visible) pintar() }

    init {
        val foto = a.findViewById<FrameLayout>(R.id.cajaFoto)
        // Sin la fila de TV, el botón de ahorro va en esa esquina: el puntito queda a su lado
        val junto = foto.findViewWithTag<View>("ahorro") != null
        toca.tag = "semaforo"
        toca.addView(punto, FrameLayout.LayoutParams(px(12), px(12)).apply { leftMargin = px(if (junto) 4 else 10); topMargin = px(10) })
        toca.setOnClickListener { abrir() }
        foto.addView(toca, FrameLayout.LayoutParams(px(if (junto) 34 else 48), px(48), Gravity.TOP or Gravity.START).apply { marginStart = px(if (junto) 98 else 0) })
    }

    // ================= Cuándo se revisa =================
    private var habia: Boolean? = null
    private val red = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) {
            val hay = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (hay != habia) { habia = hay; pronto() }      // la señal cambia a cada rato: solo importa si hay o no
        }
        override fun onLost(n: Network) { habia = false; pronto() }
    }
    fun alVolver() {
        visible = true; desde = SystemClock.elapsedRealtime(); habia = null
        try { a.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(red) } catch (_: Exception) { }
        pintar()
        pronto()      // para entonces los servicios ya prendieron, o de plano no
    }
    fun alSalir() {
        visible = false
        toca.removeCallbacks(pintarR)
        try { a.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(red) } catch (_: Exception) { }
    }
    fun cerrar() { dialogo?.dismiss(); dialogo = null }
    /** Cambió algo: se revisa una vez, aunque avisen muchas */
    fun pronto() { toca.removeCallbacks(pintarR); toca.postDelayed(pintarR, if (arrancando()) desde + ARRANCA + 200 - SystemClock.elapsedRealtime() else 300) }
    /** Los servicios tardan un momento en prender: mientras, no se dan por muertos */
    private fun arrancando() = SystemClock.elapsedRealtime() - desde < ARRANCA

    // ================= Qué tiene =================
    private fun conCerebro() = Nvidia.hay || GroqTurbo.prendido || Gemini.hay || Servidor.hay
    fun renglones(): List<Renglon> = listOf(cerebro(), accesibilidad(), segundoPlano())

    private fun cerebro(): Renglon {
        val keys: () -> Unit = { Fallas.keys(a) }
        val delCel = CerebroLocal.puede(a)
        return when {
            !conCerebro() && !delCel -> Renglon("Cerebro", Luz.ROJO, "Me falta una key para pensar. Es gratis.", "Poner mi key", keys)
            !hayInternet(a) -> Renglon("Cerebro", Luz.AMARILLO, if (delCel) "No hay internet. Te contesto con el cerebro del cel." else "No hay internet. Revisa tu WiFi o tus datos.", "Abrir internet") { abre(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            Fallas.tuya() -> Renglon("Cerebro", Luz.AMARILLO, "Una de tus keys falló. Pruébala en Ajustes.", "Revisar mis keys", keys)
            Nvidia.hay && Nvidia.turnan().isEmpty() -> Renglon("Cerebro", Luz.AMARILLO, "El principal está descansando. Mientras te contesto con otra de tus keys.", "Revisar mis keys", keys)
            else -> Renglon("Cerebro", Luz.VERDE, "Bien, listo para contestarte.")
        }
    }

    private fun accesibilidad(): Renglon {
        val abrir = { Ajustes.verPantalla = true; abre(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        return when {
            !UltronAccessibilityService.activo(a) -> Renglon("Accesibilidad", Luz.GRIS, "Apagada. Préndela si quieres que toque, escriba y lea tu pantalla.", "Prender accesibilidad", abrir)
            UltronAccessibilityService.instancia == null && !arrancando() -> Renglon("Accesibilidad", Luz.ROJO, "Está prendida, pero Android la paró. Apágala y préndela otra vez.", "Abrir accesibilidad", abrir)
            else -> Renglon("Accesibilidad", Luz.VERDE, "Bien, prendida.")
        }
    }

    private fun segundoPlano(): Renglon {
        val libre = Sistema.bateriaLibre(a)
        return when {
            a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> Renglon("Segundo plano", Luz.GRIS, "No te escucho de lejos: falta el permiso del micrófono.", "Dar permiso", pideMic)
            !Ajustes.segundoPlano -> Renglon("Segundo plano", Luz.GRIS, "Apagado. Préndelo si quieres llamarme de lejos. Gasta más batería.", "Prender", ::prender)
            EscuchaService.instancia == null && !arrancando() -> Renglon("Segundo plano", Luz.ROJO, "Está prendido, pero Android lo paró.", "Prender otra vez", ::prender)
            !libre -> Renglon("Segundo plano", Luz.VERDE, "Prendido, pero Android me puede cerrar para ahorrar batería.", "Quitar restricción") {
                @Suppress("BatteryLife")
                abre(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}")), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
            }
            else -> Renglon("Segundo plano", Luz.VERDE, "Bien, prendido.")
        }
    }
    private fun prender() {
        Ajustes.segundoPlano = true; Ajustes.escuchaActiva = true
        EscuchaService.iniciar(a)
        desde = SystemClock.elapsedRealtime(); pronto()
    }
    private fun abre(vararg i: Intent) {
        for (x in i) try { a.startActivity(x); return } catch (_: Exception) { }
        Toast.makeText(a, "No se pudo abrir esa pantalla. Búscala en Ajustes del celular.", Toast.LENGTH_LONG).show()
    }

    // ================= Cómo se ve =================
    /** Manda el peor. Lo que tú tienes apagado no cuenta. */
    fun luz(r: List<Renglon> = renglones()) = when { r.any { it.luz == Luz.ROJO } -> Luz.ROJO; r.any { it.luz == Luz.AMARILLO } -> Luz.AMARILLO; else -> Luz.VERDE }
    private fun redondo(l: Luz) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor(l.color)); setStroke(px(1).coerceAtLeast(1), Color.WHITE) }

    fun pintar() {
        val l = try { luz() } catch (_: Exception) { return }
        punto.background = redondo(l)
        toca.contentDescription = "Estado de Ultron: " + when (l) { Luz.ROJO -> "hay algo que arreglar"; Luz.AMARILLO -> "funciona a medias"; else -> "todo bien" } + ". Toca para ver."
    }

    private fun abrir() {
        if (Ajustes.bloqueado || dialogo?.isShowing == true) return
        pintar()
        val caja = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(8), px(20), px(8)) }
        val d = AlertDialog.Builder(a).setTitle("¿Cómo está Ultron?").setView(ScrollView(a).apply { addView(caja) }).setPositiveButton("Cerrar", null).create()
        for (r in renglones()) {
            caja.addView(LinearLayout(a).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(View(a).apply { background = redondo(r.luz) }, LinearLayout.LayoutParams(px(12), px(12)).apply { marginEnd = px(10) })
                addView(TextView(a).apply { text = r.que; textSize = 17f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(12) })
            caja.addView(TextView(a).apply { text = r.dice; textSize = 16f; setTextColor(Color.parseColor("#DDDDDD")) })
            if (r.boton.isNotEmpty()) caja.addView(Button(a).apply {
                text = r.boton; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#5A0000"))
                setOnClickListener { cerrar(); r.arreglar() }
            }, LinearLayout.LayoutParams(-1, px(52)).apply { topMargin = px(4) })
        }
        dialogo = d
        d.show()
    }

    private companion object { const val ARRANCA = 2500L }
}
