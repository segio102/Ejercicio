package mx.ultron.voz

import android.app.KeyguardManager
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
    class Msg(val quien: String, val texto: String, val hora: Long, val oculto: Boolean, val frase: Boolean = false, val app: String = "", /** La hora que puso la app; 0 = no trae */ val cruda: Long = 0L) {
        var leido = false
        /** Lo que se dice en voz: de quién y hace cuánto. Nunca inventa texto. */
        fun decir() = "${hace(hora)}, ${corto()}"
        /** Sin la hora, para la burbuja: ahí se queda y la hora ya no sería cierta. En voz, uno larguísimo se recorta. */
        fun corto(nombre: String = quien, entero: Boolean = false) = when {
            oculto -> "$nombre te mandó mensaje pero WhatsApp lo tiene oculto, abre WhatsApp para verlo."
            frase -> "$nombre$app $texto."
            entero || texto.length <= EN_VOZ -> "$nombre$app: $texto"
            else -> "$nombre$app: ${texto.take(EN_VOZ).substringBeforeLast(' ')}… Lo demás está en la app"
        }
    }

    /** Una notificación. Un chat es una sola: al actualizarse, se le agrega el mensaje nuevo. [rara] = clima o sistema. */
    class Noti(val clave: String, val pkg: String, val chat: Boolean, val rara: Boolean, val msgs: ArrayList<Msg>) {
        val ultimo get() = msgs.last()
        val whats get() = pkg.startsWith(WHATSAPP)
    }

    private const val WHATSAPP = "com.whatsapp"
    private const val ARCHIVO = "ultron_notis"
    private const val MAX = 20
    private const val POR_CHAT = 10
    private const val EN_VOZ = 500
    private const val CERCA = 10 * 60_000L
    /** Aparte y sin nada tuyo: solo la hora en que borraste */
    private const val BORRADO = "ultron_notis_borrado"
    private const val LARGO = 3000
    /** Solo las burbujas 📩 del chat, que no se guardan */
    const val VIDA_MS = 30 * 60_000L      // 30 min
    private val lista = ArrayList<Noti>()
    private var cargado = false
    /** Lo de antes de esto ya lo borraste: no regresa aunque siga en la barra */
    private var borrado = 0L
    private val h = Handler(Looper.getMainLooper())
    private val disco = Any()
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

    /** Guarda lo que trae de nuevo (WhatsApp puede juntar varios mensajes en una sola). Regresa el último si es nuevo; null si ya estaba, si no trae nada o si no se debe guardar. */
    fun agregar(ctx: Context, s: StatusBarNotification): Msg? {
        if (s.packageName == ctx.packageName || viva(s)) return null
        val trae = dice(ctx, s).takeLast(POR_CHAT)
        if (trae.isEmpty()) return null
        val fin = mensajes(s.notification.extras).lastOrNull()?.getLong("time") ?: 0L
        val nuevo = synchronized(this) {
            cargar()
            if (s.postTime <= borrado) return null
            val v = lista.firstOrNull { it.clave == s.key } ?: Noti(s.key, s.packageName, esChat(s), rara(s, trae.last()), ArrayList())
            val lleno = v.msgs.size >= POR_CHAT
            val desde = v.msgs.firstOrNull()?.cruda ?: 0L
            val nuevos = trae.filter { m -> v.msgs.none { repetido(it, m) } &&
                !(lleno && m.cruda in 1..desde) &&                       // ya se había ido por el tope del chat
                !(m.cruda in 1..borrado && m.cruda != fin) }             // de antes de que borraras
            if (nuevos.isEmpty()) return null
            if (!v.chat) v.msgs.clear() else if (nuevos.last().oculto) v.msgs.removeAll { it.oculto }
            v.msgs.addAll(nuevos); v.msgs.sortBy { it.hora }; while (v.msgs.size > POR_CHAT) v.msgs.removeAt(0)
            lista.remove(v); lista.add(v); recorta()
            nuevos.last().takeIf { it === v.ultimo }
        }
        guardar()
        return nuevo
    }

    /** WhatsApp repite la misma notificación al actualizarla: cada mensaje trae su hora. Sin ella, es la misma si salió casi al mismo tiempo ("Recibiste un pago" de otro día es otra). */
    private fun repetido(a: Msg, b: Msg) = a.quien == b.quien && a.texto == b.texto && if (a.cruda > 0L && b.cruda > 0L) a.cruda == b.cruda else kotlin.math.abs(a.hora - b.hora) < CERCA

    /** Lleno: primero sale lo del clima y el sistema, luego lo más viejo */
    private fun recorta() { while (lista.size > MAX) lista.remove(lista.firstOrNull { it.rara } ?: lista[0]) }

    private fun rara(s: StatusBarNotification, m: Msg) = !esChat(s) && (SISTEMA.matches(s.packageName) || CLIMA.containsMatchIn(s.packageName) || GRADOS.containsMatchIn(m.texto) || GRADOS.containsMatchIn(m.quien) ||
        s.notification.category in setOf(Notification.CATEGORY_SYSTEM, Notification.CATEGORY_STATUS, Notification.CATEGORY_RECOMMENDATION))

    /** El comando de Anti-Robo trae tu PIN: no se guarda, esté prendido o no, venga de la app que venga */
    private fun secreto(t: String) = t.lines().any { l -> listOf(l, l.substringAfter(": ")).any { it.isNotBlank() && AntiRobo.pareceComando(it.trim()) } }

    /** Lo que quedó en la barra mientras ULTRON no oía */
    fun ponerseAlDia(ctx: Context, activas: List<StatusBarNotification>) = fila.execute {
        try { activas.sortedBy { it.postTime }.forEach { agregar(ctx, it) } } catch (e: Exception) { Log.w("ULTRON", "Notificaciones: ${e.javaClass.simpleName}") }
    }

    /** La abriste en su app: lo que traía ya no cuenta como nuevo, ni cuando llegue otro */
    fun vista(s: StatusBarNotification) {
        synchronized(this) { cargar(); val n = lista.firstOrNull { it.clave == s.key } ?: return; n.msgs.forEach { it.leido = true } }
        guardar()
    }

    // ================= Leer =================

    /** Las últimas [n], la más nueva primero. Sin clima ni sistema, salvo [todas]. */
    @Synchronized fun ultimas(n: Int, todas: Boolean = false): List<Noti> { cargar(); return lista.filter { todas || !it.rara }.sortedByDescending { it.ultimo.hora }.take(n)
        .map { Noti(it.clave, it.pkg, it.chat, it.rara, ArrayList(it.msgs)) } }      // copias: mientras se leen puede llegar otra

    @Synchronized fun cuantas(todas: Boolean = false): Int { cargar(); return lista.count { todas || !it.rara } }

    /** Lo que está pasando ahorita (música, descargas): no se guarda, se lee de la barra si pides todas */
    fun vivas(ctx: Context, activas: List<StatusBarNotification>): List<Msg> = activas
        .filter { it.packageName != ctx.packageName && viva(it) && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        .sortedByDescending { it.postTime }.mapNotNull { dice(ctx, it).lastOrNull() }

    /** Los mensajes de tus chats, del más viejo al más nuevo */
    @Synchronized fun todos(whats: Boolean = false): List<Msg> { cargar(); return lista.filter { it.chat && (it.whats || !whats) }.flatMap { it.msgs }.sortedBy { it.hora } }

    @Synchronized fun noLeidos(whats: Boolean = false): List<Msg> { cargar(); return lista.filter { it.chat && (it.whats || !whats) }.flatMap { it.msgs }.filter { !it.leido }.sortedBy { it.hora } }

    fun ultimo(whats: Boolean = false): Msg? = todos(whats).lastOrNull()

    fun leidos(l: List<Msg>) { synchronized(this) { l.forEach { it.leido = true } }; guardar() }

    /** Con candado cualquiera te oiría los mensajes y los códigos del banco: no se leen hasta que lo desbloquees */
    fun candado(ctx: Context) = ctx.getSystemService(KeyguardManager::class.java).let { it.isDeviceLocked || it.isKeyguardLocked && it.isKeyguardSecure }

    /** Último mensaje de esa persona ("pedro" encuentra "Pedro García", "mama" encuentra "Mamá ❤️"). [exacto] = palabras completas: "ana" no es "Mariana". */
    fun ultimoDe(nombre: String, exacto: Boolean = false): Msg? {
        val n = normalizar(nombre).replace(Regex("^(a |mi |el |la )+"), "").replace(Regex("[^a-z0-9 ]"), "").trim()
        if (n.isEmpty() || exacto && n.length < 3) return null
        return todos().lastOrNull { m ->
            val k = normalizar(m.quien).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
            if (exacto) " $k ".contains(" $n ") else k.contains(n)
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
    fun olvidar() {
        synchronized(this) { cargado = true; lista.clear(); borrado = System.currentTimeMillis() }
        // Espera a lo que se esté guardando, para que no regrese
        synchronized(disco) { Ajustes.ctx.deleteSharedPreferences(ARCHIVO); Ajustes.ctx.getSharedPreferences(BORRADO, 0).edit().putLong("b", borrado).commit() }
    }

    // ================= En el cel, cifrado =================

    @Synchronized private fun cargar() {
        if (cargado) return
        if (borrado == 0L) borrado = Ajustes.ctx.getSharedPreferences(BORRADO, 0).getLong("b", 0L)
        if (!Llaves.existe(ARCHIVO)) { cargado = true; return }
        val p = Llaves.caja(ARCHIVO) ?: return      // ahorita no se pudo: se intenta a la próxima
        cargado = true
        try {
            val o = JSONObject(p.getString("notis", "") ?: "")
            val a = o.getJSONArray("l")
            val antes = (0 until a.length()).map { a.getJSONObject(it) }.map { n ->
                val ms = n.getJSONArray("m")
                Noti(n.getString("k"), n.getString("p"), n.optBoolean("c"), n.optBoolean("r"), ArrayList((0 until ms.length()).map { ms.getJSONObject(it) }.map { m ->
                    Msg(m.getString("q"), m.getString("t"), m.getLong("h"), m.optBoolean("o"), m.optBoolean("f"), m.optString("a"), m.optLong("z")).apply { leido = m.optBoolean("l") } }))
            }.filter { n -> n.msgs.isNotEmpty() && lista.none { it.clave == n.clave } }
            lista.addAll(0, antes); recorta()
        } catch (_: Exception) { }
    }

    /** En su propio hilo: el aviso de quién te escribió no espera al almacén */
    private fun guardar() = fila.execute { synchronized(disco) {
        val t = synchronized(this) {
            cargar(); if (!cargado || lista.isEmpty() && !Llaves.existe(ARCHIVO)) return@execute
            JSONObject().put("l", JSONArray(lista.map { n -> JSONObject().put("k", n.clave).put("p", n.pkg).put("c", n.chat).put("r", n.rara).put("m", JSONArray(n.msgs.map { m ->
                JSONObject().put("q", m.quien).put("t", m.texto).put("h", m.hora).put("o", m.oculto).put("f", m.frase).put("a", m.app).put("z", m.cruda).put("l", m.leido) })) })).toString()
        }
        if (!Llaves.poner(Llaves.caja(ARCHIVO), "notis", t)) Log.w("ULTRON", "Las notificaciones no se pudieron guardar cifradas: siguen en memoria")
    } }

    // ================= Qué dice la notificación =================

    private fun mensajes(ex: Bundle): List<Bundle> = try {
        @Suppress("DEPRECATION")
        val a: Array<Parcelable>? = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
        a?.mapNotNull { it as? Bundle } ?: emptyList()
    } catch (_: Exception) { emptyList() }
    /** "Pedro" o "Pedro en Familia", y lo que escribió. Una notificación puede traer varios mensajes; los tuyos no entran. */
    private fun dice(ctx: Context, s: StatusBarNotification): List<Msg> {
        val ex = s.notification.extras
        fun t(k: String) = ex.getCharSequence(k)?.toString()?.trim() ?: ""
        val titulo = limpio(t(Notification.EXTRA_TITLE)).take(100)
        val corto = t(Notification.EXTRA_TEXT); val largo = t(Notification.EXTRA_BIG_TEXT)
        val app = try { ctx.packageManager.run { getApplicationLabel(getApplicationInfo(s.packageName, 0)).toString() } } catch (_: Exception) { "" }
        if (!esChat(s)) {
            // En un correo, el texto largo es todo el correo: basta el asunto
            val texto = listOf(titulo, corto.ifEmpty { largo }.take(LARGO)).filter { it.isNotEmpty() }.joinToString(". ")
            if (secreto(titulo) || secreto(corto.ifEmpty { largo })) return emptyList()
            return listOf(Msg(app.ifEmpty { s.packageName }, texto.ifEmpty { "te mandó una notificación" }, hora(s, 0L), false, texto.isEmpty()))
        }
        if (titulo.isEmpty()) return emptyList()
        val por = if (s.packageName.startsWith(WHATSAPP) || app.isEmpty()) "" else " por $app"
        val msgs = mensajes(ex)
        if (msgs.isEmpty()) return listOfNotNull(uno(s, titulo, largo.ifEmpty { corto }, "", 0L, por))
        val grupo = t(Notification.EXTRA_CONVERSATION_TITLE)
        val ultimo = msgs.map { de(it) }.lastOrNull { it.isNotEmpty() } ?: ""
        return msgs.mapIndexedNotNull { i, b ->
            val de = de(b)
            if (tuyo(b, msgs)) return@mapIndexedNotNull null
            val texto = b.getCharSequence("text")?.toString()?.trim() ?: ""
            val quien = if (grupo.isNotEmpty() && de.isNotEmpty() && grupo != de) limpio("$de en $grupo") else if (de.isEmpty() || de == ultimo) titulo else de
            uno(s, quien, if (texto.isEmpty() && i == msgs.lastIndex) largo.ifEmpty { corto } else texto, b.getString("type") ?: "", b.getLong("time"), por)
        }
    }
    private fun uno(s: StatusBarNotification, quien: String, t: String, tipo: String, cruda: Long, por: String): Msg? {
        if (secreto(t)) return null
        val hora = hora(s, cruda); val texto = t.take(LARGO)
        if (SIN_TEXTO.matches(normalizar(texto))) return Msg(quien, texto, hora, true, cruda = cruda)
        val que = adjunto(texto, tipo, s.notification.extras.containsKey(Notification.EXTRA_PICTURE))
        return if (que != null) Msg(quien, "envió $que", hora, false, true, por, cruda) else Msg(quien, texto, hora, false, false, por, cruda)
    }
    private fun hora(s: StatusBarNotification, cruda: Long): Long { val ahora = System.currentTimeMillis(); return cruda.takeIf { it in 1..ahora } ?: s.postTime.takeIf { it in 1..ahora } ?: ahora }
    private fun de(b: Bundle) = b.getCharSequence("sender")?.toString()?.trim() ?: ""
    /** Contestaste desde la notificación: Android pone lo tuyo sin nombre */
    private fun tuyo(b: Bundle, msgs: List<Bundle>) = de(b).isEmpty() && msgs.any { de(it).isNotEmpty() }
    /** ¿Lo último de ese chat lo escribiste tú? */
    fun esTuyo(s: StatusBarNotification) = mensajes(s.notification.extras).let { l -> l.isNotEmpty() && tuyo(l.last(), l) }
    /** "Familia (3 mensajes)" es "Familia" */
    private fun limpio(quien: String) = quien.replace(Regex("\\s*\\(\\d+ (mensajes?|messages?)( nuevos?)?\\)$"), "").trim()

    /** "un sticker", "una foto"… o null si sí trae texto */
    private fun adjunto(texto: String, tipo: String, foto: Boolean): String? {
        val limpio = normalizar(texto.replace(Regex("[^\\p{L}\\p{N}():. ]"), " "))
        // Las apps le ponen un dibujito ("📷 Foto"); si solo dice "foto", eso te escribieron
        if (tipo.isNotEmpty() || DIBUJO.containsMatchIn(texto)) ADJUNTO.firstOrNull { it.first.matches(limpio) }?.let { return it.second }
        return when {
            limpio.isNotEmpty() || texto.any { !it.isWhitespace() } -> null
            tipo.startsWith("image/webp") -> "un sticker"
            tipo == "image/gif" -> "un GIF"
            tipo.startsWith("image/") || tipo.isEmpty() && foto -> "una foto"
            tipo.startsWith("audio/") -> "un audio"
            tipo.startsWith("video/") -> "un video"
            else -> "algo sin texto"
        }
    }
}
