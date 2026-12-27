package mx.ultron.voz

import android.app.Notification
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.service.notification.StatusBarNotification
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Las últimas 20 notificaciones, aunque ya las hayas quitado de la barra. Las llena NotisService.
 * Se guardan cifradas en el cel (la misma caja de las keys, en su propio archivo): sobreviven a que Android cierre ULTRON.
 * Nunca van a internet, ni al chat guardado, ni al cerebro. Si el cel no deja cifrar, se quedan solo en memoria.
 * No caducan: manda el tope de 20. Se borran con el chat, o si Anti-Robo bloquea el cel.
 */
object NotificacionesService {
    /** Un mensaje. [frase] = [texto] ya dice qué hizo ("envió un sticker"), porque no traía texto. */
    class Msg(val quien: String, val texto: String, val hora: Long, val oculto: Boolean, val frase: Boolean = false, val app: String = "") {
        var leido = false
        /** Lo que se dice en voz: de quién y hace cuánto. Nunca inventa texto. */
        fun decir() = "${hace(hora)}, ${corto()}"
        /** Sin la hora, para la burbuja: ahí se queda y la hora ya no sería cierta */
        fun corto(nombre: String = quien) = when {
            oculto -> "$nombre te mandó mensaje pero WhatsApp lo tiene oculto, abre WhatsApp para verlo."
            frase -> "$nombre$app $texto."
            else -> "$nombre$app: $texto"
        }
    }

    /** Una notificación. Un chat es una sola: al actualizarse, se le agrega el mensaje nuevo. [rara] = clima o sistema. */
    class Noti(val clave: String, val pkg: String, val chat: Boolean, val rara: Boolean, val msgs: ArrayList<Msg>) {
        /** Ya la viste en su app */
        var vista = false
        val ultimo get() = msgs.last()
        val whats get() = pkg.startsWith(WHATSAPP)
    }

    private const val WHATSAPP = "com.whatsapp"
    private const val ARCHIVO = "ultron_notis"
    private const val MAX = 20
    private const val POR_CHAT = 5
    private const val LARGO = 3000
    /** Solo las burbujas 📩 del chat, que no se guardan */
    const val VIDA_MS = 30 * 60_000L      // 30 min
    private val lista = ArrayList<Noti>()
    private var cargado = false
    /** Lo de antes de esto ya lo borraste: no regresa aunque siga en la barra */
    private var borrado = 0L
    private val h = Handler(Looper.getMainLooper())
    private val fila = Executors.newSingleThreadExecutor()

    /** Textos de WhatsApp que no traen el mensaje ("2 mensajes nuevos", "Mensaje nuevo", contenido oculto) */
    private val SIN_TEXTO = Regex("^(\\d+ )?(mensajes? nuevos?|new messages?|nuevo mensaje|tienes mensajes nuevos|contenido oculto|mensaje oculto)$|^\\d+ (mensajes?|new messages?) (nuevos? )?(de|from) .+$")
    /** Lo que ponen las apps en lugar del sticker, la foto o el audio */
    private val ADJUNTO = listOf("sticker" to "un sticker", "foto|photo|imagen|image" to "una foto", "audio|mensaje de voz|nota de voz|voice message|voice note" to "un audio",
        "video|nota de video|video note" to "un video", "gif" to "un GIF", "documento|archivo|document|file" to "un archivo", "ubicacion|location" to "su ubicación", "contacto|contact" to "un contacto")
        .map { (r, d) -> Regex("^($r)( \\(?\\d+ \\d+\\)?)?$") to d }
    private val DIBUJO = Regex("[\\p{So}\\p{Cs}]|[^\\x{0}-\\x{FFFF}]")
    private val SISTEMA = Regex("^(android|com\\.android\\.(systemui|settings|vending|shell|bluetooth|nfc|stk|providers\\..+)|com\\.google\\.android\\.(gms|googlequicksearchbox|apps\\.wellbeing|setupwizard|projection\\..+)|" +
        "com\\.samsung\\.android\\.(lool|sm.*|themestore|rubin.*|app\\.(routines|smartcapture|tips))|com\\.sec\\.android\\.(daemonapp|app\\.(launcher|samsungapps))|com\\.miui\\.(securitycenter|cleanmaster|home|msa.*))$")
    private val CLIMA = Regex("weather|clima|tiempo|meteo")
    private val GRADOS = Regex("^-?\\d{1,3} ?[°º]")

    // ================= Guardar =================

