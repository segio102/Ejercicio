package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * EL TUTORIAL: pasos cortos y al final lo que le puedes pedir. Anterior, Siguiente y Saltar siempre, también la primera vez.
 * Se abre solo hasta que lo terminas o lo saltas; después, con "Ver tutorial" en Ajustes o con el "?".
 * «Así» se marcan los nombres de botones: se pintan en negritas, y tienen que decir lo mismo que el botón de verdad.
 */
class ManualActivity : Activity() {
    companion object {
        /** Lo que se le puede pedir → lo que hace */
        private val EJEMPLOS = listOf(
            "mándale a Pedro hola" to "manda WhatsApp (te pregunta antes)",
            "pon en YouTube shorts de gatos" to "abre Shorts",
            "pon en Spotify Bad Bunny" to "pone música",
            "¿qué dice aquí?" to "lee tu pantalla",
            "presiona Enviar" to "toca el botón",
            "¿qué hora es?" to "dice la hora sin internet",
            "léeme mis mensajes" to "te lee los últimos 3 con texto completo",
            "¿qué me dijo Pedro?" to "te lee lo que te dijo Pedro",
            "pon en mi calendario tarea mañana a las 5" to "lo agrega y avisa 15 min antes",
            "¿qué tengo hoy?" to "te lee todo lo que tienes hoy",
            "recuérdame llamar a Pedro en 10 minutos" to "programa un recordatorio",
            "avísame a las 8 que tome agua" to "te avisa a esa hora aunque esté cerrado",
            "cuéntame un chiste" to "te lo cuenta",
            "¿quién ganó ayer?" to "lo busca en internet y te da el dato, con sus links (PRO)",
            "hazme una imagen de un dragón rojo de noche" to "la dibuja con internet y la guarda en tu Galería",
            "hazme un video de un dragón volando" to "lo genera con tu API Key de video; la de Zhipu es gratis (Ajustes > Skills)",
            "enciende la TV" to "controla tu TV por WiFi",
            "abre Netflix en la TV" to "también sube el volumen, escribe en la TV y más",
            "modo entrenador" to "abre Fuercitas, si ya lo instalaste en Módulos",
            "modo escuela" to "abre tus lecciones de secundaria. Ahí le mandas fotos de tus apuntes y te hace el resumen (PRO)",
            "explícame un tema" to "escoges el tema y te lo explica",
            "repásame lo que fallé" to "te pregunta otra vez lo que fallaste",
            "hoy gasté 150 en comida" to "lo registra en Modo Negocio",
            "¿cuánto llevo guardado?" to "dice el progreso de tu meta",
            "crea un archivo juego.py" to "hace el código completo y lo guarda en Descargas, con su link (PRO)",
            "dame el archivo" to "te entrega completo el último código (PRO)",
            "prueba mis keys" to "dice cuáles funcionan",
            "modo diseñador" to "crea páginas, logos, tarjetas, pantallas de apps y fondos en estilo neon (PRO)",
            "apúntame llevar cartulina mañana" to "te lo guarda",
            "¿qué me apuntaste?" to "te lee tus notas",
            "anota que hoy entrené pierna" to "lo guarda en tu diario. Luego pregúntale ¿qué anoté hoy? Está en Ajustes, hasta abajo",
        )
        private const val AHORRAR = "Ahorrar datos"
        private const val CEREBRO = "🧠 CEREBRO"
        private const val GUARDAR_KEYS = "GUARDAR KEYS"
        private val MARCA = Regex("«(.+?)»")
    }

    private var paso = 0
    private val dp by lazy { resources.displayMetrics.density }
    private lateinit var caja: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var cuenta: TextView
    private lateinit var avance: ProgressBar
    private lateinit var saltar: Button
    private lateinit var anterior: Button
    private lateinit var siguiente: Button

