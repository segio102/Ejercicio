package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** ULTRON CODE (Qwen): el chat sin internet. Sin el cerebro descargado no se puede entrar. */
class ChatLocalActivity : Activity() {
    private lateinit var mensajes: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var entrada: EditText
    private lateinit var enviar: Button
    private lateinit var estado: TextView
    private lateinit var aviso: TextView
    private val media by lazy { ChatMedia(this) }
    private var pintados = -1
    private var ultimo: TextView? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        if (!Cerebro7B.instalado(this)) { Toast.makeText(this, Cerebro7B.PRIMERO, Toast.LENGTH_LONG).show(); finish(); return }
        setContentView(R.layout.activity_chat_local)
        mensajes = findViewById(R.id.mensajesLocal); scroll = findViewById(R.id.scrollLocal); entrada = findViewById(R.id.entradaLocal)
        enviar = findViewById(R.id.btnEnviarLocal); estado = findViewById(R.id.estadoLocal); aviso = findViewById(R.id.avisoLocal)
        enviar.setOnClickListener { if (ChatLocal.parcial != null) ChatLocal.parar() else mandar() }
        entrada.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { mandar(); true } else false }
        findViewById<Button>(R.id.btnBorrarLocal).setOnClickListener { borrar() }
        findViewById<Switch>(R.id.swModo).apply {
            isChecked = true
            setOnCheckedChangeListener { _, local -> if (!local) online() }
        }
        intent.getStringExtra("pregunta")?.let { intent.removeExtra("pregunta"); ChatLocal.mandar(this, it) }
    }

    override fun onNewIntent(i: android.content.Intent) {
        super.onNewIntent(i)
        i.getStringExtra("pregunta")?.let { ChatLocal.mandar(this, it) }
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        Sistema.appVisible = true
        pintados = -1
        titulo()
        ChatLocal.oyente = { pintar() }
        ChatLocal.entrar(this)
    }

    override fun onPause() {
        Sistema.appVisible = false
        ChatLocal.oyente = null
        ChatLocal.salir()
        super.onPause()
    }

    private fun titulo() { findViewById<TextView>(R.id.tituloLocal).text = Cerebro7B.titulo(this) }

    /** De regreso a ULTRON, el de Groq. Con key de Groq guardada, lo prende. */
    private fun online() {
        val m = if (GroqTurbo.key.isNotEmpty()) Cerebro.usarGroq(this) else "Para ULTRON guarda tu key de Groq en Ajustes, en Keys, compa."
        Toast.makeText(this, m, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun mandar() {
        val t = entrada.text.toString().trim()
        if (t.isEmpty() || ChatLocal.parcial != null) return
        entrada.setText("")
        ChatLocal.mandar(this, t)
    }

    private fun borrar() {
        val q = Cerebro7B.activo(this) ?: return
        val otro = Qwen.values().firstOrNull { it != q && it.instalado(this) }
        AlertDialog.Builder(this).setTitle("¿Qué hago?").setItems(listOfNotNull("Borrar este chat", "Borrar el cerebro ${q.apodo} (libera ${q.pesa})", otro?.let { "Cambiar al cerebro ${it.apodo} (Qwen ${it.corto})" }).toTypedArray()) { _, n ->
            if (ChatLocal.parcial != null) { Toast.makeText(this, "Espera a que acabe, o párame primero.", Toast.LENGTH_SHORT).show(); return@setItems }
            if (n == 0) { HistorialLocal.borrar(this); pintados = -1; pintar() }
            else if (n == 2) { Cerebro7B.usar(otro!!); titulo(); ChatLocal.entrar(this) }
            else AlertDialog.Builder(this).setTitle("¿Borrar el cerebro ${q.apodo}?").setMessage("Para usarlo otra vez tendrías que bajar ${q.pesa}.")
                .setPositiveButton("Borrar") { _, _ -> Cerebro7B.dormir(); q.archivo(this).delete(); if (otro == null) finish() else { titulo(); ChatLocal.entrar(this) } }.setNegativeButton("Cancelar", null).show()
        }.show()
    }

    // ================= Lo que se ve =================
    private fun pintar() {
        val escribe = ChatLocal.parcial
        estado.text = ChatLocal.estado
        estado.visibility = if (ChatLocal.estado.isEmpty()) View.GONE else View.VISIBLE
        aviso.text = ChatLocal.aviso
        aviso.visibility = if (ChatLocal.aviso.isEmpty()) View.GONE else View.VISIBLE
        enviar.text = if (escribe != null) "■" else "➤"
        enviar.contentDescription = if (escribe != null) "Parar" else "Enviar"
        // Contesta despacito: que no se apague la pantalla a la mitad
        if (escribe != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val l = HistorialLocal.todos(this)
        val abajo = scroll.scrollY + scroll.height >= mensajes.height - dp(80)
        if (l.size != pintados || (escribe == null) != (ultimo == null)) {
            pintados = l.size; ultimo = null
            mensajes.removeAllViews()
            if (l.isEmpty()) burbuja("Aquí pienso sin internet, compa. Soy bueno para código chiquito, ideas y textos cortos. Voy despacito, tenme paciencia.", false)
            for (m in l.takeLast(80)) {
                if (m.rol == "user") burbuja(m.texto, true)
                else for ((t, codigo) in ChatMedia.partes(m.texto)) if (codigo) mensajes.addView(media.codigo(t)) else burbuja(t, false)
            }
            if (escribe != null) ultimo = burbuja("", false)
            bajar()
        }
        ultimo?.text = escribe?.ifEmpty { "…" } ?: ""
        if (escribe != null && abajo) bajar()      // si subiste a leer, no te mueve
    }

    private fun bajar() = scroll.post { scroll.scrollTo(0, mensajes.height) }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun burbuja(t: String, mio: Boolean) = TextView(this).apply {
        text = t; setTextColor(Color.WHITE); textSize = 17f; setTextIsSelectable(true)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        maxWidth = (resources.displayMetrics.widthPixels * 0.85).toInt()
        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            if (mio) setColor(Color.parseColor("#7A0000")) else { setColor(Color.parseColor("#161616")); setStroke(dp(1), Color.parseColor("#1F4A7A")) }
        }
    }.also { mensajes.addView(it, LinearLayout.LayoutParams(-2, -2).apply { gravity = if (mio) Gravity.END else Gravity.START; topMargin = dp(8) }) }
}