    /** La mensajería se conoce por su estilo o su categoría */
    private fun esChat(s: StatusBarNotification) = s.packageName.startsWith(WHATSAPP) || s.notification.category == Notification.CATEGORY_MESSAGE ||
        s.notification.extras.containsKey(Notification.EXTRA_MESSAGES)
    /** Está pasando ahorita (música, descarga, llamada) o solo junta a otras: no es algo que te llegó, no se guarda */
    private fun viva(s: StatusBarNotification) = s.isOngoing || s.notification.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
        s.notification.category in setOf(Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE)

    /** El mensaje si es nuevo; null si ya estaba, si no trae nada o si no se debe guardar */
    fun agregar(ctx: Context, s: StatusBarNotification): Msg? {
        if (s.packageName == ctx.packageName || viva(s) || secreta(s)) return null
        val m = mensaje(ctx, s) ?: return null
        synchronized(this) {
            cargar()
            if (s.postTime <= borrado) return null
            val i = lista.indexOfFirst { it.clave == s.key }
            val v = lista.getOrNull(i)
            if (v == null) lista.add(Noti(s.key, s.packageName, esChat(s), rara(s, m), arrayListOf(m)))
            else {
                // WhatsApp repite la misma notificación al actualizarla
                if (v.msgs.any { it.quien == m.quien && it.texto == m.texto && (kotlin.math.abs(it.hora - m.hora) < 2000 || !tieneHora(s)) }) { v.vista = false; return null }
                if (!v.chat) v.msgs.clear() else if (m.oculto) v.msgs.removeAll { it.oculto }
                v.msgs.add(m); while (v.msgs.size > POR_CHAT) v.msgs.removeAt(0)
                v.vista = false
                lista.removeAt(i); lista.add(v)
            }
            recorta()
        }
        guardar()
        return m
    }

    /** Lleno: primero sale lo del clima y el sistema, luego lo más viejo */
    private fun recorta() { while (lista.size > MAX) lista.remove(lista.firstOrNull { it.rara } ?: lista[0]) }

    private fun rara(s: StatusBarNotification, m: Msg) = !esChat(s) && (SISTEMA.matches(s.packageName) || CLIMA.containsMatchIn(s.packageName) || GRADOS.containsMatchIn(m.texto) || GRADOS.containsMatchIn(m.quien) ||
        s.notification.category in setOf(Notification.CATEGORY_SYSTEM, Notification.CATEGORY_STATUS, Notification.CATEGORY_RECOMMENDATION))

