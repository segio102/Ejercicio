package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * MANUAL ULTRON: 5 pasos + "Cómo usarlo". La primera vez no se puede saltar
 * (hasta "Ya entendí"). Después se abre cuando quieras con el botón "?".
 */
class ManualActivity : Activity() {
    companion object {
        private val EJEMPLOS = listOf(
            "Oye ULTRON, mándale a Pedro hola" to "manda WhatsApp (te pregunta antes)",
            "Oye ULTRON, pon en YouTube shorts de gatos" to "abre Shorts",
            "Oye ULTRON, pon en Spotify Bad Bunny" to "pone música",
            "Oye ULTRON, ¿qué dice aquí?" to "lee tu pantalla",
            "Oye ULTRON, presiona Enviar" to "toca el botón",
            "Oye ULTRON, ¿qué hora es?" to "dice la hora sin internet",
            "Oye ULTRON, léeme mis mensajes" to "te lee los últimos 3 con texto completo",
            "Oye ULTRON, ¿qué me dijo Pedro?" to "te lee lo que te dijo Pedro",
            "Oye ULTRON, pon en mi calendario tarea mañana a las 5" to "lo agrega y avisa 15 min antes",
            "Oye ULTRON, ¿qué tengo hoy?" to "te lee todo lo que tienes hoy",
            "Oye ULTRON, recuérdame llamar a Pedro en 10 minutos" to "programa un recordatorio",
            "Oye ULTRON, avísame a las 8 que tome agua" to "te avisa a esa hora aunque esté cerrado",
            "Oye ULTRON, cuéntame un chiste" to "te lo cuenta",
            "Oye ULTRON, ¿quién ganó ayer?" to "te da el dato, con sus links",
            "Oye ULTRON, hazme una imagen de un dragón rojo de noche" to "la dibuja con internet y la guarda en tu Galería",
            "Oye ULTRON, hazme un video de un dragón volando" to "lo genera con tu API Key de video; la de Zhipu es gratis (Ajustes > Skills)",
            "Oye ULTRON, enciende la TV" to "controla tu TV Vios por WiFi",
            "Oye ULTRON, abre Netflix en la TV" to "también sube el volumen, escribe en la TV y más",
            "Oye ULTRON, modo entrenador" to "abre las lecciones de Ritmo, con racha y puntos",
            "Oye ULTRON, modo escuela" to "abre tus lecciones de secundaria. Ahí le mandas fotos de tus apuntes y te hace el resumen",
            "Oye ULTRON, hoy gasté 150 en comida" to "lo registra en Modo Negocio",
            "Oye ULTRON, ¿cuánto llevo guardado?" to "dice el progreso de tu meta",
            "Oye ULTRON, crea un archivo juego.py" to "hace el código completo y lo guarda en Descargas, con su link",
            "Oye ULTRON, dame el archivo" to "te entrega completo el último código",
            "Oye ULTRON, prueba mis keys" to "dice cuáles funcionan",
            "Oye ULTRON, modo diseñador" to "crea páginas, logos, tarjetas, pantallas de apps y fondos en estilo neon",
            "Oye ULTRON, apúntame llevar cartulina mañana" to "te lo guarda",
            "Oye ULTRON, ¿qué me apuntaste?" to "te lee tus notas",
        )
    }

