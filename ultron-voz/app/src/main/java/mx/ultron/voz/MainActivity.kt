package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Chat tipo ChatGPT: burbujas, caja de texto y micrófono. */
class MainActivity : Activity() {
    companion object {
        /** Estás dictando con el 🎤 del chat */
        @Volatile var dictando = false
            private set
        private const val PEDIR_MIC = 3
        private const val PEDIR_NOTIS = 4
        /** Sigue abierto uno de esos dos cuadros: Android no deja pedir otro encima */
        private var enCuadro = false
    }

    private lateinit var mensajes: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var entrada: EditText
    private lateinit var btnMic: Button
    private lateinit var btnEscucha: Button
    private lateinit var aviso: TextView
    private var sr: SpeechRecognizer? = null
    private var grabando = false
        set(si) { field = si; dictando = si }
    private val alCambiar: () -> Unit = { pintar(); semaforo.pronto() }
    private lateinit var ojo: AvatarView
    private lateinit var btnCerebro: Button
    private var pensando: TextView? = null
    private val media by lazy { ChatMedia(this) }
    /** "Hablar con Ultron" */
    private lateinit var platica: PlaticaVista
    /** El puntito sobre la foto */
    private lateinit var semaforo: Semaforo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        setContentView(R.layout.activity_main)
        mensajes = findViewById(R.id.mensajes)
        scroll = findViewById(R.id.scroll)
        entrada = findViewById(R.id.entrada)
        btnMic = findViewById(R.id.btnMic)
        btnEscucha = findViewById(R.id.btnEscucha)
        aviso = findViewById(R.id.aviso)
        ojo = findViewById(R.id.ojo)
        btnCerebro = findViewById(R.id.btnCerebro)
        // Cada botón es un comando del plan GRATIS. PRO no cuenta.
        fun abre(b: Int, c: Class<*>) = findViewById<Button>(b).setOnClickListener { if (Plan.comando()) startActivity(Intent(this, c)) else Comandos.responder(Plan.SIN_COMANDOS) }
        abre(R.id.btnCerebro, CerebroActivity::class.java)
        findViewById<Button>(R.id.btnPlan).setOnClickListener { startActivity(Intent(this, PlanActivity::class.java)) }
        Metal.barra(findViewById(R.id.barraArriba), true)
        Metal.barra(findViewById(R.id.barraAbajo), false)
        Metal.ranura(entrada)
        Metal.letras(findViewById(R.id.titulo))

