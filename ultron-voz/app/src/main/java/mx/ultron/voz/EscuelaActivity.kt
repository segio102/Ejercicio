package mx.ultron.voz

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Base64
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import java.io.ByteArrayInputStream
import org.json.JSONObject

/**
 * 📚 MODO ESCUELA: lecciones, ejercicios, refuerzo y examen de secundaria, sin internet. Viene dentro del APK: la página en assets/escuela y las lecciones en assets/escuela_1.json, escuela_2.json y escuela_3.json. La firma del APK las cuida.
 * La página nunca ve la key ni sale a internet: le pide el resumen a EscuelaIA, que usa Gemini o el cerebro del cel, y ampliar una explicación a EscuelaAmplia.
 */
class EscuelaActivity : Activity() {
    companion object {
        private const val SITIO = EntrenadorActivity.SITIO
        private const val INICIO = "https://$SITIO/escuela/index.html"
        /** Lo único que la página puede pedir → dónde está en assets */
        private val TRAE = mapOf("index.html" to "escuela/index.html", "escuela_1.json" to "escuela_1.json", "escuela_2.json" to "escuela_2.json", "escuela_3.json" to "escuela_3.json")
        private const val ARCHIVO = 22
        private const val CAMARA = 23
        private const val GALERIA = 24
        private const val PRESTAR = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        /** Lo que se dice de un jalón. Más largo, Fish tarda mucho en empezar. */
        private const val PARTE = 500
        /** La que está abierta ahorita: las fotos le avisan a ella, aunque Android la haya vuelto a crear */
        private var viva: EscuelaActivity? = null
        val abierta get() = viva != null
        private val alEntrar = { n: Int, di: String -> viva?.entraron(n, di) ?: Unit }

        /** En pedazos por oraciones. Cada renglón acaba en punto, para que no lea la lista de corrido. */
        internal fun partes(t: String): List<String> {
            val r = ArrayList<String>(); val s = StringBuilder()
            fun corta() { if (s.isNotEmpty()) r.add(s.toString()); s.setLength(0) }
            for (l in t.lines().map { it.trim() }.filter { it.isNotEmpty() }) for (o in (if (l.last() in ".!?…:;,") l else "$l.").split(Regex("(?<=[.!?…])(?<!^\\d{1,2}\\.)\\s+"))) {
                var x = o
                while (x.length > PARTE) {
                    corta()
                    val c = x.lastIndexOfAny(charArrayOf(',', ';', ':'), PARTE - 1).takeIf { it > PARTE / 3 } ?: x.lastIndexOf(' ', PARTE - 1).takeIf { it > 0 } ?: (PARTE - 1)
                    r.add(x.take(c + 1).trim()); x = x.drop(c + 1).trim()
                }
                if (s.length + x.length + 1 > PARTE) corta()
                if (x.isNotEmpty()) { if (s.isNotEmpty()) s.append(' '); s.append(x) }
            }
            corta()
            return r.filter { Voz.limpiar(it).any { c -> c.isLetterOrDigit() } }
        }
    }

