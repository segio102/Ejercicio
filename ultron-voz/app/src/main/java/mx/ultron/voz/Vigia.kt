package mx.ultron.voz

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Skill "Vigilar a Claude": prenderla, apagarla, su registro y sus avisos. Quien revisa es VigiaService; quien piensa, Vigilante. */
object Vigia {
    const val TERMUX = "com.termux"
    private const val CANAL = "vigia_avisos"
    private const val AVISO_ID = 62
    private const val TOPE = 300

    private fun p(c: Context) = c.getSharedPreferences("vigia", Context.MODE_PRIVATE)

    // ================= Lo que se acuerda =================
    fun estado(c: Context): Vigilante.Estado = Vigilante.Estado.de(p(c).getString("estado", "") ?: "")
    fun guardar(c: Context, e: Vigilante.Estado) { p(c).edit().putString("estado", e.texto()).commit() }
    /** El renglón de la notificación y de Ajustes */
    fun linea(c: Context): String = p(c).getString("linea", "") ?: ""
    fun linea(c: Context, t: String) { p(c).edit().putString("linea", t).apply() }
    fun mandados(c: Context) = "Mensajes ${estado(c).let { if (it.noche == Vigilante.noche(System.currentTimeMillis(), java.time.ZoneId.systemDefault())) it.mandados else 0 }} de ${Vigilante.MAXIMO}"

    /** "Claude está trabajando. Mensajes 3 de 20" */
    fun lineaYCuenta(c: Context) = linea(c).ifEmpty { "Empezando" }.removeSuffix(".") + ". " + mandados(c)

