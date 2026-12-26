package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * AHORRAR DATOS. Prendido: respuestas más cortas, la voz pesa menos y nada pesado se descarga sin decirte cuánto pesa y que digas que sí.
 * Apagado: todo como siempre. Se guarda en el cel y no se borra al actualizar. Nunca se prende solo.
 * Con datos móviles y apagado, lo sugiere una vez al día; si le dices que no 3 veces, ya no.
 */
object AhorroDatos {
    private const val PREF = "ahorro_datos"
    private const val PERMISO_CEREBRO = "ahorro_cerebro_ok"      // el id del cerebro que sí quieres bajar
    private const val PERMISO_VIDEO = "ahorro_video_ok"
    private const val DIA = "ahorro_dia"
    private const val NOES = "ahorro_no"

    private fun p() = Ajustes.ctx.getSharedPreferences("ultron", Context.MODE_PRIVATE)
    val on: Boolean get() = try { p().getBoolean(PREF, false) } catch (_: Exception) { false }
    val letrero get() = "Ahorro de datos: " + if (on) "ON" else "OFF"

    /** [a] = la pantalla que se está viendo, para poder preguntarte. */
    fun poner(si: Boolean, a: Activity? = null) {
        if (si == on) return
        // Lo que ya habías dejado bajando se vuelve a preguntar
        p().edit().putBoolean(PREF, si).remove(PERMISO_CEREBRO).remove(PERMISO_VIDEO).apply()
        if (si) frenaCerebro(a) else p().edit().putString(DIA, hoy()).apply()      // lo apagaste tú: hoy ya no se sugiere
        Historial.repintar()
        for (f in pantallas.toList()) f()
    }
    /** Botón y tarjeta que están a la vista */
    private val pantallas = ArrayList<() -> Unit>()
    private fun alCambiar(v: View, f: () -> Unit) = v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { pantallas.remove(f); pantallas.add(f); f() }
        override fun onViewDetachedFromWindow(v: View) { pantallas.remove(f) }
    })

    // ================= Respuestas y voz =================
    /** Lo más que contesta el chat. El código nunca se recorta. */
    fun tope(normal: Int, ligero: Int) = if (on) ligero else normal
    fun frases(normal: String) = if (on) "Máximo 3 frases cortas" else normal

    // ================= Lo pesado: cuánto pesa y permiso =================
    private class Duda(val dice: String, val si: () -> Unit)
    private var duda: Duda? = null

    /** En el chat y por voz: "sí", o el botón. Si no contestas, no se descarga nada y el botón se queda. */
    fun permiso(que: String, peso: String, si: () -> Unit) {
        val t = "Tienes prendido el ahorro de datos. $que pesa más o menos $peso. ¿Sigo?"
        val d = Duda(t) { duda = null; si() }
        duda = d
        Comandos.preguntar(t, "No descargué nada.") { d.si() }
    }
    /** Los botones de esa pregunta en el chat */
    fun salidas(a: Context, m: Mensaje): List<Pair<String, () -> Unit>> {
        val d = duda?.takeIf { it.dice == m.texto } ?: return emptyList()
        fun di(t: String, si: () -> Unit) = { if (Comandos.esperandoRespuesta()) Comandos.procesar(a, t) else si() }
        return listOf("Sí, descargar" to di("Sí", d.si), "No" to { val espera = Comandos.esperandoRespuesta(); duda = null; if (espera) Comandos.procesar(a, "No") else Historial.repintar() })
    }

    var videoOk: Boolean
        get() = !on || p().getBoolean(PERMISO_VIDEO, false)
        set(v) = p().edit().putBoolean(PERMISO_VIDEO, v).apply()

    // ----- El cerebro del cel -----
    fun cerebroOk(m: CerebroLocal.Modelo) = !on || p().getString(PERMISO_CEREBRO, "") == m.id
    fun permiteCerebro(m: CerebroLocal.Modelo) = p().edit().putString(PERMISO_CEREBRO, m.id).apply()

    /** Se estaba bajando uno sin que dijeras que sí con el ahorro prendido: se pausa (no se pierde lo que lleva) y se pregunta */
    fun frenaCerebro(a: Activity?) {
        val c = Ajustes.ctx
        val m = BajaCerebro.cual
        if (!Ajustes.cerebroBajando || cerebroOk(m) || BajaCerebro.bajado(c, m) >= m.bytes) return
        val datos = Ajustes.cerebroDatos
        BajaCerebro.pausar()
        if (a == null || a.isFinishing || a.isDestroyed) return
        pregunta(a, "Descarga en pausa", "${m.nombre}: faltan ${gb(m)}. ¿Le sigo? Lo que llevas no se pierde.") { permiteCerebro(m); BajaCerebro.empezar(a.applicationContext, m, datos) }
    }
    private fun gb(m: CerebroLocal.Modelo) = "%.1f GB".format(Locale.US, (m.bytes - BajaCerebro.bajado(Ajustes.ctx, m)) / 1e9)

    /** Antes de bajar un cerebro o un módulo por WiFi. Con datos ya se preguntaba el peso siempre. */
    fun antes(a: Activity, peso: String, si: () -> Unit) { if (on) pregunta(a, letrero, "Esta descarga pesa $peso. ¿La hago?", si) else si() }
    fun antesDe(a: Activity, m: CerebroLocal.Modelo, si: () -> Unit) = antes(a, gb(m)) { permiteCerebro(m); si() }
    private fun pregunta(a: Activity, titulo: String, t: String, si: () -> Unit) {
        AlertDialog.Builder(a).setTitle(titulo).setMessage(t).setPositiveButton("Sí, descargar") { _, _ -> si() }.setNegativeButton("Ahora no", null).show()
    }

    // ================= Por voz =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?"
    private const val QUE = "(?:(?:el|mi|modo) )*(?:ahorro|ahorrador|ahorrar) (?:de )?datos"
    private val PRENDE = Regex("$YO(?:(?:prende|enciende|activa|pon|ponle|quiero|inicia) $QUE|ahorra(?:me)? (?:mis )?datos)(?: por favor)?$")
    private val APAGA = Regex("$YO(?:apaga|quita|desactiva|deten) $QUE(?: por favor)?$|$YO(?:ya )?no ahorres datos$")
    private val COMO = Regex("$YO(?:como (?:esta|va)|esta (?:prendido|activo|activado|apagado)) $QUE$")
    /** null = no era de esto */
    fun comando(c: String): String? = when {
        c.matches(PRENDE) -> { poner(true); "$letrero. Contesto más corto y no descargo nada pesado sin preguntarte." }
        c.matches(APAGA) -> { poner(false); "$letrero. Todo como siempre." }
        c.matches(COMO) -> "$letrero."
        else -> null
    }

    // ================= En la pantalla principal =================
    fun principal(a: Activity) {
        try {
            val dp = a.resources.displayMetrics.density
            val alto = (48 * dp).toInt()
            val b = Button(a).apply {
                isAllCaps = false; textSize = 14f; setTextColor(Color.WHITE); maxLines = 2; tag = "ahorro"
                setPadding((6 * dp).toInt(), 0, (6 * dp).toInt(), 0)
                setOnClickListener {
                    poner(!on, a)
                    Toast.makeText(a, if (on) "$letrero. Contesto más corto y no descargo nada pesado sin preguntarte." else "$letrero. Todo como siempre.", Toast.LENGTH_LONG).show()
                }
            }
            alCambiar(b) { b.text = letrero; b.contentDescription = "$letrero. Toca para ${if (on) "apagarlo" else "prenderlo"}"; b.backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (on) "#FF1A1A" else "#330000")) }
            val canva = a.window.decorView.findViewWithTag<View>("canva")
            val caja = canva?.parent as? LinearLayout
            if (canva != null && caja != null && caja.orientation == LinearLayout.VERTICAL) {
                // Los dos en el mismo renglón, para no quitarle espacio al chat
                val i = caja.indexOfChild(canva)
                val lugar = canva.layoutParams
                caja.removeView(canva)
                caja.addView(LinearLayout(a).apply {
                    addView(canva, LinearLayout.LayoutParams(0, alto, 1f))
                    addView(b, LinearLayout.LayoutParams(0, alto, 1f).apply { marginStart = (8 * dp).toInt() })
                }, i, lugar)
            } else {
                val ancla = a.findViewById<View>(R.id.cajaFoto) ?: return
                (ancla.parent as LinearLayout).let { it.addView(b, it.indexOfChild(ancla) + 1, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, alto).apply { marginStart = (8 * dp).toInt(); marginEnd = (8 * dp).toInt() }) }
            }
            b.viewTreeObserver.addOnWindowFocusChangeListener(ViewTreeObserver.OnWindowFocusChangeListener { si -> if (si) b.postDelayed({ sugerir(a) }, 1500) })
        } catch (_: Exception) { }
    }

    // ================= En Ajustes =================
    /** Una tarjeta igual a las demás, arriba de la de hablar */
    fun ajustes(a: Activity) {
        val otra = a.findViewById<View>(R.id.cajaHabla)?.parent as? ViewGroup ?: return
        val padre = otra.parent as? LinearLayout ?: return
        val dp = a.resources.displayMetrics.density
        val estado = TextView(a).apply { textSize = 18f; setTypeface(null, Typeface.BOLD); setPadding(0, (8 * dp).toInt(), 0, 0) }
        val sw = Switch(a).apply { text = "Ahorrar datos"; textSize = 18f; setTextColor(Color.WHITE); minHeight = (52 * dp).toInt(); tag = "swAhorro" }
        val f = { estado.text = letrero; estado.setTextColor(Color.parseColor(if (on) "#2ECC71" else "#BBBBBB")); if (sw.isChecked != on) sw.isChecked = on }
        sw.setOnCheckedChangeListener { _, si -> poner(si, a); f() }
        val caja = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = otra.background?.constantState?.newDrawable()?.mutate()
            setPadding(otra.paddingLeft, otra.paddingTop, otra.paddingRight, otra.paddingBottom)
            addView(TextView(a).apply { text = "AHORRO DE DATOS"; textSize = 18f; setTextColor(Color.parseColor("#FF5A5A")); typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.2f })
            addView(estado)
            addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(TextView(a).apply { textSize = 15f; setTextColor(Color.parseColor("#BBBBBB")); text = "Prendido: contesto más corto, la voz pesa menos y antes de descargar algo pesado te digo cuánto pesa y te pido permiso. Tus lecciones siguen sin internet. Apagado: todo como siempre." })
        }
        alCambiar(caja, f)
        f()
        padre.addView(caja, padre.indexOfChild(otra), LinearLayout.LayoutParams(otra.layoutParams as ViewGroup.MarginLayoutParams))
    }

    // ================= "Estás con datos móviles" =================
    private fun hoy() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    /** "" = WiFi normal o sin internet */
    private fun conQue(): String = try {
        val cm = Ajustes.ctx.getSystemService(ConnectivityManager::class.java)
        val n = cm.getNetworkCapabilities(cm.activeNetwork)
        when {
            n == null || !hayInternet() -> ""
            n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Estás con datos móviles, no con WiFi."
            n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !n.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) -> "Tu WiFi viene de datos medidos, como los de otro cel."
            else -> ""
        }
    } catch (_: Exception) { "" }

    private var abierto = false
    private fun sugerir(a: Activity) {
        if (on || abierto || a.isFinishing || a.isDestroyed || !a.hasWindowFocus() || Ajustes.bloqueado || !Firma.original(a)) return
        if (!Ajustes.manualVisto || !Ajustes.modulosVistos || Historial.pensando || Historial.trabajando != null || Voz.hablando || Comandos.esperandoRespuesta()) return
        if (p().getInt(NOES, 0) >= 3 || p().getString(DIA, "") == hoy()) return
        val dice = conQue()
        if (dice.isEmpty()) return
        p().edit().putString(DIA, hoy()).apply()
        abierto = true
        var prendio = false
        AlertDialog.Builder(a).setTitle("¿Prendo el ahorro de datos?").setMessage("$dice Con el ahorro contesto más corto y no descargo nada pesado sin preguntarte.")
            .setPositiveButton("Prender") { _, _ -> prendio = true; poner(true, a); Toast.makeText(a, letrero, Toast.LENGTH_SHORT).show() }
            .setNegativeButton("Ahora no", null)
            .setOnDismissListener { abierto = false; if (!prendio && !a.isChangingConfigurations) p().edit().putInt(NOES, p().getInt(NOES, 0) + 1).apply() }
            .show()
    }
}
