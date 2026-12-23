package mx.ultron.voz

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telephony.SubscriptionManager

/**
 * Servicio visible "ULTRON Anti-Robo activo": revisa la SIM y, si el cel está bloqueado,
 * vuelve a poner la pantalla de PIN encima. Siempre con notificación (nada escondido).
 */
class AntiRoboService : Service() {
    companion object {
        private const val NOTI_ID = 42
        fun iniciar(ctx: Context) {
            try { ctx.startForegroundService(Intent(ctx, AntiRoboService::class.java)) } catch (_: Exception) { }
        }
        fun detener(ctx: Context) { ctx.stopService(Intent(ctx, AntiRoboService::class.java)) }
    }

    private val h = Handler(Looper.getMainLooper())
    private var simListener: SubscriptionManager.OnSubscriptionsChangedListener? = null

    private val vigilar = object : Runnable {
        override fun run() {
            if (!Ajustes.antiRobo) { stopSelf(); return }
            AntiRobo.revisarSim(this@AntiRoboService)
            if (Ajustes.bloqueado && !BloqueoActivity.visible) AntiRobo.mostrarBloqueo(this@AntiRoboService)
            h.postDelayed(this, if (Ajustes.bloqueado) 2_000 else 60_000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Ajustes.init(this)
        if (!Ajustes.antiRobo) { stopSelf(); return START_NOT_STICKY }
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTI_ID, notificacion(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTI_ID, notificacion())
        } catch (_: Exception) { stopSelf(); return START_NOT_STICKY }
        if (simListener == null) {
            try {
                val l = object : SubscriptionManager.OnSubscriptionsChangedListener() {
                    override fun onSubscriptionsChanged() { AntiRobo.revisarSim(this@AntiRoboService) }
                }
                getSystemService(SubscriptionManager::class.java).addOnSubscriptionsChangedListener(l)
                simListener = l
            } catch (_: Exception) { }
        }
        h.removeCallbacks(vigilar)
        h.postDelayed(vigilar, 1_000)
        return START_STICKY
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        simListener?.let { try { getSystemService(SubscriptionManager::class.java).removeOnSubscriptionsChangedListener(it) } catch (_: Exception) { } }
        simListener = null
        super.onDestroy()
    }

    private fun notificacion(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("antirobo_fondo", "ULTRON Anti-Robo activo", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 42, Intent(this, AjustesActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "antirobo_fondo")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("🛡️ ULTRON Anti-Robo activo")
            .setContentText(if (Ajustes.bloqueado) "Celular protegido. Ingresa tu PIN." else "Protegiendo tu celular (SIM y comandos con PIN).")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }
}