        findViewById<Button>(R.id.btnEnviar).setOnClickListener { enviar() }
        findViewById<Button>(R.id.btnFoto).setOnClickListener {
            if (!Plan.pro) { Comandos.responder("${Plan.ES_PRO} Las fotos no vienen en GRATIS."); return@setOnClickListener }
            if (!Galeria.escoger(this, ChatMedia.PEDIR_FOTO)) Toast.makeText(this, "No encontré tu galería.", Toast.LENGTH_SHORT).show()
        }
        entrada.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { enviar(); true } else false }
        platica = PlaticaVista(this) { sr?.cancel(); if (grabando) fin() }      // suelta el 🎤 del chat
        btnMic.setOnClickListener { if (grabando) sr?.stopListening() else escucharChat() }
        findViewById<Button>(R.id.btnAjustes).setOnClickListener { startActivity(Intent(this, AjustesActivity::class.java)) }
        abre(R.id.btnNegocio, NegocioActivity::class.java)
        abre(R.id.btnEntrenador, EntrenadorActivity::class.java)
        abre(R.id.btnEscuela, EscuelaActivity::class.java)
        findViewById<Button>(R.id.btnManual).setOnClickListener { startActivity(Intent(this, ManualActivity::class.java)) }
        // Primera vez: "¿Qué quieres instalar?", luego el tutorial, y al final el chat
        val antes = listOfNotNull(ManualActivity::class.java.takeIf { !Ajustes.manualVisto }, ModulosActivity::class.java.takeIf { !Ajustes.modulosVistos }).map { Intent(this, it) }
        if (!Firma.original(this)) alterado()
        else if (antes.isNotEmpty()) startActivities(antes.toTypedArray())
        else probar(intent)
        aviso.setOnClickListener { startActivity(Intent(this, AjustesActivity::class.java).putExtra("ir", "permisos")) }
        btnEscucha.setOnClickListener {
            // ON = escucha permanente con notificación. OFF = apagada del todo.
            if (EscuchaService.instancia != null && Ajustes.escuchaActiva) {
                Ajustes.segundoPlano = false
                EscuchaService.detener(this)
            } else {
                Ajustes.segundoPlano = true
                Ajustes.escuchaActiva = true
                val e = EscuchaService.instancia
                if (e != null) e.actualizarEscucha() else EscuchaService.iniciar(this)
            }
            if (Ajustes.segundoPlano) permiso.pedir(Manifest.permission.RECORD_AUDIO)      // sin micrófono no prende
            btnEscucha.postDelayed({ pintarEstado() }, 400)
        }
        Rapidos.principal(this)
        Hogar.principal(this)
        AhorroDatos.principal(this)
        semaforo = Semaforo(this) { permiso.pedir(Manifest.permission.RECORD_AUDIO) }
        if (Ajustes.esPrueba) letreroPrueba()
    }

    /** Chiquito, en la esquina de la foto: para no confundirla con la normal */
    private fun letreroPrueba() {
        val dp = resources.displayMetrics.density
        findViewById<FrameLayout>(R.id.cajaFoto).addView(TextView(this).apply {
            text = "PRUEBA"; textSize = 13f; setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.BLACK); setBackgroundColor(Color.parseColor("#FFC107"))
            setPadding((10 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt())
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply { (8 * dp).toInt().let { setMargins(it, it, it, it) } })
    }

    /** Alguien cambió este APK y le puso otra firma. Las keys tampoco se usan (Llaves.kt). */
    private fun alterado() {
        AlertDialog.Builder(this).setTitle("Este Ultron fue modificado").setMessage("No es el original y podría robarte tu key. Bórralo y baja el original.").setCancelable(false)
            .setPositiveButton("Bajar el original") { _, _ -> Actualiza.abrir(this, Actualiza.pagina); finishAffinity() }.setNegativeButton("Cerrar") { _, _ -> finishAffinity() }.show()
    }

    private val permiso = PideUno(this, 1)
    /** Hasta que ya acabaste el tutorial y de uno en uno: el micrófono y, cuando lo contestas, notificaciones. Lo demás se pide cuando lo activas: en el tutorial o en Ajustes. */
    private fun pedirPermisos() {
        if (!Ajustes.manualVisto || !Ajustes.modulosVistos) return
        if (Ajustes.micPedido || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { pedirNotis(); return }
        Ajustes.micPedido = true; enCuadro = true
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PEDIR_MIC)
    }
    /** Sin este permiso no suenan tus alarmas ni tus temporizadores (Android 13+). Se pide una sola vez. */
    private fun pedirNotis() {
        if (enCuadro || Ajustes.permisosPedidos || Avisos.permiso(this)) return
        enCuadro = true
        requestPermissions(arrayOf(NOTIFICACIONES), PEDIR_NOTIS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        permiso.resultado(requestCode, permissions, grantResults)
        if (requestCode == PEDIR_MIC || requestCode == PEDIR_NOTIS) enCuadro = false
        if (requestCode == PEDIR_MIC) pedirNotis()
        if (requestCode == PlaticaVista.PEDIR_MIC) platica.permiso(grantResults)
        if (requestCode == ChatMedia.PEDIR_ALMACEN) { media.conPermiso(); Entrega.conPermiso(this); return }
        if (Ajustes.segundoPlano) EscuchaService.iniciar(this)
        btnEscucha.postDelayed({ pintarEstado() }, 400)
    }

    override fun onResume() {
        super.onResume()
        Sistema.appVisible = true
        Historial.oyente(alCambiar)
        SkillVideo.retomar(this)      // ¿quedó un video en camino?
        media.diseno.seguir()
        Entrega.pantalla = this
        Negocio.asegurar(this)
        Saludo.alAbrir(Historial.todos().size)
        pintar()
        pedirPermisos()
        // Prende el modo segundo plano (si no lo apagaste tú)
        Regreso.revisar(this)?.let { t -> sinPlatica(1500) { if (EscuchaService.instancia != null) Regreso.decir(t, this) } }
        if (Ajustes.segundoPlano && EscuchaService.instancia == null) EscuchaService.iniciar(this)
        semaforo.alVolver()
        pintarEstado()
        btnEscucha.postDelayed({ pintarEstado() }, 600)
        // Lo que te avisó mientras no estabas: "Sergio, te dije que te avisara que…"
        Avisos.alAbrir()
        Nvidia.alAbrir()      // lo que quedó en pausa sin internet
        Limpieza.alAbrir(this)
        if (!EscuelaActivity.abierta) Skills.hilo.execute { Fotos.viejas(applicationContext) }
        BajaCerebro.retomar(this)
        CerebroLocal.alEscribir = { pintarParcial() }
        Hogar.alAbrir(this)
        // Recién salido del tutorial no te recibe un anuncio; tu key sí se revisa
        sinPlatica(900) { if (!Ajustes.estrena) Plan.alAbrir(this) else if (Plan.porRevisar) Plan.revisarKey(this) }
        entrada.postDelayed(anuncioR, 4000)
        sinPlatica(2500) { Actualiza.alAbrir(this) }
    }
    /** Nada de esto corta la plática: si están platicando, sale cuando terminen */
    private fun sinPlatica(ms: Long, hacer: () -> Unit) { entrada.postDelayed({ if (Sistema.appVisible && !isFinishing) { if (Platica.activa) sinPlatica(3000, hacer) else hacer() } }, ms) }

    /** GRATIS: 1 anuncio cada 5 preguntas, cuando ya acabó de contestar */
    private val anuncioR = object : Runnable { override fun run() { if (Plan.pro) return; if (!Platica.activa && !Ajustes.estrena) Plan.tocaAnuncio(this@MainActivity); if (Sistema.appVisible) entrada.postDelayed(this, 3000) } }

    /** El botón CEREBRO dice cómo va su descarga */
    private val cerebroR = Runnable { pintarCerebro() }
    private fun pintarCerebro() {
        btnCerebro.removeCallbacks(cerebroR)
        val p = BajaCerebro.paso(this)
        val como = when (p) {
            BajaCerebro.Paso.NADA, BajaCerebro.Paso.LISTO -> ""
            BajaCerebro.Paso.BUSCANDO_WIFI -> "\nBuscando WiFi"
            BajaCerebro.Paso.FALLO -> "\nRevisar"
            else -> "\n${BajaCerebro.pct(this)}%"
        }
        btnCerebro.text = "🧠 CEREBRO$como"
        if (como.isNotEmpty() && Sistema.appVisible) btnCerebro.postDelayed(cerebroR, 2000)
    }

    /** Lo que va escribiendo el cerebro del cel */
    private fun pintarParcial() {
        pensando?.text = CerebroLocal.parcial.ifEmpty { Plan.PENSANDO }
        scroll.post { scroll.scrollTo(0, mensajes.height) }
    }

    override fun onPause() {
        Sistema.appVisible = false
        Regreso.anotar(this)
        semaforo.alSalir()
        Platica.alSalir()
        Saludo.alSalir()
        CerebroLocal.alEscribir = null
        btnCerebro.removeCallbacks(cerebroR)
        entrada.removeCallbacks(anuncioR)
        if (Entrega.pantalla === this) Entrega.pantalla = null
        media.diseno.pausar()
        Historial.quitarOyente(alCambiar)
        super.onPause()
    }

    override fun onDestroy() {
        semaforo.cerrar()
        sr?.destroy()
        grabando = false
        media.diseno.soltar()
        if (isFinishing) NotificacionesService.borrar()   // cerraste ULTRON: se quitan las burbujas 📩; el historial se queda
        super.onDestroy()
    }

    /** Android 12+: "atrás" manda ULTRON al fondo, como antes de la entrada. Así al regresar sigue el chat y la entrada no se repite. */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (Platica.activa) { Platica.terminar(); return }
        if (Build.VERSION.SDK_INT >= 31 && isTaskRoot) moveTaskToBack(true) else super.onBackPressed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        probar(intent)
    }

    /** "Probar" del tutorial: manda el comando de ejemplo al chat */
    private fun probar(i: Intent?) {
        val t = i?.getStringExtra("probar") ?: return
        i.removeExtra("probar")
        entrada.postDelayed({ Comandos.procesar(this, t) }, 400)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ChatMedia.PEDIR_FOTO && resultCode == RESULT_OK) Skills.fotoElegida(this, data)
        if (requestCode == Entrega.PEDIR_ARCHIVO) Entrega.escogido(this, data?.data?.takeIf { resultCode == RESULT_OK })
    }

    private fun enviar() {
        val t = entrada.text.toString().trim()
        if (t.isEmpty()) return
        entrada.setText("")
        Comandos.procesar(this, t)
    }

    // ================= Burbujas =================
    private fun pista() = if (SkillDiseno.modo) "¿Qué diseño necesitas?" else "Escribe a ULTRON…"
    private fun pintar() {
        pintarCerebro()
        findViewById<Button>(R.id.btnPlan).text = Plan.nombre
        findViewById<Button>(R.id.btnNegocio).apply {
            text = if (Negocio.activo) "NEGOCIO ${Negocio.porciento()}%" else "MODO NEGOCIO"
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor(if (Negocio.activo) "#FF1A1A" else "#330000"))
            contentDescription = if (Negocio.activo) "Modo Negocio. ${Negocio.barra()}" else "Activar Modo Negocio"
        }
        if (!grabando) entrada.hint = pista()
        mensajes.removeAllViews()
        val lista = Historial.todos()
        val saluda = if (Saludo.ahora.isEmpty() || Ajustes.bloqueado) -1 else Saludo.lugar(lista.size)      // no es un mensaje: no se guarda ni va al cerebro
        val diseno = lista.lastOrNull { it.media.isNotEmpty() && SkillDiseno.esDiseno(it.media) }
        if (diseno == null) media.diseno.soltar()
        var pedido = ""
        for ((i, m) in lista.withIndex()) {
            if (i == saluda) burbuja(Saludo.ahora, false)
            if (m.media.isNotEmpty()) { mensajes.addView(media.tarjeta(m, m === diseno)); continue }
            if (m.rol == "user") pedido = m.texto
            mensaje(m, pedido)
            (Fallas.botones(this, m) ?: AhorroDatos.boton(this, m))?.let { mensajes.addView(it) }
            if (m.rol == "evento" && !Ajustes.bloqueado) botonesEvento(m)
            // 📩 WhatsApp: botón para que te lo lea con Fish (solo si tú lo picas)
            if (m.rol == "whats" && m.leer.isNotEmpty() && !Ajustes.bloqueado) mensajes.addView(Button(this).apply {
                text = "🔊 Leer en voz alta"
                setTextColor(Color.WHITE)
                textSize = 13f
                backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#330000"))
                setOnClickListener { Comandos.leerBurbuja(this@MainActivity, m.leer) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (44 * resources.displayMetrics.density).toInt()))
        }
        if (saluda == lista.size) burbuja(Saludo.ahora, false)
        pensando = if (Historial.pensando) burbuja(CerebroLocal.parcial.ifEmpty { Plan.PENSANDO }, false) else null
        Historial.trabajando?.let { mensajes.addView(media.esperando(it)) }
        scroll.post { scroll.smoothScrollTo(0, mensajes.height) }      // fullScroll le quitaba el foco a lo que escribes
    }

    /** 📅 "Ver en Calendario" y "Borrar" (pregunta antes de borrar) */
    private fun botonesEvento(m: Mensaje) {
        val dp = resources.displayMetrics.density
        val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun b(t: String, click: () -> Unit) = fila.addView(Button(this).apply {
            text = t; setTextColor(Color.WHITE); textSize = 13f
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#330000"))
            setOnClickListener { click() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (44 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() })
        b("Ver en Calendario") { Calendario.abrirEn(this, m.eventoInicio) }
        b("Borrar") {   // sin preguntar: solo llamadas y WhatsApp piden "sí"
            if (Calendario.borrarEvento(m.eventoId)) { Historial.quitarEvento(m.eventoId); Toast.makeText(this, "Borrado", Toast.LENGTH_SHORT).show() }
            else Toast.makeText(this, "No se pudo eliminar. Bórralo en tu Calendario.", Toast.LENGTH_SHORT).show()
        }
        mensajes.addView(fila)
    }

    /** El texto en burbujas y cada código aparte, con Copiar y Guardar como archivo */
    private fun mensaje(m: Mensaje, pedido: String) {
        val mio = m.rol == "user"
        if ("```" !in m.texto) { burbuja(m.texto, mio); return }
        for (p in ChatMedia.partes(m.texto)) {
            if (!p.codigo) burbuja(p.texto, mio)
            else mensajes.addView(media.codigo(p.texto, if (mio || Archivos.esComando(p)) null else ({ Entrega.guardar(this, media, p, pedido) })))
        }
    }

    /** Lo tuyo a la izquierda y lo de ULTRON a la derecha */
    private fun burbuja(texto: String, mio: Boolean): TextView {
        val dp = resources.displayMetrics.density
        val tv = TextView(this).apply {
            text = texto
            setTextColor(Color.WHITE)
            textSize = 17f
            setTextIsSelectable(true)
            Enlaces.poner(this)
            maxWidth = (resources.displayMetrics.widthPixels * 0.9).toInt()
            minWidth = (150 * dp).toInt()
            background = Globo(mio, dp)      // trae su propio espacio alrededor del texto
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = if (mio) Gravity.START else Gravity.END
            topMargin = (6 * dp).toInt()
        }
        mensajes.addView(tv, lp)
        return tv
    }

    private fun pintarEstado() {
        val falta = !Avisos.permiso(this) || !NotisService.activo(this) || !Sistema.alarmasExactas(this) || !Sistema.bateriaLibre(this)
        aviso.visibility = if (falta) View.VISIBLE else View.GONE
        btnEscucha.text = when {
            EscuchaService.instancia == null -> "👂 OFF"
            Ajustes.escuchaActiva -> "👂 ON"
            else -> "💤"
        }
        Regreso.anotar(this)
        semaforo.pronto()
    }

    // ================= Micrófono del chat =================
    private fun escucharChat() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permiso.pedir(Manifest.permission.RECORD_AUDIO); return
        }
        if (!PlaticaVista.hayOido(this)) return
        Voz.parar()
        EscuchaService.instancia?.pausar()
        val rec = sr ?: SpeechRecognizer.createSpeechRecognizer(this).also { sr = it }
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) { grabando = true; btnMic.text = "⏺"; entrada.hint = "Escuchando…" }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(r: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: Bundle?) {}
            override fun onPartialResults(r: Bundle?) {
                r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { entrada.setText(it) }
            }
            override fun onError(e: Int) { fin(); if (Oido.fallo(e)) escucharChat() else noOi(e) }
            override fun onResults(r: Bundle?) {
                val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                fin()
                entrada.setText("")
                Comandos.oyo(r)
                if (t.isNotBlank()) Comandos.procesar(this@MainActivity, t, porVoz = true)
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        Oido.preparar(i)
        rec.startListening(i)
    }

    /** No salió: qué pasó y qué hacer */
    private fun noOi(e: Int) {
        if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { PlaticaVista.sinPermiso(this); return }
        Toast.makeText(this, when (e) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Platica.NO_TE_OI
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> if (hayInternet(this)) "El reconocedor de voz no tuvo conexión. Inténtalo otra vez." else "Me quedé sin internet. Revisa tu conexión y le seguimos."
            SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Otra app está usando el micrófono. Ciérrala e inténtalo otra vez."
            else -> "Tu celular no pudo pasar tu voz a texto. Inténtalo otra vez o escríbeme."
        }, Toast.LENGTH_LONG).show()
    }

    private fun fin() {
        grabando = false
        btnMic.text = "🎤"
        entrada.hint = pista()
        EscuchaService.instancia?.reanudar()
    }
}
