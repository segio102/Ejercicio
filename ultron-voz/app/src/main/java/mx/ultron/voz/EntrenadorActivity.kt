package mx.ultron.voz

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import java.io.ByteArrayInputStream

/**
 * 🏋️ MODO ENTRENADOR: las lecciones de Ritmo dentro de ULTRON, sin internet. Es el módulo Fuercitas (Fuercitas.kt), que se instala aparte.
 * Racha, puntos, lecciones guardadas y recuperación se quedan en el cel. La cámara se analiza aquí mismo: no se manda nada.
 */
class EntrenadorActivity : Activity() {
    companion object {
        /** Dirección que Google reservó para páginas que vienen dentro de una app: nunca sale a internet */
        const val SITIO = "appassets.androidplatform.net"
        private const val INICIO = "https://$SITIO/ritmo/index.html"
        const val FALTA = "Te falta instalar Fuercitas: pesa 8 MB. Pícale Instalar."
        private const val CAMARA = 21
        private const val ARCHIVO = 22
        private const val COMIDA = "Eres un nutriólogo mexicano que estima comida a partir de fotos. Identifica el platillo con su nombre común en México, estima el peso total en gramos de lo que se ve y calcula calorías, proteína, carbohidratos y grasa de esa porción completa. Si hay varias cosas, pon cada una en partes y suma todo en los totales. Si la foto no es de comida, es_comida=false y pon ceros. Sé realista. Contesta SOLO con este JSON, sin nada más: {\"es_comida\":true,\"nombre\":\"\",\"peso_g\":0,\"cal\":0,\"proteina_g\":0,\"carbos_g\":0,\"grasa_g\":0,\"confianza\":\"alta|media|baja\",\"partes\":[{\"nombre\":\"\",\"cal\":0}]}"
    }