    /** Cada paso: su título y lo que muestra */
    private val pasos: List<Pair<String, () -> Unit>> by lazy { listOf(
        "Permisos" to ::permisos, "Tus claves" to ::claves, "Elige tu modelo" to ::modelo, getString(R.string.hablar) to ::hablar, AHORRAR to ::ahorro,
        "Tus lecciones" to ::lecciones, "Examen y repaso" to ::examen, "Atajos y tu nombre" to ::atajos, VigiaAjustes.NOMBRE to ::vigilar, "Si algo falla" to ::fallas, "Actualizar sin perder nada" to ::actualizar, "Qué le puedes pedir" to ::pedir) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        paso = (b?.getInt("paso") ?: 0).coerceIn(0, pasos.size - 1)
        fun px(n: Int) = (n * dp).toInt()
        cuenta = TextView(this).apply { textSize = 15f; setTextColor(Color.parseColor("#CCCCCC")); gravity = Gravity.CENTER }
        avance = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = pasos.size; progressTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A")); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(4), px(20), px(24)) }
        scroll = ScrollView(this).apply { addView(caja) }
        fun nav(t: String, color: String, al: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false; textSize = 16f; maxLines = 1; setTextColor(Color.WHITE); setPadding(px(4), 0, px(4), 0)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor(color)); setOnClickListener { al() }
        }
        saltar = nav("Saltar", "#330000") { terminar(null) }
        anterior = nav("Anterior", "#330000") { ir(paso - 1) }
        siguiente = nav("Siguiente", "#FF1A1A") { if (paso < pasos.size - 1) ir(paso + 1) else terminar(null) }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK)
            addView(cuenta, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(12) })
            addView(avance, LinearLayout.LayoutParams(-1, px(12)).apply { marginStart = px(20); marginEnd = px(20) })
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(LinearLayout(this@ManualActivity).apply {
                setPadding(px(8), px(6), px(8), px(8))
                for (x in listOf(saltar, anterior, siguiente)) addView(x, LinearLayout.LayoutParams(0, px(56), if (x === siguiente) 1.2f else 1f))
            }, LinearLayout.LayoutParams(-1, -2))
        })
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("paso", paso) }
    override fun onResume() { super.onResume(); pintar() }   // al regresar de Ajustes se ve si ya quedó ✓

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() { if (paso > 0) ir(paso - 1) else terminar(null) }

    private fun ir(n: Int) { paso = n.coerceIn(0, pasos.size - 1); pintar(); scroll.scrollTo(0, 0) }

    private fun ok(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun pintar() {
        caja.removeAllViews()
        cuenta.text = "Tutorial: paso ${paso + 1} de ${pasos.size}"
        avance.progress = paso + 1
        anterior.isEnabled = paso > 0
        anterior.setTextColor(Color.parseColor(if (paso > 0) "#FFFFFF" else "#777777"))
        siguiente.text = if (paso < pasos.size - 1) "Siguiente" else "Terminar"
        saltar.visibility = if (paso < pasos.size - 1) View.VISIBLE else View.INVISIBLE      // en el último ya es Terminar
        val (titulo, muestra) = pasos[paso]
        txt("${paso + 1}. $titulo", 23f, "#FF5A5A", true)
        muestra()
    }

    /** Lo que va «así» es un botón de la app */
    private fun txt(t: String, tam: Float = 17f, color: String = "#FFFFFF", negrita: Boolean = false) {
        val s = SpannableStringBuilder()
        var i = 0
        for (m in MARCA.findAll(t)) {
            s.append(t, i, m.range.first)
            val de = s.length
            s.append(m.groupValues[1])
            s.setSpan(StyleSpan(Typeface.BOLD), de, s.length, 0); s.setSpan(ForegroundColorSpan(Color.parseColor("#FF8A80")), de, s.length, 0)
            i = m.range.last + 1
        }
        s.append(t, i, t.length)
        caja.addView(TextView(this).apply {
            text = s; textSize = tam; setTextColor(Color.parseColor(color)); setLineSpacing(0f, 1.12f)
            if (negrita) setTypeface(null, Typeface.BOLD)
            setPadding(0, (12 * dp).toInt(), 0, 0)
        })
    }
    /** Con sus páginas para picarlas. Aquí no van «botones». */
    private fun links(t: String, tam: Float = 17f, color: String = "#FFFFFF") { txt(t, tam, color); Enlaces.poner(caja.getChildAt(caja.childCount - 1) as TextView) }
    private fun nota(t: String) = txt(t, 15f, "#BBBBBB")
    private fun lista(vararg t: String) { t.forEachIndexed { i, x -> txt("${i + 1}) $x") } }
    private fun boton(t: String, click: () -> Unit) = caja.addView(Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE)
        backgroundTintList = ColorStateList.valueOf(Color.parseColor("#5A0000"))
        setOnClickListener { click() }
    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (54 * dp).toInt()).apply { topMargin = (10 * dp).toInt() })

    // ================= Los pasos =================
    private fun permisos() {
        txt("Activa solo lo que vayas a usar. Lo demás puede esperar: lo activas después aquí o en Ajustes. ✓ es que ya está.")
        /** Uno por uno, con lo que ganas. Si ya está, no estorba con su botón. */
        fun uno(que: String, listo: Boolean, gana: String, boton: String, pedir: () -> Unit) {
            txt(estado(que, listo), 17f, negrita = true)
            nota(gana)
            if (!listo) boton(boton, pedir)
        }
        uno("Micrófono", ok(Manifest.permission.RECORD_AUDIO), "Para que hables con Ultron en vez de escribir.", "Activar micrófono") {
            Ajustes.micPedido = true
            permiso.pedir(Manifest.permission.RECORD_AUDIO)
        }
        uno("Notificaciones", Build.VERSION.SDK_INT < 33 || ok(Manifest.permission.POST_NOTIFICATIONS), "Para que veas tus alarmas, recordatorios y avisos.", "Activar notificaciones") { permiso.pedir(NOTIFICACIONES) }
        uno("Contactos", ok(Manifest.permission.READ_CONTACTS), "Para que le digas el nombre y encuentre el número. Se quedan en tu cel.", "Activar contactos") { Ajustes.contactosPedidos = true; permiso.pedir(Manifest.permission.READ_CONTACTS) }
        uno("Teléfono", ok(Manifest.permission.CALL_PHONE), "Para que marque solo cuando le pides una llamada. Sin él, te deja el número listo y tú picas llamar.", "Activar teléfono") { permiso.pedir(Manifest.permission.CALL_PHONE) }
        uno("Calendario", Calendario.permiso(this), "Para agregar eventos y decirte qué tienes hoy. Se queda en tu cel.", "Activar calendario") { pedirCalendario() }

        txt(estado("Leer notificaciones", NotisService.activo(this)), 17f, negrita = true)
        nota("Para leerte tus notificaciones cuando le digas \"lee mis notificaciones\" o \"qué dice\". Guarda las últimas 20 solo en tu cel, aunque las quites de la barra. Se borran con el chat.")
        boton("Activar leer notificaciones") { abrir(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }

        txt(estado("Ver y usar el celular", UltronAccessibilityService.activo(this)) + "\n" + estado("Auto-enviar WhatsApp", EnviarService.activo(this)), 17f, negrita = true)
        nota("Para que toque Enviar, escriba y lea tu pantalla. En Accesibilidad busca ULTRON y préndelo. Android no deja hacerlo solo. Si te dice que es un ajuste restringido: Ajustes del cel > Apps > ULTRON > los 3 puntitos > Permitir ajustes restringidos.")
        boton("Abrir accesibilidad") { Ajustes.verPantalla = true; abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        val sinRestriccion = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        txt(estado("Batería sin restricciones", sinRestriccion), 17f, negrita = true)
        nota("Si no, Android cierra a Ultron y deja de escucharte.")
        boton("Abrir batería") {
            @Suppress("BatteryLife")
            val pedir = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            if (!sinRestriccion && abrir(pedir, avisar = false)) return@boton
            abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    private fun claves() {
        txt("Una clave (key) es como una contraseña que deja a Ultron pensar con internet. Empieza con la de NVIDIA, que es la del modelo principal.")
        links("1) Entra a build.nvidia.com, haz tu cuenta y crea tu key. Empieza con nvapi-. Cópiala.")
        txt("2) Pica aquí abajo Poner mis claves. Te lleva a Ajustes > KEYS.")
        txt("3) Pégala donde dice NVIDIA (Nemotron).")
        txt("4) Pica «$GUARDAR_KEYS». Se prueba sola y te digo si sirve.")
        boton("Poner mis claves") { irAjustes("keys") }
        txt("Ya tienes:\n" + Keys.TODAS.joinToString("\n") { estado(it.nombre, it.de().isNotEmpty()) }, 16f, "#CCCCCC")
        txt("¿Quieres PRO gratis?", 18f, negrita = true)
        txt("Con tu key de Groq o de Gemini, además, te damos PRO gratis: sin anuncios, y con fotos, código e internet en vivo. La de NVIDIA no da PRO.")
        links("Groq: contesta rápido. Se saca en console.groq.com\nGemini: también ve tus fotos. Se saca en aistudio.google.com", 16f, "#DDDDDD")
        txt("Estas ayudan, pero no son obligatorias:")
        links("Tavily: busca en internet. Se saca en app.tavily.com\nFish Audio: la voz de Ultron. Se saca en [fish.audio](https://fish.audio). Sin ella suena la voz de tu cel.", 16f, "#DDDDDD")
        nota("Se guardan cifradas en tu cel y cada una solo viaja a su servicio. Lo que preguntas y las fotos que le pides revisar sí le llegan al servicio que contesta, como NVIDIA o Gemini. En la versión gratis de Gemini, Google puede usar lo que preguntas para mejorar sus productos. No le pases tus claves a nadie.")
    }

    private fun modelo() {
        txt("El modelo es quien piensa las respuestas. Se escoge en Ajustes > KEYS, donde dice \"Cerebro: ¿quién contesta el chat?\".")
        txt("«Nemotron»: el principal. Ya viene puesto y usa tu key de NVIDIA. También ve fotos, pero las fotos son de PRO y esa key no te lo da.\n«Gemini»: contesta con tu key de Gemini y también ve fotos. Esa key sí te da PRO gratis.\n«Automático»: Ultron escoge solo, según lo que pidas y las keys que tengas.")
        txt("El que tiene ✓ es el que está puesto. Si te falta su key, ahí mismo te digo cuál.")
        txt("Si NVIDIA quita un modelo, lo cambias ahí mismo, en \"Modelo NVIDIA\", y picas «Probar modelos». Vacío = el que ya viene.")
        boton("Elegir mi modelo") { irAjustes("keys") }
        txt("¿Sin internet?", 18f, negrita = true)
        txt("Pica «$CEREBRO» en la pantalla principal y descarga uno que aguante tu cel. Pesan desde 1.1 GB: mejor con WiFi. Ninguno se descarga solo.")
        boton("Ver cerebros sin internet") { startActivity(Intent(this, CerebroActivity::class.java)) }
    }

    private fun hablar() {
        lista("Pica «${getString(R.string.hablar)}», arriba en la pantalla principal, junto al título.",
            "Cuando diga Te escucho, habla normal. Ultron se da cuenta de cuándo acabas.",
            "Te contesta hablando y te deja todo escrito en el chat.",
            "Luego te vuelve a escuchar solo. No tienes que picar otra vez.")
        txt("¿Quieres que se calle? Pica «${getString(R.string.callar)}»: corta la voz y te escucha.")
        txt("¿Ya acabaron? Pica «${getString(R.string.terminar_platica)}», o dile \"ya es todo\".")
        nota("Si se te va el avión y no hablas, se cierra solo. Antes de mandar un mensaje siempre te pregunta.")
        txt("También puedes llamarlo de lejos: di \"${Ajustes.palabraClave}\" y lo que quieras. Se prende con el botón de la oreja, al lado de ese. Gasta más batería.")
    }

    private fun ahorro() {
        txt("Si andas con datos del cel, préndelo para gastar menos.")
        lista("En la pantalla principal, entre TV y Bocinas, pica «Datos OFF».", "Cambia a «Datos ON» y se pone verde. Listo, ya está prendido.", "Para apagarlo, pícale otra vez.")
        txt("También está en Ajustes, con el nombre «$AHORRAR».")
        txt("Prendido: Ultron contesta más corto, la voz pesa menos y antes de descargar algo pesado te dice cuánto pesa y te pide permiso.")
        nota("Tus lecciones siguen funcionando sin internet. Nunca se prende solo.")
    }

    private fun lecciones() {
        lista("Pica «${getString(R.string.escuela)}» en la pantalla principal.", "Escoge tu grado: 1°, 2° o 3° de secundaria.", "Escoge la materia y luego la lección.", "Lee la explicación y el ejemplo, y contesta los ejercicios. Ahí mismo ves si estuvo bien y por qué.")
        txt("¿No le entendiste? Pica «Ampliar explicación» y Ultron te lo explica con otras palabras. Eso sí ocupa internet.")
        nota("Las lecciones ya vienen en la app: sirven sin internet. Tu avance se guarda solo en tu cel.")
        boton("Abrir Escuela") { startActivity(Intent(this, EscuelaActivity::class.java)) }
    }

    private fun examen() {
        txt("«${Rapidos.EXAMEN}»: 5 preguntas rápidas de una materia o de todo lo que llevas.")
        txt("«${Rapidos.REPASO}»: te pregunta otra vez lo que fallaste. Cuando la aciertas 2 veces, sale de la lista. Ultron se acuerda de qué temas te cuestan más y te pregunta más de esos.")
        txt("Meta del día: cuántas lecciones quieres hacer. Se cambia en Escuela, en «Cambiar meta del día».")
        txt("Racha: los días seguidos que has estudiado. Con una lección o un examen al día no se pierde.")
        nota("Todo eso se guarda en tu cel.")
    }

    private fun atajos() {
        txt("En la pantalla principal hay 4 botones rápidos. Desliza la fila de lado para verlos todos:")
        txt("«${Rapidos.EXPLICA}»: buscas el tema y te lo explica.\n«${Rapidos.EXAMEN}»: vas directo al examen.\n«${Rapidos.REPASO}»: vas directo a tus errores.\n«${Rapidos.SEGUIR}»: sigues donde te quedaste.")
        nota("También se lo puedes decir con esas mismas palabras.")
        txt("Tu nombre", 18f, negrita = true)
        txt("Al abrir, Ultron te saluda según la hora y te dice cuántas lecciones llevas hoy. Para cambiar cómo te dice: Ajustes > PERFIL, escribe tu nombre y pica «${getString(R.string.guardar_nombre)}».")
        boton("Cambiar mi nombre") { irAjustes("nombre") }
    }

    private fun vigilar() {
        txt("Si usas Claude Code en Termux, Ultron lo cuida mientras duermes: cada 3 minutos revisa Termux y, si se paró, le escribe que siga.")
        lista("En Ajustes > Skills prende «${VigiaAjustes.NOMBRE}» y activa lo que salga con ✗.",
            "Pica «Abrir Termux» y deja Claude abierto. Conecta el cargador.",
            "Regresa y pica «Prueba ahora»: te dice qué ve y si puede escribir, sin escribir nada.",
            "Deja Termux al frente y no bloquees el cel. La pantalla se queda prendida con poco brillo.")
        txt("Para apagarla: el mismo interruptor, o Apagar en su notificación. Lo que hizo en la noche está en «Ver registro».")
        nota("Manda máximo ${Vigilante.MAXIMO} mensajes por noche. Si Claude llega a su límite, espera la hora. Nunca contesta permisos ni contraseñas por ti.")
        boton("Ir a la skill") { irAjustes("vigilar") }
    }

    private fun fallas() {
        fun par(pasa: String, haz: String) { txt("\"$pasa\"", 17f, "#FFB74D", true); txt(haz, 16f) }
        par("Me quedé sin internet", "Revisa tu WiFi o tus datos. Tus lecciones sí funcionan sin internet.")
        par("No pude conectarme, inténtalo en un momento", "Espera tantito y pregúntame otra vez. Si uno falla, Ultron se cambia solo a otro.")
        par("Te falta la key", "Pica «Abrir KEYS», pégala y pica «$GUARDAR_KEYS».")
        par("La key no sirve", "Cópiala otra vez completa, sin espacios. Si sigue igual, crea una nueva en su página.")
        par("No te escuché bien, repítemelo", "Acércate al cel y habla cuando diga Te escucho.")
        par("Faltan permisos. Toca aquí.", "Tócalo y activa lo que tenga ✗.")
        par("Ultron no me habla", "Súbele al volumen de multimedia. Si suena otra voz, te falta la key de Fish Audio o instalar la voz en Ajustes, «${getString(R.string.abrir_modulos)}».")
        par("Deja de escucharme", "Quítale las restricciones de batería: está en el paso 1.")
        par("El puntito de la foto está rojo o amarillo", "Tócalo: te dice qué pasa y te da el botón para arreglarlo. Verde es que todo está bien.")
    }

    private fun actualizar() {
        txt("Nunca desinstales Ultron para actualizarlo: ahí sí se borran tus claves y tu avance.", 18f, "#FFB74D", true)
        lista("Cuando haya versión nueva, Ultron te avisa al abrir. Pica «Descargar».", "Abre el archivo que se descargó.", "Android te pregunta si quieres actualizar. Dile que sí.", "Listo: siguen tus claves, tu avance, tus chats y tus ajustes.")
        nota("Se instala encima de la que ya tienes. Si Android dice que no se puede instalar, no desinstales: revisa que el archivo venga de la página de Ultron, que haya espacio en tu cel, y descárgalo otra vez.")
        txt("Tienes la versión ${Actualiza.version(this)}. La ves siempre arriba en Ajustes.")
    }

    private fun pedir() {
        txt("Escríbelo en el chat o díselo. Si no están platicando, primero di \"${Ajustes.palabraClave}\". Pica Probar para mandarlo al chat.")
        for ((frase, hace) in EJEMPLOS) {
            txt("\"${frase.replaceFirst(Regex("\\p{L}"), frase.first { it.isLetter() }.uppercase())}\"", 17f, negrita = true)
            nota(hace.replaceFirstChar { it.uppercase() } + ".")
            boton("Probar") { terminar(frase) }
        }
        txt("Si te roban el cel", 18f, negrita = true)
        txt("En Ajustes > ANTI-ROBO crea tu PIN, pon tu contacto de confianza y entrena tu voz. Si te lo roban, manda desde otro cel: ULTRON BLOQUEAR + tu PIN")
        txt(estado("PIN", AntiRobo.hayPin()) + "\n" + estado("Contacto de confianza", Ajustes.contactoConfianza.isNotBlank()) + "\n" + estado("Voz entrenada", MiVoz.entrenada()) + "\n" + estado("Anti-Robo activado", Ajustes.antiRobo), 16f, "#CCCCCC")
        boton("Ir a Anti-Robo") { irAjustes("antirobo") }
        nota("¿Quieres ver esto otra vez? Ajustes > «${getString(R.string.ver_tutorial)}», o el botón «?» de la pantalla principal.")
    }

    private val permiso = PideUno(this, 9)
    private fun pedirCalendario() { Ajustes.calendarioPedido = true; permiso.pedir(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR) }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        permiso.resultado(requestCode, permissions, grantResults)
        pintar()
    }

    private fun estado(que: String, listo: Boolean) = (if (listo) "✓ " else "✗ ") + que

    private fun abrir(i: Intent, avisar: Boolean = true): Boolean = try { startActivity(i); true } catch (_: Exception) {
        if (avisar) Toast.makeText(this, "No se pudo abrir esa pantalla. Búscala en Ajustes del celular.", Toast.LENGTH_LONG).show()
        false
    }

    private fun irAjustes(seccion: String) = startActivity(Intent(this, AjustesActivity::class.java).putExtra("ir", seccion))

    /** Terminar o Saltar: se marca visto y regresa a donde estabas. Con "Probar", al chat con ese comando. */
    private fun terminar(probar: String?) {
        if (!Ajustes.manualVisto) Ajustes.estrenaHasta = SystemClock.elapsedRealtime() + 30 * 60_000L
        Ajustes.manualVisto = true
        if (probar != null) startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("probar", probar))
        finish()
    }
}