    private lateinit var web: WebView
    private lateinit var marco: FrameLayout
    /** La página ya cargó. Lo que le toque saber antes de eso espera en [cola]. */
    private var cargada = false
    private val cola = ArrayList<String>()
    /** El archivo donde la cámara está guardando la foto */
    private var toma: String? = null
    /** Estás en la cámara o en la galería */
    private var fuera = false
    private var toque = 0L
    /** Cambia cuando hay que callarse: lo que faltaba por leer ya no sigue */
    private var lectura = 0
    private var pideArchivo: ValueCallback<Array<Uri>>? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)      // a media lección no se apaga
        // Al abrir no queda ninguna foto de antes. Si Android cerró la app con la cámara abierta, sí se conservan.
        if (b == null) Fotos.limpiar(this) else { toma = b.getString("toma"); Fotos.restos(this, toma) }
        viva = this
        marco = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#0A0000")) }
        setContentView(marco)
        ponPagina(b)
        if (b == null) irA(intent)      // si Android la volvió a crear, ya habías llegado
    }

    /** Ya estaba abierta y picaste otro botón rápido, o lo pediste por voz */
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); irA(i) }
    /** Explicar, examen, repaso o seguir: la página abre directo esa función */
    private fun irA(i: Intent?) {
        val a = i?.getStringExtra(Rapidos.IR) ?: return
        i.removeExtra(Rapidos.IR)
        if (Rapidos.vale(a)) aPagina("ultronIr", JSONObject.quote(a))
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun ponPagina(b: Bundle?) {
        cargada = false
        if (::web.isInitialized) { marco.removeView(web); web.destroy() }
        web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0A0000"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.textZoom = 100
            addJavascriptInterface(Puente(), "UltronApp")
            webViewClient = cliente
            webChromeClient = chrome
        }
        marco.addView(web, FrameLayout.LayoutParams(-1, -1))
        if (b == null || web.restoreState(b) == null) web.loadUrl(INICIO)
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); if (::web.isInitialized) web.saveState(o); toma?.let { o.putString("toma", it) } }
    override fun onResume() {
        super.onResume(); Sistema.appVisible = true
        if (::web.isInitialized) { web.onResume(); web.evaluateJavascript("window.ultronCambio&&ultronCambio()", null) }      // pudo cambiar PRO, el internet o el cerebro
    }
    override fun onPause() {
        Sistema.appVisible = false
        if (::web.isInitialized) { callar(); if (isFinishing) { EscuelaIA.callar(); EscuelaAmplia.callar(); EscuelaLecciones.parar(); Fotos.limpiar(this) }; web.onPause() }
        super.onPause()
    }
    override fun onDestroy() {
        // Si ya abriste Escuela otra vez, las fotos son de la nueva
        if (viva === this) { viva = null; if (isFinishing) Fotos.limpiar(this) }
        if (::web.isInitialized) { (web.parent as? FrameLayout)?.removeView(web); web.destroy() }
        super.onDestroy()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        // Primero cierra lo que esté abierto en la página; si no hay nada, regresa al chat
        web.evaluateJavascript("window.ultronAtras?ultronAtras():false") { if (it != "true") finish() }
    }

    private val cliente = object : WebViewClient() {
        override fun onPageStarted(v: WebView, url: String?, icono: Bitmap?) { if (v === web) cargada = false }
        override fun onPageFinished(v: WebView, url: String?) { if (v === web) { cargada = true; cola.forEach { v.evaluateJavascript(it, null) }; cola.clear() } }
        // Android cerró la página por falta de memoria: se cierra ella y no ULTRON. Si estás en la cámara se vuelve a cargar, para no perder la foto.
        override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { if (fuera && !isFinishing && !isDestroyed) { if (v === web) ponPagina(null); return true }; aviso("Se acabó la memoria del cel. Ábrelo otra vez: tu avance está guardado."); finish(); return true }
        private fun nada() = WebResourceResponse("text/plain", "utf-8", 404, "No esta", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
            if (r.url.host != SITIO) return if (r.url.scheme in listOf("http", "https")) nada() else null      // la página no sale a internet
            val ruta = (r.url.path ?: "").trimStart('/').removePrefix("escuela/").ifEmpty { "index.html" }
            return try {
                val tipo = when (val x = ruta.substringAfterLast('.').lowercase()) { "html" -> "text/html"; "js" -> "text/javascript"; "json" -> "application/json"; "svg" -> "image/svg+xml"; else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(x) ?: "text/plain" }
                WebResourceResponse(tipo, if (tipo.startsWith("text/") || tipo == "application/json") "utf-8" else null, assets.open(TRAE[ruta] ?: return nada()))
            } catch (_: java.io.IOException) { nada() }
        }
        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
            if (!r.isForMainFrame || r.url.host == SITIO) return false
            // Los links de fuera, con su app
            if (r.url.scheme in listOf("https", "http", "mailto", "tel")) try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (_: ActivityNotFoundException) { aviso("No tienes esa app.") }
            return true
        }
    }

    private val chrome = object : WebChromeClient() {
        /** Tu apunte para el resumen: foto o PDF */
        override fun onShowFileChooser(v: WebView, listo: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            pideArchivo?.onReceiveValue(null)
            pideArchivo = listo
            val tipos = p.acceptTypes.flatMap { it.split(",") }.map { it.trim() }.filter { "/" in it }.ifEmpty { listOf("image/*", "application/pdf") }
            val i = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(tipos.singleOrNull() ?: "*/*")
            if (tipos.size > 1) i.putExtra(Intent.EXTRA_MIME_TYPES, tipos.toTypedArray())
            return try {
                @Suppress("DEPRECATION")
                startActivityForResult(i, ARCHIVO); true
            } catch (_: ActivityNotFoundException) { pideArchivo = null; aviso("No encontré tus archivos."); false }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == CAMARA) { fuera = false; volvioCamara(resultCode == RESULT_OK); return }
        if (requestCode == GALERIA) { fuera = false; if (resultCode == RESULT_OK && data != null) volvioGaleria(data); return }
        if (requestCode != ARCHIVO) return
        pideArchivo?.onReceiveValue(data?.data?.takeIf { resultCode == RESULT_OK }?.let { arrayOf(it) })
        pideArchivo = null
    }

    // ================= 📷 Foto de mi apunte =================
    private fun puedoFoto(): Boolean {
        val ya = SystemClock.elapsedRealtime()
        if (isFinishing || isDestroyed || ya - toque < 1000) return false      // dos toques seguidos abren una sola cámara
        toque = ya
        if (Fotos.lista(this).size >= Fotos.MAX) { fotoAviso("Ya tienes ${Fotos.MAX} fotos, es el máximo. Quita una para poner otra."); return false }
        return true
    }
    private fun tomar() {
        if (!puedoFoto()) return
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) abrirCamara()
        else requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMARA)
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != CAMARA || grantResults.isEmpty()) return
        if (grantResults[0] == PackageManager.PERMISSION_GRANTED) abrirCamara() else fotoAviso("Sin permiso de cámara no puedo tomarla. Puedes elegirla de la galería.")
    }
    @Suppress("DEPRECATION")
    private fun abrirCamara() {
        toma?.let { Fotos.toma(this, it)?.delete() }
        val n = Fotos.nuevaToma(this)
        toma = n
        if (n == null) { fotoAviso("No hay espacio en tu cel para la foto."); return }
        val u = Fotos.uri(n)
        val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, u).addFlags(PRESTAR)
        i.clipData = ClipData.newRawUri("", u)
        try { startActivityForResult(i, CAMARA); fuera = true }
        catch (_: Exception) { Fotos.toma(this, n)?.delete(); toma = null; fotoAviso("No pude abrir la cámara. Elige la foto de la galería.") }
    }
    private fun volvioCamara(bien: Boolean) {
        val n = toma ?: return
        toma = null
        revokeUriPermission(Fotos.uri(n), PRESTAR)
        val f = Fotos.toma(this, n)
        if (bien && f != null && f.length() > 0) { fotoAviso("Abriendo tu foto…"); Fotos.deCamara(this, n, alEntrar); return }
        f?.delete()
        if (bien) fotoAviso("La cámara no guardó la foto. Tómala otra vez o elígela de la galería.")
    }

    @Suppress("DEPRECATION")
    private fun elegir() {
        if (!puedoFoto()) return
        val caben = Fotos.MAX - Fotos.lista(this).size
        if (Build.VERSION.SDK_INT >= 33) try {
            val i = Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
            val n = minOf(caben, MediaStore.getPickImagesMaxLimit())
            if (n > 1) i.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, n).putExtra("android.provider.extra.PICK_IMAGES_IN_ORDER", true)      // con 1, el máximo no se manda: Android lo rechaza
            startActivityForResult(i, GALERIA); fuera = true
            return
        } catch (_: ActivityNotFoundException) { }
        try {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, caben > 1), GALERIA); fuera = true
        } catch (_: ActivityNotFoundException) { fotoAviso("No encontré tu galería.") }
    }
    private fun volvioGaleria(d: Intent) {
        val us = (d.clipData?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } }?.ifEmpty { null } ?: listOfNotNull(d.data)).filter { it.scheme == "content" }.distinct()
        if (us.isEmpty()) fotoAviso("Esa foto no se pudo abrir. Prueba con otra.") else { fotoAviso(if (us.size > 1) "Abriendo tus fotos…" else "Abriendo tu foto…"); Fotos.deGaleria(this, us, Build.VERSION.SDK_INT >= 35 && us.size > 1, alEntrar) }      // antes de Android 15 la galería no las numera
    }

    private fun entraron(n: Int, di: String) { if (n > 0) fotosAhora(n); if (di.isNotEmpty()) fotoAviso(di) }
    private fun fotosAhora(n: Int) = aPagina("ultronFotos", "JSON.parse(UltronApp.fotos()),$n")
    private fun fotoAviso(t: String) = aPagina("ultronFotoAviso", JSONObject.quote(t))
    /** Si la página todavía está cargando, le llega en cuanto acabe */
    private fun aPagina(f: String, datos: String) {
        if (isDestroyed || !::web.isInitialized) return
        val js = "(function v(n){window.$f?$f($datos):n&&setTimeout(v,200,n-1)})(50)"
        if (cargada) web.evaluateJavascript(js, null) else cola.add(js)
    }

    private fun resumir(id: Int, ids: String, sistema: String, preguntaGemini: String, preguntaLocal: String) {
        if (isFinishing || isDestroyed) return
        val pide = ids.split(",").mapNotNull { it.trim().toIntOrNull() }.distinct().take(Fotos.MAX)
        val fs = pide.mapNotNull { Fotos.archivo(this, it) }
        if (!Plan.pro || pide.isEmpty()) { contesta(id, "", ""); return }
        // Android limpió la carpeta temporal: con una menos, los números de página ya no serían los tuyos
        if (fs.size < pide.size) { contesta(id, "", ""); fotosAhora(0); fotoAviso("Se perdió una foto. Tómala otra vez."); return }
        fun js(t: String) { if (!isDestroyed) web.evaluateJavascript(t, null) }
        EscuelaIA.fotos(applicationContext, fs, sistema, preguntaGemini, preguntaLocal,
            paso = { js("window.ultronPaso&&ultronPaso($id,${JSONObject.quote(it)})") },
            mala = { js("window.ultronFotoMala&&ultronFotoMala($id,[${it.joinToString(",")}])") },
            listo = { quien, texto -> contesta(id, quien, texto) })
    }

    // ================= Ampliar explicación =================
    private fun amplia(id: String, texto: String) {
        if (isFinishing || isDestroyed) return
        fun js(t: String?) = if (t == null) "null" else JSONObject.quote(t)
        EscuelaAmplia.pedir(applicationContext, texto) { r, aviso -> if (!isDestroyed) web.evaluateJavascript("window.ultronAmplio&&ultronAmplio(${js(id)},${js(r)},${js(aviso)})", null) }
    }

    // ================= Las lecciones que faltan =================
    private fun crearLeccion(id: Int, clave: String, materia: String, grado: String, titulo: String) {
        if (isFinishing || isDestroyed) return
        fun js(t: String) { if (!isDestroyed) web.evaluateJavascript(t, null) }
        EscuelaLecciones.crear(applicationContext, clave, materia, grado, titulo,
            paso = { js("window.ultronLeccionPaso&&ultronLeccionPaso($id,${JSONObject.quote(it)})") },
            listo = { json, motivo -> js("window.ultronLeccion&&ultronLeccion($id,${JSONObject.quote(json)},${JSONObject.quote(motivo)})") })
    }

    // ================= Leer todo en voz alta =================
    private fun leer(l: List<String>, i: Int, mio: Int) {
        if (mio != lectura) return
        if (i < l.size && Sistema.appVisible) Voz.decir(l[i]) { leer(l, i + 1, mio) }
        else if (!isDestroyed) web.evaluateJavascript("window.ultronVozFin&&ultronVozFin()", null)
    }
    private fun callar() { lectura++; Voz.parar() }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    /** Lo que la página no puede hacer sola: preguntarle a la IA, hablar y abrir otras pantallas. Nunca recibe la key. */
    private inner class Puente {
        @JavascriptInterface fun esPro() = Plan.pro
        /** "Gemini", "Cerebro local" o "" (ahorita nadie) */
        @JavascriptInterface fun quien() = EscuelaIA.quien(applicationContext)
        @JavascriptInterface fun ia(id: Int, sistema: String, pregunta: String, base64: String, mime: String) {
            val archivo = try { if (base64.isEmpty()) null else Base64.decode(base64, Base64.DEFAULT) } catch (_: IllegalArgumentException) { runOnUiThread { contesta(id, "", "") }; return }
            runOnUiThread { if (!isFinishing && !isDestroyed) EscuelaIA.pedir(applicationContext, sistema, pregunta, archivo, mime) { quien, texto -> contesta(id, quien, texto) } }
        }
        @JavascriptInterface fun decir(t: String) = runOnUiThread { if (Sistema.appVisible && t.isNotBlank()) { lectura++; Voz.decir(t.take(600)) } }
        /** Todo el texto, en partes. Se corta con callar() o al salir. */
        @JavascriptInterface fun decirLargo(t: String) { val l = partes(t); runOnUiThread { if (Sistema.appVisible && l.isNotEmpty()) leer(l, 0, ++lectura) } }
        @JavascriptInterface fun callar() = runOnUiThread { this@EscuelaActivity.callar() }
        @JavascriptInterface fun copiar(t: String): Boolean = try { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Resumen", t)); true } catch (_: Exception) { false }

        /** Lo que llevas hoy, para el saludo y nada más */
        @JavascriptInterface fun estudio(json: String?) { if (json != null) Estudio.guardar(json) }

        // Fotos del apunte
        @JavascriptInterface fun fotoTomar() = runOnUiThread { tomar() }
        @JavascriptInterface fun fotoGaleria() = runOnUiThread { elegir() }
        @JavascriptInterface fun fotos() = Fotos.lista(applicationContext).joinToString(",", "[", "]") { "{\"id\":$it}" }
        @JavascriptInterface fun fotoVer(id: Int) = Fotos.miniatura(applicationContext, id)
        @JavascriptInterface fun fotoQuitar(id: Int) = Fotos.quitar(applicationContext, id)
        @JavascriptInterface fun fotosLimpiar() = Fotos.limpiar(applicationContext)
        @JavascriptInterface fun fotosResumen(idPet: Int, ids: String, sistema: String, preguntaGemini: String, preguntaLocal: String) = runOnUiThread { resumir(idPet, ids, sistema, preguntaGemini, preguntaLocal) }
        /** Le picaste Cancelar: que deje de pensar */
        @JavascriptInterface fun pararIA() = runOnUiThread { EscuelaIA.callar(); EscuelaAmplia.callar() }

        // Ampliar explicación, con el cerebro que escogiste
        /** "" = se puede. Si no, qué falta: "Sin internet", "Te falta pegar tu key en Ajustes"… */
        @JavascriptInterface fun puedeAmpliar() = EscuelaAmplia.puede(applicationContext)
        /** [texto] = título, explicación, ejemplo y tu duda. Contesta en ultronAmplio(id, texto o null, aviso o null). */
        @JavascriptInterface fun ampliar(id: String?, texto: String?) = runOnUiThread { amplia(id.orEmpty(), texto.orEmpty()) }
        /** Cancela solo la ampliación: contesta (id, null, ""). Un resumen de fotos sigue. */
        @JavascriptInterface fun ampliarParar() = runOnUiThread { EscuelaAmplia.callar() }

        // Las lecciones que faltan. Leer las que ya están hechas no pide PRO ni internet.
        @JavascriptInterface fun leccionCrear(idPet: Int, clave: String?, materia: String?, grado: String?, titulo: String?) = runOnUiThread { crearLeccion(idPet, clave.orEmpty(), materia.orEmpty(), grado.orEmpty(), titulo.orEmpty()) }
        @JavascriptInterface fun leccionLeer(clave: String?) = EscuelaLecciones.leer(applicationContext, clave.orEmpty())
        @JavascriptInterface fun lecciones() = EscuelaLecciones.lista(applicationContext)
        @JavascriptInterface fun leccionBorrar(clave: String?) = EscuelaLecciones.borrar(applicationContext, clave.orEmpty())
        /** "Groq", "Gemini", "Cerebro local" o "" (ahorita nadie) */
        @JavascriptInterface fun leccionQuien() = EscuelaLecciones.quien(applicationContext)
        @JavascriptInterface fun leccionParar() = EscuelaLecciones.parar()
        @JavascriptInterface fun abrirKeys() = runOnUiThread { startActivity(Intent(this@EscuelaActivity, AjustesActivity::class.java).putExtra("ir", "keys")) }

        @JavascriptInterface fun abrirPlan() = runOnUiThread { Plan.abrir(this@EscuelaActivity) }
        @JavascriptInterface fun abrirCerebros() = runOnUiThread { startActivity(Intent(this@EscuelaActivity, CerebroActivity::class.java)) }
        @JavascriptInterface fun salir() = runOnUiThread { finish() }
    }
    private fun contesta(id: Int, quien: String, texto: String) { if (!isDestroyed) web.evaluateJavascript("window.ultronIA&&ultronIA($id,${JSONObject.quote(quien)},${JSONObject.quote(texto)})", null) }
}
