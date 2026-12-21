package mx.ultron.voz

import android.app.NotificationManager
import android.content.Context

/**
 * Modo Foco / Escuela: pone No molestar (solo alarmas, música/voz de ULTRON y llamadas de favoritos)
 * y ULTRON solo te avisa de WhatsApp de tu mamá o tu contacto de confianza.
 */
object Foco {
    private val nm get() = Ajustes.ctx.getSystemService(NotificationManager::class.java)

    fun permisoNoMolestar(ctx: Context = Ajustes.ctx) = ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    /** true si sí pudo poner No molestar (si no hay permiso, igual ULTRON filtra los WhatsApp) */
    fun activar(ctx: Context, minutos: Int): Boolean {
        Tareas.cancelar(ctx, "foco")
        Ajustes.focoActivo = true
        Ajustes.focoHasta = System.currentTimeMillis() + minutos * 60_000L
        Tareas.programar(ctx, "foco", Ajustes.focoHasta, "Se acabó el modo foco")
        if (!permisoNoMolestar(ctx)) return false
        return try {
            nm.notificationPolicy = NotificationManager.Policy(
                NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS or NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA or
                    NotificationManager.Policy.PRIORITY_CATEGORY_CALLS or NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS,
                NotificationManager.Policy.PRIORITY_SENDERS_STARRED, NotificationManager.Policy.PRIORITY_SENDERS_STARRED)
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            true
        } catch (_: Exception) { false }
    }

    fun desactivar(ctx: Context) {
        val estaba = Ajustes.focoActivo
        Ajustes.focoActivo = false
        Ajustes.focoHasta = 0L
        Tareas.cancelar(ctx, "foco")
        if (estaba && permisoNoMolestar(ctx)) try { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) } catch (_: Exception) { }
    }

    /** ¿Este que escribió pasa el modo foco? Mamá (como esté guardada) o tu contacto de confianza. */
    fun puedePasar(quien: String): Boolean {
        val q = normalizar(quien).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (Regex("^(mi )?(mama|mami|mamita|ma|madre|jefa)\\b").containsMatchIn(q)) return true
        val conf = Contactos.numeroWhats(Ajustes.contactoConfianza).takeLast(10)
        if (conf.length < 10) return false
        return try { Contactos.buscar(quien).any { Contactos.numeroWhats(it.numero).takeLast(10) == conf } } catch (_: Exception) { false }
    }

    /** "Tu mamá" para que suene natural */
    fun nombreBonito(quien: String) =
        if (Regex("^(mi )?(mama|mami|mamita|madre)\\b").containsMatchIn(normalizar(quien))) "Tu mamá" else quien
}
