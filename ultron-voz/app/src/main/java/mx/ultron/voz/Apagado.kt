package mx.ultron.voz

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Calendar

/**
 * Apagado programado de TU cel. Android no deja a ninguna app apagar el cel sola, así que a la hora:
 * con la Accesibilidad de ULTRON abre el menú de encendido y le pica "Apagar".
 * Si Android pide confirmar, la deja en pantalla para que TÚ le des el último toque.
 * Usa las alarmas propias de ULTRON (Tareas / AlarmaReceiver): aviso 5 min antes y apagado a la hora.
 */
object Apagado {
    const val HOY = "hoy"; const val DIARIO = "diario"; const val LUNVIE = "lunvie"
    private val h = Handler(Looper.getMainLooper())
    private val TEXTOS = listOf("apagar", "apagar el telefono", "apagar telefono", "apagar dispositivo", "apagado", "power off", "turn off", "shut down")

    fun hhmm(hh: Int, mm: Int) = "%02d:%02d".format(hh, mm)
    fun horaDe(s: String): Pair<Int, Int>? = s.split(":").takeIf { it.size == 2 }?.let { (a, b) -> a.toIntOrNull()?.let { x -> b.toIntOrNull()?.let { y -> x to y } } }

    /** "11:00 pm" */
    fun bonita(hh: Int, mm: Int) = "${if (hh % 12 == 0) 12 else hh % 12}:${"%02d".format(mm)} ${if (hh < 12) "am" else "pm"}"

    fun repetirTexto(r: String) = when (r) { DIARIO -> "todos los días"; LUNVIE -> "de lunes a viernes"; else -> "hoy" }

    /** La próxima vez que toca (respeta lunes a viernes) */
    fun proxima(hh: Int, mm: Int, repetir: String, ahora: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance().apply { timeInMillis = ahora; set(Calendar.HOUR_OF_DAY, hh); set(Calendar.MINUTE, mm); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        if (c.timeInMillis <= ahora) c.add(Calendar.DAY_OF_MONTH, 1)
        if (repetir == LUNVIE) while (c.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) c.add(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }

    /** Guarda y programa (aviso 5 min antes + apagado). Devuelve cuándo. */
    fun programar(ctx: Context, hh: Int, mm: Int, repetir: String): Long {
        cancelarAlarmas(ctx)
        Ajustes.apagadoHora = hhmm(hh, mm)
        Ajustes.apagadoRepetir = repetir
        Ajustes.apagadoActivo = true
        val cuando = proxima(hh, mm, repetir)
        if (cuando - 5 * 60_000L > System.currentTimeMillis()) Tareas.programar(ctx, "apagado_aviso", cuando - 5 * 60_000L, "")
        Tareas.programar(ctx, "apagado", cuando, "")
        return cuando
    }

    fun cancelar(ctx: Context) { cancelarAlarmas(ctx); Ajustes.apagadoActivo = false }

    private fun cancelarAlarmas(ctx: Context) { Tareas.cancelar(ctx, "apagado"); Tareas.cancelar(ctx, "apagado_aviso") }

    /** "Tienes apagado a las 11:00 pm todos los días" o null */
    fun descripcion(): String? {
        if (!Ajustes.apagadoActivo) return null
        val (hh, mm) = horaDe(Ajustes.apagadoHora) ?: return null
        return "a las ${bonita(hh, mm)} ${repetirTexto(Ajustes.apagadoRepetir)}"
    }

    // ================= A la hora =================
    fun avisoAntes(ctx: Context) {
        val t = "El celular se apagará en 5 minutos. Para cancelar, di: Ultron, cancela apagado."
        Sistema.notificar(ctx, "⏻ ULTRON va a apagar tu celular en 5 min", "Para cancelar, di \"Ultron, cancela apagado\".", siempre = true)
        Historial.agregarEfimero("assistant", t); Voz.decir(t)
    }

    /** A la hora: abre el menú de apagar y le pica Apagar. Luego, si es "hoy", se borra; si se repite, se reprograma. */
    fun ejecutar(ctx: Context) {
        val repetir = Ajustes.apagadoRepetir
        if (repetir == HOY) Ajustes.apagadoActivo = false
        else horaDe(Ajustes.apagadoHora)?.let { (hh, mm) -> programar(ctx, hh, mm, repetir) }
        abrirMenuYApagar(ctx, picar = true)
    }

    /** picar = false: solo abre el menú (botón "Probar ahora") */
    fun abrirMenuYApagar(ctx: Context, picar: Boolean) {
        val s = UltronAccessibilityService.instancia
        if (s == null || !UltronAccessibilityService.activo(ctx)) { planB(ctx, picar); return }
        s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
        if (!picar) return
        h.postDelayed({
            val ok = picarApagar(s)
            val t = if (ok) "Se tocó Apagar. Si el celular pide confirmación, falta tu último toque."
                else "El menú de apagado está abierto, pero no encontré el botón. Toca Apagar."
            Sistema.notificar(ctx, "⏻ Apagado programado", t)
            Historial.agregarEfimero("assistant", t)
        }, 1500)
    }

    /** Busca en las ventanas de la pantalla un botón que diga Apagar y lo pica */
    private fun picarApagar(s: UltronAccessibilityService): Boolean {
        val raices = try { s.windows.mapNotNull { it.root } } catch (_: Exception) { emptyList() } + listOfNotNull(s.rootInActiveWindow)
        for (r in raices) buscar(r)?.let { n ->
            var x: AccessibilityNodeInfo? = n
            while (x != null && !x.isClickable) x = x.parent
            if (x?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        }
        return false
    }

    private fun buscar(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        val t = normalizar((n.text ?: n.contentDescription ?: "").toString())
        if (t in TEXTOS) return n
        for (i in 0 until n.childCount) buscar(n.getChild(i))?.let { return it }
        return null
    }

    /** Sin la Accesibilidad no se puede abrir el menú, ni bloquear, ni modo avión: solo No molestar (si diste permiso) */
    private fun planB(ctx: Context, picar: Boolean) {
        var dnd = false
        if (picar) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.isNotificationPolicyAccessGranted) dnd = try { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY); true } catch (_: Exception) { false }
        }
        val t = "No pude abrir el menú de apagar porque ULTRON ver y usar el celular no está activado en Accesibilidad." +
            if (picar) (if (dnd) " Activé No molestar." else "") + " Android no permite bloquearlo ni activar el modo avión sin esa Accesibilidad." else ""
        Sistema.notificar(ctx, "⏻ Apagado programado", t)
        Historial.agregarEfimero("assistant", t)
        Voz.decir(t)
    }
}
