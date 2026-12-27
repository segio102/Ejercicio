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

/** Ajustes: KEYS, VOZ DE ULTRON (solo Fish), CÓMO HABLA, AVISOS, SEGUNDO PLANO, PERMISOS y contactos. Todo en SharedPreferences; las keys, cifradas. */
class AjustesActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        setContentView(R.layout.activity_ajustes)
        findViewById<TextView>(R.id.versionUltron).text = "Ultron ${Actualiza.version(this)}"

        habla = HablaAjustes(this, findViewById(R.id.cajaHabla), findViewById(R.id.cajaAvisos))
        Jornada.ajustes(this)
        AhorroDatos.ajustes(this)

        // ===== VOZ DE ULTRON (solo Fish) =====
        val estadoVoz = findViewById<TextView>(R.id.estadoVoz)
        fun pintarVoz() {
            estadoVoz.text = "Voz: " + when (Ajustes.codigoFish) { FISH_ULTRON -> "Ultron (Fish)"; FISH_GOJO -> "Gojo (Fish)"; else -> "Fish …${Ajustes.codigoFish.takeLast(6)}" } +
                Keys.faltaVoz()
        }
        pintarVoz()
        findViewById<Button>(R.id.btnProbarVoz).setOnClickListener { Voz.decir(A_SUS_ORDENES) }

        // Código de voz Fish: vacío = Ultron. Al cambiarlo se borra la caché del anterior. GRATIS solo trae la de Ultron.
        val codigo = findViewById<EditText>(R.id.codigoFish)
        if (Ajustes.codigoFish != FISH_ULTRON) codigo.setText(Ajustes.codigoFish)
        fun voz(nuevo: String): Boolean {
            if (Plan.pro && !Modulos.vozPro && nuevo != FISH_ULTRON) { Toast.makeText(this, "Te falta el módulo Voz rápida, Gojo y clonar voz.", Toast.LENGTH_LONG).show(); Modulos.abrir(this); return false }
            if (!Plan.pro && nuevo != FISH_ULTRON) { Toast.makeText(this, "${Plan.ES_PRO} GRATIS solo trae la voz de Ultron.", Toast.LENGTH_LONG).show(); return false }
            val anterior = Ajustes.codigoFish
            if (nuevo != anterior) { Voz.borrarCacheFish(anterior); Ajustes.codigoFish = nuevo }
            codigo.setText(if (nuevo == FISH_ULTRON) "" else nuevo)
            pintarVoz()
            return true
        }
        findViewById<Button>(R.id.btnVozUltron).setOnClickListener { if (voz(FISH_ULTRON)) Voz.decir(A_SUS_ORDENES) }
        findViewById<Button>(R.id.btnVozGojo).setOnClickListener { if (voz(FISH_GOJO)) Voz.decir(A_SUS_ORDENES) }
        findViewById<Button>(R.id.btnGuardarCodigo).setOnClickListener {
            // También sirve el link completo: fish.audio/m/<id>
            val nuevo = codigo.text.toString().trim().let { x -> Regex("fish\\.audio/(?:[a-z-]+/)?m/([A-Za-z0-9]+)").find(x)?.groupValues?.get(1) ?: x }.ifEmpty { FISH_ULTRON }
            if (voz(nuevo)) Toast.makeText(this, when (nuevo) { FISH_ULTRON -> "Voz Fish: Ultron"; FISH_GOJO -> "Voz Fish: Gojo"; else -> "Código de voz guardado" }, Toast.LENGTH_SHORT).show()
        }

        Keys.ajustes(this)
        findViewById<Button>(R.id.btnTutorial).setOnClickListener { startActivity(Intent(this, ManualActivity::class.java)) }
        findViewById<Button>(R.id.btnModulos).setOnClickListener { startActivity(Intent(this, ModulosActivity::class.java)) }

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
        val nombre = findViewById<EditText>(R.id.miNombre)
        nombre.setText(Ajustes.miNombre)
        pintarNombre()
        findViewById<Button>(R.id.btnGuardarNombre).setOnClickListener {
            guardarNombre()
            Toast.makeText(this, if (Ajustes.miNombre.isEmpty()) "Te saludo sin nombre" else "Listo, ${Ajustes.miNombre}", Toast.LENGTH_SHORT).show()
        }
        SkillsAjustes(this)
        vigia = VigiaAjustes(this, findViewById(R.id.cajaVigilar))
        antiRobo = AntiRoboAjustes(this, findViewById(R.id.cajaAntiRobo))
        apagado = ApagadoAjustes(this, findViewById(R.id.cajaApagado))
        apps = AppsAjustes(this, findViewById(R.id.cajaApps)) { pintarSpotify() }

        // ===== MI VOZ =====
        val palabra = findViewById<EditText>(R.id.palabraClave)
        if (Ajustes.palabraClave != WakeWord.DEFAULT) palabra.setText(Ajustes.palabraClave)
        findViewById<Button>(R.id.btnGuardarPalabra).setOnClickListener {
            Ajustes.palabraClave = palabra.text.toString().trim().ifEmpty { WakeWord.DEFAULT }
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

        // TV, BOCINAS, ALARMAS e INTERNET se ponen después de PERFIL; las KEYS van hasta arriba
        Hogar.ajustes(this)
        val tarjeta = findViewById<View>(R.id.cajaKeys).parent as View
        (tarjeta.parent as ViewGroup).let { it.removeView(tarjeta); it.addView(tarjeta, 3) }
    }

    override fun onResume() {
        super.onResume()
        Sistema.appVisible = true
        findViewById<TextView>(R.id.estadoVoz).let { it.text = it.text.toString().substringBefore('\n') + Keys.faltaVoz() }
        pintarPermisos()
        pintarSpotify()
        antiRobo?.pintar()
        apagado?.pintar()
        apps?.pintar()
        vigia?.pintar()
        habla?.pintar()
        pintarFoco()
        irASeccion()
        findViewById<EditText>(R.id.redes).setText(Ajustes.redesTexto)   // ULTRON pudo guardar un @ nuevo
    }

    /** Desde el tutorial: "PONER MIS CLAVES" / "IR A ANTI-ROBO" baja directo a esa tarjeta */
    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == AntiRoboAjustes.PEDIR_AUDIO && resultCode == RESULT_OK) data?.data?.let { antiRobo?.audioElegido(it) }
        if (requestCode == PerfilAjustes.PEDIR_FOTO && resultCode == RESULT_OK) perfil?.escogida(data)
    }

    private var habla: HablaAjustes? = null

    private fun irASeccion() {
        if (intent.getBooleanExtra("elegirAlarma", false)) { intent.removeExtra("elegirAlarma"); antiRobo?.elegirAlarma() }
        val seccion = intent.getStringExtra("ir") ?: return
        intent.removeExtra("ir")
        val v: View = findViewById(when (seccion) { "antirobo" -> R.id.cajaAntiRobo; "nombre" -> R.id.miNombre; "vigilar" -> R.id.cajaVigilar; "permisos" -> R.id.listaPermisos; else -> R.id.cajaKeys })
        val tarjeta = v.parent as View
        val scroll = findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as? android.widget.ScrollView ?: return
        // De "Abrir KEYS": directo al campo de la que falta, listo para pegar
        val campo = intent.getStringExtra("key")?.takeIf { it.isNotEmpty() }?.let { v.findViewWithTag<View>("key $it") }
        intent.removeExtra("key")
        scroll.post {
            val r = android.graphics.Rect()
            if (campo != null) { campo.requestFocus(); scroll.offsetDescendantRectToMyCoords(campo, r) }
            scroll.smoothScrollTo(0, if (campo != null) r.top - scroll.height / 4 else tarjeta.top + if (seccion == "vigilar") v.top else 0)
        }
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
    private var vigia: VigiaAjustes? = null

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

    /** Así te va a saludar en la pantalla principal */
    private fun pintarNombre() { findViewById<TextView>(R.id.ejemploNombre).text = "Ultron te saluda así: \"" + Saludo.texto(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), Ajustes.miNombre, 0, 0) + "\"" }
    private fun guardarNombre() { Ajustes.miNombre = findViewById<EditText>(R.id.miNombre).text.toString(); pintarNombre() }

    /** Es el mismo permiso que el de APPS PERMITIDAS */
    private fun pintarSpotify() { findViewById<Switch>(R.id.swSpotify).isChecked = UltronAppPermissions.canOpen("spotify") }

    override fun onPause() {
        Sistema.appVisible = false
        guardarNombre()      // lo escribiste y te saliste sin picar Guardar
        super.onPause()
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
            try { startActivity(general) } catch (_: Exception) { aviso("No pude abrir los ajustes del celular. Ábrelos tú y busca ULTRON.") }
        }
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}
