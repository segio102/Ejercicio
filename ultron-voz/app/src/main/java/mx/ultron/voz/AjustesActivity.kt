package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Ajustes: 🧠 CEREBRO, KEYS (Gemini, Groq y Tavily), AVISOS, KEY de Fish, VOZ DE ULTRON (solo Fish), SEGUNDO PLANO, PERMISOS y contactos. Todo en SharedPreferences; esas tres keys, cifradas. */
class AjustesActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        setContentView(R.layout.activity_ajustes)

        // ===== CEREBRO y AVISOS =====
        cerebro = CerebroAjustes(this, findViewById(R.id.cajaCerebro), findViewById(R.id.cajaAvisos))
        groq = GroqAjustes(this)
        KeyAjustes(this, findViewById(R.id.cajaGemini), Gemini.ID, "Gemini", "GEMINI · para lo más potente",
            "Se usa cuando Groq no encuentra respuesta. La key es gratis, se saca en aistudio.google.com, en Get API key. Importante: en la versión gratis, Google puede usar lo que preguntas para mejorar sus productos.", "Pega aquí tu key de Gemini", Gemini::probar)
        KeyAjustes(this, findViewById(R.id.cajaTavily), Tavily.ID, "Tavily", "TAVILY · para buscar en internet",
            "Se usa cuando Groq y Gemini no encuentran respuesta, o cuando preguntas algo de hoy. La key se saca en app.tavily.com y trae 1,000 búsquedas gratis al mes. Recibe tu pregunta.", "tvly-…", Tavily::probar)

        Jornada.ajustes(this)

        // ===== TV =====
        findViewById<Button>(R.id.btnBuscarTv).setOnClickListener { startActivity(Intent(this, TvActivity::class.java).putExtra("buscar", true)) }
        findViewById<Button>(R.id.btnControlTv).setOnClickListener { startActivity(Intent(this, TvActivity::class.java)) }

        // ===== KEY DE FISH (solo para hablar) =====
        val keyFish = findViewById<EditText>(R.id.keyFish)
        val estadoFish = findViewById<TextView>(R.id.estadoFish)
        fun e(k: String) = if (k.isEmpty()) "✗ sin key" else "✓ guardada (…${k.takeLast(4)})"
        fun pintarKeys() {
            estadoFish.text = "Fish Audio: ${e(Ajustes.keyFish)}"
        }
        pintarKeys()
        findViewById<Button>(R.id.btnGuardarKeys).setOnClickListener {
            // Campo vacío = no cambiar esa key
            keyFish.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyFish = it }
            keyFish.setText("")
            pintarKeys()
            Toast.makeText(this, "Key guardada", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnBorrarFish).setOnClickListener { Ajustes.keyFish = ""; pintarKeys() }

        // ===== VOZ DE ULTRON (solo Fish) =====
        val estadoVoz = findViewById<TextView>(R.id.estadoVoz)
        fun pintarVoz() {
            estadoVoz.text = "Voz: " + (if (Ajustes.codigoFish == FISH_CODIGO_DEFAULT) "Gojo (Fish)" else "Fish …${Ajustes.codigoFish.takeLast(6)}") +
                (if (Ajustes.keyFish.isEmpty()) "\nSin key de Fish: usa la voz del celular" else "")
        }
        pintarVoz()
        findViewById<Button>(R.id.btnProbarVoz).setOnClickListener { Voz.decir(A_SUS_ORDENES) }

        // Código de voz Fish: vacío = Gojo. Al cambiarlo se borra la caché del anterior.
        val codigo = findViewById<EditText>(R.id.codigoFish)
        if (Ajustes.codigoFish != FISH_CODIGO_DEFAULT) codigo.setText(Ajustes.codigoFish)
        findViewById<Button>(R.id.btnGuardarCodigo).setOnClickListener {
            val nuevo = codigo.text.toString().trim().ifEmpty { FISH_CODIGO_DEFAULT }
            val anterior = Ajustes.codigoFish
            if (nuevo != anterior) { Voz.borrarCacheFish(anterior); Ajustes.codigoFish = nuevo }
            pintarVoz()
            Toast.makeText(this, if (nuevo == FISH_CODIGO_DEFAULT) "Voz Fish: Gojo" else "Código de voz guardado", Toast.LENGTH_SHORT).show()
        }

        Keys.ajustes(this)      // junta las tarjetas de arriba en una sola: KEYS

        // ===== SEGUNDO PLANO =====
        val swSegundo = findViewById<Switch>(R.id.swSegundoPlano)
        val swInicio = findViewById<Switch>(R.id.swInicio)
        swSegundo.isChecked = Ajustes.segundoPlano
        swInicio.isChecked = Ajustes.inicioAlPrender
        swSegundo.setOnCheckedChangeListener { _, on ->
            Ajustes.segundoPlano = on
            if (on) { Ajustes.escuchaActiva = true; EscuchaService.iniciar(this) } else EscuchaService.detener(this)
        }
        swInicio.setOnCheckedChangeListener { _, on -> Ajustes.inicioAlPrender = on }
        val swAuto = findViewById<Switch>(R.id.swAutoEnviar)
        swAuto.isChecked = Ajustes.autoEnviar
        swAuto.setOnCheckedChangeListener { _, on ->
            Ajustes.autoEnviar = on
            if (on && !EnviarService.activo(this)) aviso("Falta activar la Accesibilidad de ULTRON en PERMISOS.")
        }

        // ===== VER MI PANTALLA (apagado por default) =====
        val swPantalla = findViewById<Switch>(R.id.swVerPantalla)
        swPantalla.isChecked = Ajustes.verPantalla
        swPantalla.setOnCheckedChangeListener { _, on ->
            Ajustes.verPantalla = on
            if (!on) UltronAccessibilityService.instancia?.apagar()          // apagado → se apaga el servicio
            else if (!UltronAccessibilityService.activo(this)) {
                // Android NO deja prenderlo con un switch: hay que prender "ULTRON ver y usar el cel" a mano
                aviso("Activa \"ULTRON ver y usar el celular\" en Accesibilidad. Solo lee y toca cuando tú lo pides.")
                abrirPantalla(UltronAccessibilityService.intentAjustes(this), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else UltronAccessibilityService.instancia?.actualizarAviso()
            pintarPermisos()
        }

        // ===== MODO FOCO =====
        findViewById<Switch>(R.id.swFoco).setOnCheckedChangeListener { v, on ->
            if (!v.isPressed) return@setOnCheckedChangeListener
            if (on) { if (!Foco.activar(this, 60)) aviso("Modo foco 1 hora. Para silenciar el celular activa No molestar en PERMISOS.") }
            else Foco.desactivar(this)
            pintarFoco()
        }

        // ===== ANTI-ROBO =====
        perfil = PerfilAjustes(this)
        SkillsAjustes(this)
        antiRobo = AntiRoboAjustes(this, findViewById(R.id.cajaAntiRobo))
        apagado = ApagadoAjustes(this, findViewById(R.id.cajaApagado))
        apps = AppsAjustes(this, findViewById(R.id.cajaApps)) { pintarSpotify() }

        // ===== MI VOZ =====
        val palabra = findViewById<EditText>(R.id.palabraClave)
        val nombre = findViewById<EditText>(R.id.miNombre)
        if (Ajustes.palabraClave != WakeWord.DEFAULT) palabra.setText(Ajustes.palabraClave)
        nombre.setText(Ajustes.miNombre)
        findViewById<Button>(R.id.btnGuardarPalabra).setOnClickListener {
            Ajustes.palabraClave = palabra.text.toString().trim().ifEmpty { WakeWord.DEFAULT }
            Ajustes.miNombre = nombre.text.toString()
            EscuchaService.instancia?.actualizarEscucha()
            Toast.makeText(this, "Ahora dime \"${Ajustes.palabraClave}\"", Toast.LENGTH_SHORT).show()
        }
        val swSoloYo = findViewById<Switch>(R.id.swSoloYo)
        swSoloYo.isChecked = Ajustes.soloYo
        swSoloYo.setOnCheckedChangeListener { _, on ->
            Ajustes.soloYo = on
            EscuchaService.instancia?.actualizarEscucha()
            pintarMiVoz()
        }
        pintarMiVoz()
        findViewById<Button>(R.id.btnEntrenarVoz).setOnClickListener { entrenarVoz() }

        // ===== MIS REDES =====
        val redes = findViewById<EditText>(R.id.redes)
        findViewById<Button>(R.id.btnGuardarRedes).setOnClickListener {
            Ajustes.redesTexto = redes.text.toString()
            Toast.makeText(this, "Redes guardadas", Toast.LENGTH_SHORT).show()
        }

        // ===== SPOTIFY =====
        findViewById<Switch>(R.id.swSpotify).setOnCheckedChangeListener { _, on ->
            if (on != UltronAppPermissions.canOpen("spotify")) { UltronAppPermissions.poner("spotify", on); apps?.pintar() }
        }

        // ===== CONTACTOS =====
        val contactos = findViewById<EditText>(R.id.contactos)
        contactos.setText(Ajustes.contactosTexto)
        findViewById<Button>(R.id.btnGuardarContactos).setOnClickListener {
            Ajustes.contactosTexto = contactos.text.toString()
            Toast.makeText(this, "Contactos guardados", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnBorrarChat).setOnClickListener {
            Historial.borrar(); Toast.makeText(this, "Chat borrado", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        Sistema.appVisible = true
        pintarPermisos()
        pintarSpotify()
        val tv = ControlTv.tv
        findViewById<TextView>(R.id.estadoTv).text = if (tv == null) "Controle su TV Vios (Android TV o Google TV) por WiFi. El celular y la TV deben estar en la misma red." else "TV emparejada: ${tv.nombre}"
        findViewById<View>(R.id.btnControlTv).visibility = if (tv == null) View.GONE else View.VISIBLE
        antiRobo?.pintar()
        apagado?.pintar()
        apps?.pintar()
        cerebro?.pintar(todo = true)
        groq?.pintar()
        ventana().postDelayed(relojR, 1000)
        pintarFoco()
        irASeccion()
        findViewById<EditText>(R.id.redes).setText(Ajustes.redesTexto)   // ULTRON pudo guardar un @ nuevo
    }

    /** Desde el Manual: "IR A KEYS" / "IR A ANTI-ROBO" baja directo a esa tarjeta */
    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == AntiRoboAjustes.PEDIR_AUDIO && resultCode == RESULT_OK) data?.data?.let { antiRobo?.audioElegido(it) }
        if (requestCode == PerfilAjustes.PEDIR_FOTO && resultCode == RESULT_OK) perfil?.escogida(data)
    }

    private var cerebro: CerebroAjustes? = null
    private var groq: GroqAjustes? = null
    private fun ventana() = window.decorView
    private val relojR = Runnable { reloj() }
    private fun reloj() { cerebro?.pintar(); groq?.pintar(); ventana().postDelayed(relojR, 1000) }

    private fun irASeccion() {
        if (intent.getBooleanExtra("elegirAlarma", false)) { intent.removeExtra("elegirAlarma"); antiRobo?.elegirAlarma() }
        val seccion = intent.getStringExtra("ir") ?: return
        intent.removeExtra("ir")
        val v: View = findViewById(when (seccion) { "antirobo" -> R.id.cajaAntiRobo; "cerebro" -> R.id.cajaCerebro; "groq" -> R.id.tituloKeys; else -> R.id.keyFish })
        val tarjeta = v.parent as View
        val scroll = findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as? android.widget.ScrollView ?: return
        scroll.post { scroll.smoothScrollTo(0, tarjeta.top) }
    }

    private fun pintarFoco() {
        if (Ajustes.focoActivo && Ajustes.focoHasta in 1 until System.currentTimeMillis()) Foco.desactivar(this)
        findViewById<Switch>(R.id.swFoco).isChecked = Ajustes.focoActivo
        findViewById<TextView>(R.id.estadoFoco).text = if (Ajustes.focoActivo)
            "🎯 Activo hasta las ${FechaVoz.decirHora(Ajustes.focoHasta)}. Solo pasan tu mamá y tu contacto de confianza."
            else "Apagado. Dile: \"Oye ULTRON, ponme modo foco 1 hora\"."
    }

    private var entrenando = false
    private var antiRobo: AntiRoboAjustes? = null
    private var perfil: PerfilAjustes? = null
    private var apagado: ApagadoAjustes? = null
    private var apps: AppsAjustes? = null

    private fun pintarMiVoz(extra: String = "") {
        val t = findViewById<TextView>(R.id.estadoMiVoz)
        t.text = when {
            !Ajustes.soloYo -> "Modo fiesta: responde a cualquiera que diga \"${Ajustes.palabraClave}\"."
            Build.VERSION.SDK_INT < 33 -> "Tu Android es menor a 13: solo se usa la palabra clave, no se puede verificar la voz."
            Ajustes.audioPropioNoJala -> "El reconocedor de voz de tu celular no permite verificar la voz: solo se usa la palabra clave."
            !MiVoz.entrenada() -> "Falta entrenar tu voz. Mientras tanto, responde a cualquiera que diga la palabra clave."
            else -> "✓ Voz entrenada: solo responde a tu voz."
        } + extra
        findViewById<Button>(R.id.btnEntrenarVoz).text = if (MiVoz.entrenada()) "Volver a entrenar mi voz" else "Entrenar mi voz"
    }

    /** Dices 3 veces "Oye ULTRON". Se graba solo en memoria, se sacan 13 números y el audio se tira. */
    private fun entrenarVoz() {
        if (entrenando) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 5); return
        }
        entrenando = true
        val estado = findViewById<TextView>(R.id.estadoMiVoz)
        val frase = Ajustes.palabraClave
        EscuchaService.instancia?.pausar()
        Voz.parar()
        Thread {
            val tomas = ArrayList<MiVoz.Huella>()
            var intentos = 0
            while (tomas.size < 3 && intentos < 6) {
                intentos++
                runOnUiThread { estado.text = "🎙 Di \"$frase\" (${tomas.size + 1} de 3)…" }
                Thread.sleep(500)
                val (pcm, n) = try { MiVoz.grabar(2500) } catch (e: Exception) { ShortArray(0) to 0 }
                val h = MiVoz.huella(pcm, n)
                if (h == null) { runOnUiThread { estado.text = "No se escuchó bien. Repite un poco más fuerte…" }; Thread.sleep(1200) }
                else tomas.add(h)
            }
            runOnUiThread {
                entrenando = false
                EscuchaService.instancia?.reanudar()
                if (tomas.size < 3) { pintarMiVoz("\nNo se pudo entrenar: busca un lugar sin ruido e intenta de nuevo."); return@runOnUiThread }
                val propio = MiVoz.guardar(tomas)
                Ajustes.audioPropioNoJala = false   // con voz nueva se vuelve a intentar
                EscuchaService.instancia?.actualizarEscucha()
                pintarMiVoz("\nCoincidencia entre las 3 tomas: ${(propio * 100).toInt()}%.")
            }
        }.start()
    }

    /** Es el mismo permiso que el de APPS PERMITIDAS */
    private fun pintarSpotify() { findViewById<Switch>(R.id.swSpotify).isChecked = UltronAppPermissions.canOpen("spotify") }

    override fun onPause() {
        Sistema.appVisible = false
        super.onPause()
        ventana().removeCallbacks(relojR)
    }

    // ================= Permisos =================
    /** Cada permiso con para qué es, si está activo y un botón para activarlo */
    private fun pintarPermisos() {
        val caja = findViewById<LinearLayout>(R.id.listaPermisos)
        caja.removeAllViews()
        fun concedido(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        fun pedir(p: String) {
            if (concedido(p)) return
            if (shouldShowRequestPermissionRationale(p) || !Ajustes.permisosPedidos) requestPermissions(arrayOf(p), 5)
            else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        val notisOk = Build.VERSION.SDK_INT < 33 || concedido(Manifest.permission.POST_NOTIFICATIONS)
        fila(caja, "Micrófono en segundo plano", concedido(Manifest.permission.RECORD_AUDIO),
            "Para oír \"Ultron\". Con el modo segundo plano sigue oyendo con la pantalla apagada; Android lo permite por la notificación \"ULTRON activo\". Sin ese modo no se usa el micrófono.") {
            pedir(Manifest.permission.RECORD_AUDIO)
        }
        fila(caja, "Notificaciones", notisOk,
            "Para la notificación \"ULTRON activo\", las alarmas, los recordatorios y los avisos cuando no puede hablar.") {
            if (Build.VERSION.SDK_INT >= 33) pedir(Manifest.permission.POST_NOTIFICATIONS)
        }
        fila(caja, "Alarmas exactas", Sistema.alarmasExactas(this),
            "Para que alarmas, timers y recordatorios suenen al minuto exacto, aunque el celular esté dormido.") {
            abrirPantalla(Sistema.pantallaAlarmasExactas(this), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        fila(caja, "Batería sin restricciones", Sistema.bateriaLibre(this),
            "Para que Android no cierre a ULTRON cuando apagas la pantalla.") {
            abrirPantalla(Sistema.pantallaBateria(this), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        fila(caja, "Inicio al encender el celular", Ajustes.inicioAlPrender,
            "Ya viene incluido. Al encender el celular reprograma tus alarmas y recordatorios. Android 14 o posterior no permite activar el micrófono solo: te deja una notificación para tocarla.") {
            findViewById<Switch>(R.id.swInicio).isChecked = true
        }
        fila(caja, "Leer notificaciones", NotisService.activo(this),
            "Para avisarte quién te escribió y leerte lo que dice el mensaje cuando tú se lo pides. Solo en tu celular, no se guarda.") {
            abrirPantalla(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, NotisService::class.java).flattenToString()),
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        fila(caja, "Accesibilidad (auto-enviar WhatsApp)", EnviarService.activo(this),
            "Se usa solo cuando tú lo pides: envía en WhatsApp y en Instagram solo deja el mensaje escrito, sin enviarlo. No lee ni toca nada más.") {
            abrirPantalla(Intent(Settings.ACTION_ACCESSIBILITY_DETAILS_SETTINGS)
                .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(this, EnviarService::class.java).flattenToString()),
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        if (Ajustes.verPantalla) fila(caja, "Accesibilidad (ver y usar el celular)", UltronAccessibilityService.activo(this),
            "Para \"¿qué dice aquí?\", \"presiona…\", \"escribe…\", \"bájale\" y \"regrésate\". Solo cuando tú lo pides, todo en el celular, sin capturas de pantalla.") {
            abrirPantalla(UltronAccessibilityService.intentAjustes(this), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        fila(caja, "Mostrar sobre otras apps", Settings.canDrawOverlays(this),
            "Solo para abrir la app que pediste (o a la que dijiste que sí) mientras ULTRON está en segundo plano. Sin esto te deja una notificación para tocarla.") {
            abrirPantalla(Sistema.pantallaSobreApps(this), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        fila(caja, "Contactos", concedido(Manifest.permission.READ_CONTACTS),
            "Para \"mándale a Pedro…\" y \"llama a Pedro\": busca el número en tus contactos. Sin esto solo usa la lista de CONTACTOS de abajo.") {
            pedir(Manifest.permission.READ_CONTACTS)
        }
        fila(caja, "Llamadas", concedido(Manifest.permission.CALL_PHONE),
            "Para \"llama a…\": marca directo, solo después de que digas que sí.") {
            pedir(Manifest.permission.CALL_PHONE)
        }
        fila(caja, "Calendario", Calendario.permiso(this),
            "Para agregar eventos y decirte qué tienes hoy. Solo en tu celular") {
            val p = Manifest.permission.READ_CALENDAR
            if (Ajustes.calendarioPedido && !shouldShowRequestPermissionRationale(p))
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            else requestPermissions(arrayOf(p, Manifest.permission.WRITE_CALENDAR), 5)
            Ajustes.calendarioPedido = true
        }
        fila(caja, "No molestar (Modo Foco)", Foco.permisoNoMolestar(this),
            "Para que el modo foco silencie el celular. Solo pasan alarmas, la voz de ULTRON y llamadas de tus favoritos; ULTRON te avisa si te escribe tu mamá o tu contacto de confianza.") {
            abrirPantalla(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        }
        // Anti-Robo
        fila(caja, "SMS (Anti-Robo)", concedido(Manifest.permission.RECEIVE_SMS) && concedido(Manifest.permission.SEND_SMS),
            "Para recibir \"ULTRON BLOQUEAR + PIN\" por SMS y mandarle tu ubicación a tu contacto de confianza. Solo lee comandos de ULTRON.") {
            requestPermissions(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS), 5)
        }
        fila(caja, "Teléfono (Anti-Robo)", concedido(Manifest.permission.READ_PHONE_STATE),
            "Para detectar un cambio de SIM y bloquear el celular.") {
            pedir(Manifest.permission.READ_PHONE_STATE)
        }
        val ubi = concedido(Manifest.permission.ACCESS_FINE_LOCATION)
        val ubiSiempre = Build.VERSION.SDK_INT < 29 || concedido(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        fila(caja, "Ubicación (lugares y Anti-Robo)", ubi && ubiSiempre,
            "Solo para avisarte cuando llegues a un lugar que tú me pediste. No se manda a internet. En Anti-Robo, solo se manda a tu contacto de confianza cuando lo pides con PIN. Pon \"Permitir todo el tiempo\" para que funcione con el celular guardado.") {
            if (!ubi) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 5)
            else if (Build.VERSION.SDK_INT >= 29) requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 5)
        }
    }

    private fun fila(caja: LinearLayout, titulo: String, ok: Boolean, para: String, activar: () -> Unit) {
        val dp = resources.displayMetrics.density
        caja.addView(TextView(this).apply {
            text = "${if (ok) "✓" else "✗"} $titulo"
            setTextColor(if (ok) Color.parseColor("#66DD66") else Color.parseColor("#FF5555"))
            textSize = 16f
            setPadding(0, (14 * dp).toInt(), 0, 0)
        })
        caja.addView(TextView(this).apply { text = para; setTextColor(Color.parseColor("#AAAAAA")); textSize = 14f })
        if (!ok) caja.addView(Button(this).apply {
            text = "Activar"
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#330000"))
            setOnClickListener { activar() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (52 * dp).toInt()))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        pintarPermisos()
        antiRobo?.pintar()
        if (Ajustes.segundoPlano) EscuchaService.iniciar(this)
    }

    private fun abrirPantalla(exacta: Intent, general: Intent) {
        try { startActivity(exacta) } catch (_: Exception) {
            try { startActivity(general) } catch (_: Exception) { aviso("No pude abrir los ajustes del celular.") }
        }
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}
