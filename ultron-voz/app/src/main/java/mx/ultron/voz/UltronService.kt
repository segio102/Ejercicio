package mx.ultron.voz

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Escucha "Ultron" + comando, y lee/pica la pantalla como tú. */
class UltronService : AccessibilityService() {

    companion object {
        var instancia: UltronService? = null
            private set
        private val DESPERTAR = Regex("\\b(ultron|ultra|ultro|altron|hultron)\\b[\\s,.:]*(.*)")
        private val DESPERTAR_ORIGINAL = Regex("(?i)^.*?\\b(ultr[oó]n|ultra|ultro|altr[oó]n|hultr[oó]n)\\b[\\s,.:]*")
    }

    private val h = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    private var conectado = false
    private var pausado = false
    private var esperandoComando = false
    private var limiteComando = 0L
    private val escucharR = Runnable { escuchar() }
    private val oyenteVoz: (Boolean) -> Unit = { habla -> if (habla) detenerMic() else reiniciar(300) }

    // ================= Ciclo de vida =================
    override fun onServiceConnected() {
        instancia = this
        conectado = true
        Ajustes.init(this)
        Voz.init(this)
        Voz.oyente(oyenteVoz)
        h.postDelayed({ if (Ajustes.escuchaActiva) Voz.decir("Ultron en línea.") }, 1200)
        reiniciar(1500)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { Voz.parar() }

    override fun onUnbind(intent: Intent?): Boolean { apagar(); return super.onUnbind(intent) }
    override fun onDestroy() { apagar(); super.onDestroy() }

    private fun apagar() {
        conectado = false
        Voz.quitarOyente(oyenteVoz)
        h.removeCallbacksAndMessages(null)
        sr?.destroy(); sr = null
        if (instancia === this) instancia = null
    }

    /** Se llama al decir "apágate" / "enciéndete" o al tocar el botón de la app */
    fun actualizarEscucha() {
        if (Ajustes.escuchaActiva) reiniciar(500) else detenerMic()
    }

    /** El micrófono del chat lo pide prestado */
    fun pausar() { pausado = true; detenerMic() }
    fun reanudar() { pausado = false; reiniciar(500) }

    // ================= Escuchar =================
    private fun puedeEscuchar() = conectado && !pausado && !Voz.hablando && Ajustes.escuchaActiva

    private fun detenerMic() {
        h.removeCallbacks(escucharR)
        sr?.cancel()
    }

    private fun reiniciar(ms: Long) {
        h.removeCallbacks(escucharR)
        if (puedeEscuchar()) h.postDelayed(escucharR, ms)
    }

    private fun escuchar() {
        if (!puedeEscuchar()) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { reiniciar(5000); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { reiniciar(10000); return }
        val rec = sr ?: SpeechRecognizer.createSpeechRecognizer(this).also { nuevo ->
            nuevo.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(r: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(r: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
                override fun onError(e: Int) {
                    val espera = when (e) {
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> { sr?.destroy(); sr = null; 1000L }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 5000L
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 3000L
                        else -> 250L
                    }
                    reiniciar(espera)
                }
                override fun onResults(r: Bundle?) {
                    val lista = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!lista.isNullOrEmpty()) procesar(lista)
                    reiniciar(200)
                }
            })
            sr = nuevo
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        try { rec.startListening(i) } catch (e: Exception) { reiniciar(1000) }
    }

    private fun procesar(alternativas: List<String>) {
        for (alt in alternativas) {
            val m = DESPERTAR.find(normalizar(alt)) ?: continue
            val comando = m.groupValues[2].trim()
            if (comando.isEmpty()) {
                esperandoComando = true
                limiteComando = System.currentTimeMillis() + 8000
                Voz.decir("¿Sí?")
            } else {
                esperandoComando = false
                Comandos.procesar(this, alt.replaceFirst(DESPERTAR_ORIGINAL, "").trim())
            }
            return
        }
        if (esperandoComando && System.currentTimeMillis() < limiteComando) {
            esperandoComando = false
            Comandos.procesar(this, alternativas[0])
        }
    }

    // ================= Pantalla =================
    private fun nodosVisibles(soloPaquete: String? = null): List<AccessibilityNodeInfo> {
        val todos = ArrayList<AccessibilityNodeInfo>()
        val raices = ArrayList<AccessibilityNodeInfo>()
        try {
            for (w in windows) {
                val r = w.root ?: continue
                val pkg = r.packageName?.toString()
                if (pkg == packageName) continue
                if (soloPaquete != null && pkg != soloPaquete) continue
                raices.add(r)
            }
        } catch (_: Exception) { }
        if (raices.isEmpty()) rootInActiveWindow?.let { raices.add(it) }
        for (r in raices) recorrer(r, todos, 0)
        return todos
    }

    private fun recorrer(n: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, prof: Int) {
        if (n == null || prof > 40) return
        if (n.isVisibleToUser) out.add(n)
        for (i in 0 until n.childCount) recorrer(n.getChild(i), out, prof + 1)
    }

    private fun textoDe(n: AccessibilityNodeInfo): String {
        val t = n.text?.takeIf { it.isNotEmpty() } ?: n.contentDescription
        return t?.toString()?.trim() ?: ""
    }

    /** Pica el nodo o su papá clickeable; si no, toca en el centro */
    private fun clic(nodo: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = nodo
        while (n != null && !n.isClickable) n = n.parent
        if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val r = Rect()
        nodo.getBoundsInScreen(r)
        return tocar(r.centerX().toFloat(), r.centerY().toFloat())
    }

    private fun tocar(x: Float, y: Float): Boolean {
        if (x <= 0 || y <= 0) return false
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build()
        return dispatchGesture(g, null, null)
    }

    fun picar(objetivoDicho: String) {
        val objetivo = objetivoDicho.replace(Regex("^(boton|el boton|la opcion|opcion)\\s+"), "").trim()
        var mejor: AccessibilityNodeInfo? = null
        var mejorPuntos = 0
        for (n in nodosVisibles()) {
            val t = normalizar(textoDe(n))
            if (t.isEmpty()) continue
            var puntos = when {
                t == objetivo -> 100
                t.startsWith(objetivo) -> 70
                Regex(".*\\b" + Regex.escape(objetivo) + "\\b.*").matches(t) -> 50
                t.contains(objetivo) -> 30
                else -> 0
            }
            if (puntos > 0 && t.length < 60) puntos += 5
            if (puntos > mejorPuntos) { mejorPuntos = puntos; mejor = n }
        }
        val m = mejor
        if (m == null) { Comandos.responder("No encuentro $objetivo en la pantalla."); return }
        Comandos.responder(if (clic(m)) "Listo." else "No pude picar $objetivo.")
    }

    /** Después de abrir wa.me: busca Enviar hasta 3 segundos */
    fun picarEnviarWhatsApp() {
        val inicio = System.currentTimeMillis()
        val intento = object : Runnable {
            override fun run() {
                val boton = nodosVisibles("com.whatsapp").firstOrNull { n ->
                    val id = n.viewIdResourceName ?: ""
                    val d = normalizar(n.contentDescription?.toString() ?: "")
                    id.endsWith(":id/send") || d == "enviar" || d == "send"
                }
                if (boton != null && clic(boton)) { Comandos.responder("Mensaje enviado."); return }
                if (System.currentTimeMillis() - inicio > 3000) { Comandos.responder("Revísalo y pica enviar."); return }
                h.postDelayed(this, 300)
            }
        }
        h.postDelayed(intento, 700)
    }

    fun escribir(texto: String) {
        var campo = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (campo == null || !campo.isEditable) campo = nodosVisibles().firstOrNull { it.isEditable }
        if (campo == null) { Comandos.responder("No veo dónde escribir."); return }
        campo.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto) }
        Comandos.responder(if (campo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) "Escrito." else "No pude escribir ahí.")
    }

