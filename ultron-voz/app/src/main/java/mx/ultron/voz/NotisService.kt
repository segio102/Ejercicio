package mx.ultron.voz

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Leer notificaciones: avisa quién te escribió por WhatsApp (el texto solo te lo lee si se lo pides),
 * lee tus últimas notificaciones, contesta desde la notificación y controla la música.
 */
class NotisService : NotificationListenerService() {

    companion object {
        var instancia: NotisService? = null
            private set
        private const val WHATSAPP = "com.whatsapp"

        fun activo(ctx: Context): Boolean {
            val s = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            return s.contains(ComponentName(ctx, NotisService::class.java).flattenToString())
        }

        /** Sesiones de música activas (Spotify, YouTube…). Necesita la lectura de notificaciones. */
        fun sesiones(ctx: Context): List<MediaController> = try {
            ctx.getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(ctx, NotisService::class.java))
        } catch (_: Exception) { emptyList() }

        fun reproductor(ctx: Context): MediaController? {
            val l = sesiones(ctx)
            return l.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: l.firstOrNull()
        }
    }

    /** El último WhatsApp que llegó */
    class Whats(val quien: String, val texto: String, val sbn: StatusBarNotification)

    var ultimoWhats: Whats? = null
        private set
    /** Último WhatsApp de cada persona (para contestarle sin abrir WhatsApp) */
    private val chats = LinkedHashMap<String, Whats>()
    private var ultimaClave = ""
    private val h = Handler(Looper.getMainLooper())

    override fun onListenerConnected() {
        Ajustes.init(this); instancia = this
        // Lo que llegó mientras ULTRON no oía y sigue en la barra
        NotificacionesService.ponerseAlDia(this, activas())
    }
    override fun onListenerDisconnected() { if (instancia === this) instancia = null }
    override fun onDestroy() { if (instancia === this) instancia = null; super.onDestroy() }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Anti-Robo: "ULTRON BLOQUEAR <PIN>" por WhatsApp (SMS lo agarra SmsReceiver). Se esconde la notificación del comando.
        if (Ajustes.antiRobo && (sbn.packageName == WHATSAPP || sbn.packageName == android.provider.Telephony.Sms.getDefaultSmsPackage(this))) {
            val txt = (sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT) ?: "").toString().trim()
            if (AntiRobo.pareceComando(txt)) {
                if (sbn.packageName == WHATSAPP) AntiRobo.comandoRemoto(this, txt, null,
                    sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
                try { cancelNotification(sbn.key) } catch (_: Exception) { }
                return
            }
        }
        // Va después del filtro de arriba: ese comando trae tu PIN y nunca se guarda
        val m = try { NotificacionesService.agregar(this, sbn) } catch (_: Exception) { null }      // la notificación de otra app puede venir rara
        if (sbn.packageName != WHATSAPP) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || sbn.isOngoing) return
        val quienTitulo = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return
        val (quien, texto) = NotificacionesService.leer(sbn) ?: return      // lo último lo escribiste tú
        val clave = "$quien|$texto"
        if (clave == ultimaClave) return     // WhatsApp repite la misma notificación
        ultimaClave = clave
        ultimoWhats = Whats(quienTitulo, texto, sbn)
        chats[normalizar(quienTitulo)] = ultimoWhats!!
        if (m == null) return      // ya se avisó, o trae el comando de Anti-Robo
        if (!Ajustes.focoActivo) h.post {
            Historial.agregarWhats(if (m.oculto) "📩 $quien te mandó mensaje (WhatsApp lo tiene oculto)" else "📩 ${m.corto()}", m.corto())
            h.postDelayed({ Historial.quitarEfimeros(System.currentTimeMillis() - NotificacionesService.VIDA_MS) }, NotificacionesService.VIDA_MS + 1000)
        }
        // Modo foco: solo mamá y tu contacto de confianza pasan (con su mensaje). Los demás: burbuja callada.
        if (Ajustes.focoActivo) {
            val pasa = Foco.puedePasar(quienTitulo)
            h.post {
                if (!pasa) Historial.agregarEfimero("assistant", "📩 $quienTitulo te escribió, estás en modo foco")
                else if (!Ajustes.bloqueado) {
                    val dice = if (!m.oculto) m.corto(Foco.nombreBonito(quienTitulo)) else "${Foco.nombreBonito(quienTitulo)} te escribió."
                    NotificacionesService.leidos(listOf(m))
                    Historial.agregarEfimero("assistant", dice); Voz.decirAqui(dice)
                }
            }
            return
        }
        // Avisa quién es, sin leer el mensaje hasta que digas "léelo"
        h.post {
            if (Ajustes.escuchaActiva && EscuchaService.instancia != null && !Voz.hablando)
                Comandos.responder("WhatsApp de $quien.")
        }
    }

    /** La abriste en su app (o la picaste): ya la viste. Quitarla de la barra no cuenta: se puede pedir después. */
    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap?, reason: Int) {
        if (reason == REASON_APP_CANCEL || reason == REASON_CLICK) NotificacionesService.vista(sbn)
    }

    /** Lo que hay ahorita en la barra */
    fun activas(): List<StatusBarNotification> = try { activeNotifications?.toList() ?: emptyList() } catch (_: Exception) { emptyList() }

    /** ¿Hay una notificación de WhatsApp de esa persona? ("mamá" encuentra "Mamá ❤️") */
    fun chatDe(nombre: String): Whats? {
        val n = normalizar(nombre).replace(Regex("^(a |mi |a mi )+"), "")
        if (n.isEmpty()) return null
        return chats.entries.lastOrNull { (k, _) ->
            val limpio = k.replace(Regex("[^a-z0-9 ]"), "").trim()
            limpio == n || limpio.startsWith("$n ") || limpio.contains(n)
        }?.value
    }

    /** Contesta un WhatsApp desde su notificación, sin abrir WhatsApp. true si se mandó. */
    fun contestar(w: Whats, texto: String): Boolean {
        val acciones = ArrayList<Notification.Action>()
        w.sbn.notification.actions?.let { acciones.addAll(it) }
        acciones.addAll(Notification.WearableExtender(w.sbn.notification).actions)
        val accion = acciones.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true } ?: return false
        val intent = Intent()
        val datos = Bundle()
        for (ri in accion.remoteInputs) datos.putCharSequence(ri.resultKey, texto)
        RemoteInput.addResultsToIntent(accion.remoteInputs, intent, datos)
        return try { accion.actionIntent.send(this, 0, intent); true } catch (_: Exception) { false }
    }
}
