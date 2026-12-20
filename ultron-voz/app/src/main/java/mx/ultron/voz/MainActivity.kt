package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        Voz.init(this)
        setContentView(R.layout.activity_main)
        mensajes = findViewById(R.id.mensajes)
        scroll = findViewById(R.id.scroll)
        entrada = findViewById(R.id.entrada)
        btnMic = findViewById(R.id.btnMic)
        btnEscucha = findViewById(R.id.btnEscucha)
        aviso = findViewById(R.id.aviso)

        findViewById<Button>(R.id.btnEnviar).setOnClickListener { enviar() }
        entrada.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { enviar(); true } else false }
        btnMic.setOnClickListener { if (grabando) sr?.stopListening() else escucharChat() }
        findViewById<Button>(R.id.btnAjustes).setOnClickListener { startActivity(Intent(this, AjustesActivity::class.java)) }
        aviso.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btnEscucha.setOnClickListener {
            Ajustes.escuchaActiva = !Ajustes.escuchaActiva
            UltronService.instancia?.actualizarEscucha()
            pintarEstado()
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onResume() {
        super.onResume()
        Historial.oyente(alCambiar)
        pintar()
        pintarEstado()
    }

    override fun onPause() {
        Historial.quitarOyente(alCambiar)
        super.onPause()
    }

    override fun onDestroy() {
        sr?.destroy()
        super.onDestroy()
    }

    private fun enviar() {
        val t = entrada.text.toString().trim()
        if (t.isEmpty()) return
        entrada.setText("")
        Comandos.procesar(this, t)
    }

    // ================= Burbujas =================
    private fun pintar() {
        mensajes.removeAllViews()
        val lista = Historial.todos()
        if (lista.isEmpty()) burbuja("Ultron en línea. Escribe o toca el micrófono.", false)
        for (m in lista) burbuja(m.texto, m.rol == "user")
        if (Historial.pensando) burbuja("Pensando…", false)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun burbuja(texto: String, mio: Boolean) {
        val dp = resources.displayMetrics.density
        val tv = TextView(this).apply {
            text = texto
            setTextColor(Color.WHITE)
            textSize = 17f
            setTextIsSelectable(true)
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
        val activo = servicioActivo()
        aviso.visibility = if (activo) View.GONE else View.VISIBLE
        btnEscucha.text = if (Ajustes.escuchaActiva) "👂 ON" else "👂 OFF"
    }

    private fun servicioActivo(): Boolean {
        val activos = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return activos != null && activos.contains("$packageName/")
    }

    // ================= Micrófono del chat =================
    private fun escucharChat() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1); return
        }
        Voz.parar()
        UltronService.instancia?.pausar()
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
            override fun onError(e: Int) { fin() }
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
        rec.startListening(i)
    }

    private fun fin() {
        grabando = false
        btnMic.text = "🎤"
        entrada.hint = "Escribe a Ultron…"
        UltronService.instancia?.reanudar()
    }
}