    fun accion(cual: String) {
        when (cual) {
            "leer" -> leerPantalla()
            "atras" -> { performGlobalAction(GLOBAL_ACTION_BACK); Comandos.responder("Atrás.") }
            "inicio" -> { performGlobalAction(GLOBAL_ACTION_HOME); Comandos.responder("Inicio.") }
            "recientes" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "notificaciones" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "baja" -> desplazar(true)
            "sube" -> desplazar(false)
        }
    }

    private fun leerPantalla() {
        val textos = LinkedHashSet<String>()
        val lista = ArrayList<AccessibilityNodeInfo>()
        recorrer(rootInActiveWindow, lista, 0)
        var largo = 0
        for (n in lista) {
            val t = textoDe(n)
            if (t.length > 1 && textos.add(t)) {
                largo += t.length
                if (largo > 450 || textos.size >= 25) break
            }
        }
        if (textos.isEmpty()) Comandos.responder("No hay texto que leer en la pantalla.")
        else Comandos.responder("En pantalla: " + textos.joinToString(". ") + ".")
    }

    private fun desplazar(abajo: Boolean) {
        val r = Rect()
        val mejor = nodosVisibles().filter { it.isScrollable }.maxByOrNull { it.getBoundsInScreen(r); r.width() * r.height() }
        if (mejor == null) { Comandos.responder("No hay nada que deslizar."); return }
        mejor.performAction(if (abajo) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }
}
