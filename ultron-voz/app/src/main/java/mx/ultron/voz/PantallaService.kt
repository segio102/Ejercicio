package mx.ultron.voz

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * "Ver mi pantalla": lee el texto de la app abierta SOLO cuando tú preguntas
 * ("¿qué dice aquí?", "léeme esto", "¿qué estoy viendo?") y SOLO si el switch de Ajustes está prendido.
 * No guarda nada, no escucha eventos, no toca botones, no corre nada en segundo plano.
 */
class PantallaService : AccessibilityService() {
    companion object {
        @Volatile var instancia: PantallaService? = null
            private set

        fun activo(ctx: Context): Boolean {
            val activos = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val yo = ComponentName(ctx, PantallaService::class.java)
            return activos.split(':').any { ComponentName.unflattenFromString(it) == yo }
        }
    }

    override fun onServiceConnected() { instancia = this }
    override fun onDestroy() { instancia = null; super.onDestroy() }
    override fun onUnbind(intent: android.content.Intent?): Boolean { instancia = null; return super.onUnbind(intent) }

    // Ignora todo: solo lee cuando tú lo pides
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** (nombre de la app, texto en pantalla). null si el switch está apagado o no hay nada que leer. */
    fun leer(): Pair<String, String>? {
        if (!Ajustes.verPantalla) return null
        // La app de hasta arriba que no sea ULTRON
        val raiz = try {
            windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .mapNotNull { it.root }
                .firstOrNull { it.packageName?.toString() != packageName }
        } catch (_: Exception) { null } ?: rootInActiveWindow?.takeIf { it.packageName?.toString() != packageName } ?: return null
        val pkg = raiz.packageName?.toString().orEmpty()
        val app = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
        val partes = ArrayList<String>()
        var total = 0
        fun juntar(n: AccessibilityNodeInfo?, prof: Int) {
            if (n == null || prof > 40 || total > 6000) return
            if (n.isPassword) return   // contraseñas nunca
            val t = (n.text ?: n.contentDescription)?.toString()?.trim()
            if (!t.isNullOrEmpty() && (partes.isEmpty() || partes.last() != t)) { partes.add(t); total += t.length }
            for (i in 0 until n.childCount) juntar(n.getChild(i), prof + 1)
        }
        juntar(raiz, 0)
        val texto = partes.joinToString("\n").trim()
        return if (texto.isEmpty()) null else app to texto
    }
}
