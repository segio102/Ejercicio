package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Chat tipo ChatGPT: burbujas, caja de texto y micrófono. */
class MainActivity : Activity() {

    private lateinit var mensajes: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var entrada: EditText
    private lateinit var btnMic: Button
    private lateinit var btnEscucha: Button
    private lateinit var aviso: TextView
    private var sr: SpeechRecognizer? = null
    private var grabando = false
    private val alCambiar: () -> Unit = { pintar() }
    private lateinit var ojo: AvatarView
    private lateinit var estadoCerebro: TextView
    private lateinit var puntito: TextView
    private var cerebroVisto: Cerebro.Cual? = null
    private var qwenVisto: Qwen? = null
    private lateinit var tapa: View
    private lateinit var pantalla: PantallaCerebro
    private val media by lazy { ChatMedia(this) }
    private lateinit var panel7B: Panel7B
    private var yaSaludo = false
    private val relojR = Runnable { revisarCerebro() }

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
        estadoCerebro = findViewById(R.id.estadoCerebro)
        puntito = findViewById(R.id.puntitoCerebro)
        tapa = findViewById(R.id.tapaCerebro)
        pantalla = PantallaCerebro(this, findViewById(R.id.pantallaCerebro), { q -> panel7B.picar(q) }) { Ajustes.sinCerebro = true; revisarCerebro() }
        panel7B = Panel7B(this)
        estadoCerebro.setOnClickListener {
            if (DescargaCerebro.activa()) Ajustes.sinCerebro = false      // ver cómo va
            else Ajustes.cargasMuertas = 0                                // no prendió: otra vez
            revisarCerebro()
        }

