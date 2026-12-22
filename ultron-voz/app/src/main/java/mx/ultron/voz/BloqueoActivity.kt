package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference

/**
 * "Celular protegido por ULTRON - Pon tu PIN". Pantalla completa, encima de la de bloqueo.
 * PIN correcto + tu voz ("Oye ULTRON soy yo") = desbloqueado. Todo visible, sin fotos.
 */
class BloqueoActivity : Activity() {
    companion object {
        @Volatile var visible = false
        private var actual: WeakReference<BloqueoActivity>? = null
        fun cerrar() { actual?.get()?.let { a -> a.runOnUiThread { a.finish() } } }
    }

    private val h = Handler(Looper.getMainLooper())
    private var pin = ""
    private var ocupado = false
    private lateinit var puntos: TextView
    private lateinit var estado: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        if (!Ajustes.bloqueado) { finish(); return }
        actual = WeakReference(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Ajustes.brilloMax) window.attributes = window.attributes.apply { screenBrightness = 1f }

        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#0B0F1A"))
            setPadding(48, 96, 48, 48)
        }
        fun txt(t: String, tam: Float, color: String = "#FFFFFF") = TextView(this).apply {
            text = t; textSize = tam; setTextColor(Color.parseColor(color)); gravity = Gravity.CENTER
            setPadding(0, 12, 0, 12)
        }
        // Pantalla completa: sin barra de estado ni botones mientras esté bloqueado
        window.decorView.systemUiVisibility = (android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        raiz.addView(txt("🔒", 48f))
        raiz.addView(txt("Celular protegido por ULTRON", 24f).apply { setTypeface(null, Typeface.BOLD) })
        raiz.addView(txt("Pon tu PIN", 18f, "#9FB3C8"))
        if (Ajustes.motivoBloqueo.isNotEmpty()) raiz.addView(txt(Ajustes.motivoBloqueo, 14f, "#FFB74D"))
        puntos = txt("", 34f, "#4FC3F7")
        raiz.addView(puntos)
        estado = txt("", 15f, "#FF8A80")
        raiz.addView(estado)

        val grid = GridLayout(this).apply { columnCount = 3 }
        val teclas = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK")
        for (t in teclas) {
            grid.addView(Button(this).apply {
                text = t; textSize = 22f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#1C2333"))
                layoutParams = GridLayout.LayoutParams().apply { width = 220; height = 170; setMargins(10, 10, 10, 10) }
                setOnClickListener { tecla(t) }
            })
        }
        raiz.addView(grid)
        raiz.addView(txt("Si eres el dueño pon tu PIN y luego di \"Oye ULTRON, soy yo\".", 13f, "#9FB3C8"))
        setContentView(raiz)
        pintar()
    }

    override fun onResume() { super.onResume(); visible = true; tic() }
    override fun onPause() { super.onPause(); visible = false }

    // Si sales con Inicio o Recientes, la pantalla de PIN regresa (con la Accesibilidad de ULTRON es al instante)
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Ajustes.bloqueado) h.postDelayed({ if (Ajustes.bloqueado && !visible) AntiRobo.mostrarBloqueo(applicationContext) }, 300)
    }
    override fun onStop() {
        super.onStop()
        if (Ajustes.bloqueado && !isFinishing) h.postDelayed({ if (Ajustes.bloqueado && !visible) AntiRobo.mostrarBloqueo(applicationContext) }, 500)
    }

    // La barra de notificaciones: si la bajan, se cierra
    override fun onWindowFocusChanged(conFoco: Boolean) {
        super.onWindowFocusChanged(conFoco)
        if (!conFoco && Ajustes.bloqueado) UltronAccessibilityService.instancia?.let {
            if (Build.VERSION.SDK_INT >= 31) it.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        }
    }
    override fun onDestroy() { h.removeCallbacksAndMessages(null); visible = false; super.onDestroy() }

    @Deprecated("Bloqueado: atrás no hace nada")
    override fun onBackPressed() { }
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
        if (keyCode == KeyEvent.KEYCODE_BACK) true else super.onKeyDown(keyCode, event)

    private fun esperaMs() = (Ajustes.esperaHasta - System.currentTimeMillis()).coerceAtLeast(0)

    /** Cuenta regresiva visible mientras hay que esperar */
    private fun tic() {
        h.removeCallbacksAndMessages(null)
        val ms = esperaMs()
        if (ms > 0) {
            val s = (ms + 999) / 1000
            estado.text = "Intento fallido registrado. Espera " + (if (s >= 60) "${s / 60}:${"%02d".format(s % 60)} min" else "$s s")
            h.postDelayed({ tic() }, 1000)
        } else if (!ocupado && estado.text.startsWith("Intento fallido registrado. Espera")) estado.text = ""
    }

    private fun pintar() { puntos.text = "●".repeat(pin.length) + "○".repeat((6 - pin.length).coerceAtLeast(0)) }

    private fun tecla(t: String) {
        if (ocupado || esperaMs() > 0) return
        when (t) {
            "⌫" -> pin = pin.dropLast(1)
            "OK" -> { revisar(); return }
            else -> if (pin.length < 6) pin += t
        }
        pintar()
    }

    private fun revisar() {
        if (pin.length < 4) { estado.text = "El PIN es de 4 a 6 números."; return }
        val bueno = AntiRobo.pinCorrecto(pin)
        pin = ""; pintar()
        if (!bueno) { fallo("PIN incorrecto"); return }
        // PIN bueno: ahora la voz
        if (!MiVoz.entrenada() || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            AntiRobo.desbloquear(this); return   // sin voz entrenada no se puede revisar: el PIN basta
        }
        ocupado = true
        estado.setTextColor(Color.parseColor("#4FC3F7"))
        estado.text = "🎙️ Di: \"Oye ULTRON, soy yo\" (3 segundos)"
        Thread {
            val (pcm, n) = try { MiVoz.grabar(3000) } catch (_: Exception) { ShortArray(0) to 0 }
            val hu = MiVoz.huella(pcm, n)
            val p = if (hu == null) 0.0 else MiVoz.parecido(hu)
            runOnUiThread {
                ocupado = false
                estado.setTextColor(Color.parseColor("#FF8A80"))
                if (p >= MiVoz.UMBRAL) AntiRobo.desbloquear(this)
                else fallo(if (hu == null) "No se oyó tu voz" else "Esa no es la voz de mi jefe (${(p * 100).toInt()}%)")
            }
        }.start()
    }

    private fun fallo(que: String) {
        val espera = AntiRobo.intentoFallido(this, que)
        estado.setTextColor(Color.parseColor("#FF8A80"))
        estado.text = "$que. Intento fallido registrado."
        if (espera > 0) tic()
    }
}