    private lateinit var web: WebView
    private var pideCamara: PermissionRequest? = null
    private var pideArchivo: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        if (!Fuercitas.instalado(this)) { aviso(FALTA); startActivity(Intent(this, ModulosActivity::class.java)); finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)      // a media lección no se apaga
        web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0A0000"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.textZoom = 100
            addJavascriptInterface(Puente(), "UltronApp")
            webViewClient = cliente
            webChromeClient = chrome
        }
        setContentView(FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#0A0000")); addView(web, FrameLayout.LayoutParams(-1, -1)) })
        if (b == null || web.restoreState(b) == null) web.loadUrl(INICIO)
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); if (::web.isInitialized) web.saveState(o) }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; if (::web.isInitialized) web.onResume() }
    override fun onPause() { Sistema.appVisible = false; if (::web.isInitialized) web.onPause(); super.onPause() }
    override fun onDestroy() { if (::web.isInitialized) { (web.parent as? FrameLayout)?.removeView(web); web.destroy() }; super.onDestroy() }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        // Primero cierra lo que esté abierto encima (menú, cámara, foto); si no hay nada, regresa al chat
        web.evaluateJavascript("window.ultronAtras?ultronAtras():false") { if (it != "true") finish() }
    }

    private val cliente = object : WebViewClient() {
        // Android cerró la página por falta de memoria: se cierra ella y no ULTRON
        override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { aviso("Se acabó la memoria del cel. Ábrelo otra vez: tu avance está guardado."); finish(); return true }
        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
            if (r.url.host != SITIO) return null
            val ruta = (r.url.path ?: "").trimStart('/').removePrefix("ritmo/").ifEmpty { "index.html" }
            return try {
                val tipo = when (val x = ruta.substringAfterLast('.').lowercase()) { "js" -> "text/javascript"; "json" -> "application/json"; "svg" -> "image/svg+xml"; else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(x) ?: "text/plain" }
                WebResourceResponse(tipo, if (tipo.startsWith("text/") || tipo == "application/json") "utf-8" else null, (Fuercitas.archivo(this@EntrenadorActivity, ruta) ?: throw java.io.FileNotFoundException()).inputStream())
            } catch (_: java.io.IOException) { WebResourceResponse("text/plain", "utf-8", 404, "No esta", emptyMap(), ByteArrayInputStream(ByteArray(0))) }
        }
        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
            if (!r.isForMainFrame || r.url.host == SITIO) return false
            // WhatsApp, YouTube, correo: con su app
            if (r.url.scheme in listOf("https", "http", "mailto", "tel")) try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (_: ActivityNotFoundException) { aviso("No tienes esa app.") }
            return true
        }
    }

    private val chrome = object : WebChromeClient() {
        override fun onPermissionRequest(p: PermissionRequest) = runOnUiThread {
            if (p.origin.host != SITIO || PermissionRequest.RESOURCE_VIDEO_CAPTURE !in p.resources) { p.deny(); return@runOnUiThread }
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) p.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
            else { pideCamara?.deny(); pideCamara = p; requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMARA) }
        }
        override fun onPermissionRequestCanceled(p: PermissionRequest) { if (pideCamara == p) pideCamara = null }

        override fun onShowFileChooser(v: WebView, listo: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            pideArchivo?.onReceiveValue(null)
            pideArchivo = listo
            // Un respaldo .json a veces Android lo guarda con otro tipo: se dejan ver todos
            val tipo = p.acceptTypes.firstOrNull { it.startsWith("image/") || it.startsWith("audio/") } ?: "*/*"
            return try {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(tipo), ARCHIVO); true
            } catch (_: ActivityNotFoundException) { pideArchivo = null; aviso("No encontré tus archivos."); false }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != CAMARA) return
        val p = pideCamara ?: return
        pideCamara = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) p.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
        else { p.deny(); aviso("Sin la cámara puedes marcar tus repeticiones a mano.") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != ARCHIVO) return
        pideArchivo?.onReceiveValue(data?.data?.takeIf { resultCode == RESULT_OK }?.let { arrayOf(it) })
        pideArchivo = null
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    /** Lo que la página no puede hacer sola dentro de una app: hablar, guardar un archivo y salir */
    private inner class Puente {
        @JavascriptInterface fun decir(t: String) = runOnUiThread { if (Sistema.appVisible && t.isNotBlank()) Voz.decir(t.take(300)) }
        @JavascriptInterface fun callar() = runOnUiThread { Voz.parar() }
        @JavascriptInterface fun salir() = runOnUiThread { finish() }
        /** Una comida: la foto la ve Gemini con la key que ya está en Ajustes. La página nunca recibe la key. */
        @JavascriptInterface fun hayGemini() = Gemini.hay && Plan.pro
        @JavascriptInterface fun esPro() = Plan.pro
        @JavascriptInterface fun verComida(id: Int, base64: String) {
            if (!Plan.pro) return
            val foto = try { Base64.decode(base64, Base64.DEFAULT) } catch (_: IllegalArgumentException) { return }
            Skills.hilo.execute {
                val (codigo, t) = try { 200 to Gemini.pensar(COMIDA, emptyList(), "¿Qué comida es y cuánto aporta? Devuelve solo el JSON.", maximo = 3000, foto = foto).texto.replace(Regex("^```\\w*|```$"), "").trim() }
                    catch (e: Gemini.NoPudo) { (if ("cuota" in e.dicho) 429 else if ("key" in e.dicho) 403 else 503) to "" }
                runOnUiThread { if (!isDestroyed) web.evaluateJavascript("ultronVio($id,$codigo,${org.json.JSONObject.quote(t)})", null) }
            }
        }
        @JavascriptInterface fun guardar(nombre: String, base64: String) {
            val datos = try { Base64.decode(base64, Base64.DEFAULT) } catch (_: IllegalArgumentException) { return }
            Skills.hilo.execute {
                val r = try { Archivos.guardarOtro(applicationContext, nombre, datos) } catch (e: Exception) { Log.e("ULTRON", "Entrenador", e); null }
                runOnUiThread { aviso(if (r != null) "Guardado en Descargas, carpeta ULTRON: $r" else "No se pudo guardar.") }
            }
        }
    }
}
