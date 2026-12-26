package mx.ultron.voz

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.TextView

/**
 * "Ver y usar el cel": lee el texto de la pantalla y pica, escribe, hace scroll o se regresa
 * SOLO cuando tú lo pides por voz, y SOLO con el switch "Ver mi pantalla" prendido.
 * Todo es local: no toma screenshots, no manda nada a internet, no guarda nada, nunca lee contraseñas.
 * Mientras está activo se ve el aviso "● ULTRON está viendo".
 * Aparte, la skill "Vigilar a Claude" (VigiaService, apagada de fábrica): lee y escribe solo en Termux, y se ve en su notificación.
 */
class UltronAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instancia: UltronAccessibilityService? = null
            private set
        /** Lo último que leyó (solo en memoria, se pierde al cerrar) */
        var ultimaPantallaLeida: String = ""
            private set

        fun activo(ctx: Context): Boolean {
            val activos = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val yo = ComponentName(ctx, UltronAccessibilityService::class.java)
            return activos.split(':').any { ComponentName.unflattenFromString(it) == yo }
        }

        /** Pantalla de Android donde se prende "ULTRON" (Android no deja prenderlo solo) */
        fun intentAjustes(ctx: Context) = Intent(Settings.ACTION_ACCESSIBILITY_DETAILS_SETTINGS)
            .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(ctx, UltronAccessibilityService::class.java).flattenToString())
    }

    private var aviso: TextView? = null

    override fun onServiceConnected() {
        Ajustes.init(this)
        // Switch apagado y sin Anti-Robo: no se queda prendido
        if (!Ajustes.verPantalla && !Ajustes.antiRobo && !Ajustes.apagadoActivo && !Ajustes.vigilar) { disableSelf(); return }
        instancia = this
        actualizarAviso()
        manosTermux(Ajustes.vigilar)
        if (Ajustes.vigilar) { VigiaService.iniciar(this); VigiaService.instancia?.pronto() }
    }
    override fun onDestroy() { quitarAviso(); instancia = null; super.onDestroy() }
    override fun onUnbind(intent: Intent?): Boolean { quitarAviso(); instancia = null; return super.onUnbind(intent) }

    /**
     * Normalmente ignora todo (solo actúa cuando tú lo pides).
     * Única excepción: Anti-Robo con el cel BLOQUEADO. Si alguien sale con Inicio/Recientes o baja la barra,
     * cierra la barra y vuelve a poner la pantalla de PIN. No lee nada y no impide apagar el cel.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (Ajustes.vigilar) VigiaService.instancia?.cambioVentana()     // solo para saber si Termux sigue al frente
        if (!Ajustes.bloqueado || !Ajustes.antiRobo) return
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (pkg == "com.android.systemui") {
            if (android.os.Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            else performGlobalAction(GLOBAL_ACTION_BACK)
        }
        val ahora = System.currentTimeMillis()
        if (ahora - ultimoRegreso < 400) return
        ultimoRegreso = ahora
        AntiRobo.mostrarBloqueo(this)
    }
    private var ultimoRegreso = 0L
    override fun onInterrupt() {}

    /** Switch apagado en Ajustes → se apaga el servicio */
    fun apagar() {
        quitarAviso()
        if (Ajustes.antiRobo || Ajustes.apagadoActivo || Ajustes.vigilar) return   // Anti-Robo, el apagado programado y Vigilar a Claude lo siguen usando
        instancia = null; disableSelf()
    }

    // ================= Aviso "ULTRON está viendo" =================
    fun actualizarAviso() { if (Ajustes.verPantalla) ponerAviso() else quitarAviso() }

    private fun ponerAviso() {
        if (aviso != null) return
        val dp = resources.displayMetrics.density
        val v = TextView(this).apply {
            text = "● ULTRON está viendo"
            setTextColor(Color.WHITE)
            textSize = 10f
            setPadding((8 * dp).toInt(), (2 * dp).toInt(), (8 * dp).toInt(), (2 * dp).toInt())
            background = GradientDrawable().apply { cornerRadius = 20 * dp; setColor(Color.argb(170, 170, 0, 0)) }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.END; x = (8 * dp).toInt(); y = (36 * dp).toInt() }
        try { getSystemService(WindowManager::class.java).addView(v, lp); aviso = v } catch (_: Exception) { }
    }

    private fun quitarAviso() {
        val v = aviso ?: return
        aviso = null
        try { getSystemService(WindowManager::class.java).removeView(v) } catch (_: Exception) { }
    }

    // ================= Ventana: la app de hasta arriba que no sea ULTRON =================
    private fun raiz(): AccessibilityNodeInfo? = try {
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root }
            .firstOrNull { it.packageName?.toString() != packageName }
    } catch (_: Exception) { null } ?: rootInActiveWindow?.takeIf { it.packageName?.toString() != packageName }

    /** Paquete de la app que estás viendo */
    fun appEnPantalla(): String? = raiz()?.packageName?.toString()

    private fun nombreApp(pkg: String) =
        try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }

    private fun recorrer(n: AccessibilityNodeInfo?, prof: Int = 0, f: (AccessibilityNodeInfo) -> Unit) {
        if (n == null || prof > 45) return
        f(n)
        for (i in 0 until n.childCount) recorrer(n.getChild(i), prof + 1, f)
    }

    // ================= Ver =================
    /** (app, texto en pantalla). null si no hay nada que leer. */
    fun leer(): Pair<String, String>? {
        val r = raiz() ?: return null
        val partes = ArrayList<String>()
        var total = 0
        recorrer(r) { n ->
            if (total > 6000 || n.isPassword || !n.isVisibleToUser) return@recorrer   // contraseñas nunca
            val t = (n.text ?: n.contentDescription)?.toString()?.trim()
            if (!t.isNullOrEmpty() && (partes.isEmpty() || partes.last() != t)) { partes.add(t); total += t.length }
        }
        val texto = partes.joinToString("\n").trim()
        ultimaPantallaLeida = texto
        return if (texto.isEmpty()) null else nombreApp(r.packageName?.toString().orEmpty()) to texto
    }

    // ================= Usar =================
    /** "Pícale a Enviar": busca un botón o texto con ese nombre y le pica. */
    fun clickPorTexto(texto: String): Boolean {
        val r = raiz() ?: return false
        val buscado = normalizar(texto)
        if (buscado.isEmpty()) return false
        var exacto: AccessibilityNodeInfo? = null
        var parecido: AccessibilityNodeInfo? = null
        recorrer(r) { n ->
            if (!n.isVisibleToUser) return@recorrer
            val t = normalizar((n.text ?: "").toString())
            val d = normalizar((n.contentDescription ?: "").toString())
            if (exacto == null && (t == buscado || d == buscado)) exacto = n
            else if (parecido == null && buscado.length >= 3 && (t.contains(buscado) || d.contains(buscado))) parecido = n
        }
        val nodo = exacto ?: parecido ?: return false
        var c: AccessibilityNodeInfo? = nodo
        while (c != null && !c.isClickable) c = c.parent
        if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        // Nadie "clickable": toque en el centro del texto
        val b = Rect().also { nodo.getBoundsInScreen(it) }
        return tocar(b.exactCenterX(), b.exactCenterY())
    }

    /** "Escribe hola": en el campo donde está el teclado (o el primer campo de texto) */
    fun escribir(texto: String): Boolean {
        val r = raiz() ?: return false
        var campo = r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
        if (campo == null) recorrer(r) { n -> if (campo == null && n.isEditable && n.isVisibleToUser && !n.isPassword) campo = n }
        val f = campo ?: return false
        if (f.isPassword) return false
        val actual = if (f.text != null && f.text.toString() != (f.hintText?.toString() ?: "")) f.text.toString() else ""
        val nuevo = if (actual.isBlank()) texto else "$actual $texto"
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, nuevo) }
        return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scrollAbajo() = scroll(true)
    fun scrollArriba() = scroll(false)

    private fun scroll(abajo: Boolean): Boolean {
        val r = raiz()
        var mejor: AccessibilityNodeInfo? = null
        var area = 0
        recorrer(r) { n ->
            if (n.isScrollable && n.isVisibleToUser) {
                val b = Rect().also { n.getBoundsInScreen(it) }
                if (b.width() * b.height() > area) { area = b.width() * b.height(); mejor = n }
            }
        }
        val accion = if (abajo) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (mejor?.performAction(accion) == true) return true
        // Sin lista que se deje: desliza el dedo a media pantalla
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f
        val (y1, y2) = if (abajo) m.heightPixels * 0.7f to m.heightPixels * 0.3f else m.heightPixels * 0.3f to m.heightPixels * 0.7f
        return gesto(Path().apply { moveTo(x, y1); lineTo(x, y2) }, 350)
    }

    fun presionarAtras() = performGlobalAction(GLOBAL_ACTION_BACK)

    /** Abre cualquier app instalada por su nombre ("Netflix", "Calculadora") */
    fun abrirApp(nombre: String): Boolean {
        val pkg = Sistema.appPorNombre(this, nombre) ?: return false
        if (!UltronAppPermissions.canOpenPackage(this, pkg)) return false
        val i = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    // ================= Vigilar a Claude: leer y escribir SOLO en Termux =================
    /** La ventana que está usándose es la de Termux (no el teclado, ni la barra, ni otra app encima) */
    fun enTermux(): Boolean = try { rootInActiveWindow?.packageName?.toString() == Vigia.TERMUX } catch (_: Exception) { false }

    /** La terminal no es un campo de texto: lo que se ve viene en su descripción */
    private fun terminal(): AccessibilityNodeInfo? {
        val r = rootInActiveWindow?.takeIf { it.packageName?.toString() == Vigia.TERMUX } ?: return null
        var t: AccessibilityNodeInfo? = null
        recorrer(r) { n -> if (t == null && n.viewIdResourceName?.endsWith(":id/terminal_view") == true) t = n }
        return t?.also { it.refresh() }
    }

    /** null = Termux no está al frente. "" = está, pero no deja leer (se abrió antes de prender la Accesibilidad) */
    fun leerTermux(): String? = if (!enTermux()) null else terminal()?.let { it.text ?: it.contentDescription }?.toString() ?: ""

    /** Toca la terminal a esa altura (0 = arriba, 1 = abajo), para enfocarla */
    fun tocarTermux(altura: Float): Boolean {
        val b = Rect().also { (terminal() ?: return false).getBoundsInScreen(it) }
        return !b.isEmpty && tocar(b.exactCenterX(), b.top + b.height() * altura.coerceIn(0.03f, 0.97f))
    }

    /** La barra de texto de Termux, si está a la vista (deslizando su fila de teclas) */
    fun campoTermux(): AccessibilityNodeInfo? {
        val r = rootInActiveWindow?.takeIf { it.packageName?.toString() == Vigia.TERMUX } ?: return null
        var c: AccessibilityNodeInfo? = null
        recorrer(r) { n -> if (c == null && n.isEditable && n.isVisibleToUser && !n.isPassword) c = n }
        return c
    }

    /** Android 13+: escribir como teclado, sin quitar el tuyo. Solo se pide mientras la skill está prendida. */
    fun manosTermux(si: Boolean) {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        try {
            val i = serviceInfo ?: return
            val f = android.accessibilityservice.AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR
            val nuevo = if (si) i.flags or f else i.flags and f.inv()
            if (nuevo != i.flags || si && inputMethod == null) { i.flags = nuevo; serviceInfo = i }
        } catch (_: Exception) { }
    }

    private fun tocar(x: Float, y: Float) = gesto(Path().apply { moveTo(x, y) }, 60)

    private fun gesto(p: Path, ms: Long): Boolean = try {
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, ms)).build(), null, null)
    } catch (_: Exception) { false }
}
