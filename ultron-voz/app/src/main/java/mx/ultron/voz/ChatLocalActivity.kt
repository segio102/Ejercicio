package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.InputType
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
class ChatLocalActivity : Activity(), ChatLocal.Pantalla {
    private companion object { const val ESCOGER = 44 }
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
        findViewById<Button>(R.id.btnBorrarLocal).setOnClickListener { opciones() }
        findViewById<Switch>(R.id.swModo).apply {
            isChecked = true
            setOnCheckedChangeListener { _, local -> if (!local) online() }
        }
        ChatLocal.pantalla = this
        intent.getStringExtra("pregunta")?.let { intent.removeExtra("pregunta"); ChatLocal.mandar(this, it) }
    }

    override fun onNewIntent(i: Intent) {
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

    override fun onDestroy() { if (ChatLocal.pantalla === this) ChatLocal.pantalla = null; super.onDestroy() }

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

    /** El botón de arriba: cambiar o borrar cerebros, y borrar el chat */
    private fun opciones() {
        val l = ArrayList<Pair<String, () -> Unit>>()
        l.add("Cambiar de cerebro" to { ElegirCerebro(this) { titulo(); if (Cerebro7B.estado != Cerebro7B.Estado.CARGANDO) ChatLocal.entrar(this) }.mostrar() })
        l.add("Borrar este chat" to { HistorialLocal.borrar(this); pintados = -1; pintar() })
        for (q in Qwen.values().filter { it.instalado(this) }) l.add("Borrar el cerebro ${q.apodo} ${q.corto} (libera ${q.pesa})" to {
            AlertDialog.Builder(this).setTitle("¿Borrar el cerebro ${q.apodo}?").setMessage("Para usarlo otra vez tendrías que bajar ${q.pesa}.")
                .setPositiveButton("Borrar") { _, _ ->
                    if (Cerebro7B.activo(this) == q) Cerebro7B.dormir()
                    q.archivo(this).delete()
                    if (!Cerebro7B.instalado(this)) finish() else { titulo(); ChatLocal.entrar(this) }
                }.setNegativeButton("Cancelar", null).show()
        })
        AlertDialog.Builder(this).setTitle("¿Qué hago?").setItems(l.map { it.first }.toTypedArray()) { _, n ->
            if (ChatLocal.parcial != null) Toast.makeText(this, "Espera a que acabe, o párame primero.", Toast.LENGTH_SHORT).show() else l[n].second()
        }.show()
    }

    // ================= Tus archivos =================
    /** "¿Cómo se llama?", con los tres nombres de siempre a un toque */
    override fun guardar(p: ChatMedia.Parte, pedido: String, nombre: String?) {
        val ext = Archivos.extension(p.lengua, p.texto)
        if (nombre != null) { revisar(nombre, p.texto); return }
        val campo = EditText(this).apply {
            id = R.id.nombreArchivo; setSingleLine(); textSize = 18f; imeOptions = EditorInfo.IME_ACTION_DONE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(Archivos.sugerido(pedido, p.lengua, p.texto)); setSelection(text.length)
        }
        val fila = LinearLayout(this)
        for (n in listOf("juego.py", "juego.html", "pagina.html")) fila.addView(media.boton(n) { campo.setText(n); campo.setSelection(n.length) }.apply { textSize = 13f; setPadding(0, 0, 0, 0) }, LinearLayout.LayoutParams(0, dp(48), 1f))
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            addView(campo); addView(fila)
            if (!p.entero) addView(media.texto("Ojo: a este código le falta el final.", "#FFB74D", 14f))
        }
        val d = AlertDialog.Builder(this).setTitle("¿Cómo se llama?").setView(caja).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = Archivos.limpiar(campo.text.toString(), ext)
                if (n == null) Toast.makeText(this, "Ponle un nombre, compa.", Toast.LENGTH_SHORT).show() else { d.dismiss(); revisar(n, p.texto) }
            }
        }
        d.show()
    }

    /** Lo que ibas a guardar cuando te pidió el permiso (solo Android 8 y 9) */
    private var falta: Pair<String, String>? = null

    /** Si ya tienes uno con ese nombre, te pregunta antes de cambiarlo */
    private fun revisar(n: String, codigo: String) {
        if (!Galeria.puedeGuardar(this)) { falta = n to codigo; requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), ChatMedia.PEDIR_ALMACEN); return }
        Skills.hilo.execute {
            val hay = Archivos.repetido(applicationContext, n)
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (hay == null) escribir(n, codigo, false)
                else AlertDialog.Builder(this).setTitle("Ya tienes un $hay").setItems(arrayOf("Cambiarlo por este", "Guardar este aparte", "Cancelar")) { _, i -> if (i < 2) escribir(hay, codigo, i == 1) }.show()
            }
        }
    }

    private fun escribir(n: String, codigo: String, aparte: Boolean) {
        val c = applicationContext
        Skills.hilo.execute {
            val r = Archivos.guardar(c, if (aparte) Archivos.otroNombre(c, n) else n, codigo)
            Skills.main.post {
                Toast.makeText(c, if (r != null) Archivos.yaQuedo(r) else "No pude guardarlo, compa.", Toast.LENGTH_LONG).show()
                if (r != null) ChatLocal.guardado(c, r)
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val (n, codigo) = falta ?: return
        falta = null
        if (Galeria.puedeGuardar(this)) revisar(n, codigo) else Toast.makeText(this, "Sin ese permiso no puedo guardarlo, compa.", Toast.LENGTH_LONG).show()
    }

    /** El selector de archivos de Android: ULTRON solo ve el que escoges */
    override fun escoger(): Boolean {
        val abrir = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download"))
        for (i in listOf(abrir, Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))) try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, ESCOGER)
            return true
        } catch (_: ActivityNotFoundException) { }
        return false
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ESCOGER) ChatLocal.escogido(this, if (resultCode == RESULT_OK) data?.data else null)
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
            var pedido = ""
            for (m in l.takeLast(80)) {
                if (m.rol == "user") {
                    pedido = m.texto
                    val a = Archivos.deArchivo(m.texto)
                    burbuja(if (a != null) m.texto.substringBefore("\n```") else m.texto, true)
                    if (a != null) mensajes.addView(media.muestra(a.second, 12), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                } else {
                    val pide = pedido
                    for (p in ChatMedia.partes(m.texto)) if (p.codigo) mensajes.addView(media.codigo(p.texto, if (Archivos.esComando(p)) null else ({ guardar(p, pide, null) }))) else burbuja(p.texto, false)
                }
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
