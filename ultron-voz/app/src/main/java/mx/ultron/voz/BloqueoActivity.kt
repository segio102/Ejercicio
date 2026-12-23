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
import android.widget.EditText
import android.widget.FrameLayout
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.graphics.drawable.GradientDrawable
import android.animation.ObjectAnimator
import android.media.AudioManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputFilter
import android.text.InputType
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.content.Context
import java.lang.ref.WeakReference

/**
 * "Celular protegido por ULTRON - Pon tu PIN". Pantalla completa, encima de la de bloqueo.
 * PIN correcto + tu voz ("Oye ULTRON soy yo") = desbloqueado. Todo visible, sin fotos.
 */
class BloqueoActivity : Activity() {
    companion object {
        @Volatile var visible = false
        private var actual: WeakReference<BloqueoActivity>? = null
        /** Ya está desbloqueado: el ojo late 2 veces rápido, se apaga y se quita la pantalla */
        fun cerrar() { actual?.get()?.let { a -> a.runOnUiThread { a.despedida() } } }

        /** ¿El cel tiene cara o huella registrada (segura, clase fuerte)? Usa la biometría de Android: ULTRON no guarda tu cara. */
        fun puedeCara(ctx: Context): Boolean = Build.VERSION.SDK_INT >= 30 && try {
            ctx.getSystemService(BiometricManager::class.java)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        } catch (_: Exception) { false }
    }

    private val h = Handler(Looper.getMainLooper())
    private var pin = ""
    private var ocupado = false
    private lateinit var filaPuntos: LinearLayout
    private val puntos = ArrayList<View>()
    private lateinit var estado: TextView
    private lateinit var teclado: GridLayout
    private lateinit var cajaEscribir: LinearLayout
    private lateinit var campo: EditText
    private lateinit var btnCambiar: Button
    private var btnOk: Button? = null
    private var ojo: OjoView? = null
    private var despidiendo = false
    // Cara / huella
    private var btnCara: Button? = null
    private var escaneando = false
    private var cancelarCara: CancellationSignal? = null
    private var caraFallos = 0
    private var caraBloqueadaHasta = 0L
    private val dp by lazy { resources.displayMetrics.density }

