package mx.ultron.voz

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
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
 * 📚 MODO ESCUELA: lecciones, ejercicios, refuerzo y examen de secundaria, sin internet. Es el módulo Escuela (Escuela.kt), que se instala aparte.
 * La página nunca ve la key ni sale a internet: le pide el resumen a EscuelaIA, que usa Gemini o el cerebro del cel.
 */
class EscuelaActivity : Activity() {
    companion object {
        private const val SITIO = EntrenadorActivity.SITIO
        private const val INICIO = "https://$SITIO/escuela/index.html"
        const val FALTA = "Te falta instalar Escuela. Pícale Instalar."
        private const val ARCHIVO = 22
    }

    private lateinit var web: WebView
    private var pideArchivo: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        if (!Escuela.instalado(this)) { aviso(FALTA); startActivity(Intent(this, ModulosActivity::class.java)); finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)      // a media lección no se apaga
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
        setContentView(FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#0A0000")); addView(web, FrameLayout.LayoutParams(-1, -1)) })
        if (b == null || web.restoreState(b) == null) web.loadUrl(INICIO)
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); if (::web.isInitialized) web.saveState(o) }
    override fun onResume() {
        super.onResume(); Sistema.appVisible = true
        if (::web.isInitialized) { web.onResume(); web.evaluateJavascript("window.ultronCambio&&ultronCambio()", null) }      // pudo cambiar PRO, el internet o el cerebro
    }
    override fun onPause() {
        Sistema.appVisible = false
        if (::web.isInitialized) { Voz.parar(); if (isFinishing) EscuelaIA.callar(); web.onPause() }
        super.onPause()
    }
    override fun onDestroy() { if (::web.isInitialized) { (web.parent as? FrameLayout)?.removeView(web); web.destroy() }; super.onDestroy() }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        // Primero cierra lo que esté abierto en la página; si no hay nada, regresa al chat
        web.evaluateJavascript("window.ultronAtras?ultronAtras():false") { if (it != "true") finish() }
    }

    private val cliente = object : WebViewClient() {
        // Android cerró la página por falta de memoria: se cierra ella y no ULTRON
        override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { aviso("Se acabó la memoria del cel. Ábrelo otra vez: tu avance está guardado."); finish(); return true }
        private fun nada() = WebResourceResponse("text/plain", "utf-8", 404, "No esta", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
            if (r.url.host != SITIO) return if (r.url.scheme in listOf("http", "https")) nada() else null      // la página no sale a internet
            val ruta = (r.url.path ?: "").trimStart('/').removePrefix("escuela/").ifEmpty { "index.html" }
            return try {
                val tipo = when (val x = ruta.substringAfterLast('.').lowercase()) { "js" -> "text/javascript"; "json" -> "application/json"; "svg" -> "image/svg+xml"; else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(x) ?: "text/plain" }
                WebResourceResponse(tipo, if (tipo.startsWith("text/") || tipo == "application/json") "utf-8" else null, (Escuela.archivo(this@EscuelaActivity, ruta) ?: return nada()).inputStream())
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
        if (requestCode != ARCHIVO) return
        pideArchivo?.onReceiveValue(data?.data?.takeIf { resultCode == RESULT_OK }?.let { arrayOf(it) })
        pideArchivo = null
    }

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
        @JavascriptInterface fun decir(t: String) = runOnUiThread { if (Sistema.appVisible && t.isNotBlank()) Voz.decir(t.take(600)) }
        @JavascriptInterface fun callar() = runOnUiThread { Voz.parar() }
        /** Le picaste Cancelar: que deje de pensar */
        @JavascriptInterface fun pararIA() = runOnUiThread { EscuelaIA.callar() }
        @JavascriptInterface fun abrirPlan() = runOnUiThread { Plan.abrir(this@EscuelaActivity) }
        @JavascriptInterface fun abrirCerebros() = runOnUiThread { startActivity(Intent(this@EscuelaActivity, CerebroActivity::class.java)) }
        @JavascriptInterface fun salir() = runOnUiThread { finish() }
    }
    private fun contesta(id: Int, quien: String, texto: String) { if (!isDestroyed) web.evaluateJavascript("window.ultronIA&&ultronIA($id,${JSONObject.quote(quien)},${JSONObject.quote(texto)})", null) }
}