        findViewById<Button>(R.id.btnEnviar).setOnClickListener { enviar() }
        findViewById<Button>(R.id.btnFoto).setOnClickListener {
            if (!Galeria.escoger(this, ChatMedia.PEDIR_FOTO)) Toast.makeText(this, "No encontré tu galería.", Toast.LENGTH_SHORT).show()
        }
        entrada.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { enviar(); true } else false }
        btnMic.setOnClickListener { if (grabando) sr?.stopListening() else escucharChat() }
        findViewById<Button>(R.id.btnAjustes).setOnClickListener { startActivity(Intent(this, AjustesActivity::class.java)) }
        findViewById<Button>(R.id.btnNegocio).setOnClickListener { startActivity(Intent(this, NegocioActivity::class.java)) }
        findViewById<Button>(R.id.btnManual).setOnClickListener { startActivity(Intent(this, ManualActivity::class.java)) }
        // Primera vez: el Manual va antes que todo
        if (!Ajustes.manualVisto) startActivity(Intent(this, ManualActivity::class.java))
        else probar(intent)
        aviso.setOnClickListener { startActivity(Intent(this, AjustesActivity::class.java)) }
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
            btnEscucha.postDelayed({ pintarEstado() }, 400)
        }
        Canva.principal(this)
        pedirPermisos()
    }

    /** La primera vez pide micrófono, notificaciones y llamadas */
    private fun pedirPermisos() {
        val faltan = arrayListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE)
        if (Build.VERSION.SDK_INT >= 33) faltan.add(Manifest.permission.POST_NOTIFICATIONS)
        faltan.removeAll { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        // Después de la primera vez, solo insiste con el micrófono
        if (Ajustes.permisosPedidos) faltan.retainAll(listOf(Manifest.permission.RECORD_AUDIO))
        Ajustes.permisosPedidos = true
        // Contactos: una sola vez. Si dices que no, ULTRON sigue jalando con la lista de Ajustes.
        if (!Ajustes.contactosPedidos && checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            faltan.add(Manifest.permission.READ_CONTACTS)
        Ajustes.contactosPedidos = true
        if (faltan.isEmpty()) return
        if (faltan.isNotEmpty()) requestPermissions(faltan.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == ChatMedia.PEDIR_ALMACEN) { media.conPermiso(); return }
        if (Ajustes.segundoPlano) EscuchaService.iniciar(this)
        btnEscucha.postDelayed({ pintarEstado() }, 400)
    }

    override fun onResume() {
        super.onResume()
        Sistema.appVisible = true
        Historial.oyente(alCambiar)
        SkillVideo.retomar(this)      // ¿quedó un video en camino?
        media.diseno.seguir()
        Descarga7B.retomar(this)      // ¿y el cerebro local a medio bajar?
        panel7B.pintar()
        Negocio.asegurar(this)
        pintar()
        try { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(red) } catch (_: Exception) { }
        // Prende el modo segundo plano (si no lo apagaste tú)
        if (Ajustes.segundoPlano && EscuchaService.instancia == null) EscuchaService.iniciar(this)
        pintarEstado()
        btnEscucha.postDelayed({ pintarEstado() }, 600)
        // Lo que te avisó mientras no estabas: "Sergio, te dije que te avisara que…"
        Avisos.alAbrir()
        if (Ajustes.manualVisto) revisarCerebro()
    }

    // ================= Cerebro =================
    /** Sin cerebro: pantalla de descarga. Con cerebro: lo despierta mientras el ojo está pálido. Se revisa cada segundo si está bajando. */
    private fun revisarCerebro() {
        estadoCerebro.removeCallbacks(relojR)
        val v = DescargaCerebro.avance(this)
        val hay = UltronBrainLocal.disponible(this) && v.paso == DescargaCerebro.Paso.LISTO
        val pedir = !hay && !Ajustes.sinCerebro && Descarga7B.paso(this) == Descarga7B.Paso.NADA
        tapa.visibility = if (pedir) View.VISIBLE else View.GONE
        if (pedir) pantalla.pintar()
        if (hay) {
            // Con el turbo prendido, el local duerme (no gasta memoria) y despierta solo si Groq falla
            if (Cerebro.cual(this) == Cerebro.Cual.TURBO) { estadoCerebro.visibility = View.GONE; palido(false) }
            else if (!Cerebro7B.trabajando) despertarCerebro()      // el 7B está contestando: los dos no caben
            return
        }
        yaSaludo = false
        palido(false)
        val bajando = DescargaCerebro.activa()
        estadoCerebro.visibility = if (bajando) View.VISIBLE else View.GONE
        if (bajando) estadoCerebro.text = "🧠 ${v.texto}"
        if ((pedir || bajando) && Sistema.appVisible) estadoCerebro.postDelayed(relojR, 1000)
    }

    /** Arriba del chat: 🟢 TURBO GROQ o 🔵 CEREBRO LOCAL */
    private fun pintarPuntito() {
        if (Nvidia.cambioLetrero()) cerebroVisto = null
        val cual = Cerebro.cual(this)
        val q = Cerebro7B.activo(this)
        if (cual == cerebroVisto && q == qwenVisto) return
        qwenVisto = q
        val (texto, color) = when (cual) {
            Cerebro.Cual.TURBO -> Nvidia.letrero() to Nvidia.color()
            Cerebro.Cual.LOCAL -> "CEREBRO LOCAL" to "#3D9BFF"
            Cerebro.Cual.NINGUNO -> if (q != null) "QWEN ${q.corto}" to "#3D9BFF" else "SIN CEREBRO" to "#888888"
        }
        puntito.text = SpannableString("●  $texto").apply { setSpan(ForegroundColorSpan(Color.parseColor(color)), 0, 1, 0) }
        val cambio = cerebroVisto != null && cerebroVisto != cual
        cerebroVisto = cual
        if (cambio && Ajustes.manualVisto) revisarCerebro()     // del turbo al local: hay que despertarlo
    }

    /** Se fue o regresó el internet: cambia el puntito */
    private val red = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { runOnUiThread { if (Sistema.appVisible) pintarPuntito() } }
        override fun onLost(n: Network) { runOnUiThread { if (Sistema.appVisible) pintarPuntito() } }
    }

    private fun despertarCerebro() {
        if (UltronBrainLocal.estaListo()) { estadoCerebro.visibility = View.GONE; palido(false); return }
        if (UltronBrainLocal.estado(this) == UltronBrainLocal.Estado.CARGANDO) return   // ya va
        estadoCerebro.text = "🧠 Iniciando el cerebro local…"
        estadoCerebro.visibility = View.VISIBLE
        palido(true)
        UltronBrainLocal.iniciar(this, onListo = {
            estadoCerebro.visibility = View.GONE
            palido(false)          // de pálido a encendido
            ojo.acelerar()
            Reactor.encender()
            if (!yaSaludo && Sistema.appVisible) {
                yaSaludo = true
                val saludo = "Cerebro local activo, ${Ajustes.miNombre.ifEmpty { "Sergio" }}. Funciona sin key y sin internet."
                if (Ajustes.cerebroNuevo) { Ajustes.cerebroNuevo = false; Historial.agregar("assistant", saludo, local = true) }
                if (!Voz.hablando && !Historial.pensando) Voz.decir(saludo)
            }
        }, onError = { palido(false); estadoCerebro.text = "🧠 $it Toca aquí para intentar de nuevo."; estadoCerebro.visibility = View.VISIBLE })
    }

    private fun palido(si: Boolean) {
        val caja = ojo.parent as View
        caja.animate().cancel()
        if (si) caja.alpha = 0.3f else caja.animate().alpha(1f).setDuration(Reactor.PRENDER_MS).start()
    }

    override fun onPause() {
        Sistema.appVisible = false
        estadoCerebro.removeCallbacks(relojR)
        panel7B.parar()
        media.diseno.pausar()
        try { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(red) } catch (_: Exception) { }
        Historial.quitarOyente(alCambiar)
        super.onPause()
    }

    override fun onDestroy() {
        sr?.destroy()
        media.diseno.soltar()
        if (isFinishing) NotificacionesService.borrar()   // cerraste ULTRON: los mensajes se borran de la RAM
        super.onDestroy()
    }

    /** Android 12+: "atrás" manda ULTRON al fondo, como antes de la entrada. Así al regresar sigue el chat y la entrada no se repite. */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (Build.VERSION.SDK_INT >= 31 && isTaskRoot) moveTaskToBack(true) else super.onBackPressed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        probar(intent)
    }

    /** "Probar" del Manual: manda el comando de ejemplo al chat */
    private fun probar(i: Intent?) {
        val t = i?.getStringExtra("probar") ?: return
        i.removeExtra("probar")
        entrada.postDelayed({ Comandos.procesar(this, t) }, 400)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ChatMedia.PEDIR_FOTO && resultCode == RESULT_OK) Skills.fotoElegida(this, data)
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
        pintarPuntito()
        findViewById<Button>(R.id.btnNegocio).apply {
            text = if (Negocio.activo) "NEGOCIO\n${Negocio.porciento()}%" else "MODO\nNEGOCIO"
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor(if (Negocio.activo) "#FF1A1A" else "#330000"))
            contentDescription = if (Negocio.activo) "Modo Negocio. ${Negocio.barra()}" else "Activar Modo Negocio"
        }
        if (!grabando) entrada.hint = pista()
        mensajes.removeAllViews()
        val lista = Historial.todos()
        if (lista.isEmpty()) burbuja("ULTRON en línea. Escribe o toca el micrófono.", false)
        val diseno = lista.lastOrNull { it.media.isNotEmpty() && SkillDiseno.esDiseno(it.media) }
        if (diseno == null) media.diseno.soltar()
        for (m in lista) {
            if (m.media.isNotEmpty()) { mensajes.addView(media.tarjeta(m, m === diseno)); continue }
            burbuja(m.texto, m.rol == "user")
            if (m.rol == "evento" && !Ajustes.bloqueado) botonesEvento(m)
            // 📩 WhatsApp: botón para que te lo lea con Fish (solo si tú lo picas)
            if (m.rol == "whats" && m.leer.isNotEmpty() && !Ajustes.bloqueado) mensajes.addView(Button(this).apply {
                text = "🔊 Leer en voz alta"
                setTextColor(Color.WHITE)
                textSize = 13f
                backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#330000"))
                setOnClickListener { Voz.decir(m.leer) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (44 * resources.displayMetrics.density).toInt()))
        }
        if (Historial.pensando) burbuja("Pensando…", false)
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
            else Toast.makeText(this, "No se pudo eliminar", Toast.LENGTH_SHORT).show()
        }
        mensajes.addView(fila)
    }

    private fun burbuja(texto: String, mio: Boolean) {
        val dp = resources.displayMetrics.density
        val tv = TextView(this).apply {
            text = texto
            setTextColor(Color.WHITE)
            textSize = 17f
            setTextIsSelectable(true)
            Enlaces.poner(this)
            setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
            maxWidth = (resources.displayMetrics.widthPixels * 0.8).toInt()
            background = GradientDrawable().apply {
                cornerRadius = 18 * dp
                if (mio) setColor(Color.parseColor("#7A0000"))
                else { setColor(Color.parseColor("#161616")); setStroke((1 * dp).toInt(), Color.parseColor("#550000")) }
            }
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = if (mio) Gravity.END else Gravity.START
            topMargin = (8 * dp).toInt()
        }
        mensajes.addView(tv, lp)
    }

    private fun pintarEstado() {
        val falta = !NotisService.activo(this) || !Sistema.alarmasExactas(this) || !Sistema.bateriaLibre(this)
        aviso.visibility = if (falta) View.VISIBLE else View.GONE
        btnEscucha.text = when {
            EscuchaService.instancia == null -> "👂 OFF"
            Ajustes.escuchaActiva -> "👂 ON"
            else -> "💤"
        }
    }

    // ================= Micrófono del chat =================
    private fun escucharChat() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1); return
        }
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
            override fun onError(e: Int) { fin(); if (Oido.fallo(e)) escucharChat() }
            override fun onResults(r: Bundle?) {
                val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                fin()
                entrada.setText("")
                if (t.isNotBlank()) Comandos.procesar(this@MainActivity, t)
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        Oido.preparar(i)
        rec.startListening(i)
    }

    private fun fin() {
        grabando = false
        btnMic.text = "🎤"
        entrada.hint = pista()
        EscuchaService.instancia?.reanudar()
    }
}