    /** El comando de Anti-Robo trae tu PIN: no se guarda, esté prendido o no, venga de la app que venga */
    private fun secreta(s: StatusBarNotification): Boolean {
        val ex = s.notification.extras
        val t = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT).mapNotNull { ex.getCharSequence(it)?.toString() } +
            (ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() } ?: emptyList()) + listOfNotNull(ultimo(ex)?.getCharSequence("text")?.toString())
        return t.flatMap { it.lines() }.any { l -> listOf(l, l.substringAfter(": ")).any { it.isNotBlank() && AntiRobo.pareceComando(it.trim()) } }
    }

    /** Lo que quedó en la barra mientras ULTRON no oía */
    fun ponerseAlDia(ctx: Context, activas: List<StatusBarNotification>) = fila.execute {
        try { activas.sortedBy { it.postTime }.forEach { agregar(ctx, it) } } catch (e: Exception) { Log.w("ULTRON", "Notificaciones: ${e.javaClass.simpleName}") }
    }

    /** La abriste en su app: ya no cuenta como nueva */
    fun vista(s: StatusBarNotification) {
        synchronized(this) { cargar(); val n = lista.firstOrNull { it.clave == s.key } ?: return; n.vista = true }
        guardar()
    }

    // ================= Leer =================

    /** Las últimas [n], la más nueva primero. Sin clima ni sistema, salvo [todas]. */
    @Synchronized fun ultimas(n: Int, todas: Boolean = false): List<Noti> { cargar(); return lista.filter { todas || !it.rara }.sortedByDescending { it.ultimo.hora }.take(n) }

    @Synchronized fun cuantas(todas: Boolean = false): Int { cargar(); return lista.count { todas || !it.rara } }

    /** Lo que está pasando ahorita (música, descargas): no se guarda, se lee de la barra si pides todas */
    fun vivas(ctx: Context, activas: List<StatusBarNotification>): List<Msg> = activas
        .filter { it.packageName != ctx.packageName && viva(it) && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 && !secreta(it) }
        .sortedByDescending { it.postTime }.mapNotNull { mensaje(ctx, it) }

    /** Los mensajes de tus chats, del más viejo al más nuevo */
    @Synchronized fun todos(whats: Boolean = false): List<Msg> { cargar(); return lista.filter { it.chat && (it.whats || !whats) }.flatMap { it.msgs }.sortedBy { it.hora } }

    @Synchronized fun noLeidos(whats: Boolean = false): List<Msg> { cargar(); return lista.filter { it.chat && !it.vista && (it.whats || !whats) }.flatMap { it.msgs }.filter { !it.leido }.sortedBy { it.hora } }

    fun ultimo(whats: Boolean = false): Msg? = todos(whats).lastOrNull()

    fun leidos(l: List<Msg>) { synchronized(this) { l.forEach { it.leido = true } }; guardar() }

    /** Último mensaje de esa persona ("pedro" encuentra "Pedro García", "mama" encuentra "Mamá ❤️") */
    fun ultimoDe(nombre: String): Msg? {
        val n = normalizar(nombre).replace(Regex("^(a |mi |el |la )+"), "").replace(Regex("[^a-z0-9 ]"), "").trim()
        if (n.isEmpty()) return null
        return todos().lastOrNull { m ->
            val k = normalizar(m.quien).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
            k == n || k.startsWith("$n ") || k.split(" ").contains(n) || k.contains(n)
        }
    }

    /** "Ahorita", "Hace 2 minutos", "Hace 1 hora", "Hace 3 días" */
    fun hace(hora: Long): String {
        val min = (System.currentTimeMillis() - hora) / 60_000
        fun di(n: Long, uno: String, varios: String) = "Hace $n ${if (n == 1L) uno else varios}"
        return when {
            min < 1 -> "Ahorita"
            min < 60 -> di(min, "minuto", "minutos")
            min < 24 * 60 -> di(min / 60, "hora", "horas")
            else -> di(min / (24 * 60), "día", "días")
        }
    }

    // ================= Borrar =================

    /** Cerraste ULTRON: se van las burbujas 📩. El historial se queda, salvo que Anti-Robo haya bloqueado el cel. */
    fun borrar() { if (Ajustes.bloqueado) olvidar(); h.post { Historial.quitarEfimeros(Long.MAX_VALUE) } }

    /** Se borra todo, también del cel */
    fun olvidar() { synchronized(this) { cargar(); lista.clear(); borrado = System.currentTimeMillis() }; guardar() }

    // ================= En el cel, cifrado =================

    @Synchronized private fun cargar() {
        if (cargado) return
        if (!Llaves.existe(ARCHIVO)) { cargado = true; return }
        val p = Llaves.caja(ARCHIVO) ?: return      // ahorita no se pudo: se intenta a la próxima
        cargado = true
        try {
            val o = JSONObject(p.getString("notis", "") ?: "")
            if (borrado > 0L) return      // las borraste antes de que se pudieran leer
            borrado = o.optLong("b")
            val a = o.getJSONArray("l")
            val antes = (0 until a.length()).map { a.getJSONObject(it) }.map { n ->
                val ms = n.getJSONArray("m")
                Noti(n.getString("k"), n.getString("p"), n.optBoolean("c"), n.optBoolean("r"), ArrayList((0 until ms.length()).map { ms.getJSONObject(it) }.map { m ->
                    Msg(m.getString("q"), m.getString("t"), m.getLong("h"), m.optBoolean("o"), m.optBoolean("f"), m.optString("a")).apply { leido = m.optBoolean("l") } })).apply { vista = n.optBoolean("v") }
            }.filter { n -> n.msgs.isNotEmpty() && lista.none { it.clave == n.clave } }
            lista.addAll(0, antes); recorta()
        } catch (_: Exception) { }
    }

    /** En su propio hilo: el aviso de quién te escribió no espera al almacén */
    private fun guardar() = fila.execute {
        val t = synchronized(this) {
            cargar(); if (!cargado) return@execute
            JSONObject().put("b", borrado).put("l", JSONArray(lista.map { n -> JSONObject().put("k", n.clave).put("p", n.pkg).put("c", n.chat).put("r", n.rara).put("v", n.vista).put("m", JSONArray(n.msgs.map { m ->
                JSONObject().put("q", m.quien).put("t", m.texto).put("h", m.hora).put("o", m.oculto).put("f", m.frase).put("a", m.app).put("l", m.leido) })) })).toString()
        }
        if (!Llaves.poner(Llaves.caja(ARCHIVO), "notis", t)) Log.w("ULTRON", "Las notificaciones no se pudieron guardar cifradas: siguen en memoria")
    }

    // ================= Qué dice la notificación =================

    private fun mensajes(ex: Bundle): List<Bundle> = try {
        @Suppress("DEPRECATION")
        val a: Array<Parcelable>? = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
        a?.mapNotNull { it as? Bundle } ?: emptyList()
    } catch (_: Exception) { emptyList() }
    private fun ultimo(ex: Bundle) = mensajes(ex).lastOrNull()
    private fun tieneHora(s: StatusBarNotification) = (ultimo(s.notification.extras)?.getLong("time") ?: 0L) > 0L

    /** "Pedro" o "Pedro en Familia" y el texto real de la notificación (MessagingStyle primero). null = no dice nada, o el último mensaje es tuyo. */
    fun leer(sbn: StatusBarNotification): Pair<String, String>? {
        val ex = sbn.notification.extras
        var quien = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return null
        var texto = ""
        val msgs = mensajes(ex)
        fun de(b: Bundle) = b.getCharSequence("sender")?.toString()?.trim() ?: ""
        msgs.lastOrNull()?.let { u ->
            // Contestaste desde la notificación: Android pone lo tuyo sin nombre
            if (de(u).isEmpty() && msgs.any { de(it).isNotEmpty() }) return null
            texto = u.getCharSequence("text")?.toString()?.trim() ?: ""
            val grupo = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()
            if (!grupo.isNullOrEmpty() && de(u).isNotEmpty() && grupo != de(u)) quien = "${de(u)} en $grupo"
        }
        val corto = ex.getCharSequence(Notification.EXTRA_TEXT); val largo = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
        // En un correo, el texto largo es todo el correo: basta el asunto
        if (texto.isEmpty()) texto = (if (esChat(sbn)) largo ?: corto else corto ?: largo)?.toString()?.trim() ?: ""
        quien = quien.replace(Regex("\\s*\\(\\d+ (mensajes?|messages?)( nuevos?)?\\)$"), "")
        return quien to texto
    }

    private fun mensaje(ctx: Context, s: StatusBarNotification): Msg? {
        val app = try { ctx.packageManager.run { getApplicationLabel(getApplicationInfo(s.packageName, 0)).toString() } } catch (_: Exception) { "" }
        val chat = esChat(s)
        val (q, t) = leer(s) ?: if (chat) return null else "" to (s.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: "")
        val ahora = System.currentTimeMillis()
        val hora = (ultimo(s.notification.extras)?.getLong("time") ?: 0L).takeIf { it in 1..ahora } ?: s.postTime.takeIf { it in 1..ahora } ?: ahora
        val texto = t.take(LARGO)
        if (!chat) {
            val nombre = app.ifEmpty { s.packageName }
            return listOf(q, texto).filter { it.isNotEmpty() }.joinToString(". ").let { if (it.isEmpty()) Msg(nombre, "te mandó una notificación", hora, false, true) else Msg(nombre, it, hora, false) }
        }
        if (q.isEmpty()) return null
        val por = if (s.packageName.startsWith(WHATSAPP) || app.isEmpty()) "" else " por $app"
        if (SIN_TEXTO.matches(normalizar(texto))) return Msg(q, texto, hora, true)
        val que = adjunto(s, texto)
        return if (que != null) Msg(q, "envió $que", hora, false, true, por) else Msg(q, texto, hora, false, false, por)
    }

    /** "un sticker", "una foto"… o null si sí trae texto */
    private fun adjunto(s: StatusBarNotification, texto: String): String? {
        val tipo = ultimo(s.notification.extras)?.getString("type") ?: ""
        val limpio = normalizar(texto.replace(Regex("[^\\p{L}\\p{N}():. ]"), " "))
        // Las apps le ponen un dibujito ("📷 Foto"); si solo dice "foto", eso te escribieron
        if (tipo.isNotEmpty() || DIBUJO.containsMatchIn(texto)) ADJUNTO.firstOrNull { it.first.matches(limpio) }?.let { return it.second }
        return when {
            limpio.isNotEmpty() || texto.any { !it.isWhitespace() } -> null
            tipo.startsWith("image/webp") -> "un sticker"
            tipo == "image/gif" -> "un GIF"
            tipo.startsWith("image/") || s.notification.extras.containsKey(Notification.EXTRA_PICTURE) -> "una foto"
            tipo.startsWith("audio/") -> "un audio"
            tipo.startsWith("video/") -> "un video"
            else -> "algo sin texto"
        }
    }
}
