package mx.ultron.voz

import android.app.Notification
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.service.notification.StatusBarNotification

/**
 * Mensajes de WhatsApp completos, SOLO en RAM (últimos 20, máximo 30 minutos).
 * Nunca se guardan en archivo ni se mandan a internet. Los llena NotisService
 * (el NotificationListenerService oficial que ya tienes prendido como "Leer notificaciones").
 * ULTRON solo los lee cuando tú se lo pides.
 */
object NotificacionesService {
    class Msg(val quien: String, val texto: String, val hora: Long, val oculto: Boolean) {
        var leido = false
        /** Lo que se dice en voz: nunca inventa texto */
        fun decir() = if (oculto) "$quien te mandó mensaje pero WhatsApp lo tiene oculto, abre WhatsApp para verlo."
            else "$quien dice: $texto"
    }

    private const val MAX = 20
    const val VIDA_MS = 30 * 60_000L
    private val lista = ArrayDeque<Msg>()
    private val h = Handler(Looper.getMainLooper())

    /** Textos de WhatsApp que no traen el mensaje ("2 mensajes nuevos", "Mensaje nuevo", contenido oculto) */
    private val SIN_TEXTO = Regex("^(\\d+ )?(mensajes? nuevos?|new messages?|nuevo mensaje|tienes mensajes nuevos|contenido oculto|mensaje oculto)$|^\\d+ (mensajes?|new messages?) (nuevos? )?(de|from) .+$")

    @Synchronized fun agregar(quien: String, texto: String) {
        purgar()
        val oculto = texto.isBlank() || SIN_TEXTO.matches(normalizar(texto))
        // WhatsApp repite la misma notificación al actualizarla
        if (lista.any { it.quien == quien && it.texto == texto }) return
        lista.addLast(Msg(quien, texto, System.currentTimeMillis(), oculto))
        while (lista.size > MAX) lista.removeFirst()
        h.postDelayed({ purgar() }, VIDA_MS + 1000)
    }

    /** Quita lo de más de 30 minutos (también las burbujas 📩 del chat) */
    @Synchronized fun purgar() {
        val limite = System.currentTimeMillis() - VIDA_MS
        lista.removeAll { it.hora < limite }
        h.post { Historial.quitarEfimeros(limite) }
    }

    @Synchronized fun borrar() { lista.clear(); h.post { Historial.quitarEfimeros(Long.MAX_VALUE) } }

    @Synchronized fun noLeidos(): List<Msg> { purgar(); return lista.filter { !it.leido } }

    /** Último mensaje de esa persona ("pedro" encuentra "Pedro García", "mama" encuentra "Mamá ❤️") */
    @Synchronized fun ultimoDe(nombre: String): Msg? {
        purgar()
        val n = normalizar(nombre).replace(Regex("^(a |mi |el |la )+"), "").replace(Regex("[^a-z0-9 ]"), "").trim()
        if (n.isEmpty()) return null
        return lista.lastOrNull { m ->
            val k = normalizar(m.quien).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
            k == n || k.startsWith("$n ") || k.split(" ").contains(n) || k.contains(n)
        }
    }

    @Synchronized fun todos(): List<Msg> { purgar(); return lista.toList() }

    @Synchronized fun ultimo(): Msg? { purgar(); return lista.lastOrNull() }

    /** "Pedro" o "Grupo: Pedro" y el texto real de la notificación (MessagingStyle primero) */
    fun leer(sbn: StatusBarNotification): Pair<String, String>? {
        val ex = sbn.notification.extras
        var quien = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return null
        var texto = ""
        try {
            @Suppress("DEPRECATION")
            val msgs: Array<Parcelable>? = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
            val ultimo = msgs?.lastOrNull() as? android.os.Bundle
            if (ultimo != null) {
                texto = ultimo.getCharSequence("text")?.toString()?.trim() ?: ""
                val grupo = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()
                val de = ultimo.getCharSequence("sender")?.toString()?.trim()
                if (!grupo.isNullOrEmpty() && !de.isNullOrEmpty()) quien = "$de en $grupo"
            }
        } catch (_: Exception) { }
        if (texto.isEmpty()) texto = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString()?.trim() ?: ""
        quien = quien.replace(Regex("\\s*\\(\\d+ mensajes?\\)$"), "")
        return quien to texto
    }
}
