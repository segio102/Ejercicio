package mx.ultron.voz

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Accesibilidad SOLO para darle enviar a WhatsApp cuando tú dices "mándale…".
 * No hace nada más: sin pedido pendiente ignora todo, y solo mira WhatsApp.
 */
class EnviarService : AccessibilityService() {

    companion object {
        private const val WHATSAPP = "com.whatsapp"
        var instancia: EnviarService? = null
            private set

        fun activo(ctx: Context): Boolean =
            (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
                .contains("${ctx.packageName}/")
    }

    private val h = Handler(Looper.getMainLooper())
    private var pedido: Pedido? = null

    private class Pedido(val nombre: String, val mensaje: String, val limite: Long)

    override fun onServiceConnected() { instancia = this; Ajustes.init(this) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: android.content.Intent?): Boolean { apagar(); return super.onUnbind(intent) }
    override fun onDestroy() { apagar(); super.onDestroy() }
    private fun apagar() { pedido = null; h.removeCallbacksAndMessages(null); if (instancia === this) instancia = null }

    /** Lo llama Comandos justo después de abrir el chat con wa.me (ya con el mensaje escrito). */
    fun enviar(nombre: String, mensaje: String) {
        h.removeCallbacksAndMessages(null)
        pedido = Pedido(nombre, mensaje, System.currentTimeMillis() + 8000)
        h.postDelayed(intento, 800)
    }

    private val intento: Runnable = object : Runnable {
        override fun run() {
            val p = pedido ?: return
            val raiz = rootInActiveWindow
            if (raiz != null && raiz.packageName?.toString() == WHATSAPP) {
                // Paso 2: si el campo quedó vacío, escribe el mensaje
                buscar(raiz) { it.viewIdResourceName?.endsWith(":id/entry") == true && it.isEditable }?.let { campo ->
                    if (campo.text.isNullOrBlank()) {
                        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, p.mensaje) }
                        campo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    }
                }
                // Paso 3: botón de enviar
                val boton = buscar(raiz) { n ->
                    val id = n.viewIdResourceName ?: ""
                    val d = normalizar(n.contentDescription?.toString() ?: "")
                    id.endsWith(":id/send") || d == "enviar" || d == "send"
                }
                if (boton != null && clic(boton)) {
                    pedido = null
                    Comandos.responder("Ya se lo mandé a ${p.nombre}.")   // Paso 4
                    return
                }
            }
            if (System.currentTimeMillis() > p.limite) {
                pedido = null
                Comandos.responder("No encontré el botón de enviar. Te dejé el mensaje escrito.")
                return
            }
            h.postDelayed(this, 300)
        }
    }

    private fun buscar(n: AccessibilityNodeInfo?, prof: Int = 0, f: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (n == null || prof > 40) return null
        if (n.isVisibleToUser && f(n)) return n
        for (i in 0 until n.childCount) buscar(n.getChild(i), prof + 1, f)?.let { return it }
        return null
    }

    private fun clic(nodo: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = nodo
        while (n != null && !n.isClickable) n = n.parent
        return n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }
}
