package mx.ultron.voz

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.WindowManager

/** Avisos por notificación, abrir apps (solo si tú dices que sí) y linterna. */
object Sistema {
    const val CANAL_AVISOS = "avisos"
    const val CANAL_ALARMAS = "alarmas_v1"
    /** Sin sonido propio: lo que suena es la voz de ULTRON */
    const val CANAL_CON_VOZ = "avisos_con_voz"
    private val h = Handler(Looper.getMainLooper())
    private var siguienteId = 1000

    // Lo que regresa abrir()
    const val ABIERTA = 0
    const val CON_TOQUE = 1
    const val NO_ABRIO = 2
    const val NEGADA = 3

    /** true mientras una pantalla de ULTRON está a la vista */
    var appVisible = false

    /** Paquete de una app instalada por su nombre ("Netflix", "calculadora"). null si no está. */
    fun appPorNombre(ctx: Context, nombre: String): String? {
        val n = normalizar(nombre).removePrefix("la ").removePrefix("el ").trim()
        if (n.isEmpty()) return null
        val pm = ctx.packageManager
        val apps = pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to normalizar(it.loadLabel(pm).toString()) }
            .filter { it.first != ctx.packageName }
        return (apps.firstOrNull { it.second == n } ?: apps.firstOrNull { Contactos.nivel(n, it.second) >= 2 }
            ?: apps.firstOrNull { n.length >= 4 && it.second.contains(n) })?.first
    }

    fun canales(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL_AVISOS, "Avisos de ULTRON", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CANAL_CON_VOZ, "Avisos con la voz de ULTRON", NotificationManager.IMPORTANCE_HIGH)
            .apply { setSound(null, null); enableVibration(true) })
        val alarmas = NotificationChannel(CANAL_ALARMAS, "Alarmas y timers de ULTRON", NotificationManager.IMPORTANCE_HIGH)
        alarmas.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        alarmas.enableVibration(true)
        nm.createNotificationChannel(alarmas)
    }

    /**
     * Notificación de aviso. Devuelve su id. Si apagaste "ULTRON puede mandarme notificaciones" no sale,
     * salvo alarmas/timers y las que son [siempre] necesarias (abrir algo que pediste, el cel se va a apagar).
     */
    fun notificar(ctx: Context, titulo: String, texto: String, toque: PendingIntent? = null,
                  id: Int = siguienteId++, canal: String = CANAL_AVISOS, insistente: Boolean = false,
                  acciones: List<Notification.Action> = emptyList(), siempre: Boolean = false): Int {
        if (!siempre && canal != CANAL_ALARMAS && !Ajustes.notificaciones) return id
        canales(ctx)
        val b = Notification.Builder(ctx, canal)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(Notification.BigTextStyle().bigText(texto))
            .setAutoCancel(true)
        if (toque != null) b.setContentIntent(toque)
        if (canal == CANAL_ALARMAS) b.setCategory(Notification.CATEGORY_ALARM)
        for (a in acciones) b.addAction(a)
        val n = b.build()
        if (insistente) n.flags = n.flags or Notification.FLAG_INSISTENT   // suena hasta que la quites
        try { ctx.getSystemService(NotificationManager::class.java).notify(id, n) } catch (_: Exception) { }
        return id
    }

    /**
     * Abre otra app. Solo se llama cuando tú lo pediste ("abre…") o dijiste que sí.
     * Con ULTRON en segundo plano Android bloquea abrir apps, salvo con "Mostrar sobre otras apps".
     * Sin ese permiso deja una notificación para que la toques.
     * Regresa qué pasó. avisar = false: si no se pudo, no lo dice (para probar otra forma).
     */
    fun abrir(ctx: Context, intent: Intent, nombre: String, avisar: Boolean = true): Int {
        fun lanzar() = try { ctx.startActivity(intent); ABIERTA } catch (_: Exception) {
            if (avisar) Comandos.responder("No tienes esa app.")
            NO_ABRIO
        }
        // Última puerta: por aquí pasa todo lo que ULTRON abre
        if (!UltronAppPermissions.canOpen(ctx, intent)) { Comandos.responder(UltronAppPermissions.negado()); return NEGADA }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Con la Accesibilidad de auto-enviar activa, Android sí deja abrir apps desde atrás
        if (appVisible || EnviarService.instancia != null || UltronAccessibilityService.instancia != null) {
            return lanzar()
        }
        if (Settings.canDrawOverlays(ctx)) {
            // Android 15 pide una ventana visible: un punto transparente de 1 pixel por un segundo
            val wm = ctx.getSystemService(WindowManager::class.java)
            val v = View(ctx)
            val ok = try {
                wm.addView(v, WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSPARENT)); true
            } catch (_: Exception) { false }
            val r = lanzar()
            if (ok) h.postDelayed({ try { wm.removeView(v) } catch (_: Exception) { } }, 1200)
            return r
        }
        val pi = PendingIntent.getActivity(ctx, nombre.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notificar(ctx, "Abrir $nombre", "Toca aquí para abrir $nombre.", pi, siempre = true)
        Comandos.responder("Toca la notificación para abrir $nombre.")
        return CON_TOQUE
    }

    /** Pantallas de Configuración: ULTRON nunca las abre solo, te deja la notificación para que la toques tú */
    fun ofrecerAjustes(ctx: Context, intent: Intent, nombre: String) {
        val pi = PendingIntent.getActivity(ctx, nombre.hashCode(), intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notificar(ctx, "Abrir $nombre", "Toca aquí para abrir $nombre.", pi, siempre = true)
    }

    // ================= Linterna =================
    private var linternaPrendida = false
    private var oyendoLinterna = false

    private fun camaraConFlash(cm: CameraManager): String? = cm.cameraIdList.firstOrNull {
        cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
    }

    /** prender = null cambia al contrario. Devuelve el estado nuevo, o null si no hay flash. */
    fun linterna(ctx: Context, prender: Boolean?): Boolean? {
        val cm = ctx.getSystemService(CameraManager::class.java)
        if (!oyendoLinterna) {
            oyendoLinterna = true
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, on: Boolean) { linternaPrendida = on }
            }, h)
        }
        val id = try { camaraConFlash(cm) } catch (_: Exception) { null } ?: return null
        val nuevo = prender ?: !linternaPrendida
        return try { cm.setTorchMode(id, nuevo); linternaPrendida = nuevo; nuevo } catch (_: Exception) { null }
    }

    // ================= Permisos especiales =================
    fun alarmasExactas(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun bateriaLibre(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

    fun pantallaAlarmasExactas(ctx: Context) =
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))

    @Suppress("BatteryLife")
    fun pantallaBateria(ctx: Context) =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))

    fun pantallaSobreApps(ctx: Context) =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
}