    // Colores ULTRON
    private val NEGRO = Color.BLACK
    private val ROJO = Color.parseColor("#FF0000")
    private val ROJO_OK = Color.parseColor("#D50000")
    private val GRIS = Color.parseColor("#1A1A1A")
    private val VERDE = Color.parseColor("#00C853")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        if (!Ajustes.bloqueado) { finish(); return }
        actual = WeakReference(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (Ajustes.brilloMax) window.attributes = window.attributes.apply { screenBrightness = 1f }
        // Pantalla completa: sin barra de estado ni botones mientras esté bloqueado
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        window.statusBarColor = NEGRO; window.navigationBarColor = NEGRO

        val m = resources.displayMetrics
        val altoDp = m.heightPixels / dp
        // Teclas de 72dp; en pantallas chicas se achican para que TODO entre sin scroll
        val conCara = puedeCara(this)
        val altoTecla = (((altoDp - (if (conCara) 396 else 330)) / 4 - 12).coerceIn(48f, 72f) * dp).toInt()

        // Fondo (res/drawable/fondo_bloqueo_degradado.xml): negro al centro, rojo oscuro en las orillas
        val raiz = FrameLayout(this).apply { background = getDrawable(R.drawable.fondo_bloqueo_degradado) }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((16 * dp).toInt(), (20 * dp).toInt(), (16 * dp).toInt(), (12 * dp).toInt())
        }
        raiz.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        fun txt(t: String, tam: Float, color: Int = Color.WHITE, negrita: Boolean = false) = TextView(this).apply {
            text = t; textSize = tam; setTextColor(color); gravity = Gravity.CENTER
            if (negrita) setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(0, (3 * dp).toInt(), 0, (3 * dp).toInt())
        }.also { col.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)) }

        // El ojo de ULTRON que late (OjoView) ocupa todo el espacio libre de arriba:
        // empuja el teclado hacia abajo, nunca lo corta y no queda detrás de las teclas
        ojo = OjoView(this)
        col.addView(ojo, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        txt("Celular protegido por ULTRON", 22f, negrita = true)
        txt("Pon tu PIN", 17f)
        if (Ajustes.motivoBloqueo.isNotEmpty()) txt(Ajustes.motivoBloqueo, 14f, Color.parseColor("#FF5252"))

        // 6 puntos del PIN
        filaPuntos = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        repeat(6) {
            val v = View(this)
            puntos.add(v)
            filaPuntos.addView(v, LinearLayout.LayoutParams((18 * dp).toInt(), (18 * dp).toInt()).apply { setMargins((8 * dp).toInt(), 0, (8 * dp).toInt(), 0) })
        }
        col.addView(filaPuntos, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (40 * dp).toInt()))
        estado = txt("", 14f, Color.parseColor("#FF5252"))

        // Teclado: 3 columnas a lo ancho (sin ancho fijo), OK siempre completo
        teclado = GridLayout(this).apply { columnCount = 3; useDefaultMargins = false }
        for ((i, t) in listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK").withIndex()) {
            val btn = Button(this).apply {
                text = t; isAllCaps = false; setTextColor(Color.WHITE)
                textSize = if (t == "OK") 22f else 26f
                if (t == "OK") setTypeface(Typeface.DEFAULT_BOLD)
                background = getDrawable(if (t == "OK") R.drawable.tecla_ok else R.drawable.tecla_ultron)
                stateListAnimator = null
                setPadding(0, 0, 0, 0)
                setOnClickListener { tecla(t, this) }
            }
            if (t == "OK") btnOk = btn
            teclado.addView(btn, GridLayout.LayoutParams(GridLayout.spec(i / 3), GridLayout.spec(i % 3, 1f)).apply {
                width = 0; height = altoTecla; val mg = (6 * dp).toInt(); setMargins(mg, mg, mg, mg)
            })
        }
        col.addView(teclado, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            val mg = (10 * dp).toInt(); setMargins(mg, 0, mg, 0)
        })

        // Escribir el código con el teclado del sistema (por si el grande falla)
        cajaEscribir = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE; gravity = Gravity.CENTER_VERTICAL }
        campo = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(6))
            hint = "Tu PIN"; setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#777777")); textSize = 22f
            gravity = Gravity.CENTER
            background = fondoTecla(GRIS)
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, _, _ -> desbloquearEscrito(); true }
        }
        cajaEscribir.addView(campo, LinearLayout.LayoutParams(0, (56 * dp).toInt(), 1f).apply { marginEnd = (8 * dp).toInt() })
        cajaEscribir.addView(Button(this).apply {
            text = "Desbloquear"; isAllCaps = false; setTextColor(Color.WHITE); setTypeface(Typeface.DEFAULT_BOLD)
            background = fondoTecla(ROJO_OK); stateListAnimator = null
            setOnClickListener { desbloquearEscrito() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (56 * dp).toInt()))
        col.addView(cajaEscribir, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            val mg = (16 * dp).toInt(); setMargins(mg, mg, mg, mg)
        })

        // Cara / huella: solo si el cel tiene una registrada; si no, solo PIN
        if (conCara) {
            btnCara = Button(this).apply {
                text = TXT_CARA; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE)
                setTypeface(Typeface.DEFAULT_BOLD)
                background = fondoCara(false); stateListAnimator = null
                setPadding((14 * dp).toInt(), 0, (14 * dp).toInt(), 0)
                maxLines = 1
                // Icono blanco de cara + huella (res/drawable/ic_cara_huella.xml)
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_cara_huella, 0, 0, 0)
                compoundDrawablePadding = (10 * dp).toInt()
                setOnClickListener { escanearCara() }
            }
            col.addView(btnCara, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (54 * dp).toInt()).apply {
                val mg = (16 * dp).toInt(); setMargins(mg, (10 * dp).toInt(), mg, 0)
            })
        }

        btnCambiar = Button(this).apply {
            text = "Escribir mi código con teclado"; isAllCaps = false; textSize = 14f
            setTextColor(Color.parseColor("#FF8A80")); setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { cambiarModo() }
        }
        col.addView(btnCambiar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (44 * dp).toInt()))
        txt("Si eres el propietario, ingresa tu PIN y luego di \"Oye ULTRON, soy yo\".", 12f, Color.parseColor("#BBBBBB"))

        setContentView(raiz)
        pintar()
    }

    private fun fondoTecla(color: Int) = GradientDrawable().apply { cornerRadius = 16 * dp; setColor(color) }

    // ================= Cara / huella (BiometricPrompt de Android) =================
    private val TXT_CARA = "Desbloquear con mi cara / huella"

    /** Negro con borde rojo; rojo completo mientras escanea */
    private fun fondoCara(activo: Boolean) = GradientDrawable().apply {
        cornerRadius = 16 * dp
        setColor(if (activo) ROJO else NEGRO)
        setStroke((2 * dp).toInt(), ROJO)
    }

    private fun estiloCara(activo: Boolean) { btnCara?.background = fondoCara(activo) }

    private fun escanearCara() {
        if (ocupado || despidiendo || escaneando || esperaMs() > 0 || Build.VERSION.SDK_INT < 30) return
        if (System.currentTimeMillis() < caraBloqueadaHasta) { estado.setTextColor(Color.parseColor("#FF5252")); estado.text = "Cara no reconocida, ingresa tu PIN"; return }
        escaneando = true
        estiloCara(true); vibrar()
        val cs = CancellationSignal()
        cancelarCara = cs
        val prompt = BiometricPrompt.Builder(this)
            .setTitle("ULTRON")
            .setSubtitle("Desbloquea con tu cara o tu huella")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setConfirmationRequired(false)
            .setNegativeButton("Usar mi PIN", mainExecutor) { _, _ -> finEscaneo() }
            .build()
        try {
            prompt.authenticate(cs, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    finEscaneo(); caraFallos = 0
                    // Igual que el PIN correcto: para la alarma, desbloquea y entra a ULTRON
                    AntiRobo.registrar("Desbloqueo con cara / huella")
                    AntiRobo.desbloquear(this@BloqueoActivity)
                }
                override fun onAuthenticationFailed() {
                    vibrar()
                    if (++caraFallos >= 3) { cs.cancel(); bloquearCara() }
                }
                override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                    finEscaneo()
                    when (code) {
                        BiometricPrompt.BIOMETRIC_ERROR_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                        BiometricPrompt.BIOMETRIC_ERROR_NEGATIVE_BUTTON -> { }
                        BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT, BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT -> bloquearCara()
                        else -> { estado.setTextColor(Color.parseColor("#FF5252")); estado.text = "${msg ?: "No se pudo usar la cara"}. Ingresa tu PIN." }
                    }
                }
            })
        } catch (_: Exception) {
            finEscaneo(); estado.text = "No se pudo usar la cara. Ingresa tu PIN."
        }
    }

    private fun finEscaneo() { escaneando = false; cancelarCara = null; estiloCara(false) }

    /** 3 fallos: cara bloqueada 30 s, PIN sí o sí */
    private fun bloquearCara() {
        if (System.currentTimeMillis() < caraBloqueadaHasta) return
        finEscaneo()
        caraFallos = 0
        caraBloqueadaHasta = System.currentTimeMillis() + 30_000
        AntiRobo.registrar("Cara no reconocida 3 veces")
        estado.setTextColor(Color.parseColor("#FF5252"))
        estado.text = "Cara no reconocida, ingresa tu PIN"
        ticCara()
    }

    private val ticCaraRun = Runnable { ticCara() }
    private fun ticCara() {
        h.removeCallbacks(ticCaraRun)
        val b = btnCara ?: return
        val ms = caraBloqueadaHasta - System.currentTimeMillis()
        if (ms > 0) {
            b.isEnabled = false; b.alpha = 0.45f
            b.text = "Cara bloqueada: ingresa tu PIN (${(ms + 999) / 1000} s)"
            h.postDelayed(ticCaraRun, 1000)
        } else { b.isEnabled = true; b.alpha = 1f; b.text = TXT_CARA }
    }

    /** Teclado grande ↔ teclado del sistema */
    private fun cambiarModo() {
        val escribir = cajaEscribir.visibility != View.VISIBLE
        cajaEscribir.visibility = if (escribir) View.VISIBLE else View.GONE
        teclado.visibility = if (escribir) View.GONE else View.VISIBLE
        btnCambiar.text = if (escribir) "Usar el teclado grande de ULTRON" else "Escribir mi código con teclado"
        val imm = getSystemService(InputMethodManager::class.java)
        if (escribir) { campo.setText(""); campo.requestFocus(); imm.showSoftInput(campo, InputMethodManager.SHOW_IMPLICIT) }
        else imm.hideSoftInputFromWindow(campo.windowToken, 0)
    }

    private fun desbloquearEscrito() {
        if (ocupado || despidiendo || esperaMs() > 0) return
        pin = campo.text.toString().filter { it.isDigit() }.take(6)
        campo.setText("")
        pintar()
        revisar()
    }

    // ================= Que se vea qué tecla pulsas =================
    private fun vibrar() {
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
                else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
            v.vibrate(VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) { }
    }

    /** PIN malo: vibra 3 veces junto con los 3 latidos fuertes del ojo */
    private fun vibrarError() {
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
                else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
            v.vibrate(VibrationEffect.createWaveform(OjoView.VIBRACION_ERROR, -1))
        } catch (_: Exception) { }
    }

    // ================= Despedida: 2 latidos rápidos, se apaga y se cierra =================
    private val finDespedida = Runnable { terminarDespedida() }
    private fun despedida() {
        if (despidiendo || isFinishing) return
        val o = ojo
        if (o == null || !visible) { finish(); return }
        despidiendo = true
        h.postDelayed(finDespedida, 2000)   // por si la animación se corta: la pantalla se quita sí o sí
        o.apagar { terminarDespedida() }
    }

    private fun terminarDespedida() {
        if (!despidiendo) return
        despidiendo = false
        h.removeCallbacks(finDespedida)
        if (Ajustes.bloqueado) ojo?.latir() else finish()   // si lo volvieron a bloquear en ese segundo, no se quita
    }

    private fun click() {
        val am = getSystemService(AudioManager::class.java)
        if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) am.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.3f)
    }

    /** Se prende rojo 150 ms y crece 1.2x */
    private fun destello(b: Button) {
        b.background = fondoTecla(ROJO)
        b.animate().scaleX(1.2f).scaleY(1.2f).setDuration(75).withEndAction {
            b.animate().scaleX(1f).scaleY(1f).setDuration(75).start()
        }.start()
        h.postDelayed({ b.background = getDrawable(R.drawable.tecla_ultron) }, 150)
    }

    /** PIN mal: puntos rojos que tiemblan y se borra */
    private fun temblar() {
        puntos.forEach { it.background = punto(true, error = true) }
        ObjectAnimator.ofFloat(filaPuntos, "translationX", 0f, 25f, -25f, 20f, -20f, 10f, -10f, 0f).apply { duration = 450 }.start()
        h.postDelayed({ pintar() }, 600)
    }

    override fun onResume() { super.onResume(); visible = true; tic() }
    override fun onPause() { super.onPause(); visible = false; terminarDespedida() }

    // Si sales con Inicio o Recientes, la pantalla de PIN regresa (con la Accesibilidad de ULTRON es al instante)
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Ajustes.bloqueado) h.postDelayed({ if (Ajustes.bloqueado && !visible) AntiRobo.mostrarBloqueo(applicationContext) }, 300)
    }
    override fun onStop() {
        super.onStop()
        if (Ajustes.bloqueado && !isFinishing && !escaneando) h.postDelayed({ if (Ajustes.bloqueado && !visible) AntiRobo.mostrarBloqueo(applicationContext) }, 500)
    }

    // La barra de notificaciones: si la bajan, se cierra
    override fun onWindowFocusChanged(conFoco: Boolean) {
        super.onWindowFocusChanged(conFoco)
        if (!conFoco && Ajustes.bloqueado && !escaneando) UltronAccessibilityService.instancia?.let {
            if (Build.VERSION.SDK_INT >= 31) it.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        }
    }
    override fun onDestroy() { cancelarCara?.cancel(); h.removeCallbacksAndMessages(null); visible = false; super.onDestroy() }

    @Deprecated("Bloqueado: atrás no hace nada")
    override fun onBackPressed() { }
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
        if (keyCode == KeyEvent.KEYCODE_BACK) true else super.onKeyDown(keyCode, event)

    private fun esperaMs() = (Ajustes.esperaHasta - System.currentTimeMillis()).coerceAtLeast(0)

    /** Cuenta regresiva visible mientras hay que esperar */
    private val ticRun = Runnable { tic() }
    private fun tic() {
        h.removeCallbacks(ticRun)   // solo la cuenta regresiva: no corta los destellos ni el temblor
        val ms = esperaMs()
        if (ms > 0) {
            val s = (ms + 999) / 1000
            estado.text = "Intento fallido registrado. Espera " + (if (s >= 60) "${s / 60}:${"%02d".format(s % 60)} min" else "$s s")
            h.postDelayed(ticRun, 1000)
        } else if (!ocupado && estado.text.startsWith("Intento fallido registrado. Espera")) estado.text = ""
    }

    private fun punto(lleno: Boolean, error: Boolean = false) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setStroke((2 * dp).toInt(), if (error) Color.parseColor("#FF5252") else ROJO)
        setColor(if (lleno) ROJO else Color.TRANSPARENT)
    }

    private fun pintar() { puntos.forEachIndexed { i, v -> v.background = punto(i < pin.length) } }

    private fun tecla(t: String, b: Button) {
        if (ocupado || despidiendo || esperaMs() > 0) return
        vibrar(); click()
        when (t) {
            "⌫" -> { destello(b); pin = pin.dropLast(1) }
            "OK" -> { revisar(); return }
            else -> { destello(b); if (pin.length < 6) pin += t }
        }
        pintar()
    }

    private fun revisar() {
        if (pin.length < 4) { estado.text = "El PIN es de 4 a 6 números."; return }
        val bueno = AntiRobo.pinCorrecto(pin)
        pin = ""
        if (!bueno) { temblar(); fallo("PIN incorrecto"); return }
        pintar()
        // PIN bueno: OK verde 200 ms
        btnOk?.background = fondoTecla(VERDE)
        h.postDelayed({ btnOk?.background = getDrawable(R.drawable.tecla_ok) }, 200)
        // PIN bueno: ahora la voz
        if (!MiVoz.entrenada() || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            h.postDelayed({ AntiRobo.desbloquear(this) }, 200); return   // sin voz entrenada no se puede revisar: el PIN basta
        }
        ocupado = true
        ojo?.acelerar()   // PIN bueno: 2 latidos rápidos. Se apaga hasta que tu voz también pase.
        estado.setTextColor(Color.WHITE)
        estado.text = "🎙️ Di: \"Oye ULTRON, soy yo\" (3 segundos)"
        Thread {
            val (pcm, n) = try { MiVoz.grabar(3000) } catch (_: Exception) { ShortArray(0) to 0 }
            val hu = MiVoz.huella(pcm, n)
            val p = if (hu == null) 0.0 else MiVoz.parecido(hu)
            runOnUiThread {
                ocupado = false
                estado.setTextColor(Color.parseColor("#FF5252"))
                if (p >= MiVoz.UMBRAL) AntiRobo.desbloquear(this)
                else fallo(if (hu == null) "No se escuchó tu voz" else "Voz no reconocida (${(p * 100).toInt()}%)")
            }
        }.start()
    }

    private fun fallo(que: String) {
        val espera = AntiRobo.intentoFallido(this, que)
        ojo?.error(); vibrarError()
        estado.setTextColor(Color.parseColor("#FF5252"))
        estado.text = "$que. Intento fallido registrado."
        if (espera > 0) tic()
    }
}
