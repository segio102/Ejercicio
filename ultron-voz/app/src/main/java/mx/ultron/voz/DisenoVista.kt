package mx.ultron.voz

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import mx.ultron.voz.DisenoKit.Tipo

/** El diseño dentro del chat: se ve funcionando, y con sus botones Ver, Copiar y Guardar */
class DisenoVista(private val a: Activity, private val media: ChatMedia) {
    private fun px(x: Int) = (x * a.resources.displayMetrics.density).toInt()
    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()

    /** Solo el último se ve en vivo: una página por cada diseño haría lento el chat. Es siempre la misma, para no volver a cargarla. */
    private var viva: FrameLayout? = null
    private var vivaDe = ""
    private var web: WebView? = null

    fun tarjeta(m: Mensaje, ultimo: Boolean): View {
        val t = DisenoKit.tipoDe(m.media)!!
        val f = Skills.archivo(m.media)
        return LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(8) }
            if (!f.exists()) { addView(media.texto("Ese diseño ya no está en el chat.", "#CCCCCC", 14f).apply { setBackgroundColor(Color.parseColor("#CC0A0000")); setPadding(px(8), px(6), px(8), px(6)) }); return@apply }
            val codigo = f.readText()
            val seVe = t == Tipo.WEB || t == Tipo.LOGO
            if (seVe && ultimo) addView(enVivo(f.name, t, codigo), LinearLayout.LayoutParams(-1, px(if (t == Tipo.LOGO) 260 else 380)))
            if (!seVe) addView(media.muestra(if (t == Tipo.APP) DisenoKit.encoger(t, codigo).trim() else codigo, if (t == Tipo.APP) 14 else 60))
            addView(media.texto("${m.texto} · ${t.nombre}", "#DDDDDD", 13f).apply { setBackgroundColor(Color.parseColor("#CC0A0000")); setPadding(px(8), px(6), px(8), px(6)); maxLines = 3 })
            val fila = LinearLayout(a)
            val copiar = if (t == Tipo.PROMPT) "Copiar prompt" else "Copiar código"
            fun pon(b: Button) = fila.addView(b, LinearLayout.LayoutParams(0, px(50), 1f))
            when (t) {
                Tipo.WEB, Tipo.LOGO -> pon(media.boton("Ver") { ver(t, codigo) })
                Tipo.APP -> pon(media.boton("Ver") { SkillDiseno.verCompose(a, m) })
                Tipo.PROMPT -> pon(media.boton("Hacerlo aquí") { if (Historial.trabajando == null) { if (Ajustes.skillImagen) SkillImagen.pedir(a, codigo) else aviso("Activa la skill de Imagen en Ajustes, en Skills.") } })
            }
            pon(media.boton(copiar) { a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("diseño", codigo)); aviso("Copiado completo") })
            if (t != Tipo.PROMPT) pon(media.boton("Guardar") { guardar(m, t, codigo) })
            addView(fila)
        }
    }

    private fun enVivo(nombre: String, t: Tipo, codigo: String): View {
        viva?.let { v -> if (vivaDe == nombre) { (v.parent as? ViewGroup)?.removeView(v); return v } }
        soltar()
        val w = pagina(t, codigo)
        web = w; vivaDe = nombre
        return FrameLayout(a).apply {
            media.redondear(this)
            addView(w, FrameLayout.LayoutParams(-1, -1))
            // El dedo recorre el chat, no la página: para usarla, se abre en grande
            addView(View(a).apply { contentDescription = "Ver el diseño en grande"; setOnClickListener { ver(t, codigo) } }, FrameLayout.LayoutParams(-1, -1))
            viva = this
        }
    }

    /** Al salir del chat */
    fun soltar() { viva?.removeAllViews(); web?.destroy(); web = null; viva = null; vivaDe = "" }
    fun pausar() { web?.onPause() }
    fun seguir() { web?.onResume() }

    /** Lo escribió una IA: corre aparte, sin internet, sin tus archivos y sin poder abrir nada */
    @SuppressLint("SetJavaScriptEnabled")
    private fun pagina(t: Tipo, codigo: String) = WebView(a).apply {
        setBackgroundColor(Color.parseColor("#04050D"))
        settings.apply { javaScriptEnabled = true; blockNetworkLoads = true; allowFileAccess = false; allowContentAccess = false; setGeolocationEnabled(false); useWideViewPort = true; loadWithOverviewMode = true }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true
            // Si la página se traba, se cierra ella y no ULTRON
            override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { if (v === web) { soltar(); Historial.repintar() } else (v.parent as? ViewGroup)?.removeView(v); return true }
        }
        loadDataWithBaseURL(null, if (t == Tipo.LOGO) LOGO.replace("{}", codigo) else codigo, "text/html", "utf-8", null)
    }

    fun ver(t: Tipo, codigo: String) {
        val w = pagina(t, codigo)
        media.pantalla(w) { w.destroy() }
    }

    private fun guardar(m: Mensaje, t: Tipo, codigo: String) {
        val base = normalizar(m.texto).replace(Regex("^(?:(?:oye|compa|ultron|hazme|haz|disename|un|una|diseno|de) )+"), "").replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifEmpty { "diseno" }
        val nombre = "$base-${System.currentTimeMillis() % 100000}.${t.ext}"
        if (Build.VERSION.SDK_INT < 29) {      // Android 8 y 9: lo mandas a donde quieras
            a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, nombre).putExtra(Intent.EXTRA_TEXT, codigo), "Guardar diseño"))
            return
        }
        val c = a.applicationContext
        Skills.hilo.execute {
            val r = c.contentResolver
            var uri: Uri? = null
            val bien = try {
                val v = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, nombre)
                    put(MediaStore.MediaColumns.MIME_TYPE, when (t) { Tipo.WEB -> "text/html"; Tipo.LOGO -> "image/svg+xml"; else -> "application/octet-stream" })
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ULTRON")
                }
                uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                r.openOutputStream(uri!!)!!.use { it.write(codigo.toByteArray()) }
                true
            } catch (e: Exception) { Log.e("ULTRON", "No pude guardar el diseño", e); uri?.let { try { r.delete(it, null, null) } catch (_: Exception) { } }; false }
            Skills.main.post { Toast.makeText(c, if (bien) "Está en Descargas > ULTRON, como $nombre" else "No pude guardarlo", Toast.LENGTH_LONG).show() }
        }
    }

    companion object {
        private const val LOGO = "<!doctype html><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>body{margin:0;height:100vh;display:grid;place-items:center;background:#04050d}svg{width:min(88vw,88vh);height:min(88vw,88vh)}</style>{}"
        /** ¿Este código se puede ver? (para el chat local) */
        fun seVe(codigo: String): Tipo? = codigo.trimStart().let { c -> when {
            c.startsWith("<svg", ignoreCase = true) -> Tipo.LOGO
            c.startsWith("<!doctype html", ignoreCase = true) || c.startsWith("<html", ignoreCase = true) -> Tipo.WEB
            else -> null
        } }
    }
}