    private var paso = 0
    private val dp by lazy { resources.displayMetrics.density }
    private lateinit var caja: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        paso = b?.getInt("paso") ?: 0
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true }
        caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (28 * dp).toInt(), (20 * dp).toInt(), (28 * dp).toInt())
        }
        scroll.addView(caja)
        setContentView(scroll)
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("paso", paso) }
    override fun onResume() { super.onResume(); pintar() }   // al regresar de Ajustes se ve si ya quedó ✓

    @Deprecated("La primera vez no se puede saltar el manual")
    override fun onBackPressed() {
        when {
            paso > 0 -> { paso--; pintar() }
            Ajustes.manualVisto -> super.onBackPressed()
            else -> Toast.makeText(this, "Primero termina el manual", Toast.LENGTH_SHORT).show()
        }
    }

    private fun ok(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun pintar() {
        caja.removeAllViews()
        fun txt(t: String, tam: Float = 16f, color: String = "#FFFFFF", negrita: Boolean = false) = TextView(this).apply {
            text = t; textSize = tam; setTextColor(Color.parseColor(color))
            if (negrita) setTypeface(null, Typeface.BOLD)
            setPadding(0, (10 * dp).toInt(), 0, 0)
        }.also { caja.addView(it) }
        fun boton(t: String, principal: Boolean = false, click: () -> Unit) = Button(this).apply {
            text = t; setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (principal) "#FF1A1A" else "#330000"))
            setOnClickListener { click() }
        }.also {
            caja.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (58 * dp).toInt()).apply { topMargin = (12 * dp).toInt() })
        }

        txt("MANUAL ULTRON", 26f, "#FF2A2A", true).apply { letterSpacing = 0.2f; gravity = Gravity.CENTER }
        txt(if (paso < 5) "Paso ${paso + 1} de 5" else "Cómo usarlo", 14f, "#AAAAAA").gravity = Gravity.CENTER

        when (paso) {
            0 -> {
                txt("1. PERMISOS", 20f, negrita = true)
                txt("Ajustes > Apps > ULTRON > Permisos. Activa Micrófono, Notificaciones, Teléfono y Lectura de notificaciones para que te lea lo que dice el mensaje, no solo quién te escribió. Sin esos permisos no puede escucharte.")
                val notis = Build.VERSION.SDK_INT < 33 || ok(Manifest.permission.POST_NOTIFICATIONS)
                txt(estado("Micrófono", ok(Manifest.permission.RECORD_AUDIO)) + "\n" + estado("Notificaciones", notis) + "\n" +
                    estado("Teléfono", ok(Manifest.permission.READ_PHONE_STATE)) + "\n" +
                    estado("Leer notificaciones", NotisService.activo(this)) + "\n" +
                    estado("Calendario", Calendario.permiso(this)), 15f, "#CCCCCC")
                boton("ABRIR PERMISOS") { abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
                txt("Leer notificaciones: para que pueda leerte lo que dice el mensaje, no solo quién te escribió. Solo lo lee cuando tú le dices 'léeme mis mensajes'.", 14f, "#AAAAAA")
                boton("ACTIVAR LEER NOTIFICACIONES") { abrir(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                txt("Calendario: para agregar eventos, recordarlos y decirte qué tienes hoy. Solo en tu celular, no se manda a internet.", 14f, "#AAAAAA")
                boton("ACTIVAR CALENDARIO") { pedirCalendario() }
            }
            1 -> {
                txt("2. VER Y USAR EL CELULAR", 20f, negrita = true)
                txt("Para que pueda tocar Enviar, escribir y leer tu pantalla: Ajustes > Accesibilidad > ULTRON > Activar. Cuando Google pida permiso, toca Permitir.")
                txt("⚠️ Android no permite activarlo de forma automática: hay que hacerlo manualmente.", 15f, "#FFB74D")
                txt(estado("ULTRON ver y usar el celular", UltronAccessibilityService.activo(this)) + "\n" +
                    estado("ULTRON auto-enviar WhatsApp", EnviarService.activo(this)), 15f, "#CCCCCC")
                boton("ABRIR ACCESIBILIDAD") { Ajustes.verPantalla = true; abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            }
            2 -> {
                txt("3. QUE NO SE APAGUE", 20f, negrita = true)
                txt("Ajustes > Apps > ULTRON > Batería > Sin restricciones. Si no, Android cierra ULTRON y deja de escucharte.")
                val sinRestriccion = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
                txt(estado("Batería sin restricciones", sinRestriccion), 15f, "#CCCCCC")
                boton("ABRIR BATERÍA") {
                    @Suppress("BatteryLife")
                    val pedir = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                    if (!sinRestriccion && abrir(pedir, avisar = false)) return@boton
                    abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }
            3 -> {
                txt("4. TUS KEYS", 20f, negrita = true)
                txt("ULTRON piensa con internet y con tus keys. Pégalas en Ajustes, en KEYS, y toca GUARDAR KEYS: se prueban solas. Después solo pregunta: ULTRON elige cuál usar y no te vuelve a preguntar.")
                txt("NVIDIA: para código. Se saca en build.nvidia.com\nGroq: para todo lo demás. Se saca en console.groq.com\nGemini: respaldo, y para revisar capturas. Se saca en aistudio.google.com\nTavily: para buscar en internet. Se saca en app.tavily.com\nFish Audio: la voz de Gojo. Se saca en fish.audio/app/api-keys. Sin ella se usa la voz del celular.", 15f)
                txt("Para que conteste sin internet: toca CEREBRO en la pantalla principal. Hay 6, desde 1.1 GB. Escoge el que aguante tu cel: ninguno se descarga solo.", 15f)
                boton("ABRIR CEREBRO") { startActivity(Intent(this, CerebroActivity::class.java)) }
                txt("Las keys se quedan cifradas en tu celular y cada una solo viaja a su servicio. Lo que preguntas sí le llega al servicio que contesta. En la versión gratis de Gemini, Google puede usar lo que preguntas para mejorar sus productos.", 14f, "#AAAAAA")
                txt(Keys.TODAS.joinToString("\n") { estado(it.nombre, it.de().isNotEmpty()) }, 15f, "#CCCCCC")
                boton("PONER MIS KEYS") { irAjustes("keys") }
            }
            4 -> {
                txt("5. ANTI-ROBO Y VOZ", 20f, negrita = true)
                txt("En Ajustes > Anti-Robo: crea tu PIN de 4 a 6 dígitos, tu contacto de confianza y entrena tu voz diciendo 3 veces Oye ULTRON. Si te roban, manda desde otro celular: ULTRON BLOQUEAR + tu PIN")
                txt(estado("PIN", AntiRobo.hayPin()) + "\n" + estado("Contacto de confianza", Ajustes.contactoConfianza.isNotBlank()) + "\n" +
                    estado("Voz entrenada", MiVoz.entrenada()) + "\n" + estado("Anti-Robo activado", Ajustes.antiRobo), 15f, "#CCCCCC")
                boton("IR A ANTI-ROBO") { irAjustes("antirobo") }
            }
            else -> {
                txt("CÓMO USARLO", 20f, negrita = true)
                txt("Dime \"${Ajustes.palabraClave}\" y luego tu comando. Toca \"Probar\" para mandarlo al chat:", 15f, "#CCCCCC")
                for ((frase, hace) in EJEMPLOS) {
                    txt("\"$frase\"\n→ $hace", 15f)
                    boton("Probar") { terminar(frase.substringAfter(", ")) }
                }
            }
        }

        // Navegación
        if (paso < 5) boton(if (paso == 4) "SIGUIENTE: CÓMO USARLO" else "Siguiente", principal = true) { paso++; pintar() }
        else {
            boton("YA ENTENDÍ", principal = true) { terminar(null) }
            boton("EMPEZAR A USAR ULTRON", principal = true) { terminar(null) }
        }
        if (paso > 0) boton("Atrás") { paso--; pintar() }
    }

    /** Pide Calendario; si ya dijiste "no" dos veces, Android solo deja prenderlo en Ajustes de la app */
    private fun pedirCalendario() {
        if (Calendario.permiso(this)) return
        val p = Manifest.permission.READ_CALENDAR
        if (Ajustes.calendarioPedido && !shouldShowRequestPermissionRationale(p))
            abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        else requestPermissions(arrayOf(p, Manifest.permission.WRITE_CALENDAR), 9)
        Ajustes.calendarioPedido = true
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        pintar()
    }

    private fun estado(que: String, listo: Boolean) = (if (listo) "✓ " else "✗ ") + que

    private fun abrir(i: Intent, avisar: Boolean = true): Boolean = try { startActivity(i); true } catch (_: Exception) {
        if (avisar) Toast.makeText(this, "No se pudo abrir esa pantalla. Búscala en Ajustes del celular.", Toast.LENGTH_LONG).show()
        false
    }

    private fun irAjustes(seccion: String) = startActivity(Intent(this, AjustesActivity::class.java).putExtra("ir", seccion))

    /** "Ya entendí": se marca visto y regresa al chat (con el comando de prueba si picaste "Probar") */
    private fun terminar(probar: String?) {
        Ajustes.manualVisto = true
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (probar != null) i.putExtra("probar", probar)
        startActivity(i)
        finish()
    }
}