    private fun prendidas(c: Context) = Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, -1)

    // ================= Prender y apagar =================
    fun hayTermux(c: Context) = try { c.packageManager.getPackageInfo(TERMUX, 0); true } catch (_: Exception) { false }

    /** Solo desde el interruptor de Ajustes. La cuenta de mensajes de la noche no se borra al apagar y prender. */
    fun encender(c: Context) {
        val viejo = estado(c)
        guardar(c, Vigilante.Estado().apply { noche = viejo.noche; mandados = viejo.mandados })
        p(c).edit().putInt("prendidas", prendidas(c)).commit()
        Ajustes.vigilar = true
        quitarAviso(c)
        anotar(c, "Prendiste la skill")
        linea(c, "Esperando a que abras Termux")
        UltronAccessibilityService.instancia?.manosTermux(true)
        VigiaService.iniciar(c)
    }

    fun apagar(c: Context, porque: String) {
        if (!Ajustes.vigilar) return
        Ajustes.vigilar = false
        anotar(c, porque); linea(c, porque)
        UltronAccessibilityService.instancia?.let { it.manosTermux(false); if (!Ajustes.verPantalla) it.apagar() }
        VigiaService.detener(c)
    }

    /** ¿Se reinició el cel desde que la prendió? Entonces no se prende sola: se apaga y avisa. */
    fun alReiniciar(c: Context): Boolean {
        if (!Ajustes.vigilar || p(c).getInt("prendidas", -1) == prendidas(c)) return false
        apagar(c, "Se apagó porque se reinició el cel")
        avisar(c, "Vigilar a Claude está apagada", "Se reinició el cel. Si quieres que siga vigilando, préndela otra vez y abre Termux.")
        return true
    }

    // ================= Registro: hora, qué pasó, qué se mandó y si hubo límite. Nunca lo que dice la pantalla. =================
    @Synchronized fun anotar(c: Context, que: String, mensaje: String? = null, limite: Boolean = false) {
        val a = lista(c).put(JSONObject().put("t", System.currentTimeMillis()).put("q", que).apply { if (mensaje != null) put("m", mensaje); if (limite) put("l", true) })
        while (a.length() > TOPE) a.remove(0)
        p(c).edit().putString("registro", a.toString()).apply()
    }
    private fun lista(c: Context) = try { JSONArray(p(c).getString("registro", "[]")) } catch (_: Exception) { JSONArray() }
    /** Lo más nuevo arriba */
    fun registro(c: Context): String { val a = lista(c); return (a.length() - 1 downTo 0).joinToString("\n\n") { i ->
        val o = a.getJSONObject(i); hora(o.getLong("t"), true) + "  " + o.getString("q") + (if (o.has("m")) "\nMensaje: \"${o.getString("m")}\"" else "") + if (o.optBoolean("l")) "\nLímite: sí" else "" } }
    fun borrarRegistro(c: Context) { p(c).edit().remove("registro").apply() }

    /** "2:30 a.m." o, si no es hoy, "28 dic 9:00 a.m." */
    fun hora(ms: Long, conDia: Boolean = false): String {
        val mx = Locale("es", "MX"); val dia = SimpleDateFormat("d MMM", mx)
        val h = SimpleDateFormat("h:mm", mx).format(Date(ms)) + if (SimpleDateFormat("H", mx).format(Date(ms)).toInt() < 12) " a.m." else " p.m."
        return if (conDia || dia.format(Date(ms)) != dia.format(Date())) dia.format(Date(ms)).replace(".", "") + " " + h else h
    }

    // ================= Avisos =================
    fun aAjustes(c: Context): PendingIntent = PendingIntent.getActivity(c, 61, Intent(c, AjustesActivity::class.java).putExtra("ir", "vigilar").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Sin sonido ni vibración: es de noche y estás dormido. Queda ahí para cuando despiertes. */
    fun avisar(c: Context, titulo: String, texto: String, toque: PendingIntent = aAjustes(c)) {
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CANAL, "Avisos de Vigilar a Claude", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false) })
        Sistema.notificar(c, titulo, texto, toque, id = AVISO_ID, canal = CANAL, siempre = true)
    }

    fun quitarAviso(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(AVISO_ID)

    fun abrirTermux(c: Context): Boolean = try {
        c.startActivity(c.packageManager.getLaunchIntentForPackage(TERMUX)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: Exception) { false }
    fun ajustesTermux() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$TERMUX"))

    // ================= Prueba ahora: abre Termux, lee, y regresa a decir qué ve. No escribe nada. =================
    fun loQueVe(texto: String?): String {
        if (texto == null) return "No vi Termux al frente."
        val v = Vigilante.ver(texto)
        val l = v.limite?.let { x -> " También veo un aviso de límite" + (if (x.hora.isEmpty()) ", sin hora." else ": se restablece ${x.hora.substringBefore('|')}.") } ?: ""
        return when (v.ve) {
            Vigilante.Ve.VACIA -> LEE_VACIO
            Vigilante.Ve.TRABAJA -> "Veo a Claude trabajando. Así no haría nada."
            Vigilante.Ve.DUDA -> "Veo el cuadro, pero parece que Claude tiene algo en ejecución. Esperaría."
            Vigilante.Ve.CUADRO -> "Veo a Claude detenido, con el cuadro para escribir vacío. Si pasan 5 minutos sin cambios, le escribiría."
            Vigilante.Ve.CON_TEXTO -> "Veo a Claude detenido y algo en el cuadro. Si lo escribiste tú, no lo tocaría."
            Vigilante.Ve.PERMISO, Vigilante.Ve.MENU_LIMITE -> "Veo a Claude pidiendo que escojas algo. Ahí nunca contesto por ti."
            Vigilante.Ve.CLAVE -> "Veo que pide una contraseña. Ahí nunca escribo."
            Vigilante.Ve.SHELL -> "Veo la terminal, pero Claude no está abierto. Ahí nunca escribo."
            Vigilante.Ve.OTRA -> "Leo Termux, pero no reconozco el cuadro de Claude. Así no escribiría."
        } + l
    }
    const val LEE_VACIO = "Termux no me deja leer. Cierra y vuelve a abrir Termux (en su notificación, Exit) con la Accesibilidad de Ultron ya activada."

    fun prueba(a: Activity) {
        val c = a.applicationContext
        val s = UltronAccessibilityService.instancia
        val falta = if (!hayTermux(c)) "No tienes Termux en este cel." else if (s == null || !UltronAccessibilityService.activo(c)) (if (Ajustes.vigilar) "Primero activa la Accesibilidad de Ultron: está aquí abajo." else "Primero prende la skill y activa la Accesibilidad de Ultron.") else null
        if (falta != null) { Toast.makeText(a, falta, Toast.LENGTH_LONG).show(); return }
        if (!abrirTermux(a)) { Toast.makeText(a, "No pude abrir Termux. Ábrelo tú y regresa.", Toast.LENGTH_LONG).show(); return }
        val h = Handler(Looper.getMainLooper())
        fun lee(veces: Int) {
            val t = s!!.leerTermux()
            if (t.isNullOrBlank() && veces < 3) { h.postDelayed({ lee(veces + 1) }, 1500); return }
            val r = "Prueba de las ${hora(System.currentTimeMillis())}: " + loQueVe(t)
            p(c).edit().putString("prueba", r).commit()
            Toast.makeText(c, r, Toast.LENGTH_LONG).show()
            try { c.startActivity(Intent(c, AjustesActivity::class.java).putExtra("ir", "vigilar").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } catch (_: Exception) { }
        }
        h.postDelayed({ lee(0) }, 3000)
    }
    fun ultimaPrueba(c: Context) = p(c).getString("prueba", "") ?: ""
}
