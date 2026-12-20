package mx.ultron.voz

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Accesibilidad: solo hace algo cuando tú lo pides ("pica [botón]", picar Enviar en WhatsApp…).
 * Nunca pica solo. La escucha está en EscuchaService.
 */
class UltronService : AccessibilityService() {

    companion object {
        var instancia: UltronService? = null
            private set
    }

    private val h = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        instancia = this
        Ajustes.init(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean { apagar(); return super.onUnbind(intent) }
    override fun onDestroy() { apagar(); super.onDestroy() }

    private fun apagar() {
        h.removeCallbacksAndMessages(null)
        if (instancia === this) instancia = null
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
